/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2025 Meeds Association contact@meeds.io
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

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.exoplatform.wiki.utils.Utils;
import org.springframework.util.MimeTypeUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.exoplatform.commons.file.model.FileInfo;
import org.exoplatform.commons.file.model.FileItem;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.container.PortalContainer;
import org.exoplatform.container.component.RequestLifeCycle;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.common.service.HTMLUploadImageProcessor;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.ExportList;
import org.exoplatform.wiki.model.NoteToExport;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.WikiType;

import io.meeds.notes.model.NoteFeaturedImage;
import io.meeds.notes.model.NotePageProperties;

 public class ExportThread implements Runnable {

  private static final Log               log                          = ExoLogger.getLogger(ExportThread.class);

  private static final String            IMAGE_URL_REPLACEMENT_PREFIX = "//-";

  private static final String            IMAGE_URL_REPLACEMENT_SUFFIX = "-//";

  private static final Pattern           IMAGE_URL_REPLACEMENT_PATTERN =
                                                                       Pattern.compile(Pattern.quote(IMAGE_URL_REPLACEMENT_PREFIX)
                                                                           + "(.*?)" + Pattern.quote(IMAGE_URL_REPLACEMENT_SUFFIX));

  private static final String            IMAGE_URL_REPLACEMENT_MASK_PREFIX = "exoNotesImageMarker";

  private static final int               MAX_FILE_NAME_LENGTH         = 255;

   private static final String           CONTENT_LINK_TAG             = "content-link";

   private static final String           CONTENT_LINK_TAG_REPLACEMENT = "--content--link-to-insert";

  private static final String            EXPORT_ZIP_EXTENSION         = ".zip";

  private static final String            EXPORT_ZIP_PREFIX            = "exportzip";

  private static final String            TEMP_DIRECTORY_PATH          = "java.io.tmpdir";
  
  private static final String            FEATURED_IMAGES_DIRECTORY    = "featuredImages";

  private final NoteService              noteService;

  private final WikiService              wikiService;

  private final NotesExportService       notesExportService;

  private final HTMLUploadImageProcessor htmlUploadImageProcessor;

  private final ExportData               exportData;

  private final FileService              fileService;

  private final AttachmentService        attachmentService;

  // The real paths of the image files this export wrote: the only files a note content may add to the zip
  private final Set<Path>                exportedImages               = new HashSet<>();

  // The folder of this export's featured images, drawn for it, so that their files keep the name the archive gives them
  private Path                           featuredImagesFolder;

  // The file holding the exported notes, deleted however the export ends
  private File                           notesFile;

  // The export this run fills, read once at its start: its id stays its own until the run removes it, or ends it
  private ExportResource                 runExport;

  // The notes already read for this export, by id: null for one its user cannot view
  private final Map<String, Page>        namedNotes                   = new HashMap<>();

  public ExportThread(NoteService noteService,
                      WikiService wikiService,
                      NotesExportService notesExportService,
                      HTMLUploadImageProcessor htmlUploadImageProcessor,
                      ExportData exportData,
                      FileService fileService,
                      AttachmentService attachmentService) {
    this.noteService = noteService;
    this.wikiService = wikiService;
    this.notesExportService = notesExportService;
    this.htmlUploadImageProcessor = htmlUploadImageProcessor;
    this.exportData = exportData;
    this.fileService = fileService;
    this.attachmentService = attachmentService;
  }

  public static void cleanUp(List<File> files) throws IOException {
    for (File file : files) {
      if (Files.exists(file.toPath())) {
        Files.delete(file.toPath());
      }
    }
  }

  public static File zipFiles(String zipFileName,
                              List<List<File>> addToZip,
                              NotesExportService notesExportService,
                              int exportId) throws IOException {

    String zipPath = System.getProperty(TEMP_DIRECTORY_PATH) + File.separator + zipFileName;
    FileOutputStream fos = new FileOutputStream(zipPath);
    List<File> files = addToZip.getFirst();
    List<File> featuredImages = addToZip.getLast();
    try (ZipOutputStream zipOut = new ZipOutputStream(fos)) {
      addFilesToZip(zipOut, files, exportId, null, notesExportService);
      addFilesToZip(zipOut, featuredImages, exportId, FEATURED_IMAGES_DIRECTORY, notesExportService);
      zipOut.close();
      fos.close();
    } catch (InterruptedIOException e) {
      // cancelled while zipping: the part of the archive written is deleted
      Files.deleteIfExists(Path.of(zipPath));
      return null;
    } catch (IOException e) {
      // a file that cannot be read or an archive that cannot be written fails the export: the part written is deleted
      try {
        Files.deleteIfExists(Path.of(zipPath));
      } catch (IOException deleteFailure) {
        e.addSuppressed(deleteFailure);
      }
      throw e;
    }
    File zip = new File(zipPath);
    if (!zip.exists()) {
      throw new FileNotFoundException("The created zip file could not be found");
    }
    return zip;
  }

  @Override
  public void run() {
    // read first, so that a run failing at any step, its start included, ends its export
    runExport = notesExportService.getExportRessourceById(exportData.getExportId());
    boolean completed = false;
    try {
      RequestLifeCycle.begin(PortalContainer.getInstance());
      processExport(exportData.getExportId(),
                    exportData.getNotesToExportIds(),
                    exportData.isExportAll(),
                    exportData.getIdentity());
      completed = true;
    } catch (Exception e) {
      log.error("cannot Export Notes", e);
    } finally {
      try {
        // however the run failed, an error included, the export's status answers its failure, or the cancelled
        // export is removed, and its temporary archive is deleted
        if (!completed && runExport != null) {
          notesExportService.endFailedExport(runExport);
        }
      } finally {
        RequestLifeCycle.end();
      }
    }
  }

  public void processExport(int exportId, String[] notesToExportIds, boolean exportAll, Identity identity) throws Exception {
    try {
      createExport(exportId, notesToExportIds, exportAll, identity);
    } finally {
      // however the export ends, cancelled or failed, none of the files it wrote but its archive stays in the temporary folder
      deleteTempFiles();
    }
  }

  private void deleteTempFiles() {
    // what is deleted is forgotten: an import that starts once the archive is announced extracts files of the same names
    if (notesFile != null) {
      deleteTemporaryFiles(List.of(notesFile.toPath()));
      notesFile = null;
    }
    deleteTemporaryFiles(exportedImages);
    exportedImages.clear();
    if (featuredImagesFolder != null) {
      try {
        FileUtils.deleteDirectory(featuredImagesFolder.toFile());
      } catch (IOException e) {
        log.warn("Cannot delete the temporary featured images folder of the export", e);
      }
      featuredImagesFolder = null;
    }
  }

  private void deleteTemporaryFiles(Collection<Path> files) {
    for (Path file : files) {
      try {
        Files.deleteIfExists(file);
      } catch (IOException e) {
        log.warn("Cannot delete a temporary file of the export", e);
      }
    }
  }

  private void createExport(int exportId, String[] notesToExportIds, boolean exportAll, Identity identity) throws Exception {

    File zipFile = null;
    List<List<File>> listFiles = new ArrayList<>();
    List<File> featuredImages = new ArrayList<>();
    if (runExport == null) {
      // called without run(): the export is read here, once
      runExport = notesExportService.getExportRessourceById(exportId);
    }
    ExportResource exportResource = runExport;
    if (exportResource != null) {
      if (!exportResource.advance(ExportStatus.IN_PROGRESS)) {
        // cancelled before it started
        notesExportService.removeExportResource(exportResource);
        return;
      }
      exportResource.getAction().setStarted(true);
      exportResource.getAction().setAction(ExportAction.GETTING_NOTES);
      Page note_ = null;
      List<NoteToExport> noteToExportList = new ArrayList<>();
      if (exportAll) {
        for (String noteId : notesToExportIds) {
          try {
            Page note = noteService.getNoteById(noteId, identity);
            if (note == null || note.isDeleted()) {
              log.warn("Failed to export note {}: note not find ", noteId);
              continue;
            }
            if (note_ == null)
              note_ = note;
            namedNotes.put(note.getId(), note);
            NoteToExport noteToExport = getNoteToExport(new NoteToExport(note.getId(),
                                                                         note.getName(),
                                                                         note.getOwner(),
                                                                         note.getAuthor(),
                                                                         note.getContent(),
                                                                         note.getSyntax(),
                                                                         note.getTitle(),
                                                                         note.getComment(),
                                                                         note.getWikiId(),
                                                                         note.getWikiType(),
                                                                         note.getWikiOwner(),
                                                                         note.getPosition()),
                                                        exportId);
            if (noteToExport == null) {
              if (exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
                notesExportService.removeExportResource(exportResource);
                return;
              }
            }
            noteToExportList.add(noteToExport);
            exportResource.getAction().setNotesGetted(true);
          } catch (IllegalAccessException e) {
            log.error("User does not have  permissions on the note {}", noteId, e);
          } catch (Exception ex) {
            log.warn("Failed to export note {} ", noteId, ex);
            Thread.currentThread().interrupt();
          }
        }
      } else {
        List<NoteToExport> allNotesToExport = new ArrayList<>();
        int maxAncestors = 0;
        for (String noteId : notesToExportIds) {
          Page note;
          try {
            note = noteService.getNoteById(noteId, identity);
            if (note == null || note.isDeleted()) {
              log.warn("Failed to export note {}: note not find ", noteId);
              continue;
            }
            namedNotes.put(note.getId(), note);
            NoteToExport noteToExport = new NoteToExport(note.getId(),
                                                         note.getName(),
                                                         note.getOwner(),
                                                         note.getAuthor(),
                                                         note.getContent(),
                                                         note.getSyntax(),
                                                         note.getTitle(),
                                                         note.getComment(),
                                                         note.getWikiId(),
                                                         note.getWikiType(),
                                                         note.getWikiOwner(),
                                                         note.getPosition());
            noteToExport.setProperties(note.getProperties());
            noteToExport.setContent(processImagesForExport(note));
            noteToExport.setContent(processNotesLinkForExport(noteToExport));
            noteToExport.setContent(processInsertedNotes(noteToExport.getContent()));
            LinkedList<String> ancestors = getNoteAncestorsIds(noteToExport.getId());
            noteToExport.setAncestors(ancestors);
            if (ancestors.size() > maxAncestors) {
              maxAncestors = ancestors.size();
            }
            allNotesToExport.add(noteToExport);
            if (exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
              notesExportService.removeExportResource(exportResource);
              return;
            }
            exportResource.setExportedNotesCount(exportResource.getExportedNotesCount() + 1);
          } catch (IllegalAccessException e) {
            log.error("User does not have  permissions on the note {}", noteId, e);
          } catch (Exception ex) {
            log.warn("Failed to export note {} ", noteId, ex);
          }
        }
        exportResource.getAction().setNotesGetted(true);
        exportResource.getAction().setAction(ExportAction.UPDATING_NOTES_PARENTS);
        for (NoteToExport noteToExport : allNotesToExport) {
          noteToExport.setParent(getParentOfNoteFromExistingNotes(noteToExport.getAncestors(),
                                                                  allNotesToExport,
                                                                  notesToExportIds));
          // written in the archive: the ancestors its user can view
          noteToExport.getAncestors().removeIf(ancestorId -> getViewableNote(ancestorId) == null);
        }
        if (exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
          notesExportService.removeExportResource(exportResource);
          return;
        }
        for (int level = maxAncestors; level >= 0; level--) {
          List<NoteToExport> bottomNotes = getBottomNotesToExport(allNotesToExport, level);
          for (NoteToExport bottomNote : bottomNotes) {
            NoteToExport parent = bottomNote.getParent();
            if (parent != null) {
              List<NoteToExport> children = parent.getChildren();
              if (children != null) {
                children.add(bottomNote);
              } else {
                children = new ArrayList<>(Collections.singletonList(bottomNote));
              }
              for (NoteToExport child : children) {
                NoteToExport currentParent = new NoteToExport(parent);
                currentParent.setChildren(null);
                currentParent.setParent(null);
                child.setParent(currentParent);
              }
              parent.setChildren(children);
              allNotesToExport.remove(bottomNote);
              allNotesToExport.set(allNotesToExport.indexOf(parent), parent);
            }
          }
        }
        noteToExportList.addAll(allNotesToExport);
      }
      if (exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
        notesExportService.removeExportResource(exportResource);
        return;
      }
      exportResource.getAction().setNotesPrepared(true);
      exportResource.getAction().setAction(ExportAction.CREATING_CONTENT_DATA);
      if (exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
        notesExportService.removeExportResource(exportResource);
        return;
      }
      ExportList notesExport = new ExportList(new Date().getTime(), noteToExportList);
      exportResource.setNotesExport(notesExport);
      List<File> files = new ArrayList<>();
      File temp;
      temp = Files.createTempFile(Path.of(System.getProperty(TEMP_DIRECTORY_PATH)), "notesExport_" + new Date().getTime(), ".json")
                  .toFile();
      notesFile = temp;
      ObjectMapper mapper = new ObjectMapper();
      String json = mapper.writeValueAsString(notesExport);
      exportResource.getAction().setJsonCreated(true);
      processNoteFeaturedImages(exportResource, notesExport.getNotes(), featuredImages);
      exportResource.getAction().setAction(ExportAction.UPDATING_IMAGES_URLS);
      files.addAll(getExportedImageFiles(json));
      listFiles.add(files);
      listFiles.add(featuredImages);
      if (exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
        cleanUp(files);
        cleanUp(featuredImages);
        notesExportService.removeExportResource(exportResource);
        return;
      }
      exportResource.getAction().setImageUrlsUpdated(true);
      try (BufferedWriter bw = new BufferedWriter(new FileWriter(temp))) {
        bw.write(json);
      }
      files.add(temp);
      if (exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
        cleanUp(files);
        cleanUp(featuredImages);
        notesExportService.removeExportResource(exportResource);
        return;
      }
      exportResource.getAction().setAction(ExportAction.CREATING_ZIP_FILE);
      String zipName = EXPORT_ZIP_PREFIX + exportId + EXPORT_ZIP_EXTENSION;
      // the archive is the export's from its first byte: a failure or a stop while it is written deletes it
      exportResource.setZipFile(new File(System.getProperty(TEMP_DIRECTORY_PATH), zipName));
      zipFile = zipFiles(zipName, listFiles, notesExportService, exportId);
      exportResource.setZipFile(zipFile);
      if (exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
        cleanUp(files);
        cleanUp(featuredImages);
        if (zipFile != null) {
          cleanUp(List.of(zipFile));
        }
        notesExportService.removeExportResource(exportResource);
        return;
      }
      String date = new SimpleDateFormat("dd_MM_yyyy").format(new Date());
      if (zipFile != null && note_ != null && note_.getWikiType().toUpperCase().equals(WikiType.GROUP.name())) {
        htmlUploadImageProcessor.uploadSpaceFile(zipFile.getPath(),
                                                 note_.getWikiOwner(),
                                                 "notesExport_" + date + ".zip",
                                                 "Documents/Notes/exports");
      }
      if (zipFile != null && note_ != null && note_.getWikiType().toUpperCase().equals(WikiType.USER.name())) {
        htmlUploadImageProcessor.uploadUserFile(zipFile.getPath(),
                                                note_.getWikiOwner(),
                                                "notesExport_" + date + ".zip",
                                                "Documents/Notes/exports");
      }
      exportResource.getAction().setAction(ExportAction.CLEANING_TEMP_FILE);
      deleteTempFiles();
      // The archive is announced once the export deletes nothing any more: an import that starts right after
      // extracts the files of the archive into the same folder, under the same names
      if (!exportResource.advance(ExportStatus.ZIP_CREATED)) {
        // cancelled since its last check: never announced
        if (zipFile != null) {
          deleteTemporaryFiles(List.of(zipFile.toPath()));
        }
        notesExportService.removeExportResource(exportResource);
        return;
      }
      exportResource.getAction().setZipCreated(true);
      exportResource.getAction().setAction(ExportAction.EXPORT_DATA_CREATED);
    }
  }

   private String processInsertedNotes(String content) throws WikiException {
     Pattern pattern = Pattern.compile("(<)" + CONTENT_LINK_TAG + "([^>]*?>/notes:)(\\d+)(</)" + CONTENT_LINK_TAG + "(>)");
     Matcher matcher = pattern.matcher(content);
     StringBuilder result = new StringBuilder();
     while (matcher.find()) {
       String id = matcher.group(3);
       Page note = getViewableNote(id);
       String noteName = "noteNotFound";
       if (note != null) {
         noteName = matcher.group(1) + CONTENT_LINK_TAG_REPLACEMENT + matcher.group(2)
                 + note.getName() + matcher.group(4) + CONTENT_LINK_TAG_REPLACEMENT + matcher.group(5);
       }
       matcher.appendReplacement(result, Matcher.quoteReplacement(noteName));
     }
     matcher.appendTail(result);
     return result.toString();
   }

   private List<NoteToExport> getBottomNotesToExport(List<NoteToExport> allNotesToExport, int level) {
    return allNotesToExport.stream().filter(export -> export.getAncestors().size() == level).collect(Collectors.toList());
  }

  private NoteToExport getParentOfNoteFromExistingNotes(LinkedList<String> ancestors,
                                                        List<NoteToExport> exports,
                                                        String[] noteIds) {
    NoteToExport parent = null;
    Iterator<String> descendingIterator = ancestors.descendingIterator();
    String parentId = null;
    boolean parentFound = false;
    while (descendingIterator.hasNext() && !parentFound) {
      String current = descendingIterator.next();
      if (Arrays.asList(noteIds).contains(current)) {
        parentId = current;
        parentFound = true;
      }
    }
    if (parentId != null) {
      String finalParentId = parentId;
      Optional<NoteToExport> parentToExport = exports.stream().filter(export -> export.getId().equals(finalParentId)).findFirst();
      if (parentToExport.isPresent()) {
        parent = parentToExport.get();
      }
    }
    return parent;
  }

  /**
   * Recursive method to build the children and parent of a note, among the notes
   * the user of the export can view: a note below that the user cannot view is
   * left out with the notes below it
   *
   * @param note get the note details to be exported
   * @return
   * @throws WikiException
   */
  public NoteToExport getNoteToExport(NoteToExport note, int exportId) throws WikiException,
                                                                                          IOException,
                                                                                          InterruptedException {

    try {
      Page page = getViewableNote(note.getId());
      if (page != null) {
        note.setProperties(page.getProperties());
        note.setContent(processImagesForExport(page));
      }
    } catch (Exception e) {
      log.warn("Cannot process images for note {}", note.getId());
    }
    try {
      note.setContent(processNotesLinkForExport(note));
    } catch (Exception e) {
      log.warn("Cannot process notes link for note {}", note.getId());
    }
    try {
      note.setContent(processInsertedNotes(note.getContent()));
    } catch (Exception e) {
      log.warn("Cannot process inserted notes for note {}", note.getId());
    }
    ExportResource exportResource = notesExportService.getExportRessourceById(exportId);
    if (exportResource != null) {
      exportResource.setExportedNotesCount(exportResource.getExportedNotesCount() + 1);
      if (exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
        return null;
      }
    }
    List<NoteToExport> children = noteService.getChildrenNoteOf(note)
                                             .stream()
                                             .filter(child -> getViewableNote(child.getId()) != null)
                                             .collect(Collectors.toList());
    for (NoteToExport child : children) {
      child.setParent(note);
    }
    note.setChildren(children);
    NoteToExport parent = noteService.getParentNoteOf(note);
    note.setParent(parent == null || getViewableNote(parent.getId()) == null ? null : parent);
    for (NoteToExport child : children) {
      getNoteToExport(child, exportId);
    }
    return note;
  }

  public String processNotesLinkForExport(NoteToExport note) throws WikiException {
    String content = note.getContent();
    String noteLinkprefix = "class=\"noteLink\" href=\"(?:.*?/)?(\\d+)\"";
    
    String contentUpdated = content;
    Map<String, String> urlToReplaces = new HashMap<>();
    Pattern pattern = Pattern.compile(noteLinkprefix);
    Matcher matcher = pattern.matcher(contentUpdated);
    while (matcher.find()) {
      String matchedLink = matcher.group(0);
      String noteId;
      if (matcher.group(1) != null) {
        noteId = matcher.group(1);
      } else {
        noteId = matcher.group(2);
      }
      
      Page linkedNote = null;
      try {
        linkedNote = getViewableNote(noteId);
      } catch (NumberFormatException e) {
        Page note_ = noteService.getNoteById(note.getId());
        linkedNote = asViewable(noteService.getNoteOfNoteBookByName(note_.getWikiType(), note_.getWikiOwner(), noteId));
      }
      if (linkedNote != null) {
        String noteParams = IMAGE_URL_REPLACEMENT_PREFIX + linkedNote.getWikiType() + IMAGE_URL_REPLACEMENT_SUFFIX
            + IMAGE_URL_REPLACEMENT_PREFIX + linkedNote.getWikiOwner() + IMAGE_URL_REPLACEMENT_SUFFIX
            + IMAGE_URL_REPLACEMENT_PREFIX + linkedNote.getName() + IMAGE_URL_REPLACEMENT_SUFFIX;
        urlToReplaces.put(matchedLink, "class=\"noteLink\" href=\"" + noteParams + "\"");
      }
    }
    if (!urlToReplaces.isEmpty()) {
      content = replaceUrl(content, urlToReplaces);
    }
    return content;
  }

  /**
   * Reads a note once for the whole export, which writes it only when its user
   * can view it.
   *
   * @param noteId the id of the note
   * @return the note, or null when it does not exist, is deleted, or the user of
   *         the export cannot view it
   * @throws WikiException when the note cannot be read
   */
  private Page getViewableNote(String noteId) throws WikiException {
    if (!namedNotes.containsKey(noteId)) {
      namedNotes.put(noteId, asViewable(noteService.getNoteById(noteId)));
    }
    return namedNotes.get(noteId);
  }

  private Page asViewable(Page note) {
    return note != null && !note.isDeleted() && noteService.canViewNote(note, exportData.getIdentity().getUserId()) ? note : null;
  }

  private List<File> getExportedImageFiles(String content) {
    List<File> files = new ArrayList<>();
    for (String fileName : getPossibleMarkerFileNames(content)) {
      File file = Utils.getRegisteredTempFile(fileName, exportedImages);
      if (file != null) {
        files.add(file);
      }
    }
    return files;
  }

  /**
   * Gets the names that follow a marker prefix of the content, up to the next
   * marker suffix, from every marker prefix: the ones a marker that precedes
   * them has swallowed too, as the text of a note placed right before a marker
   * of the export does. Only a registered file is exported, whatever the
   * content names.
   *
   * @param content a note content
   * @return the names that a marker of the content may carry
   */
  private Set<String> getPossibleMarkerFileNames(String content) {
    Set<String> fileNames = new LinkedHashSet<>();
    if (content != null) {
      int suffix = -1;
      int prefix = content.indexOf(IMAGE_URL_REPLACEMENT_PREFIX);
      while (prefix >= 0) {
        int nameStart = prefix + IMAGE_URL_REPLACEMENT_PREFIX.length();
        if (suffix < nameStart) {
          suffix = content.indexOf(IMAGE_URL_REPLACEMENT_SUFFIX, nameStart);
          if (suffix < 0) {
            break;
          }
        }
        if (suffix - nameStart <= MAX_FILE_NAME_LENGTH) {
          fileNames.add(content.substring(nameStart, suffix));
        }
        prefix = content.indexOf(IMAGE_URL_REPLACEMENT_PREFIX, prefix + 1);
      }
    }
    return fileNames;
  }

  /**
   * Registers the image files that the content processor wrote: the ones named
   * by the markers of the content it returned. The processor is given the
   * content with every marker prefix of the stored text masked, so that none
   * of the markers it returns is, or is formed by, the stored text: a marker
   * the stored content already holds names no file of the processor, and the
   * text around the markers the processor adds cannot add a name to them.
   * <p>
   * The processor writes a file under the name of its image in the temporary
   * folder, shared by every export: each file is renamed to a name of its own,
   * and its marker rewritten, so that the images of two exports, or of two
   * notes, that have the same name do not replace each other. The window
   * between the write of the processor and the rename remains.
   *
   * @param maskedProcessedContent the content returned by the processor
   * @return the content with the markers of the renamed files
   */
  private String registerProcessedImages(String maskedProcessedContent) {
    if (maskedProcessedContent == null) {
      return null;
    }
    Map<String, String> uniqueFileNames = new HashMap<>();
    StringBuilder content = new StringBuilder();
    Matcher matcher = IMAGE_URL_REPLACEMENT_PATTERN.matcher(maskedProcessedContent);
    while (matcher.find()) {
      String fileName = matcher.group(1);
      if (!uniqueFileNames.containsKey(fileName)) {
        uniqueFileNames.put(fileName, renameProcessedImage(fileName));
      }
      String uniqueFileName = uniqueFileNames.get(fileName);
      matcher.appendReplacement(content,
                                Matcher.quoteReplacement(uniqueFileName == null ? matcher.group() :
                                                                                IMAGE_URL_REPLACEMENT_PREFIX + uniqueFileName
                                                                                    + IMAGE_URL_REPLACEMENT_SUFFIX));
    }
    matcher.appendTail(content);
    return content.toString();
  }

  private String renameProcessedImage(String fileName) {
    Path file = Utils.getTempFolderFile(fileName);
    if (file != null) {
      try {
        Path uniqueFile = Files.move(file, file.resolveSibling(uniqueFileName(fileName)));
        exportedImages.add(uniqueFile.toRealPath());
        return uniqueFile.getFileName().toString();
      } catch (IOException | InvalidPathException e) {
        log.warn("Cannot give a name of its own to the image file of the content processor", e);
      }
    }
    return null;
  }

  private static String uniqueFileName(String fileName) {
    return UUID.randomUUID() + "_" + fileName;
  }

  /**
   * Process images by creating images found in the content
   *
   * @param note
   * @return content
   * @throws WikiException
   */
  public String processImagesForExport(Page note) throws WikiException, IOException {
    String content = note.getContent();
    String restUploadUrl = "/portal/rest/wiki/attachments/";
    Map<String, String> urlToReplaces = new HashMap<>();
    while (content.contains(restUploadUrl)) {
      String checkContent = content;
      String urlToReplace = content.split(restUploadUrl)[1].split("\"")[0];
      urlToReplace = restUploadUrl + urlToReplace;
      content = content.replace(urlToReplace, "");
      if (content.equals(checkContent)) {
        break;
      }
    }

    List<String> contentImageIds = getAttachedContentImagesIds(content, note);
    if (!contentImageIds.isEmpty()) {
      String noteAttachmentRestUrl = new StringBuilder("/portal/rest/v1/social/attachments/")
              .append(note.getAttachmentObjectType())
              .append("/")
              .append(note.getId())
              .append("/")
              .toString();
     contentImageIds.forEach(fileId -> {
      try {
        FileItem imageFile = fileService.getFile(Long.parseLong(fileId));
        if (imageFile != null && imageFile.getFileInfo() != null) {
          FileInfo fileInfo = imageFile.getFileInfo();
          String extension = "." + MimeTypeUtils.parseMimeType(fileInfo.getMimetype()).getSubtype();
          // The temporary folder is shared by every export, and an export deletes the files it registered:
          // the image takes a name of its own, and is registered before it is written, so that a failed write leaves no file
          Path file = Files.createFile(Path.of(System.getProperty(TEMP_DIRECTORY_PATH), uniqueFileName(fileId + extension)));
          exportedImages.add(file.toRealPath());
          FileUtils.copyInputStreamToFile(imageFile.getAsStream(), file.toFile());
          urlToReplaces.put(noteAttachmentRestUrl.concat(fileId),
                            IMAGE_URL_REPLACEMENT_PREFIX.concat(file.getFileName().toString()).concat(IMAGE_URL_REPLACEMENT_SUFFIX));
        }
      } catch (Exception exception) {
        log.error("Error when processing note content image", exception);
      }
     });
    }

    if (!urlToReplaces.isEmpty()) {
      content = replaceUrl(note.getContent(), urlToReplaces);
    }
    String mask = IMAGE_URL_REPLACEMENT_MASK_PREFIX + UUID.randomUUID().toString().replace("-", "");
    String processedContent = processImagesAsExporter(content.replace(IMAGE_URL_REPLACEMENT_PREFIX, mask));
    return StringUtils.replace(registerProcessedImages(processedContent), mask, IMAGE_URL_REPLACEMENT_PREFIX);
  }

  /**
   * The ids of the files the content shows as images of the note and the note has
   * attached: the address of an image in a content is not proof that its file
   * belongs to the note, so a file attached to another object is left out.
   */
  private List<String> getAttachedContentImagesIds(String content, Page note) {
    List<String> contentImageIds = Utils.getContentImagesIds(content, note.getAttachmentObjectType(), note.getId());
    if (contentImageIds.isEmpty()) {
      return contentImageIds;
    }
    List<String> attachedFileIds = attachmentService.getAttachmentFileIds(note.getAttachmentObjectType(), note.getId());
    return contentImageIds.stream().filter(attachedFileIds::contains).toList();
  }

  /**
   * The content processor reads the file each image of the content points at
   * with the rights of the identity bound to the calling thread. The thread,
   * taken from a pool shared by the exports, carries none: the exporter's state
   * is bound for the duration of this call only, and the state the thread
   * carried is put back when it ends, however it ends.
   */
  private String processImagesAsExporter(String content) {
    ConversationState previousState = ConversationState.getCurrent();
    ConversationState.setCurrent(new ConversationState(exportData.getIdentity()));
    try {
      return htmlUploadImageProcessor.processImagesForExport(content);
    } finally {
      ConversationState.setCurrent(previousState);
    }
  }

  private String replaceUrl(String body, Map<String, String> urlToReplaces) {
    for (String url : urlToReplaces.keySet()) {
      while (body.contains(url)) {
        body = body.replace(url, urlToReplaces.get(url));
      }
    }
    return body;
  }

  private LinkedList<String> getNoteAncestorsIds(String noteId) throws WikiException {
    return getNoteAncestorsIds(null, noteId);
  }

  private LinkedList<String> getNoteAncestorsIds(LinkedList<String> ancestorsIds, String noteId) throws WikiException {
    if (ancestorsIds == null) {
      ancestorsIds = new LinkedList<>();
    }
    if (noteId == null) {
      return ancestorsIds;
    }
    Page note = noteService.getNoteById(noteId);
    if (!namedNotes.containsKey(noteId)) {
      namedNotes.put(noteId, asViewable(note));
    }
    String parentId = note.getParentPageId();

    if (parentId != null) {
      ancestorsIds.push(parentId);
      getNoteAncestorsIds(ancestorsIds, parentId);
    }

    return ancestorsIds;
  }

  private void processNoteFeaturedImages(ExportResource exportResource,
                                         List<NoteToExport> notesToExport,
                                         List<File> files) throws Exception {
    exportResource.getAction().setAction(ExportAction.PROCESS_FEATURED_IMAGES);
    if (notesToExport != null) {
      for (NoteToExport noteToExport : notesToExport) {
        if (noteToExport != null) {
          if (noteToExport.getProperties() != null) {
            NotePageProperties properties = noteToExport.getProperties();
            NoteFeaturedImage featuredImage = properties.getFeaturedImage();
            if (featuredImage != null) {
              FileItem imageFile = fileService.getFile(featuredImage.getId());
              if (imageFile != null && imageFile.getFileInfo() != null) {
                FileInfo fileInfo = imageFile.getFileInfo();
                String extension = "." + MimeTypeUtils.parseMimeType(fileInfo.getMimetype()).getSubtype();
                // The archive names the file after its id, which the import reads back: in a folder of this export's own
                File file = getFeaturedImagesFolder().resolve(featuredImage.getId() + extension).toFile();
                // the archive holds a file once: a note exported twice, or notes that share an image, name it once
                if (!files.contains(file)) {
                  FileUtils.copyInputStreamToFile(imageFile.getAsStream(), file);
                  files.add(file);
                }
              }
            }
          }
          processNoteFeaturedImages(exportResource, noteToExport.getChildren(), files);
        }
      }
    }
    exportResource.getAction().setFeaturedImagesProcessed(true);
  }

  private Path getFeaturedImagesFolder() throws IOException {
    if (featuredImagesFolder == null) {
      featuredImagesFolder = Files.createTempDirectory(Path.of(System.getProperty(TEMP_DIRECTORY_PATH)), FEATURED_IMAGES_DIRECTORY);
    }
    return featuredImagesFolder;
  }

  private static void addFilesToZip(ZipOutputStream zipOut,
                                    List<File> files,
                                    int exportId,
                                    String parentDirectory,
                                    NotesExportService notesExportService) throws IOException {
    if (parentDirectory != null) {
      ZipEntry directoryEntry = new ZipEntry(parentDirectory + File.separator);
      zipOut.putNextEntry(directoryEntry);
    }
    for (File fileToZip : files) {
      ExportResource exportResource = notesExportService.getExportRessourceById(exportId);
      // an export cancelled, or forgotten as the service stops, is not zipped further
      if (exportResource == null || exportResource.getStatus().equals(ExportStatus.CANCELLED.name())) {
        throw new InterruptedIOException();
      }
      try (FileInputStream fis = new FileInputStream(fileToZip)) {
        String name = parentDirectory != null ? parentDirectory + File.separator + fileToZip.getName() : fileToZip.getName();
        ZipEntry zipEntry = new ZipEntry(name);
        zipOut.putNextEntry(zipEntry);
        byte[] bytes = new byte[1024];
        int length;
        while ((length = fis.read(bytes)) >= 0) {
          zipOut.write(bytes, 0, length);
        }
      }
    }
  }
}
