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
 * An element of a note's HTML, from its opening tag to its closing one
 * (EXO-98465).
 *
 * @param open its opening tag
 * @param close its closing tag
 */
public record NoteHtmlElement(NoteHtmlTag open, NoteHtmlTag close) {

  /**
   * @return the element's name, in lower case
   */
  public String name() {
    return open.name();
  }

  /**
   * @param from the first character of a part of the visible text
   * @param to its end, exclusive
   * @return whether the element holds that whole part
   */
  public boolean holds(int from, int to) {
    return open.textIndex() <= from && close.textIndex() >= to;
  }

  /**
   * @return whether it shows some text of its own; an anchor doesn't
   */
  public boolean hasText() {
    return open.textIndex() < close.textIndex();
  }

  /**
   * @param place a place in the HTML
   * @return whether what is written there is in the element
   */
  public boolean isAround(int place) {
    return open.end() <= place && place <= close.start();
  }

}
