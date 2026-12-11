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

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
@JsonInclude(value = Include.NON_EMPTY)
public class NoteTreeModel {

  @JsonProperty("note_id")
  private long                noteId;

  private String              title;

  private String              url;

  /** When the note was created, as the other note tools give a date. */
  @JsonProperty("created_date")
  private String              createdDate;

  /** When the note was last updated, as the other note tools give a date. */
  @JsonProperty("updated_date")
  private String              updatedDate;

  @JsonProperty("child_notes")
  private List<NoteTreeModel> childNotes;

  public void addChildNote(NoteTreeModel note) {
    if (childNotes == null) {
      childNotes = new ArrayList<>();
    }
    childNotes.add(note);
  }

}
