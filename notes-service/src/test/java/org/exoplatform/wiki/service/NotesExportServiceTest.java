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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.common.service.HTMLUploadImageProcessor;

/**
 * The registry of the notes exports, without running any export: each export
 * is registered as its run would leave it.
 */
@ExtendWith(MockitoExtension.class)
public class NotesExportServiceTest {

  private static final String      OWNER = "john";

  @Mock
  private NoteService              noteService;

  @Mock
  private WikiService              wikiService;

  @Mock
  private HTMLUploadImageProcessor htmlUploadImageProcessor;

  @Mock
  private FileService              fileService;

  @Mock
  private AttachmentService        attachmentService;

  private NotesExportService       notesExportService;

  private File                     folder;

  @BeforeEach
  public void createTheService() throws IOException {
    notesExportService = new NotesExportService(noteService, wikiService, htmlUploadImageProcessor, fileService, attachmentService);
    folder = Files.createTempDirectory("notesExportService").toFile();
  }

  @AfterEach
  public void stopTheService() throws IOException {
    notesExportService.stop();
    FileUtils.deleteDirectory(folder);
  }

  @Test
  public void aFailedExportAnswersItsFailureAndKeepsNoArchive() throws Exception {
    ExportResource export = register(ExportStatus.IN_PROGRESS, "failed.zip");

    notesExportService.endFailedExport(export);

    assertEquals("FAILED", notesExportService.getStatus(export.getExportId(), OWNER).getStatus());
    assertFalse(export.getZipFile().exists());
    assertNull(notesExportService.getExportedNotes(export.getExportId(), OWNER));
  }

  @Test
  public void anArchiveCreatedIsNotFailedByItsRunLater() throws Exception {
    ExportResource export = register(ExportStatus.ZIP_CREATED, "created.zip");

    notesExportService.endFailedExport(export);

    assertEquals("ZIP_CREATED", notesExportService.getStatus(export.getExportId(), OWNER).getStatus());
    assertArrayEquals("created.zip".getBytes(), notesExportService.getExportedNotes(export.getExportId(), OWNER));
  }

  @Test
  public void aCancelledExportWhoseRunThrowsIsRemovedWithItsArchive() throws Exception {
    ExportResource export = register(ExportStatus.IN_PROGRESS, "cancelledThenFailed.zip");
    assertTrue(notesExportService.cancelExportNotes(export.getExportId(), OWNER));

    notesExportService.endFailedExport(export);

    assertEquals("CANCELLED", export.getStatus());
    assertNull(notesExportService.getStatus(export.getExportId(), OWNER));
    assertFalse(export.getZipFile().exists());
  }

  @Test
  public void aCreatedArchiveCancelledByItsOwnerIsDeletedWithItsExport() throws Exception {
    ExportResource export = register(ExportStatus.ZIP_CREATED, "cancelled.zip");

    assertFalse(notesExportService.cancelExportNotes(export.getExportId(), "mary"));
    assertNull(notesExportService.getStatus(export.getExportId(), "mary"));
    assertTrue(export.getZipFile().exists());
    assertTrue(notesExportService.cancelExportNotes(export.getExportId(), OWNER));

    assertFalse(export.getZipFile().exists());
    assertNull(notesExportService.getStatus(export.getExportId(), OWNER));
    assertNull(notesExportService.getExportedNotes(export.getExportId(), OWNER));
  }

  @Test
  public void aRunningExportCancelledByItsOwnerIsLeftToItsRun() throws Exception {
    ExportResource export = register(ExportStatus.IN_PROGRESS, "running.zip");

    assertTrue(notesExportService.cancelExportNotes(export.getExportId(), OWNER));

    // its run, which wrote the file, sees the cancel at its next step and deletes it
    assertEquals("CANCELLED", notesExportService.getStatus(export.getExportId(), OWNER).getStatus());
    assertTrue(export.getZipFile().exists());
    assertFalse(export.advance(ExportStatus.ZIP_CREATED));
  }

  @Test
  public void anArchiveIsFetchedOnceAndThenDeleted() throws Exception {
    ExportResource export = register(ExportStatus.ZIP_CREATED, "fetched.zip");

    assertNull(notesExportService.getExportedNotes(export.getExportId(), "mary"));
    assertArrayEquals("fetched.zip".getBytes(), notesExportService.getExportedNotes(export.getExportId(), OWNER));

    assertFalse(export.getZipFile().exists());
    assertNull(notesExportService.getExportedNotes(export.getExportId(), OWNER));
    assertNull(notesExportService.getStatus(export.getExportId(), OWNER));
    assertNull(export.cancel(), "a fetched export is not cancelled");
  }

  @Test
  public void anArchiveNotCreatedYetIsNotFetched() throws Exception {
    ExportResource export = register(ExportStatus.IN_PROGRESS, "running.zip");

    assertNull(notesExportService.getExportedNotes(export.getExportId(), OWNER));

    assertEquals("IN_PROGRESS", notesExportService.getStatus(export.getExportId(), OWNER).getStatus());
    assertTrue(export.getZipFile().exists());
  }

