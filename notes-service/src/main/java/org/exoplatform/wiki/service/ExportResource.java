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

import org.exoplatform.wiki.model.ExportList;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

/**
 * An export of notes in progress. Its status moves only through the
 * synchronized transitions below; its setters are its package's, for the
 * fields set before it is registered and those its run fills. Two exports are
 * equal only when they are the same export.
 */
@Getter
@Setter(AccessLevel.PACKAGE)
public class ExportResource {

  private int exportId;

  // The user who started the export: the only one who reads its status, cancels it or fetches its archive
  private String owner;

  private ExportAction action;

  // Set by the request threads (a cancel) and by the export thread
  private volatile String status;

  private ExportList notesExport;

  private int exportedNotesCount = 0;

  private int totalNumber;

  private File zipFile;

  // When the export ended, its archive created, its run failed or cancelled: the start of its expiry
  private volatile long endedAt;

  /**
   * Moves the export on in its run, unless it has ended meanwhile: a cancel,
   * a failure or a fetch is never overwritten.
   *
   * @param next the status the run reaches
   * @return whether the export is now in that status
   */
  public synchronized boolean advance(ExportStatus next) {
    if (isEnded()) {
      return false;
    }
    status = next.name();
    if (next == ExportStatus.ZIP_CREATED) {
      endedAt = System.currentTimeMillis();
    }
    return true;
  }

  /**
   * Cancels the export, unless it has already failed, been cancelled or been
   * fetched.
   *
   * @return the status it was cancelled in, or null when nothing was cancelled
   */
  public synchronized ExportStatus cancel() {
    if (isEnded()) {
      return null;
    }
    ExportStatus cancelled = ExportStatus.valueOf(status);
    status = ExportStatus.CANCELLED.name();
    endedAt = System.currentTimeMillis();
    return cancelled;
  }

  /**
   * Marks the export failed, unless it has already ended.
   *
   * @return whether the export is now failed
   */
  public synchronized boolean fail() {
    if (isEnded() || ExportStatus.ZIP_CREATED.name().equals(status)) {
      return false;
    }
    status = ExportStatus.FAILED.name();
    endedAt = System.currentTimeMillis();
    return true;
  }

  /**
   * Claims the archive of the export for one fetch: only once, and only once
   * created and not cancelled.
   *
   * @return whether the caller may read and then delete the archive
   */
  public synchronized boolean claimArchive() {
    if (!ExportStatus.ZIP_CREATED.name().equals(status)) {
      return false;
    }
    status = ExportStatus.DONE.name();
    return true;
  }

  private boolean isEnded() {
    return ExportStatus.CANCELLED.name().equals(status) || ExportStatus.FAILED.name().equals(status)
        || ExportStatus.DONE.name().equals(status);
  }
}
