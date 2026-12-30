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
  EMPTY("The passage or the new text is empty."),

  /** No block of the note holds the passage. */
  NOT_FOUND("The note no longer holds this passage as quoted: read the note again."),

  /** The note holds the passage more than once. */
  FOUND_SEVERAL_TIMES("The note holds this passage more than once: quote more words around it."),

  /** The passage stands under another heading than the one given, which says where it was read. */
  OTHER_HEADING("This passage stands under the heading '%s': give that one, if the change still makes sense there."),

  /** A heading is given for a passage no heading stands above. */
  NO_HEADING("No heading stands above this passage: leave 'heading' out, if the change still makes sense there."),

  /** The passage, or the new text, spans more than one paragraph, item, title or cell. */
  SEVERAL_BLOCKS("A change stays within one paragraph, item, title or cell."),

  /** The passage shares words with the one of an earlier change, or touches it with no image between them. */
  OVERLAP("This passage touches the one of another change: make them one change."),

  /** The new text reads as the passage does. */
  NO_CHANGE("The new text reads as the passage does."),

  /** The note can't show the new text with its formatting or its line breaks. */
  FORMATTING("The new text can't be written here with its formatting: quote the passage with its tags and line breaks, "
      + "or change whole formatted words. A line break is added or removed only between two quoted words."),

  /** An image stands between the words of the passage: nothing says for sure where it goes among the new ones. */
  IMAGE_WITHIN("An image stands between the words of this passage. The change is still possible: propose it again with only the "
      + "words on one side of the image, in the passage and in the new text. For words on both sides, make two changes."),

  /** The new text adds, drops, changes or moves an image, or brings a tag no change may add. */
  UNSUPPORTED_MARKUP("A change can't add, drop, change or move an image, nor add a title, a table or another block."),

  /** A link would be lost, change its words unsaid or hold another one, or isn't the one quoted. */
  LINK_MOVED("A link would be lost or moved: quote the passage and the new text with their links."),

  /** No paragraph can be added after the passage: a cell, a caption or code holds it, or other blocks follow in it. */
  NO_PLACE_FOR_PARAGRAPH("No paragraph can be added after this passage.");

  private final String reason;

  /**
   * @param reason what to tell the model
   */
  NotePassageRefusal(String reason) {
    this.reason = reason;
  }

  /**
   * @return why, as told to the model
   */
  public String getReason() {
    return reason;
  }

}
