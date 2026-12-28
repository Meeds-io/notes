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
package io.meeds.notes.constant;

/**
 * Why one change of a passage of a note is not made (EXO-98465).
 */
public enum NotePassageRefusal {

  /** The passage, or the new text, holds no word. */
  EMPTY,

  /** No block of the note holds the passage. */
  NOT_FOUND,

  /** The note holds the passage more than once. */
  FOUND_SEVERAL_TIMES,

  /** The passage, or the new text, spans more than one paragraph, item, title or cell. */
  SEVERAL_BLOCKS,

  /** The passage shares words with the one of an earlier change, or touches it. */
  OVERLAP,

  /** The new text reads as the passage does. */
  NO_CHANGE,

  /** The note can't show the new text with its formatting or its line breaks. */
  FORMATTING,

  /** The new text adds, drops, changes or moves an image, or brings a tag no change may add. */
  UNSUPPORTED_MARKUP,

  /** A link would be lost, change its words unsaid or hold another one, or isn't the one quoted. */
  LINK_MOVED,

  /** No paragraph can be added after the passage: a cell, a caption or code holds it, or other blocks follow it in the same one. */
  NO_PLACE_FOR_PARAGRAPH

}
