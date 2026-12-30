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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.concurrent.BasicThreadFactory;

import org.exoplatform.commons.file.services.FileService;
import org.picocontainer.Startable;

import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.common.service.HTMLUploadImageProcessor;

public class NotesExportService implements Startable {

  // An export ended, its archive created, its run failed or cancelled, is forgotten, its archive deleted, after this time
  static final long                          EXPIRY_MILLIS      = TimeUnit.MINUTES.toMillis(30);

  private static final long                  SWEEP_PERIOD_MILLIS = TimeUnit.MINUTES.toMillis(5);

  private static final Log                   LOG                = ExoLogger.getLogger(NotesExportService.class);

  private static final SecureRandom          EXPORT_ID_RANDOM = new SecureRandom();

  // The exports in progress, by the id the server drew for each
  private final Map<Integer, ExportResource> exportResources  = new ConcurrentHashMap<>();

  private final NoteService                 noteService;

  private final WikiService                 wikiService;

  private final HTMLUploadImageProcessor    htmlUploadImageProcessor;

  private final ExecutorService             exportThreadPool;

  private final FileService                 fileService;

  private final AttachmentService           attachmentService;

  private ScheduledExecutorService          expiredExportsSweeper;

  public NotesExportService(NoteService noteService,
                            WikiService wikiService,
                            HTMLUploadImageProcessor htmlUploadImageProcessor,
                            FileService fileService,
                            AttachmentService attachmentService) {
    this.noteService = noteService;
    this.wikiService = wikiService;
    this.htmlUploadImageProcessor = htmlUploadImageProcessor;
    this.fileService = fileService;
    this.attachmentService = attachmentService;
    this.exportThreadPool =
                          Executors.newCachedThreadPool(new BasicThreadFactory.Builder().namingPattern("Notes-Export-File-%d")
                                                                                        .build());
  }

  @Override
  public void start() {
    startExpiredExportsSweeper(SWEEP_PERIOD_MILLIS);
  }

  @Override
  public void stop() {
    if (expiredExportsSweeper != null) {
      expiredExportsSweeper.shutdownNow();
    }
    if (exportThreadPool != null) {
      exportThreadPool.shutdownNow();
    }
    // no temporary archive outlives the server's run: a run still going sees its export cancelled and deletes what it wrote
    exportResources.forEach((exportId, exportResource) -> {
      exportResource.cancel();
      forget(exportResource);
    });
  }

  public static void cleanUp(File file) throws IOException {
    if (Files.exists(file.toPath())) {
      Files.delete(file.toPath());
    }
  }

  /**
   * Starts an export of notes, under an id the server draws: the export is
   * then found by its id among its owner's exports only.
   *
   * @param notesToExportIds the ids of the notes to export
   * @param exportAll whether the whole notebook is exported
   * @param identity the identity of the user starting the export, its owner
   * @return the id drawn for the export
   */
  public int startExportNotes(String[] notesToExportIds, boolean exportAll, Identity identity) {
    ExportResource exportResource = new ExportResource();
    exportResource.setOwner(identity.getUserId());
    exportResource.setStatus(ExportStatus.STARTED.name());
    exportResource.setAction(new ExportAction());
    int exportId = register(exportResource);

    boolean submitted = false;
    try {
      CompletableFuture.runAsync(new ExportThread(noteService,
                                                  wikiService,
                                                  this,
                                                  htmlUploadImageProcessor,
                                                  new ExportData(exportId, notesToExportIds, exportAll, identity),
                                                  fileService,
                                                  attachmentService),
                                 exportThreadPool);
      submitted = true;
    } finally {
      // refused by the pool: no run ends the export
      if (!submitted) {
        removeExportResource(exportResource);
      }
    }
    return exportId;
  }

  /**
   * @param exportId the id of an export
   * @param userId the user asking
   * @return whether the user has an export of that id, now cancelled
   */
  public boolean cancelExportNotes(int exportId, String userId) {
    ExportResource exportResource = getOwnExport(exportId, userId);
    if (exportResource == null) {
      return false;
    }
    // a running export ends at its next step, which removes it; a temporary archive already created is deleted now
    if (exportResource.cancel() == ExportStatus.ZIP_CREATED) {
      forget(exportResource);
    }
    return true;
  }

