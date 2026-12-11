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
package io.meeds.notes.mcp.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@NoArgsConstructor
@JsonInclude(value = Include.NON_EMPTY)
public class NoteRootTreeModel extends NoteTreeModel {

  @JsonProperty("space_id")
  private Long spaceId;

  /**
   * @param noteId the home note's id
   * @param title the home note's title
   * @param url the home note's URL
   * @param createdDate the date the home note was created
   * @param updatedDate the date the home note was last updated
   * @param childNotes the notes below it
   * @param spaceId the id of the space whose notebook it is the home of
   */
  public NoteRootTreeModel(long noteId,
                           String title,
                           String url,
                           String createdDate,
                           String updatedDate,
                           List<NoteTreeModel> childNotes,
                           Long spaceId) {
    super(noteId, title, url, createdDate, updatedDate, childNotes);
    this.spaceId = spaceId;
  }

}