  @Test
  public void theExportsEndedForLongerThanTheExpiryAreForgottenWithTheirArchives() throws Exception {
    long now = System.currentTimeMillis();
    ExportResource expired = register(ExportStatus.ZIP_CREATED, "expired.zip");
    expired.setEndedAt(now - NotesExportService.EXPIRY_MILLIS);
    ExportResource expiredFailure = register(ExportStatus.FAILED, "expiredFailure.zip");
    expiredFailure.setEndedAt(now - NotesExportService.EXPIRY_MILLIS - 1);
    ExportResource recent = register(ExportStatus.ZIP_CREATED, "recent.zip");
    recent.setEndedAt(now - NotesExportService.EXPIRY_MILLIS + 1);
    ExportResource running = register(ExportStatus.IN_PROGRESS, "running.zip");
    ExportResource cancelledRunning = register(ExportStatus.IN_PROGRESS, "cancelledRunning.zip");
    assertEquals(ExportStatus.IN_PROGRESS, cancelledRunning.cancel());
    cancelledRunning.setEndedAt(now - NotesExportService.EXPIRY_MILLIS - 1);

    notesExportService.deleteExpiredExports(now);

    assertNull(notesExportService.getStatus(expired.getExportId(), OWNER));
    assertFalse(expired.getZipFile().exists());
    assertNull(notesExportService.getStatus(expiredFailure.getExportId(), OWNER));
    assertFalse(expiredFailure.getZipFile().exists());
    assertEquals("ZIP_CREATED", notesExportService.getStatus(recent.getExportId(), OWNER).getStatus());
    assertTrue(recent.getZipFile().exists());
    assertEquals("IN_PROGRESS", notesExportService.getStatus(running.getExportId(), OWNER).getStatus());
    assertTrue(running.getZipFile().exists());
    // a cancelled export is left to its run, which removes it: its id stays its own until then
    ExportingStatus cancelledStatus = notesExportService.getStatus(cancelledRunning.getExportId(), OWNER);
    assertNotNull(cancelledStatus, "a cancelled export is not forgotten by the sweep");
    assertEquals("CANCELLED", cancelledStatus.getStatus());
  }

  @Test
  public void theSweeperForgetsTheExpiredExports() throws Exception {
    ExportResource expired = register(ExportStatus.ZIP_CREATED, "swept.zip");
    expired.setEndedAt(System.currentTimeMillis() - NotesExportService.EXPIRY_MILLIS);

    notesExportService.startExpiredExportsSweeper(10);

    long deadline = System.currentTimeMillis() + 10_000;
    while (expired.getZipFile().exists() && System.currentTimeMillis() < deadline) {
      Thread.sleep(10);
    }
    assertFalse(expired.getZipFile().exists());
    assertNull(notesExportService.getStatus(expired.getExportId(), OWNER));
  }

  /**
   * The Kernel's start of the service starts the sweep, every five minutes;
   * {@link #theSweeperForgetsTheExpiredExports()} pins what the sweep does.
   * Mutants: a start that starts no sweep, a sweep on another period.
   */
  @Test
  public void startingTheServiceStartsTheSweepEveryFiveMinutes() {
    NotesExportService service = spy(notesExportService);
    doNothing().when(service).startExpiredExportsSweeper(anyLong());

    service.start();

    verify(service).startExpiredExportsSweeper(TimeUnit.MINUTES.toMillis(5));
  }

  @Test
  public void theArchivesLeftAreDeletedWhenTheServiceStops() throws Exception {
    ExportResource created = register(ExportStatus.ZIP_CREATED, "left.zip");
    ExportResource running = register(ExportStatus.IN_PROGRESS, "running.zip");

    notesExportService.stop();

    assertFalse(created.getZipFile().exists());
    assertNull(notesExportService.getStatus(created.getExportId(), OWNER));
    // a run still going sees its export cancelled, and deletes what it wrote
    assertEquals("CANCELLED", running.getStatus());
    assertNull(notesExportService.getStatus(running.getExportId(), OWNER));
  }

  @Test
  public void anExportCreatedOrCancelledStartsItsExpiry() {
    ExportResource created = new ExportResource();
    created.setStatus(ExportStatus.IN_PROGRESS.name());
    assertEquals(0, created.getEndedAt());
    assertTrue(created.advance(ExportStatus.ZIP_CREATED));
    assertTrue(created.getEndedAt() > 0);

    ExportResource cancelled = new ExportResource();
    cancelled.setStatus(ExportStatus.STARTED.name());
    assertEquals(ExportStatus.STARTED, cancelled.cancel());
    assertTrue(cancelled.getEndedAt() > 0);
    assertFalse(cancelled.advance(ExportStatus.IN_PROGRESS), "a cancel is never overwritten by the run");
    assertFalse(cancelled.fail());
    assertEquals("CANCELLED", cancelled.getStatus());
  }

  /**
   * Mutant: an export the pool refuses left registered.
   */
  @Test
  public void anExportThePoolRefusesIsNotKept() {
    NotesExportService service = spy(notesExportService);
    service.stop();

    assertThrows(RejectedExecutionException.class,
                 () -> service.startExportNotes(new String[] { "1" }, false, new Identity(OWNER)));

    ArgumentCaptor<ExportResource> export = ArgumentCaptor.forClass(ExportResource.class);
    verify(service).register(export.capture());
    assertNull(service.getExportRessourceById(export.getValue().getExportId()));
  }

  private ExportResource register(ExportStatus status, String archiveName) throws IOException {
    File archive = new File(folder, archiveName);
    Files.writeString(archive.toPath(), archiveName);
    ExportResource export = new ExportResource();
    export.setOwner(OWNER);
    export.setAction(new ExportAction());
    export.setStatus(status.name());
    export.setZipFile(archive);
    if (status == ExportStatus.ZIP_CREATED || status == ExportStatus.FAILED) {
      export.setEndedAt(System.currentTimeMillis());
    }
    notesExportService.register(export);
    return export;
  }
}
