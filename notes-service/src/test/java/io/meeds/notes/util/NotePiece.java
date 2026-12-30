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
package io.meeds.notes.util;

/**
 * A word, an image or a line break of a random note (EXO-98465).
 *
 * @param kind word, img or br
 * @param value the word, or the image's address
 * @param link where the link the word is in leads, null when it is in none
 * @param bold whether the word is bold
 */
record NotePiece(String kind, String value, String link, boolean bold) {

  boolean isWord() {
    return "word".equals(kind);
  }

  boolean hasStyleOf(NotePiece other) {
    return bold == other.bold && (link == null ? other.link == null : link.equals(other.link));
  }

}
