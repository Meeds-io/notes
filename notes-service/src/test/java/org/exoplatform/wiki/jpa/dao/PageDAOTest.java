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
package org.exoplatform.wiki.jpa.dao;

import java.util.Date;
import java.util.List;

import org.junit.Test;

import org.exoplatform.wiki.jpa.BaseWikiJPAIntegrationTest;
import org.exoplatform.wiki.jpa.entity.PageEntity;
import org.exoplatform.wiki.jpa.entity.WikiEntity;

public class PageDAOTest extends BaseWikiJPAIntegrationTest {

  @Test
  public void testGetPageOfWikiByName() {
    WikiEntity wiki = new WikiEntity();
    wiki.setType("portal");
    wiki.setOwner("wiki1");
    wiki = wikiDAO.create(wiki);
    PageEntity parentPage = new PageEntity();
    parentPage.setWiki(wiki);
    parentPage.setName("parentPage1");
    parentPage.setCreatedDate(new Date());
    parentPage.setUpdatedDate(new Date());
    PageEntity page = new PageEntity();
    page.setWiki(wiki);
    page.setParentPage(parentPage);
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setName("page1");
    page.setTitle("Page 1");

    pageDAO.create(parentPage);
    pageDAO.create(page);

    assertEquals(2, pageDAO.findAll().size());

    PageEntity pageOfWikiByName = pageDAO.getPageOfWikiByName("portal", "wiki1", "page1");
    assertNotNull(pageOfWikiByName);
    assertEquals("portal", pageOfWikiByName.getWiki().getType());
    assertEquals("wiki1", pageOfWikiByName.getWiki().getOwner());
    assertEquals("page1", pageOfWikiByName.getName());
    assertEquals("Page 1", pageOfWikiByName.getTitle());
  }

  @Test
  public void testInsert() {
    // Given
    WikiEntity wiki = new WikiEntity();
    wiki.setType("portal");
    wiki.setOwner("wiki1");
    wiki = wikiDAO.create(wiki);

    PageEntity page = new PageEntity();
    page.setWiki(wiki);

    page.setAuthor("author");
    page.setContent("content");
    page.setComment("comment");
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setName("name");
    page.setMinorEdit(true);
    page.setOwner("owner");
    page.setSyntax("syntax");
    page.setTitle("title");
    page.setUrl("url");

    // When
    pageDAO.create(page);
    PageEntity got = pageDAO.find(page.getId());

    // Then
    assertNotNull(got);
    assertEquals("name", got.getName());
  }

  @Test
  public void testDuplicatedWikiOwnerTypeInsert() {
    // Given
    WikiEntity wiki = new WikiEntity();
    wiki.setType("portal");
    wiki.setOwner("wiki1");
    wiki = wikiDAO.create(wiki);

    // When
    try {
      WikiEntity wiki1 = new WikiEntity();
      wiki1.setType("portal");
      wiki1.setOwner("wiki1");
      wiki1 = wikiDAO.create(wiki1);

      // Then
      fail();
    } catch (Exception e) {
    }
  }

  @Test
  public void testCountAllIds() {
    WikiEntity wiki = new WikiEntity();
    wiki.setType("portal");
    wiki.setOwner("wiki1");
    wiki = wikiDAO.create(wiki);
    PageEntity parentPage = new PageEntity();
    parentPage.setWiki(wiki);
    parentPage.setName("parentPage1");
    parentPage.setCreatedDate(new Date());
    parentPage.setUpdatedDate(new Date());
    PageEntity page = new PageEntity();
    page.setWiki(wiki);
    page.setParentPage(parentPage);
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setName("page1");
    page.setTitle("Page 1");

    pageDAO.create(parentPage);
    pageDAO.create(page);

    assertEquals(2, pageDAO.countAllIds().intValue());
  }

  @Test
  public void testFindAllBySyntax() {
    WikiEntity wiki = new WikiEntity();
    wiki.setType("portal");
    wiki.setOwner("wiki1");
    wiki = wikiDAO.create(wiki);
    PageEntity parentPage = new PageEntity();
    parentPage.setWiki(wiki);
    parentPage.setName("parentPage1");
    parentPage.setCreatedDate(new Date());
    parentPage.setUpdatedDate(new Date());
    parentPage.setSyntax("syntax1");
    PageEntity page = new PageEntity();
    page.setWiki(wiki);
    page.setParentPage(parentPage);
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setSyntax("syntax2");

    pageDAO.create(parentPage);
    pageDAO.create(page);
    List<PageEntity> fetchedPages = pageDAO.findAllBySyntax("syntax2", 0, 10);

    assertEquals(1, fetchedPages.size());
    assertEquals("page1", fetchedPages.get(0).getName());
  }

