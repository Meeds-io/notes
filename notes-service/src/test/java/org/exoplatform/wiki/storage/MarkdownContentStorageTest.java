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
package org.exoplatform.wiki.storage;

import java.util.Date;
import java.util.List;

import org.junit.Test;

import org.exoplatform.container.PortalContainer;
import org.exoplatform.wiki.jpa.BaseWikiJPAIntegrationTest;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageHistory;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.Wiki;

/**
 * Pins that the Markdown source of a note travels through every storage write
 * and read of a page, a draft and a version, over the module's real HSQLDB
 * (EXO-96501): each converter and each storage write copies
 * {@code markdownContent} beside {@code content}.
 */
public class MarkdownContentStorageTest extends BaseWikiJPAIntegrationTest {

  private static final String MARKDOWN_SYNTAX = "markdown/1.0";

  private static final String SOURCE_V1       = "# Title\n\nTom & Jerry, a < b\n";

  private static final String SOURCE_V2       = "# Title\n\n- [ ] task\n";

  private static final String HTML_V1         = "<h1>Title</h1>\n<p>Tom &amp; Jerry, a &lt; b</p>\n";

  private static final String HTML_V2         = "<h1>Title</h1>\n<ul><li>task</li></ul>\n";

  private static final String USER            = "user1";

  private NoteDataStorage     storage;

  private Wiki                wiki;

  /**
   * Gets the storage from the container and creates a portal wiki.
   *
   * @throws Exception when the container or the wiki creation fails
   */
  @Override
  public void setUp() throws Exception {
    super.setUp();
    storage = PortalContainer.getInstance().getComponentInstanceOfType(NoteDataStorage.class);
    Wiki newWiki = new Wiki();
    newWiki.setType("portal");
    newWiki.setOwner("markdownWiki");
    wiki = storage.createWiki(newWiki);
  }

  /**
   * A page stores and reads back its source; {@code updatePage} replaces it.
   *
   * @throws Exception when the storage fails
   */
  @Test
  public void testPageSourceRoundTrip() throws Exception {
    Page created = storage.createPage(wiki, wiki.getWikiHome(), markdownPage("mdPage", SOURCE_V1, HTML_V1));
    assertEquals(SOURCE_V1, storage.getPageById(created.getId()).getMarkdownContent());

    created.setMarkdownContent(SOURCE_V2);
    created.setContent(HTML_V2);
    storage.updatePage(created);
    Page read = storage.getPageById(created.getId());
    assertEquals(SOURCE_V2, read.getMarkdownContent());
    assertEquals(HTML_V2, read.getContent());
  }

  /**
   * A rich-text page keeps a null source.
   *
   * @throws Exception when the storage fails
   */
  @Test
  public void testRichTextPageKeepsNullSource() throws Exception {
    Page page = markdownPage("richPage", null, "<p>rich</p>");
    page.setSyntax("xhtml/1.0");
    Page created = storage.createPage(wiki, wiki.getWikiHome(), page);
    assertNull(storage.getPageById(created.getId()).getMarkdownContent());
  }

  /**
   * A draft stores and reads back its source, through create, the draft branch
   * of {@code updatePage}, and {@code updateDraftContent}.
   *
   * @throws Exception when the storage fails
   */
  @Test
  public void testDraftSourceRoundTrip() throws Exception {
    DraftPage draft = new DraftPage();
    draft.setAuthor(USER);
    draft.setName("mdDraft");
    draft.setTitle("Markdown draft");
    draft.setSyntax(MARKDOWN_SYNTAX);
    draft.setContent(HTML_V1);
    draft.setMarkdownContent(SOURCE_V1);
    draft.setNewPage(true);
    draft.setCreatedDate(new Date());
    draft.setUpdatedDate(new Date());
    DraftPage created = storage.createDraftPageForUser(draft, USER);
    assertEquals(SOURCE_V1, storage.getDraftPageById(created.getId()).getMarkdownContent());

    created.setMarkdownContent(SOURCE_V2);
    created.setContent(HTML_V2);
    storage.updatePage(created);
    assertEquals(SOURCE_V2, storage.getDraftPageById(created.getId()).getMarkdownContent());

    storage.updateDraftContent(Long.parseLong(created.getId()), HTML_V1, SOURCE_V1);
    DraftPage read = storage.getDraftPageById(created.getId());
    assertEquals(SOURCE_V1, read.getMarkdownContent());
    assertEquals(HTML_V1, read.getContent());
  }

  /**
   * A version copies the page's source; the version read, the history and the
   * published version of a language all return it.
   *
   * @throws Exception when the storage fails
   */
  @Test
  public void testVersionSourceRoundTrip() throws Exception {
    Page created = storage.createPage(wiki, wiki.getWikiHome(), markdownPage("mdVersioned", SOURCE_V1, HTML_V1));
    PageVersion version = storage.addPageVersion(created, USER);
    assertEquals(SOURCE_V1, storage.getPageVersionById(Long.parseLong(version.getId())).getMarkdownContent());

    created.setLang("fr");
    created.setMarkdownContent(SOURCE_V2);
    created.setContent(HTML_V2);
    storage.addPageVersion(created, USER);
    assertEquals(SOURCE_V2,
                 storage.getPublishedVersionByPageIdAndLang(Long.parseLong(created.getId()), "fr").getMarkdownContent());
    assertEquals(SOURCE_V1,
                 storage.getPublishedVersionByPageIdAndLang(Long.parseLong(created.getId()), null).getMarkdownContent());

    created.setLang(null);
    List<PageHistory> history = storage.getHistoryOfPage(created);
    assertFalse(history.isEmpty());
    assertTrue(history.stream().anyMatch(pageHistory -> SOURCE_V1.equals(pageHistory.getMarkdownContent())));
  }

  /**
   * Restoring a version writes that version's source back to the page, beside
   * its HTML.
   *
   * @throws Exception when the storage fails
   */
  @Test
  public void testRestoreCopiesSource() throws Exception {
    Page created = storage.createPage(wiki, wiki.getWikiHome(), markdownPage("mdRestored", SOURCE_V1, HTML_V1));
    storage.addPageVersion(created, USER);
    created.setMarkdownContent(SOURCE_V2);
    created.setContent(HTML_V2);
    storage.updatePage(created);
    storage.addPageVersion(created, USER);

    storage.restoreVersionOfPage("1", created);
    Page restored = storage.getPageById(created.getId());
    assertEquals(HTML_V1, restored.getContent());
    assertEquals(SOURCE_V1, restored.getMarkdownContent());
  }

  /**
   * The three-argument {@code updatePageContent} writes both columns.
   *
   * @throws Exception when the storage fails
   */
  @Test
  public void testUpdatePageContentWritesSource() throws Exception {
    Page created = storage.createPage(wiki, wiki.getWikiHome(), markdownPage("mdContent", SOURCE_V1, HTML_V1));
    storage.updatePageContent(created, HTML_V2, SOURCE_V2);
    Page read = storage.getPageById(created.getId());
    assertEquals(HTML_V2, read.getContent());
    assertEquals(SOURCE_V2, read.getMarkdownContent());
  }

  /**
   * Builds an unsaved Markdown page of the test wiki.
   *
   * @param name the page name
   * @param source the Markdown source
   * @param html the rendered HTML
   * @return the page
   */
  private Page markdownPage(String name, String source, String html) {
    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName(name);
    page.setTitle(name);
    page.setSyntax(MARKDOWN_SYNTAX);
    page.setContent(html);
    page.setMarkdownContent(source);
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    return page;
  }
}
