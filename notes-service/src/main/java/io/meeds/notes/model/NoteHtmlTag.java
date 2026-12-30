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
 * One tag of a note's HTML (EXO-98465).
 *
 * @param name the tag's name, in lower case
 * @param source the tag as written
 * @param start where it starts in the HTML
 * @param end where it ends in the HTML, exclusive
 * @param textIndex how many characters of the visible text come before it
 * @param closing whether it is a closing tag
 */
public record NoteHtmlTag(String name, String source, int start, int end, int textIndex, boolean closing) {
}
