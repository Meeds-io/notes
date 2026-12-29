/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2026 Meeds Association contact@meeds.io
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 */
package org.exoplatform.wiki.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.commons.file.model.FileItem;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.container.PortalContainer;
import org.exoplatform.container.component.RequestLifeCycle;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.common.service.HTMLUploadImageProcessor;
import org.exoplatform.wiki.model.Page;

import io.meeds.notes.model.NoteFeaturedImage;
import io.meeds.notes.model.NotePageProperties;

import lombok.SneakyThrows;

/**
 * The images a note export copies. The content processor reads the file each
 * image of the content points at on the identity bound to the calling thread,
 * the export thread being taken from a pool shared by the exports, which
 * carries none: the exporter's state is bound for the call of the processor
 * only. The export also copies only the files the note has attached, whatever
 * the content points at, and deletes its copies before it announces its
 * archive.
 */
@RunWith(MockitoJUnitRunner.class)
public class ExportThreadImagesTest {

  private static final int    EXPORT_ID            = 4242;

  private static final String NOTE_ID              = "1";

  private static final String ATTACHMENT_URL       = "/portal/rest/v1/social/attachments/wikiPage/" + NOTE_ID + "/";

  private static final String ATTACHED_FILE_ID     = "11";

  private static final String NOT_ATTACHED_FILE_ID = "22";

  private static final long   FEATURED_IMAGE_ID    = 33;

  @Mock
  private NoteService              noteService;

  @Mock
  private WikiService              wikiService;

  @Mock
  private NotesExportService       notesExportService;

  @Mock
  private HTMLUploadImageProcessor htmlUploadImageProcessor;

  @Mock
  private FileService              fileService;

  @Mock
  private AttachmentService        attachmentService;

  @Mock
  private PortalContainer          portalContainer;

  private ConversationState        initialState;

  /** The state of the thread each time the export runs something that is not the content processor */
  private final List<ConversationState> statesOutsideTheProcessor = new ArrayList<>();

  private String                        initialTempFolder;

  private File                          tempFolder;

  @Before
  public void saveTheThreadStateAndUseATempFolderOfItsOwn() throws IOException {
    initialState = ConversationState.getCurrent();
    initialTempFolder = System.getProperty("java.io.tmpdir");
    tempFolder = Files.createTempDirectory("exportThreadImages").toFile();
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
  }

  @After
  public void restoreTheThreadStateAndDeleteTheTempFolder() throws IOException {
    ConversationState.setCurrent(initialState);
    System.setProperty("java.io.tmpdir", initialTempFolder);
    FileUtils.deleteDirectory(tempFolder);
  }

  @Test
  public void theContentProcessorRunsOnTheExportersIdentityOfAnExportOfSelectedNotes() throws Exception {
    ConversationState previousState = new ConversationState(new Identity("previous"));

    ConversationState stateOfTheProcessor = exportANoteWithAnAttachedImage(false, previousState);

    assertNotNull(stateOfTheProcessor);
    assertEquals("exporter", stateOfTheProcessor.getIdentity().getUserId());
    assertSame(previousState, ConversationState.getCurrent());
    assertOnlyTheProcessorRanOnTheExportersIdentity(previousState);
  }

  @Test
  public void theContentProcessorRunsOnTheExportersIdentityOfAnExportOfAllNotes() throws Exception {
    ConversationState previousState = new ConversationState(new Identity("previous"));

    ConversationState stateOfTheProcessor = exportANoteWithAnAttachedImage(true, previousState);

    assertNotNull(stateOfTheProcessor);
    assertEquals("exporter", stateOfTheProcessor.getIdentity().getUserId());
    assertSame(previousState, ConversationState.getCurrent());
    assertOnlyTheProcessorRanOnTheExportersIdentity(previousState);
  }

  @Test
  public void theThreadKeepsNoStateOnceTheProcessorCalled() throws Exception {
    ConversationState stateOfTheProcessor = exportANoteWithAnAttachedImage(false, null);

    assertNotNull(stateOfTheProcessor);
    assertEquals("exporter", stateOfTheProcessor.getIdentity().getUserId());
    assertNull(ConversationState.getCurrent());
    assertOnlyTheProcessorRanOnTheExportersIdentity(null);
  }