  /**
   * Ends an export whose run threw: a running one is marked failed, its status
   * answering FAILED until it expires; a cancelled one, which only its run
   * removes, is removed. Either one's temporary archive, when created, is deleted.
   *
   * @param exportResource the export of the run
   */
  public void endFailedExport(ExportResource exportResource) {
    if (exportResource.fail()) {
      deleteArchive(exportResource);
    } else if (ExportStatus.CANCELLED.name().equals(exportResource.getStatus())) {
      forget(exportResource);
    }
  }

  /**
   * Removes an export, as its run ends it.
   *
   * @param exportResource the export
   */
  public void removeExportResource(ExportResource exportResource) {
    exportResources.remove(exportResource.getExportId(), exportResource);
  }

  /**
   * @param exportId the id of an export
   * @param userId the user asking
   * @return the archive of the user's export of that id, then removed, or null
   *         when the user has no export of that id
   * @throws IOException when the archive cannot be read
   */
  public byte[] getExportedNotes(int exportId, String userId) throws IOException {
    ExportResource exportResource = getOwnExport(exportId, userId);
    // the fetch that claims the archive and removes the export reads it; a sweep or a cancel that removed it first deleted it
    if (exportResource == null || !exportResource.claimArchive() || !exportResources.remove(exportId, exportResource)) {
      return null; // NOSONAR
    }
    File zipped = exportResource.getZipFile();
    try {
      return FileUtils.readFileToByteArray(zipped);
    } finally {
      cleanUp(zipped);
    }
  }

  /**
   * @param exportId the id of an export
   * @param userId the user asking
   * @return the status of the user's export of that id, or null when the user
   *         has no export of that id
   */
  public ExportingStatus getStatus(int exportId, String userId) {
    ExportResource exportResource = getOwnExport(exportId, userId);
    if (exportResource != null) {
      return new ExportingStatus(exportResource.getStatus(), exportResource.getAction(), exportResource.getExportedNotesCount());
    }
    return null;
  }

  /**
   * Finds an export by its id alone, for the export thread that runs it: a
   * request finds an export among its user's own only.
   *
   * @param id the id of an export
   * @return the export, or null
   */
  public ExportResource getExportRessourceById(int id) {
    return exportResources.get(id);
  }

  /**
   * Forgets the exports whose run ended more than {@link #EXPIRY_MILLIS} ago,
   * deleting their temporary archives: an archive its owner never fetched, an export
   * that failed. A cancelled export is left to its run, which removes it: its
   * id stays its own until then.
   *
   * @param now the current time
   */
  void deleteExpiredExports(long now) {
    exportResources.forEach((exportId, exportResource) -> {
      long endedAt = exportResource.getEndedAt();
      if (endedAt > 0 && now - endedAt >= EXPIRY_MILLIS
          && !ExportStatus.CANCELLED.name().equals(exportResource.getStatus())) {
        forget(exportResource);
      }
    });
  }

  void startExpiredExportsSweeper(long periodMillis) {
    expiredExportsSweeper = Executors.newSingleThreadScheduledExecutor(new BasicThreadFactory.Builder().namingPattern("Notes-Export-Expiry-%d")
                                                                                                        .daemon(true)
                                                                                                        .build());
    expiredExportsSweeper.scheduleWithFixedDelay(() -> {
      try {
        deleteExpiredExports(System.currentTimeMillis());
      } catch (RuntimeException e) {
        LOG.warn("Cannot delete the expired notes exports", e);
      }
    }, periodMillis, periodMillis, TimeUnit.MILLISECONDS);
  }

  /**
   * Registers an export under an id drawn for it, free among the exports in
   * progress.
   *
   * @param exportResource the export
   * @return the id drawn
   */
  int register(ExportResource exportResource) {
    int exportId;
    do {
      exportId = EXPORT_ID_RANDOM.nextInt(1, Integer.MAX_VALUE);
      exportResource.setExportId(exportId);
    } while (exportResources.putIfAbsent(exportId, exportResource) != null);
    return exportId;
  }

  private void forget(ExportResource exportResource) {
    if (exportResources.remove(exportResource.getExportId(), exportResource)) {
      deleteArchive(exportResource);
    }
  }

  private void deleteArchive(ExportResource exportResource) {
    File zipFile = exportResource.getZipFile();
    if (zipFile != null) {
      try {
        cleanUp(zipFile);
      } catch (IOException e) {
        LOG.warn("Cannot delete the archive of notes export {}", exportResource.getExportId(), e);
      }
    }
  }

  private ExportResource getOwnExport(int exportId, String userId) {
    ExportResource exportResource = exportResources.get(exportId);
    return exportResource != null && userId != null && Objects.equals(exportResource.getOwner(), userId) ? exportResource : null;
  }

}