  /**
   * The tree of a notebook, read on the real engine: one row per page that
   * is not deleted, in page id order, with its parent id (null for the
   * Home), name and owner; a deleted page and another notebook's pages are
   * left out, and a group notebook's owner is found with or without its
   * leading slash.
   */
  @Test
  public void testGetPageTreeOfWiki() {
    WikiEntity wiki = new WikiEntity();
    wiki.setType("group");
    wiki.setOwner("/spaces/tree");
    wiki = wikiDAO.create(wiki);
    WikiEntity otherWiki = new WikiEntity();
    otherWiki.setType("group");
    otherWiki.setOwner("/spaces/other");
    otherWiki = wikiDAO.create(otherWiki);
    PageEntity home = pageDAO.create(treePage(wiki, null, "WikiHome", null, false));
    PageEntity child = pageDAO.create(treePage(wiki, home, "child", "john", false));
    pageDAO.create(treePage(wiki, home, "deletedChild", "john", true));
    PageEntity grandChild = pageDAO.create(treePage(wiki, child, "grandChild", "mary", false));
    pageDAO.create(treePage(otherWiki, null, "WikiHome", null, false));

    List<Object[]> tree = pageDAO.getPageTreeOfWiki("group", "spaces/tree");

    assertEquals(3, tree.size());
    assertTreeRow(tree.get(0), home.getId(), null, "WikiHome", null);
    assertTreeRow(tree.get(1), child.getId(), home.getId(), "child", "john");
    assertTreeRow(tree.get(2), grandChild.getId(), child.getId(), "grandChild", "mary");
    assertEquals(3, pageDAO.getPageTreeOfWiki("group", "/spaces/tree").size());
  }

  /**
   * The recent pages of a notebook, read on the real engine through the
   * {@code wikiPage.getRecentPagesOfWiki} query: the pages that are not
   * deleted and were updated or created on or after the date, the date
   * included, the most recently updated first with the page id breaking a
   * tie, cut at the limit; an older page, a deleted one and another
   * notebook's are left out, and a group notebook's owner is found with or
   * without its leading slash. Mutants: the bound made exclusive, the
   * created-date branch dropped, the deleted filter or the notebook join
   * dropped, the order ascending or without the id tie-break, the limit or
   * the offset not applied.
   */
  @Test
  public void testGetRecentPagesOfWiki() {
    WikiEntity wiki = new WikiEntity();
    wiki.setType("group");
    wiki.setOwner("/spaces/recent");
    wiki = wikiDAO.create(wiki);
    WikiEntity otherWiki = new WikiEntity();
    otherWiki.setType("group");
    otherWiki.setOwner("/spaces/elsewhere");
    otherWiki = wikiDAO.create(otherWiki);
    Date since = new Date(1_796_860_800_000L);
    PageEntity home = pageDAO.create(datedPage(wiki, null, "WikiHome", 1_700_000_000_000L, 1_700_000_000_000L, false));
    pageDAO.create(datedPage(wiki, home, "old", 1_700_000_000_000L, 1_796_860_799_999L, false));
    PageEntity exactlySince = pageDAO.create(datedPage(wiki, home, "exact", 1_700_000_000_000L, since.getTime(), false));
    PageEntity updatedLater = pageDAO.create(datedPage(wiki, home, "later", 1_700_000_000_000L, since.getTime() + 5_000L, false));
    PageEntity sameUpdate = pageDAO.create(datedPage(wiki, home, "sameUpdate", 1_700_000_000_000L, since.getTime() + 5_000L, false));
    PageEntity createdRecently = pageDAO.create(datedPage(wiki, home, "created", since.getTime() + 1_000L, 1_700_000_000_000L, false));
    pageDAO.create(datedPage(wiki, home, "deleted", since.getTime(), since.getTime() + 9_000L, true));
    pageDAO.create(datedPage(otherWiki, null, "other", since.getTime(), since.getTime() + 9_000L, false));

    List<PageEntity> recent = pageDAO.getRecentPagesOfWiki("group", "spaces/recent", since, 0, 10);

    assertEquals(List.of(sameUpdate.getId(), updatedLater.getId(), exactlySince.getId(), createdRecently.getId()),
                 recent.stream().map(PageEntity::getId).toList());
    assertEquals(4, pageDAO.getRecentPagesOfWiki("group", "/spaces/recent", since, 0, 10).size());
    assertEquals(List.of(sameUpdate.getId(), updatedLater.getId()),
                 pageDAO.getRecentPagesOfWiki("group", "/spaces/recent", since, 0, 2).stream().map(PageEntity::getId).toList());
    assertEquals(List.of(exactlySince.getId(), createdRecently.getId()),
                 pageDAO.getRecentPagesOfWiki("group", "/spaces/recent", since, 2, 10).stream().map(PageEntity::getId).toList());
    assertTrue(pageDAO.getRecentPagesOfWiki("group", "/spaces/recent", new Date(since.getTime() + 20_000L), 0, 10).isEmpty());
  }

  private PageEntity datedPage(WikiEntity wiki, PageEntity parent, String name, long created, long updated, boolean deleted) {
    PageEntity page = treePage(wiki, parent, name, "john", deleted);
    page.setCreatedDate(new Date(created));
    page.setUpdatedDate(new Date(updated));
    return page;
  }

  private PageEntity treePage(WikiEntity wiki, PageEntity parent, String name, String owner, boolean deleted) {
    PageEntity page = new PageEntity();
    page.setWiki(wiki);
    page.setParentPage(parent);
    page.setName(name);
    page.setTitle(name);
    page.setOwner(owner);
    page.setDeleted(deleted);
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    return page;
  }

  private void assertTreeRow(Object[] row, long id, Long parentId, String name, String owner) {
    assertEquals(id, ((Number) row[0]).longValue());
    assertEquals(parentId, row[1] == null ? null : ((Number) row[1]).longValue());
    assertEquals(name, row[2]);
    assertEquals(owner, row[3]);
  }

}
