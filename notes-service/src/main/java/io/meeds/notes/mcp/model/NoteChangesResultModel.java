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
package io.meeds.notes.mcp.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * What became of the changes proposed in a note (EXO-98465). The counts come
 * first: a stored result may be cut.
 *
 * @param written how many changes were written
 * @param rejected how many the user rejected
 * @param notMade the accepted ones that could not be made
 * @param noteId the note id
 * @param title the note's title
 */
public record NoteChangesResultModel(int written,
                                     int rejected,
                                     @JsonProperty("not_made")
                                     List<NoteChangeNotMadeModel> notMade,
                                     @JsonProperty("note_id")
                                     long noteId,
                                     String title) {
}
