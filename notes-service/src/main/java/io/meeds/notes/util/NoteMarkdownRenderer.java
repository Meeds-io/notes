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

import java.util.List;

import org.commonmark.Extension;
import org.commonmark.ext.autolink.AutolinkExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.node.Image;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

/**
 * Renders the Markdown source of a Markdown note into the HTML its
 * {@code CONTENT} holds (EXO-96501). CommonMark with GFM tables,
 * strikethrough, task list items and autolinks; raw HTML in the source is
 * escaped and unsafe link targets are blanked, so the output is plain markup
 * that the notes sanitizer still processes on read. An image whose target is
 * still an editor upload ({@code upload:<id>}) is left out until the server
 * has attached it. The parser and the renderer are immutable and thread-safe.
 */
public final class NoteMarkdownRenderer {

  private static final List<Extension> EXTENSIONS = List.of(TablesExtension.create(),
                                                            StrikethroughExtension.create(),
                                                            TaskListItemsExtension.create(),
                                                            AutolinkExtension.create());

  private static final Parser          PARSER     = Parser.builder().extensions(EXTENSIONS).build();

  // The task marker factory is added before the extensions: the first factory
  // that handles a node type wins over the extension's checkbox renderer
  private static final HtmlRenderer    RENDERER   = HtmlRenderer.builder()
                                                                .nodeRendererFactory(NoteTaskMarkerRenderer::new)
                                                                .extensions(EXTENSIONS)
                                                                .escapeHtml(true)
                                                                .sanitizeUrls(true)
                                                                .build();

  /**
   * Not instantiable.
   */
  private NoteMarkdownRenderer() {
  }

  /**
   * Renders a Markdown source into HTML.
   *
   * @param markdown the Markdown source, may be null
   * @return the rendered HTML, an empty string for a null or empty source
   */
  public static String render(String markdown) {
    if (markdown == null || markdown.isEmpty()) {
      return "";
    }
    Node document = PARSER.parse(markdown);
    NoteMarkdownNodeVisitor visitor = new NoteMarkdownNodeVisitor();
    document.accept(visitor);
    visitor.getUploadImages().forEach(Image::unlink);
    return RENDERER.render(document);
  }

  /**
   * Tells whether a Markdown source holds raw HTML, which the visual editor
   * would drop and the renderer shows as text.
   *
   * @param markdown the Markdown source, may be null
   * @return true when the source holds inline or block HTML
   */
  public static boolean hasRawHtml(String markdown) {
    if (markdown == null || markdown.isEmpty()) {
      return false;
    }
    NoteMarkdownNodeVisitor visitor = new NoteMarkdownNodeVisitor();
    PARSER.parse(markdown).accept(visitor);
    return visitor.hasRawHtml();
  }
}
