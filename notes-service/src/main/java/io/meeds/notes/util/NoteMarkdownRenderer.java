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

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import org.commonmark.Extension;
import org.commonmark.ext.autolink.AutolinkExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.node.Image;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Node;
import org.commonmark.node.SourceSpan;
import org.commonmark.parser.IncludeSourceSpans;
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

  // Same grammar, with the source offsets of every inline node, to find where
  // an image's target sits in the source
  private static final Parser          SPAN_PARSER = Parser.builder()
                                                           .extensions(EXTENSIONS)
                                                           .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
                                                           .build();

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
   * Rewrites the target of every image of a Markdown source, leaving every
   * other byte of it as it is. Only real images are seen: an image written
   * inside a code span or a code block is text, and is never passed to the
   * rewrite.
   *
   * @param markdown the Markdown source, may be null
   * @param rewrite returns an image's new target from its current one, or
   *          null (or the same target) to keep it
   * @return the source with the rewritten targets, the same instance when
   *         nothing changed
   */
  public static String rewriteImageTargets(String markdown, UnaryOperator<String> rewrite) {
    if (markdown == null || markdown.isEmpty()) {
      return markdown;
    }
    List<int[]> targets = new ArrayList<>();
    SPAN_PARSER.parse(markdown).accept(new AbstractVisitor() {
      @Override
      public void visit(Image image) {
        int[] target = locateTarget(markdown, image);
        if (target.length > 0) {
          targets.add(target);
        }
        visitChildren(image);
      }
    });
    if (targets.isEmpty()) {
      return markdown;
    }
    StringBuilder rewritten = new StringBuilder(markdown);
    // From the end, so that the earlier offsets stay valid
    for (int i = targets.size() - 1; i >= 0; i--) {
      int start = targets.get(i)[0];
      int end = targets.get(i)[1];
      String target = markdown.substring(start, end);
      String newTarget = rewrite.apply(target);
      if (newTarget != null && !newTarget.equals(target)) {
        rewritten.replace(start, end, newTarget);
      }
    }
    String result = rewritten.toString();
    return result.equals(markdown) ? markdown : result;
  }

  /**
   * Finds the offsets of an image's target in the source: inside the image's
   * span, the first {@code (} after a {@code ]} that the target follows,
   * whitespace and an opening {@code <} skipped.
   *
   * @param markdown the Markdown source
   * @param image the image node, parsed with source spans
   * @return the start and end offsets of the target, or an empty array when it
   *         cannot be located literally (an escaped target is left alone)
   */
  private static int[] locateTarget(String markdown, Image image) {
    List<SourceSpan> spans = image.getSourceSpans();
    String destination = image.getDestination();
    if (spans.isEmpty() || destination == null || destination.isEmpty()) {
      return new int[0];
    }
    int spanStart = spans.get(0).getInputIndex();
    SourceSpan last = spans.get(spans.size() - 1);
    int spanEnd = last.getInputIndex() + last.getLength();
    int bracket = markdown.indexOf("](", spanStart);
    while (bracket >= 0 && bracket < spanEnd) {
      int start = bracket + 2;
      while (start < spanEnd && (Character.isWhitespace(markdown.charAt(start)) || markdown.charAt(start) == '<')) {
        start++;
      }
      if (markdown.startsWith(destination, start) && start + destination.length() <= spanEnd) {
        return new int[] { start, start + destination.length() };
      }
      bracket = markdown.indexOf("](", bracket + 2);
    }
    return new int[0];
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