  @Test
  public void theThreadsStateComesBackWhenTheProcessorFails() {
    ConversationState previousState = new ConversationState(new Identity("previous"));
    ConversationState.setCurrent(previousState);
    Identity exporter = new Identity("exporter");
    Page note = note("<p>content</p>");
    IllegalStateException failure = new IllegalStateException("processor failure");
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenThrow(failure);
    ExportThread exportThread = exportThread(exporter);

    IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> exportThread.processImagesForExport(note));

    assertSame(failure, thrown);
    assertSame(previousState, ConversationState.getCurrent());
  }

  @Test
  public void anImageThatTheNoteHasNotAttachedIsNotCopied() throws Exception {
    Identity exporter = new Identity("exporter");
    Page note = note("<p><img src=\"" + ATTACHMENT_URL + ATTACHED_FILE_ID + "\" /><img src=\"" + ATTACHMENT_URL
        + NOT_ATTACHED_FILE_ID + "\" /></p>");
    when(attachmentService.getAttachmentFileIds("wikiPage", NOTE_ID)).thenReturn(List.of(ATTACHED_FILE_ID));
    when(fileService.getFile(Long.parseLong(ATTACHED_FILE_ID))).thenReturn(imageFile("attached data"));
    AtomicReference<String> contentOfTheProcessor = new AtomicReference<>();
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> {
      contentOfTheProcessor.set(invocation.getArgument(0));
      return invocation.getArgument(0);
    });

    String exported = exportThread(exporter).processImagesForExport(note);

    // the attached image is copied under a name of its own to the export, which ends with the name of its file
    String imageName = StringUtils.substringBetween(exported, "//-", "-//");
    assertNotNull(imageName);
    assertTrue(imageName.endsWith("_" + ATTACHED_FILE_ID + ".png"));
    verify(fileService, never()).getFile(Long.parseLong(NOT_ATTACHED_FILE_ID));
    String notAttachedImage = "<img src=\"" + ATTACHMENT_URL + NOT_ATTACHED_FILE_ID + "\" /></p>";
    assertEquals("<p><img src=\"//-" + imageName + "-//\" />" + notAttachedImage, exported);
    // the processor is given the same content, the marker of the copied image masked
    assertTrue(contentOfTheProcessor.get().startsWith("<p><img src=\""));
    assertFalse(contentOfTheProcessor.get().contains("//-"));
    assertTrue(contentOfTheProcessor.get().endsWith(imageName + "-//\" />" + notAttachedImage));
    assertEquals("attached data", Files.readString(copiedFile(imageName).toPath()));
  }

  @Test
  public void noImageIsCopiedWhenTheNoteHasNoneAttached() throws Exception {
    Identity exporter = new Identity("exporter");
    String content = "<p><img src=\"" + ATTACHMENT_URL + NOT_ATTACHED_FILE_ID + "\" /></p>";
    Page note = note(content);
    when(attachmentService.getAttachmentFileIds("wikiPage", NOTE_ID)).thenReturn(List.of());
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));

    String exported = exportThread(exporter).processImagesForExport(note);

    verify(fileService, never()).getFile(anyLong());
    assertEquals(content, exported);
  }

  @Test
  public void theArchiveIsAnnouncedOnceTheExportDeletesNothingAnyMore() throws Exception {
    List<String> filesWhenAnnounced = new ArrayList<>();
    AtomicReference<File> image = new AtomicReference<>();
    ExportResource exportResource = new ExportResource() {
      @Override
      @SneakyThrows
      public void setStatus(String status) {
        super.setStatus(status);
        if (ExportStatus.ZIP_CREATED.name().equals(status)) {
          filesWhenAnnounced.addAll(filesOfTheTempFolder());
          if (image.get() != null) {
            // an import that starts at once extracts the image under the same name
            Files.writeString(image.get().toPath(), "imported data");
          }
        }
      }
    };

    exportANoteWithAnAttachedImageToTheEnd(exportResource, runWhenTheFilesAreDeleted(() -> image.set(imageOfTheTempFolder())));

    assertEquals(ExportStatus.ZIP_CREATED.name(), exportResource.getStatus());
    assertTrue(exportResource.getAction().isZipCreated());
    assertEquals(List.of(exportResource.getZipFile().getName()), filesWhenAnnounced);
    assertTrue(image.get().exists());
    assertEquals("imported data", Files.readString(image.get().toPath()));
  }

  @Test
  public void anExportCancelledWhileItsFilesAreDeletedStaysCancelled() throws Exception {
    ExportResource exportResource = new ExportResource();
    ExportAction action = runWhenTheFilesAreDeleted(() -> exportResource.setStatus(ExportStatus.CANCELLED.name()));

    exportANoteWithAnAttachedImageToTheEnd(exportResource, action);

    assertEquals(ExportStatus.CANCELLED.name(), exportResource.getStatus());
    assertFalse(exportResource.getAction().isZipCreated());
    verify(notesExportService).removeExportResource(EXPORT_ID);
    assertEquals(List.of(), filesOfTheTempFolder());
  }

  @Test
  public void anExportIsAnnouncedWhenATemporaryFileCannotBeDeleted() throws Exception {
    ExportResource exportResource = new ExportResource();
    // a folder that is not empty takes the place of the image: its deletion fails
    ExportAction action = runWhenTheFilesAreDeleted(() -> {
      File image = imageOfTheTempFolder();
      assertTrue(image.delete());
      assertTrue(new File(image, "file").mkdirs());
    });

    exportANoteWithAnAttachedImageToTheEnd(exportResource, action);

    assertEquals(ExportStatus.ZIP_CREATED.name(), exportResource.getStatus());
    // the other temporary files, the featured image and the JSON of the notes, are deleted all the same
    assertEquals(Set.of(exportResource.getZipFile().getName(), imageOfTheTempFolder().getName()),
                 Set.copyOf(filesOfTheTempFolder()));
  }

  /**
   * Exports one note that has a featured image and whose content shows an image
   * the note has attached, up to the end of the export.
   */
  private void exportANoteWithAnAttachedImageToTheEnd(ExportResource exportResource, ExportAction action) throws Exception {
    Identity exporter = new Identity("exporter");
    Page note = note("<p><img src=\"" + ATTACHMENT_URL + ATTACHED_FILE_ID + "\" /></p>");
    NoteFeaturedImage featuredImage = new NoteFeaturedImage();
    featuredImage.setId(FEATURED_IMAGE_ID);
    NotePageProperties properties = new NotePageProperties();
    properties.setFeaturedImage(featuredImage);
    note.setProperties(properties);
    exportResource.setExportId(EXPORT_ID);
    exportResource.setAction(action);
    exportResource.setStatus(ExportStatus.STARTED.name());
    when(notesExportService.getExportRessourceById(EXPORT_ID)).thenReturn(exportResource);
    when(noteService.getNoteById(NOTE_ID, exporter)).thenReturn(note);
    when(noteService.getNoteById(NOTE_ID)).thenReturn(note);
    when(attachmentService.getAttachmentFileIds("wikiPage", NOTE_ID)).thenReturn(List.of(ATTACHED_FILE_ID));
    when(fileService.getFile(Long.parseLong(ATTACHED_FILE_ID))).thenReturn(imageFile("attached data"));
    when(fileService.getFile(FEATURED_IMAGE_ID)).thenReturn(imageFile("featured data"));
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));

    exportThread(exporter).processExport(EXPORT_ID, new String[] { NOTE_ID }, false, exporter);
  }

  private ExportAction runWhenTheFilesAreDeleted(Runnable task) {
    return new ExportAction() {
      @Override
      public void setAction(String action) {
        super.setAction(action);
        if (CLEANING_TEMP_FILE.equals(action)) {
          task.run();
        }
      }
    };
  }

  private List<String> filesOfTheTempFolder() {
    return List.of(tempFolder.list());
  }

  private File imageOfTheTempFolder() {
    return tempFolder.listFiles((folder, name) -> name.endsWith("_" + ATTACHED_FILE_ID + ".png"))[0];
  }

  /**
   * Exports one note whose content shows an image the note has attached, the
   * export being stopped once the note is processed.
   *
   * @return the state the thread carried when the content processor ran
   */
  private ConversationState exportANoteWithAnAttachedImage(boolean exportAll, ConversationState previousState) throws Exception {
    ConversationState.setCurrent(previousState);
    Identity exporter = new Identity("exporter");
    Page note = note("<p><img src=\"" + ATTACHMENT_URL + ATTACHED_FILE_ID + "\" /></p>");
    ExportResource exportResource = exportResource();
    when(notesExportService.getExportRessourceById(EXPORT_ID)).thenAnswer(invocation -> {
      statesOutsideTheProcessor.add(ConversationState.getCurrent());
      return exportResource;
    });
    when(noteService.getNoteById(NOTE_ID, exporter)).thenAnswer(invocation -> {
      statesOutsideTheProcessor.add(ConversationState.getCurrent());
      return note;
    });
    when(noteService.getNoteById(NOTE_ID)).thenAnswer(invocation -> {
      statesOutsideTheProcessor.add(ConversationState.getCurrent());
      return note;
    });
    when(attachmentService.getAttachmentFileIds("wikiPage", NOTE_ID)).thenAnswer(invocation -> {
      statesOutsideTheProcessor.add(ConversationState.getCurrent());
      return List.of(ATTACHED_FILE_ID);
    });
    when(fileService.getFile(Long.parseLong(ATTACHED_FILE_ID))).thenAnswer(invocation -> {
      statesOutsideTheProcessor.add(ConversationState.getCurrent());
      return imageFile("attached data");
    });
    AtomicReference<ConversationState> stateOfTheProcessor = new AtomicReference<>();
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> {
      stateOfTheProcessor.set(ConversationState.getCurrent());
      // the export stops once the note is processed
      exportResource.setStatus(ExportStatus.CANCELLED.name());
      return invocation.getArgument(0);
    });
    ExportThread exportThread = exportThread(exporter, exportAll);

    try (MockedStatic<PortalContainer> container = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> lifeCycle = mockStatic(RequestLifeCycle.class)) {
      container.when(PortalContainer::getInstance).thenReturn(portalContainer);

      exportThread.run();

      lifeCycle.verify(() -> RequestLifeCycle.begin(portalContainer));
      lifeCycle.verify(RequestLifeCycle::end);
    }

    // the attached image reaches the processor as the marker of the file the export copied
    verify(htmlUploadImageProcessor).processImagesForExport(argThat(content -> content.startsWith("<p><img src=\"")
        && content.endsWith("_" + ATTACHED_FILE_ID + ".png-//\" /></p>")));
    return stateOfTheProcessor.get();
  }

  /**
   * Everything the export reads or runs besides the content processor, the
   * reads of the note and of its files included, runs on the state the thread
   * carried before the export.
   */
  private void assertOnlyTheProcessorRanOnTheExportersIdentity(ConversationState previousState) {
    assertFalse(statesOutsideTheProcessor.isEmpty());
    statesOutsideTheProcessor.forEach(state -> assertSame(previousState, state));
  }

  private ExportThread exportThread(Identity exporter) {
    return exportThread(exporter, false);
  }

  private ExportThread exportThread(Identity exporter, boolean exportAll) {
    return new ExportThread(noteService,
                            wikiService,
                            notesExportService,
                            htmlUploadImageProcessor,
                            new ExportData(EXPORT_ID, new String[] { NOTE_ID }, exportAll, exporter),
                            fileService,
                            attachmentService);
  }

  private Page note(String content) {
    Page note = new Page("note", "Note");
    note.setId(NOTE_ID);
    note.setContent(content);
    return note;
  }

  private FileItem imageFile(String data) throws Exception {
    return new FileItem(Long.valueOf(ATTACHED_FILE_ID),
                        "image.png",
                        "image/png",
                        "wiki",
                        data.length(),
                        new Date(),
                        "exporter",
                        false,
                        new ByteArrayInputStream(data.getBytes()));
  }

  private File copiedFile(String name) {
    return new File(System.getProperty("java.io.tmpdir") + File.separator + name);
  }

  private ExportResource exportResource() {
    ExportResource exportResource = new ExportResource();
    exportResource.setExportId(EXPORT_ID);
    exportResource.setAction(new ExportAction());
    exportResource.setStatus(ExportStatus.STARTED.name());
    return exportResource;
  }
}
