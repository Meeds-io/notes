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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.exoplatform.wiki.model.NoteToExport;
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

  private static final long   FEATURED_IMAGE_ID    = 33L;

  private static final String FEATURED_IMAGE_ENTRY = "featuredImages/" + FEATURED_IMAGE_ID + ".png";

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
    List<File> writtenFiles = new ArrayList<>();
    ExportResource exportResource = new ExportResource() {
      @Override
      @SneakyThrows
      public synchronized boolean advance(ExportStatus next) {
        boolean advanced = super.advance(next);
        if (advanced && next == ExportStatus.ZIP_CREATED) {
          filesWhenAnnounced.addAll(filesOfTheTempFolder());
          // an import that starts at once extracts the image and the notes file under the same names
          for (File file : writtenFiles) {
            Files.writeString(file.toPath(), "imported data");
          }
        }
        return advanced;
      }
    };

    exportANoteWithAnAttachedImageToTheEnd(exportResource, runWhenTheFilesAreDeleted(() -> {
      writtenFiles.add(imageOfTheTempFolder());
      writtenFiles.add(tempFolder.listFiles((folder, name) -> name.startsWith("notesExport_") && name.endsWith(".json"))[0]);
    }));

    assertEquals(ExportStatus.ZIP_CREATED.name(), exportResource.getStatus());
    assertTrue(exportResource.getAction().isZipCreated());
    assertEquals(List.of(exportResource.getZipFile().getName()), filesWhenAnnounced);
    assertEquals(2, writtenFiles.size());
    for (File file : writtenFiles) {
      assertTrue(file.getName(), file.exists());
      assertEquals("imported data", Files.readString(file.toPath()));
    }
  }

  @Test
  public void anExportCancelledWhileItsFilesAreDeletedStaysCancelled() throws Exception {
    ExportResource exportResource = new ExportResource();
    ExportAction action = runWhenTheFilesAreDeleted(() -> exportResource.cancel());

    exportANoteWithAnAttachedImageToTheEnd(exportResource, action);

    assertEquals(ExportStatus.CANCELLED.name(), exportResource.getStatus());
    assertFalse(exportResource.getAction().isZipCreated());
    verify(notesExportService).removeExportResource(exportResource);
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

  @Test
  public void theImagesOfTheContentProcessorAreExportedUnderNamesOfTheirOwn() throws Exception {
    Identity exporter = new Identity("exporter");
    String address = "/portal/rest/images/repository/collaboration/abc";
    String writtenName = "image.png";
    stubAnExportOf(note("<p><img src=\"" + address + "\" /></p>"), exporter);
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> {
      Files.writeString(copiedFile(writtenName).toPath(), "processor data");
      return invocation.getArgument(0, String.class).replace(address, "//-" + writtenName + "-//");
    });

    exportThread(exporter).processExport(EXPORT_ID, new String[] { NOTE_ID }, false, exporter);

    // the file is zipped under a name of its own, which the notes file names, and deleted
    Map<String, byte[]> entries = zipEntries(exportResource.getZipFile());
    List<String> images = entries.keySet().stream().filter(name -> name.endsWith("_" + writtenName)).toList();
    assertEquals("the archive's entries: " + entries.keySet(), 1, images.size());
    assertEquals("processor data", new String(entries.get(images.get(0)), StandardCharsets.UTF_8));
    assertTrue(notesFile(entries).contains("//-" + images.get(0) + "-//"));
    assertEquals(List.of(exportResource.getZipFile().getName()), List.of(tempFolder.list()));
  }

  @Test
  public void aFeaturedImageIsExportedUnderItsIdAndDeletedOnceExported() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(noteWithAFeaturedImage(), exporter);
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    when(fileService.getFile(FEATURED_IMAGE_ID)).thenAnswer(invocation -> featuredImageFile("featured data"));

    exportThread(exporter).processExport(EXPORT_ID, new String[] { NOTE_ID }, false, exporter);

    // the archive names the image after its id, which the import reads back, and nothing but the archive is left
    Map<String, byte[]> entries = zipEntries(exportResource.getZipFile());
    assertEquals("featured data", new String(entries.get(FEATURED_IMAGE_ENTRY), StandardCharsets.UTF_8));
    assertEquals(List.of(exportResource.getZipFile().getName()), List.of(tempFolder.list()));
  }

  @Test
  public void theFeaturedImageOfANoteSentTwiceIsWrittenOnce() throws Exception {
    Identity exporter = new Identity("exporter");
    Page note = noteWithAFeaturedImage();
    note.setContent("<p><img src=\"" + ATTACHMENT_URL + ATTACHED_FILE_ID + "\" /></p>");
    stubAnExportOf(note, exporter);
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    when(attachmentService.getAttachmentFileIds("wikiPage", NOTE_ID)).thenReturn(List.of(ATTACHED_FILE_ID));
    when(fileService.getFile(Long.parseLong(ATTACHED_FILE_ID))).thenAnswer(invocation -> imageFile("attached data"));
    when(fileService.getFile(FEATURED_IMAGE_ID)).thenAnswer(invocation -> featuredImageFile("featured data"));
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));

    exportThread(exporter).processExport(EXPORT_ID, new String[] { NOTE_ID, NOTE_ID }, false, exporter);

    Map<String, byte[]> entries = zipEntries(exportResource.getZipFile());
    assertEquals("featured data", new String(entries.get(FEATURED_IMAGE_ENTRY), StandardCharsets.UTF_8));
    // each copy of the attached image has a name of its own
    assertEquals(entries.keySet().toString(),
                 2,
                 entries.keySet().stream().filter(name -> name.endsWith("_" + ATTACHED_FILE_ID + ".png")).count());
    assertEquals("ZIP_CREATED", exportResource.getStatus());
  }

  @Test
  public void theFeaturedImageOfANoteExportedAlsoBelowAnotherIsWrittenOnce() throws Exception {
    Identity exporter = new Identity("exporter");
    Page top = note("<p>a note</p>");
    top.setWikiType("portal");
    stubAnExportOf(top, exporter);
    Page below = noteWithAFeaturedImage();
    below.setId("2");
    when(noteService.getNoteById("2", exporter)).thenReturn(below);
    lenient().when(noteService.getNoteById("2")).thenReturn(below);
    lenient().when(noteService.canViewNote(any(Page.class), eq("exporter"))).thenReturn(true);
    when(noteService.getChildrenNoteOf(any(NoteToExport.class))).thenAnswer(invocation -> {
      NoteToExport child = new NoteToExport();
      child.setId("2");
      child.setContent(below.getContent());
      return NOTE_ID.equals(invocation.<NoteToExport> getArgument(0).getId()) ? List.of(child) : List.of();
    });
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    when(fileService.getFile(FEATURED_IMAGE_ID)).thenAnswer(invocation -> featuredImageFile("featured data"));
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));

    exportThread(exporter, true).processExport(EXPORT_ID, new String[] { NOTE_ID, "2" }, true, exporter);

    assertEquals("featured data",
                 new String(zipEntries(exportResource.getZipFile()).get(FEATURED_IMAGE_ENTRY), StandardCharsets.UTF_8));
    assertEquals("ZIP_CREATED", exportResource.getStatus());
  }

  @Test
  public void theFeaturedImagesAreDeletedWhenTheExportFails() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(noteWithAFeaturedImage(), exporter);
    AtomicReference<List<String>> filesOnceWritten = new AtomicReference<>();
    stubExportResource(EXPORT_ID, () -> {
      filesOnceWritten.set(listTempFolder());
      throw new IllegalStateException("the export fails once its featured images are written");
    });
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    when(fileService.getFile(FEATURED_IMAGE_ID)).thenAnswer(invocation -> featuredImageFile("featured data"));
    ExportThread exportThread = exportThread(exporter);

    assertThrows(IllegalStateException.class,
                 () -> exportThread.processExport(EXPORT_ID, new String[] { NOTE_ID }, false, exporter));

    // the featured image and the notes file were written before the failure, and neither stays
    assertEquals(filesOnceWritten.get().toString(), 2, filesOnceWritten.get().size());
    assertTrue(filesOnceWritten.get().toString(),
               filesOnceWritten.get().stream().anyMatch(file -> file.endsWith("/" + FEATURED_IMAGE_ID + ".png")));
    assertTrue(filesOnceWritten.get().toString(),
               filesOnceWritten.get().stream().anyMatch(file -> file.startsWith("notesExport_") && file.endsWith(".json")));
    assertEquals(List.of(), listTempFolder());
  }

  @Test
  public void twoConcurrentExportsOfTheSameFeaturedImageEachCarryItWhole() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(noteWithAFeaturedImage(), exporter);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    when(fileService.getFile(FEATURED_IMAGE_ID)).thenAnswer(invocation -> featuredImageFile("featured data"));
    int otherExportId = EXPORT_ID + 1;
    ExportResource otherExportResource = stubExportResource(otherExportId, null);
    // The other export of the same note runs, and ends, once this export has written its featured image
    ExportResource exportResource = stubExportResource(EXPORT_ID, () -> {
      try {
        exportThread(exporter).processExport(otherExportId, new String[] { NOTE_ID }, false, exporter);
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    });

    exportThread(exporter).processExport(EXPORT_ID, new String[] { NOTE_ID }, false, exporter);

    for (ExportResource resource : List.of(exportResource, otherExportResource)) {
      Map<String, byte[]> entries = zipEntries(resource.getZipFile());
      assertEquals(resource.getZipFile().getName(),
                   "featured data",
                   new String(entries.get(FEATURED_IMAGE_ENTRY), StandardCharsets.UTF_8));
    }
  }

  @Test
  public void anExportCancelledBeforeItsRunStartsReadsNothing() throws Exception {
    Identity exporter = new Identity("exporter");
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    assertEquals(ExportStatus.STARTED, exportResource.cancel());

    exportThread(exporter).processExport(EXPORT_ID, new String[] { NOTE_ID }, false, exporter);

    assertEquals("CANCELLED", exportResource.getStatus());
    verify(notesExportService).removeExportResource(exportResource);
    verifyNoInteractions(noteService, htmlUploadImageProcessor, fileService);
  }

  @Test
  public void anExportCancelledWhileItsArchiveIsStoredKeepsNoArchive() throws Exception {
    Identity exporter = new Identity("exporter");
    Page note = note("<p>a personal note</p>");
    note.setWikiType("user");
    note.setWikiOwner("exporter");
    stubAnExportOf(note, exporter);
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    AtomicReference<String> storedArchive = new AtomicReference<>();
    // the export is cancelled after its last check, while its archive is stored in the user's documents
    doAnswer(invocation -> {
      storedArchive.set(invocation.getArgument(0));
      assertEquals(ExportStatus.IN_PROGRESS, exportResource.cancel());
      return null;
    }).when(htmlUploadImageProcessor).uploadUserFile(anyString(), eq("exporter"), anyString(), anyString());

    exportThread(exporter, true).processExport(EXPORT_ID, new String[] { NOTE_ID }, true, exporter);

    assertEquals("CANCELLED", exportResource.getStatus());
    assertNotNull(storedArchive.get());
    assertFalse(new File(storedArchive.get()).exists());
    verify(notesExportService).removeExportResource(exportResource);
  }

  @Test
  public void anExportCancelledWhileZippingKeepsNoPartOfItsArchive() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(noteWithAFeaturedImage(), exporter);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    when(fileService.getFile(FEATURED_IMAGE_ID)).thenAnswer(invocation -> featuredImageFile("featured data"));
    AtomicReference<ExportResource> export = new AtomicReference<>();
    export.set(stubExportResource(EXPORT_ID, ExportAction.CREATING_ZIP_FILE, () -> export.get().cancel()));

    exportThread(exporter).processExport(EXPORT_ID, new String[] { NOTE_ID }, false, exporter);

    assertEquals("CANCELLED", export.get().getStatus());
    assertNull(export.get().getZipFile());
    assertEquals(List.of(), listTempFolder());
    verify(notesExportService).removeExportResource(export.get());
  }

  @Test
  public void anExportForgottenAsTheServiceStopsWhileZippingKeepsNoArchive() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(noteWithAFeaturedImage(), exporter);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    when(fileService.getFile(FEATURED_IMAGE_ID)).thenAnswer(invocation -> featuredImageFile("featured data"));
    AtomicReference<ExportResource> export = new AtomicReference<>();
    // the service stops as the archive is created: it cancels the export and forgets it
    export.set(stubExportResource(EXPORT_ID, ExportAction.CREATING_ZIP_FILE, () -> {
      export.get().cancel();
      when(notesExportService.getExportRessourceById(EXPORT_ID)).thenReturn(null);
    }));

    exportThread(exporter).processExport(EXPORT_ID, new String[] { NOTE_ID }, false, exporter);

    assertEquals("CANCELLED", export.get().getStatus());
    assertEquals(List.of(), listTempFolder());
  }

  @Test
  public void aWholeNotebookExportCancelledWhileItsNotesAreReadIsRemoved() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(note("<p>a note</p>"), exporter);
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> {
      exportResource.cancel();
      return invocation.getArgument(0);
    });

    exportThread(exporter, true).processExport(EXPORT_ID, new String[] { NOTE_ID }, true, exporter);

    assertEquals("CANCELLED", exportResource.getStatus());
    verify(notesExportService).removeExportResource(exportResource);
    assertEquals(List.of(), listTempFolder());
  }

  @Test
  public void anExportWhoseRunFailsToStartIsMarkedFailed() throws Exception {
    Identity exporter = new Identity("exporter");
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    ExportThread exportThread = exportThread(exporter);

    try (MockedStatic<PortalContainer> container = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> lifeCycle = mockStatic(RequestLifeCycle.class)) {
      container.when(PortalContainer::getInstance).thenReturn(portalContainer);
      lifeCycle.when(() -> RequestLifeCycle.begin(portalContainer)).thenThrow(new IllegalStateException("no request"));

      exportThread.run();
    }

    verify(notesExportService).endFailedExport(exportResource);
    verifyNoInteractions(noteService);
  }

  @Test
  public void anExportWhoseRunEndsOnAnErrorIsMarkedFailed() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(note("<p>a note</p>"), exporter);
    ExportResource exportResource = stubExportResource(EXPORT_ID, () -> {
      throw new LinkageError("the export ends on an error");
    });
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    ExportThread exportThread = exportThread(exporter);

    try (MockedStatic<PortalContainer> container = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> lifeCycle = mockStatic(RequestLifeCycle.class)) {
      container.when(PortalContainer::getInstance).thenReturn(portalContainer);

      assertThrows(LinkageError.class, exportThread::run);

      lifeCycle.verify(RequestLifeCycle::end);
    }

    verify(notesExportService).endFailedExport(exportResource);
  }

  @Test
  public void anExportWhoseRunCompletesIsNotEndedAsFailed() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(note("<p>a note</p>"), exporter);
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    ExportThread exportThread = exportThread(exporter);

    try (MockedStatic<PortalContainer> container = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> lifeCycle = mockStatic(RequestLifeCycle.class)) {
      container.when(PortalContainer::getInstance).thenReturn(portalContainer);

      exportThread.run();
    }

    assertEquals("ZIP_CREATED", exportResource.getStatus());
    verify(notesExportService, never()).endFailedExport(exportResource);
  }

  @Test
  public void aFileThatCannotBeReadWhileZippingFailsTheExportAndKeepsNoArchive() throws Exception {
    Identity exporter = new Identity("exporter");
    String address = "/portal/rest/images/repository/collaboration/abc";
    String drawnName = "5d1c2a9e-0f3b-4c6d-8e7f-a1b2c3d4e5f6_image.png";
    stubAnExportOf(note("<p><img src=\"" + address + "\" /></p>"), exporter);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> {
      Files.writeString(copiedFile(drawnName).toPath(), "processor data");
      return invocation.getArgument(0, String.class).replace(address, "//-" + drawnName + "-//");
    });
    // an image the export registered can no longer be read as its archive is written: a real I/O failure of the zipping
    ExportResource exportResource = stubExportResource(EXPORT_ID,
                                                       ExportAction.CREATING_ZIP_FILE,
                                                       () -> assertTrue(renamedFile(drawnName).delete()));
    ExportThread exportThread = exportThread(exporter);

    try (MockedStatic<PortalContainer> container = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> lifeCycle = mockStatic(RequestLifeCycle.class)) {
      container.when(PortalContainer::getInstance).thenReturn(portalContainer);

      exportThread.run();
    }

    // the export ends as failed, and no part of its archive is kept or offered
    verify(notesExportService).endFailedExport(exportResource);
    assertNotEquals("ZIP_CREATED", exportResource.getStatus());
    assertEquals(List.of(), listTempFolder());
  }

  @Test
  public void anExportEndingOnAnErrorWhileZippingHandsItsPartialArchiveToItsEnd() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(note("<p>a note</p>"), exporter);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    // the run ends on an error while its archive is written
    ExportResource exportResource = stubExportResource(EXPORT_ID, ExportAction.CREATING_ZIP_FILE, () -> {
      when(notesExportService.getExportRessourceById(EXPORT_ID)).thenThrow(new LinkageError("the archive cannot be written"));
    });
    AtomicReference<File> archiveAtTheEnd = new AtomicReference<>();
    doAnswer(invocation -> {
      File archive = invocation.getArgument(0, ExportResource.class).getZipFile();
      archiveAtTheEnd.set(archive != null && archive.exists() ? archive : null);
      return null;
    }).when(notesExportService).endFailedExport(exportResource);
    ExportThread exportThread = exportThread(exporter);

    try (MockedStatic<PortalContainer> container = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> lifeCycle = mockStatic(RequestLifeCycle.class)) {
      container.when(PortalContainer::getInstance).thenReturn(portalContainer);

      assertThrows(LinkageError.class, exportThread::run);
    }

    // the export's end is handed the archive written so far, which it deletes
    assertNotNull(archiveAtTheEnd.get());
    assertEquals(new File(tempFolder, "exportzip" + EXPORT_ID + ".zip").getCanonicalFile(),
                 archiveAtTheEnd.get().getCanonicalFile());
  }

  @Test
  public void anExportWhoseRunThrowsIsMarkedFailed() throws Exception {
    Identity exporter = new Identity("exporter");
    stubAnExportOf(note("<p>a note</p>"), exporter);
    ExportResource exportResource = stubExportResource(EXPORT_ID, () -> {
      throw new IllegalStateException("the export fails");
    });
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    ExportThread exportThread = exportThread(exporter);

    try (MockedStatic<PortalContainer> container = mockStatic(PortalContainer.class);
         MockedStatic<RequestLifeCycle> lifeCycle = mockStatic(RequestLifeCycle.class)) {
      container.when(PortalContainer::getInstance).thenReturn(portalContainer);

      exportThread.run();
    }

    verify(notesExportService).endFailedExport(exportResource);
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
    lenient().when(noteService.getNoteById(NOTE_ID)).thenAnswer(invocation -> {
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

  @Test
  public void aLinkNamesOnlyALiveNoteTheUserCanViewReadOnce() throws Exception {
    Identity exporter = new Identity("exporter");
    Page viewable = namedNote("3", "viewable_note");
    Page deleted = namedNote("4", "deleted_note");
    deleted.setDeleted(true);
    Page ofTheSameNotebook = namedNote("5", "note_of_the_same_notebook");
    // a number too big to be an id is read as a name of the notebook of the exported note
    String tooBig = "99999999999999999999";
    Page exported = namedNote(NOTE_ID, "exported_note");
    when(noteService.getNoteById("3")).thenReturn(viewable);
    when(noteService.getNoteById("4")).thenReturn(deleted);
    when(noteService.getNoteById(NOTE_ID)).thenReturn(exported);
    when(noteService.getNoteById(tooBig)).thenThrow(NumberFormatException.class);
    when(noteService.getNoteOfNoteBookByName("portal", "classic", tooBig)).thenReturn(ofTheSameNotebook);
    when(noteService.canViewNote(viewable, "exporter")).thenReturn(true);
    lenient().when(noteService.canViewNote(deleted, "exporter")).thenReturn(true);
    String content = noteLink("3") + noteLink("4") + noteLink("3") + noteLink(tooBig);
    NoteToExport noteToExport = new NoteToExport();
    noteToExport.setId(NOTE_ID);
    noteToExport.setContent(content);

    String written = exportThread(exporter).processNotesLinkForExport(noteToExport);

    String viewableLink = "class=\"noteLink\" href=\"//-portal-////-classic-////-viewable_note-//\"";
    assertEquals("<a " + viewableLink + ">3</a>" + noteLink("4") + "<a " + viewableLink + ">3</a>" + noteLink(tooBig),
                 written);
    verify(noteService, times(1)).getNoteById("3");
  }

  @Test
  public void anExportHoldsTheNotesBelowThatItsUserCanViewWithTheirBranches() throws Exception {
    Identity exporter = new Identity("exporter");
    Page shown = noteBelow("2", "shown_note", true);
    Page deeper = noteBelow("3", "deeper_note", true);
    Page hidden = noteBelow("4", "hidden_note", false);
    Page belowHidden = noteBelow("5", "note_below_hidden", true);
    Map<String, List<Page>> below = Map.of(NOTE_ID, List.of(shown, hidden), "2", List.of(deeper), "4", List.of(belowHidden));
    ExportResource exportResource = stubAnExportOfANotebook(below, exporter);

    exportThread(exporter, true).processExport(EXPORT_ID, new String[] { NOTE_ID }, true, exporter);

    Map<String, byte[]> entries = zipEntries(exportResource.getZipFile());
    String notes = notesFile(entries);
    assertTrue(notes, notes.contains("shown_note") && notes.contains("deeper_note"));
    assertFalse(notes, notes.contains("hidden_note") || notes.contains("note_below_hidden"));
    // the images of the notes the archive holds, and theirs only: an attached one and a featured one of each
    List<String> images = entries.keySet().stream().filter(name -> !name.endsWith(".json")).sorted().toList();
    assertEquals(images.toString(), 4, images.size());
    assertTrue(images.toString(), images.contains("featuredImages/2002.png") && images.contains("featuredImages/2003.png"));
    assertTrue(images.toString(), images.stream().anyMatch(name -> name.endsWith("_1002.png")));
    assertTrue(images.toString(), images.stream().anyMatch(name -> name.endsWith("_1003.png")));
    // the images of a note left out are not read, nor the notes below it: the note is read once, to check it
    verify(fileService, never()).getFile(1004L);
    verify(fileService, never()).getFile(2004L);
    verify(noteService, times(1)).getNoteById("4");
    verify(noteService, never()).getNoteById("5");
    // each note is read once, the exported one as its export checked it
    verify(noteService, never()).getNoteById(NOTE_ID);
    verify(noteService, times(1)).getNoteById("2");
    verify(noteService, times(1)).getNoteById("3");
    assertEquals(3, exportResource.getExportedNotesCount());
    // only the notes the export holds have the notes below them listed
    verify(noteService, times(3)).getChildrenNoteOf(any(NoteToExport.class));
  }

  @Test
  public void anExportOfAHundredNotesReadsEachOfThemOnce() throws Exception {
    Identity exporter = new Identity("exporter");
    Map<String, List<Page>> below = new HashMap<>();
    List<Page> sections = new ArrayList<>();
    for (int section = 0; section < 9; section++) {
      List<Page> pages = new ArrayList<>();
      for (int page = 0; page < 10; page++) {
        pages.add(viewableNote(String.valueOf(200 + section * 10 + page), "page_note"));
      }
      sections.add(viewableNote(String.valueOf(100 + section), "section_note"));
      below.put(String.valueOf(100 + section), pages);
    }
    below.put(NOTE_ID, sections);
    ExportResource exportResource = stubAnExportOfANotebook(below, exporter);

    exportThread(exporter, true).processExport(EXPORT_ID, new String[] { NOTE_ID }, true, exporter);

    // the exported note is read by its export, and each of the 99 below it once
    verify(noteService, times(99)).getNoteById(anyString());
    verify(noteService, times(99)).canViewNote(any(Page.class), eq("exporter"));
    assertEquals(100, exportResource.getExportedNotesCount());
  }

  @Test
  public void theAncestorsAnExportWritesAreThoseItsUserCanView() throws Exception {
    Identity exporter = new Identity("exporter");
    viewableNote("6", "top_note");
    Page between = namedNote("7", "note_between");
    between.setParentPageId("6");
    lenient().when(noteService.getNoteById("7")).thenReturn(between);
    Page exported = note("<p>a note below two others</p>");
    exported.setParentPageId("7");
    stubAnExportOf(exported, exporter);
    ExportResource exportResource = stubExportResource(EXPORT_ID, null);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));

    exportThread(exporter).processExport(EXPORT_ID, new String[] { NOTE_ID }, false, exporter);

    String notes = notesFile(zipEntries(exportResource.getZipFile()));
    assertTrue(notes, notes.contains("\"ancestors\":[\"6\"]"));
    verify(noteService, times(1)).getNoteById("6");
    verify(noteService, times(1)).getNoteById("7");
    verify(noteService, never()).canViewNote(exported, "exporter");
  }

  @Test
  public void aSelectedNoteNamesTheNearestSelectedNoteAboveIt() throws Exception {
    Identity exporter = new Identity("exporter");
    ExportResource exportResource = stubAnExportOfAChain(exporter);

    exportThread(exporter).processExport(EXPORT_ID, new String[] { "6", NOTE_ID }, false, exporter);

    // the note between the two is not selected: the one below it names the one above
    JsonNode notes = new ObjectMapper().readTree(notesFile(zipEntries(exportResource.getZipFile()))).get("notes");
    assertEquals(notes.toString(), 1, notes.size());
    JsonNode exported = notes.get(0).get("children").get(0);
    assertEquals("6", exported.get("parent").get("id").asText());
    assertEquals("[\"6\"]", exported.get("ancestors").toString());
  }

  @Test
  public void aSelectedNoteBelowASelectedNoteThatIsNotExportedNamesNoParent() throws Exception {
    Identity exporter = new Identity("exporter");
    ExportResource exportResource = stubAnExportOfAChain(exporter);
    when(noteService.getNoteById("7", exporter)).thenThrow(new IllegalAccessException());

    exportThread(exporter).processExport(EXPORT_ID, new String[] { "6", "7", NOTE_ID }, false, exporter);

    JsonNode notes = new ObjectMapper().readTree(notesFile(zipEntries(exportResource.getZipFile()))).get("notes");
    assertEquals(notes.toString(), 2, notes.size());
    assertTrue(notes.toString(), notes.get(1).get("parent").isNull());
  }

  private static String noteLink(String noteId) {
    return "<a class=\"noteLink\" href=\"/portal/notes/" + noteId + "\">" + noteId + "</a>";
  }

  private static Page namedNote(String id, String name) {
    Page note = new Page(name, name);
    note.setId(id);
    note.setWikiType("portal");
    note.setWikiOwner("classic");
    return note;
  }

  private Page viewableNote(String id, String name) {
    Page note = namedNote(id, name);
    note.setContent("<p>" + name + "</p>");
    lenient().when(noteService.getNoteById(id)).thenReturn(note);
    lenient().when(noteService.canViewNote(note, "exporter")).thenReturn(true);
    return note;
  }

  /**
   * Stubs a note that the export reads below another, with an attached image and
   * a featured image whose file ids follow its own
   */
  private Page noteBelow(String id, String name, boolean viewable) throws Exception {
    long attachedImage = 1000 + Long.parseLong(id);
    long featuredImageId = 2000 + Long.parseLong(id);
    Page note = viewableNote(id, name);
    note.setContent("<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + id + "/" + attachedImage + "\">");
    NoteFeaturedImage featuredImage = new NoteFeaturedImage();
    featuredImage.setId(featuredImageId);
    NotePageProperties properties = new NotePageProperties();
    properties.setFeaturedImage(featuredImage);
    note.setProperties(properties);
    lenient().when(noteService.canViewNote(note, "exporter")).thenReturn(viewable);
    lenient().when(attachmentService.getAttachmentFileIds("wikiPage", id)).thenReturn(List.of(String.valueOf(attachedImage)));
    lenient().when(fileService.getFile(attachedImage)).thenAnswer(invocation -> imageFile("attached data"));
    lenient().when(fileService.getFile(featuredImageId)).thenAnswer(invocation -> featuredImageFile("featured data"));
    return note;
  }

  /**
   * Stubs a whole notebook export of the exported note, the notes below each note
   * and the parent of each being answered as the note service does
   *
   * @param below the notes below each note, by its id
   * @param exporter the user of the export
   * @return the export, which the service finds by its id
   */
  private ExportResource stubAnExportOfANotebook(Map<String, List<Page>> below, Identity exporter) throws Exception {
    Page exported = namedNote(NOTE_ID, "exported_note");
    exported.setContent("<p>a note with notes below</p>");
    when(noteService.getNoteById(NOTE_ID, exporter)).thenReturn(exported);
    lenient().when(noteService.getChildrenNoteOf(any(NoteToExport.class))).thenAnswer(invocation -> {
      String id = invocation.<NoteToExport> getArgument(0).getId();
      return below.getOrDefault(id, List.of())
                  .stream()
                  .map(page -> noteToExport(page.getId(), page.getName(), page.getContent()))
                  .collect(Collectors.toList());
    });
    lenient().when(noteService.getParentNoteOf(any(NoteToExport.class))).thenAnswer(invocation -> {
      String id = invocation.<NoteToExport> getArgument(0).getId();
      return below.entrySet()
                  .stream()
                  .filter(entry -> entry.getValue().stream().anyMatch(page -> page.getId().equals(id)))
                  .findFirst()
                  .map(entry -> noteToExport(entry.getKey(), "parent_note", ""))
                  .orElse(null);
    });
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    return stubExportResource(EXPORT_ID, null);
  }

  private static NoteToExport noteToExport(String id, String name, String content) {
    NoteToExport noteToExport = new NoteToExport();
    noteToExport.setId(id);
    noteToExport.setName(name);
    noteToExport.setContent(content);
    return noteToExport;
  }

  /**
   * Stubs an export of selected notes of a chain: the note 6, the note 7 below
   * it, which its user cannot view, and the exported note below that one
   */
  private ExportResource stubAnExportOfAChain(Identity exporter) throws Exception {
    Page top = viewableNote("6", "top_note");
    lenient().when(noteService.getNoteById("6", exporter)).thenReturn(top);
    Page between = namedNote("7", "note_between");
    between.setParentPageId("6");
    lenient().when(noteService.getNoteById("7")).thenReturn(between);
    Page exported = note("<p>a note below two others</p>");
    exported.setParentPageId("7");
    stubAnExportOf(exported, exporter);
    when(htmlUploadImageProcessor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    return stubExportResource(EXPORT_ID, null);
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

  private void stubAnExportOf(Page note, Identity exporter) throws Exception {
    when(noteService.getNoteById(NOTE_ID, exporter)).thenReturn(note);
    // read again by an export of selected notes only, for the ancestors
    lenient().when(noteService.getNoteById(NOTE_ID)).thenReturn(note);
  }

  /**
   * @param exportId the id of the export
   * @param onceFeaturedImagesWritten what runs once the export has written its
   *          featured images, or null
   * @return the export, which the service finds by its id
   */
  private ExportResource stubExportResource(int exportId, Runnable onceFeaturedImagesWritten) {
    return stubExportResource(exportId, ExportAction.UPDATING_IMAGES_URLS, onceFeaturedImagesWritten);
  }

  /**
   * @param exportId the id of the export
   * @param step the action of the export from which the hook runs
   * @param hook what runs once the export reaches that action, or null
   * @return the export, which the service finds by its id
   */
  private ExportResource stubExportResource(int exportId, String step, Runnable hook) {
    ExportResource exportResource = exportResource();
    exportResource.setExportId(exportId);
    exportResource.setAction(new ExportAction() {
      @Override
      public void setAction(String action) {
        super.setAction(action);
        if (hook != null && step.equals(action)) {
          hook.run();
        }
      }
    });
    when(notesExportService.getExportRessourceById(exportId)).thenReturn(exportResource);
    return exportResource;
  }

  private Page noteWithAFeaturedImage() {
    Page note = note("<p>a note with a featured image</p>");
    NoteFeaturedImage featuredImage = new NoteFeaturedImage();
    featuredImage.setId(FEATURED_IMAGE_ID);
    NotePageProperties properties = new NotePageProperties();
    properties.setFeaturedImage(featuredImage);
    note.setProperties(properties);
    return note;
  }

  private FileItem featuredImageFile(String data) throws Exception {
    return new FileItem(FEATURED_IMAGE_ID,
                        "cover.png",
                        "image/png",
                        "wiki",
                        data.length(),
                        new Date(),
                        "exporter",
                        false,
                        new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)));
  }

  private List<String> listTempFolder() {
    try (Stream<Path> files = Files.walk(tempFolder.toPath())) {
      return files.filter(Files::isRegularFile).map(file -> tempFolder.toPath().relativize(file).toString()).toList();
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Map<String, byte[]> zipEntries(File zip) throws IOException {
    Map<String, byte[]> entries = new HashMap<>();
    try (ZipInputStream zipInput = new ZipInputStream(new FileInputStream(zip))) {
      ZipEntry entry;
      while ((entry = zipInput.getNextEntry()) != null) {
        if (!entry.isDirectory()) {
          entries.put(entry.getName(), zipInput.readAllBytes());
        }
      }
    }
    return entries;
  }

  private static String notesFile(Map<String, byte[]> entries) {
    List<String> names = entries.keySet().stream().filter(name -> name.endsWith(".json")).toList();
    assertEquals("The notes files of the archive: " + names, 1, names.size());
    return new String(entries.get(names.get(0)), StandardCharsets.UTF_8);
  }

  private File renamedFile(String name) {
    return tempFolder.listFiles((folder, fileName) -> fileName.endsWith("_" + name))[0];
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
