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
package io.meeds.notes.model;

/**
 * One change of a note's content (EXO-98465): a passage replaced by a new text,
 * or a new paragraph added after a passage.
 *
 * @param passage the passage as the note reads, within one paragraph, item,
 *          title or cell: the one replaced, or the one the new paragraph follows
 * @param newText the new text, HTML limited to inline tags
 * @param newParagraph whether the new text is a paragraph added after the
 *          passage, which then stays as it is
 * @param heading the heading the passage was read under, HTML whose formatting
 *          doesn't count; null or empty when none stands above it
 */
public record NotePassageChange(String passage, String newText, boolean newParagraph, String heading) {

  /**
   * A change of a passage no heading stands above.
   *
   * @param passage the passage as the note reads
   * @param newText the new text
   * @param newParagraph whether it is a paragraph added after the passage
   */
  public NotePassageChange(String passage, String newText, boolean newParagraph) {
    this(passage, newText, newParagraph, null);
  }

}
