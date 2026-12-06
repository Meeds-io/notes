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

import java.util.Map;
import java.util.Set;

import org.commonmark.ext.task.list.items.TaskListItemMarker;
import org.commonmark.node.Node;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.HtmlNodeRendererContext;
import org.commonmark.renderer.html.HtmlWriter;

/**
 * Renders a task list item's marker as a styled glyph instead of the
 * {@code <input type="checkbox">} the task-list extension writes: the notes
 * output sanitizer allows no {@code input} element, so a checkbox would be
 * stripped on every read.
 */
public class NoteTaskMarkerRenderer implements NodeRenderer {

  /** The class the notes content styles carry for a task marker. */
  public static final String         TASK_MARKER_CLASS = "note-task-marker";

  /** The class of a checked task's marker, styled as a ticked checkbox. */
  public static final String         CHECKED_CLASS     = "note-task-checked";

  /** The class of an open task's marker, styled as an empty checkbox. */
  public static final String         UNCHECKED_CLASS   = "note-task-unchecked";

  private static final String        UNCHECKED         = "☐";

  private static final String        CHECKED           = "☑";

  private final HtmlNodeRendererContext context;

  /**
   * Builds the renderer for one rendering.
   *
   * @param context the HTML rendering context
   */
  public NoteTaskMarkerRenderer(HtmlNodeRendererContext context) {
    this.context = context;
  }

  /**
   * Returns the node types this renderer handles.
   *
   * @return the task list item marker type
   */
  @Override
  public Set<Class<? extends Node>> getNodeTypes() {
    return Set.of(TaskListItemMarker.class);
  }

  /**
   * Writes the marker as a span holding a ballot box, checked or not, whose
   * second class carries the state: the notes styles draw a checkbox from it,
   * and a reader without those styles still sees the ballot box.
   *
   * @param node the task list item marker
   */
  @Override
  public void render(Node node) {
    HtmlWriter writer = context.getWriter();
    boolean checked = ((TaskListItemMarker) node).isChecked();
    writer.tag("span", Map.of("class", TASK_MARKER_CLASS + " " + (checked ? CHECKED_CLASS : UNCHECKED_CLASS)));
    writer.text(checked ? CHECKED : UNCHECKED);
    writer.tag("/span");
    writer.text(" ");
  }
}
