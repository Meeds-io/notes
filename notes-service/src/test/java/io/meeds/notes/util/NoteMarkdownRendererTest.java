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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Pins the HTML that {@link NoteMarkdownRenderer} produces for a Markdown note
 * (EXO-96501): the golden corpus of the P0 spike, then the security and
 * editor-upload rules one by one.
 */
public class NoteMarkdownRendererTest {

  private static final String CORPUS = "/markdown";

  /**
   * Each corpus file renders to its expected HTML, byte for byte.
   *
   * @throws IOException when a corpus file cannot be read
   * @throws URISyntaxException when the corpus folder cannot be located
   */
  @Test
  public void testGoldenCorpus() throws IOException, URISyntaxException {
    Path folder = Path.of(getClass().getResource(CORPUS).toURI());
    List<String> failures = new ArrayList<>();
    int count;
    try (Stream<Path> files = Files.list(folder)) {
      List<Path> sources = files.filter(path -> path.toString().endsWith(".md")).sorted().toList();
      count = sources.size();
      for (Path source : sources) {
        String expected = Files.readString(Path.of(source.toString().replaceAll("\\.md$", ".html")), StandardCharsets.UTF_8);
        String actual = NoteMarkdownRenderer.render(Files.readString(source, StandardCharsets.UTF_8));
        if (!expected.equals(actual)) {
          failures.add(source.getFileName() + ":\n" + actual);
        }
      }
    }
    assertEquals(33, count);
    assertTrue(String.join("\n", failures), failures.isEmpty());
  }

  /**
   * Raw HTML in the source is shown as text, never as markup.
   */
  @Test
  public void testRawHtmlIsEscaped() {
    String html = NoteMarkdownRenderer.render("<script>alert(1)</script>\n\nText <b>bold</b>\n");
    assertFalse(html.contains("<script>"));
    assertFalse(html.contains("<b>"));
    assertTrue(html.contains("&lt;script&gt;"));
  }

  /**
   * A javascript: link target is blanked.
   */
  @Test
  public void testUnsafeLinkIsBlanked() {
    String html = NoteMarkdownRenderer.render("[click](javascript:alert(1))\n");
    assertFalse(html.contains("javascript:"));
  }

  /**
   * An image still pointing at an editor upload is left out; another image
   * stays.
   */
  @Test
  public void testUploadImageIsLeftOut() {
    String html = NoteMarkdownRenderer.render("![a](upload:42) ![b](/portal/rest/v1/social/attachments/WIKI_PAGE_VERSIONS/1/2)\n");
    assertFalse(html.contains("upload:"));
    assertEquals("only the saved image is rendered", 1, html.split("<img ", -1).length - 1);
    assertFalse(html.contains("alt=\"a\""));
    assertTrue(html.contains("<img src=\"/portal/rest/v1/social/attachments/WIKI_PAGE_VERSIONS/1/2\""));
  }

  /**
   * A task item's marker is a styled glyph, never a checkbox input, and its
   * second class tells a checked task from an open one.
   */
  @Test
  public void testTaskMarkerIsAGlyph() {
    String html = NoteMarkdownRenderer.render("- [ ] todo\n- [x] done\n");
    assertFalse(html.contains("<input"));
    assertTrue(html.contains("<span class=\"note-task-marker note-task-unchecked\">☐</span> todo"));
    assertTrue(html.contains("<span class=\"note-task-marker note-task-checked\">☑</span> done"));
  }

  /**
   * A bare URL becomes a link, as the editor's autolink makes it.
   */
  @Test
  public void testBareUrlIsLinked() {
    assertTrue(NoteMarkdownRenderer.render("see https://example.org\n").contains("href=\"https://example.org\""));
  }

  /**
   * A named entity renders as its character, never as escaped text.
   */
  @Test
  public void testNamedEntityIsDecoded() {
    String html = NoteMarkdownRenderer.render("&copy; 2026\n");
    assertTrue(html.contains("© 2026"));
    assertFalse(html.contains("&amp;copy;"));
  }

  /**
   * A null or empty source renders as an empty string.
   */
  @Test
  public void testEmptySource() {
    assertEquals("", NoteMarkdownRenderer.render(null));
    assertEquals("", NoteMarkdownRenderer.render(""));
  }

  /**
   * Every image target is passed to the rewrite and replaced in place; the rest
   * of the source, its title and alt text included, is kept byte for byte.
   */
  @Test
  public void testRewriteImageTargets() {
    String source = "# T\n\n![a](upload:1 \"t\") and ![b](</x/attachments/wikiDraft/7/9>)\n\n- ![c]( upload:2 )\n";
    String rewritten = NoteMarkdownRenderer.rewriteImageTargets(source, target -> target.startsWith("upload:") ? "/new/" + target.substring(7)
                                                                                                                 : target.replace("wikiDraft/7", "wikiPage/3"));
    assertEquals("# T\n\n![a](/new/1 \"t\") and ![b](</x/attachments/wikiPage/3/9>)\n\n- ![c]( /new/2 )\n", rewritten);
  }

  /**
   * An image written in a code span or a code block, or a link that is not an
   * image, is never passed to the rewrite.
   */
  @Test
  public void testRewriteImageTargetsSkipsCode() {
    String source = "`![a](upload:1)`\n\n```\n![b](upload:2)\n```\n\n[c](upload:3)\n";
    List<String> seen = new ArrayList<>();
    String rewritten = NoteMarkdownRenderer.rewriteImageTargets(source, target -> {
      seen.add(target);
      return "/changed";
    });
    assertTrue(seen.toString(), seen.isEmpty());
    assertTrue(source == rewritten);
  }

  /**
   * A rewrite that keeps every target returns the very same source.
   */
  @Test
  public void testRewriteImageTargetsUnchanged() {
    String source = "![a](/x.png)\n";
    assertTrue(source == NoteMarkdownRenderer.rewriteImageTargets(source, target -> null));
    assertEquals(null, NoteMarkdownRenderer.rewriteImageTargets(null, target -> "/x"));
  }

  /**
   * Raw HTML is detected inline and as a block, and not in plain Markdown.
   */
  @Test
  public void testHasRawHtml() {
    assertTrue(NoteMarkdownRenderer.hasRawHtml("a <span>b</span>\n"));
    assertTrue(NoteMarkdownRenderer.hasRawHtml("<div>\nblock\n</div>\n"));
    assertFalse(NoteMarkdownRenderer.hasRawHtml("# Title\n\n- a < b & c\n"));
    assertFalse(NoteMarkdownRenderer.hasRawHtml(null));
  }
}
