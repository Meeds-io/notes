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

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One change a model proposes in a note (EXO-98465).
 *
 * @param passage the passage as the note reads: the one replaced, or the one
 *          the new paragraph follows
 * @param newText the new text, HTML limited to inline tags
 * @param newParagraph whether the new text is a paragraph added after the
 *          passage; null for no
 * @param heading the heading the passage stands under, null for none
 */
public record NoteChangeModel(String passage,
                              @JsonProperty("new_text")
                              String newText,
                              @JsonProperty("new_paragraph")
                              Boolean newParagraph,
                              String heading) {
}
