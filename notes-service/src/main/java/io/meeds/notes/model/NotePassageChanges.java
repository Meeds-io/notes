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

import java.util.Map;

import io.meeds.notes.constant.NotePassageRefusal;

/**
 * What became of a list of changes of a note's content (EXO-98465).
 *
 * @param content the content with every change that could be made, the stored
 *          one when none could
 * @param refusals why each other change is not made, by its position in the
 *          list, from 0
 * @param headings the heading each passage found once stands under, as the note
 *          shows it, by its position in the list; none for one no heading stands
 *          above
 */
public record NotePassageChanges(String content, Map<Integer, NotePassageRefusal> refusals, Map<Integer, String> headings) {

  /**
   * @param index the position of a refused change
   * @return why it is not made, as told to the model
   */
  public String getReason(int index) {
    return refusals.get(index).getReason().formatted(headings.get(index));
  }

}
