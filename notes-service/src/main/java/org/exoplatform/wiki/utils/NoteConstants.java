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
package org.exoplatform.wiki.utils;

public interface NoteConstants {

  String NOTE_HOME_NAME = "Home";

  String NOTE_HOME_OLD_NAME = "homeNote";

  String NOTE_HOME_TITLE = "Home";

  /** The message code of a move or reorder under the moved note or one of its descendants. */
  String MOVE_DESTINATION_IS_DESCENDANT = "notes.move.destination.isDescendant";

  /** The syntax of a note written in Markdown (EXO-96501); its CONTENT holds the server's rendering. */
  String MARKDOWN_SYNTAX = "markdown/1.0";
}
