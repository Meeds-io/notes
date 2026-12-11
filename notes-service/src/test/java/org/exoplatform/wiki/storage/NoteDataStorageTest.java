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
package org.exoplatform.wiki.storage;

import static org.junit.Assert.assertThrows;

import java.util.*;

import io.meeds.notes.rest.model.NoteReorder;
import org.apache.commons.lang3.StringUtils;
import org.junit.Test;
import org.mockito.Mockito;

import org.exoplatform.container.PortalContainer;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.services.security.MembershipEntry;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.jpa.BaseWikiJPAIntegrationTest;
import org.exoplatform.wiki.jpa.entity.DraftPageEntity;
import org.exoplatform.wiki.jpa.entity.PageEntity;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageHistory;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.WikiPageParams;
import org.exoplatform.wiki.utils.NoteConstants;

public class NoteDataStorageTest extends BaseWikiJPAIntegrationTest {

  private static final String WIKI_OWNER       = "wiki1";

  private static final String WIKI_TYPE_PORTAL = "portal";

  protected NoteDataStorage   storage;

  @Override
  public void setUp() throws Exception {
    super.setUp();

    // Init services
    storage = PortalContainer.getInstance().getComponentInstanceOfType(NoteDataStorage.class);
  }

  @Test
  public void testCreateWiki() throws Exception {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);

    // When
    storage.createWiki(wiki);
    Wiki createdWiki = storage.getWikiByTypeAndOwner(WIKI_TYPE_PORTAL, WIKI_OWNER);
    Page wikiHomePage = createdWiki.getWikiHome();

    // Then
    assertNotNull(createdWiki);
    assertEquals(WIKI_TYPE_PORTAL, createdWiki.getType());
    assertEquals(WIKI_OWNER, createdWiki.getOwner());
    assertNotNull(wikiHomePage);
    assertEquals(NoteConstants.NOTE_HOME_NAME, wikiHomePage.getName());
    assertEquals(NoteConstants.NOTE_HOME_TITLE, wikiHomePage.getTitle());
    assertNotNull(wikiHomePage.getCreatedDate());
    assertNotNull(wikiHomePage.getUpdatedDate());
    assertTrue(StringUtils.isEmpty(wikiHomePage.getContent()));
  }

  /**
   * The recent notes of a notebook are those of its tree: the home note and
   * the notes below it. A parentless page of the same notebook, such as the
   * « Articles » root of a space's news articles (one of which exists as soon
   * as an article is scheduled), is not in the tree, nor are its children and
   * grandchildren, however recent they are. Read on the real engine; the
   * newer articles come first in the date order, so the limit is filled past
   * them. Mutants: the subtree check removed (the articles are returned), the
   * check limited to the first level under the home, the limit counted on the
   * candidates instead of the accepted notes.
   *
   * @throws Exception when the notebook can't be created
   */
  @Test
  public void testGetRecentPagesOfWikiReturnsOnlyTheTreeOfTheHome() throws Exception {
    Wiki wiki = new Wiki();
    wiki.setType("group");
    wiki.setOwner("/spaces/recentstorage");
    wiki = storage.createWiki(wiki);
    long homeId = Long.parseLong(wiki.getWikiHome().getId());
    org.exoplatform.wiki.jpa.entity.WikiEntity wikiEntity = wikiDAO.find(Long.parseLong(wiki.getId()));
    PageEntity home = pageDAO.find(homeId);
    long since = System.currentTimeMillis() + 86_400_000L;
    PageEntity note = pageDAO.create(recentPage(wikiEntity, home, "note", since + 10_000L));
    PageEntity subNote = pageDAO.create(recentPage(wikiEntity, note, "subNote", since + 8_000L));
    PageEntity articles = pageDAO.create(recentPage(wikiEntity, null, "Articles", since + 20_000L));
    PageEntity article = pageDAO.create(recentPage(wikiEntity, articles, "article", since + 30_000L));
    pageDAO.create(recentPage(wikiEntity, article, "articleChild", since + 40_000L));

    List<Page> recent = storage.getRecentPagesOfWiki("group", "/spaces/recentstorage", homeId, new Date(since), 10);

    assertEquals(List.of(String.valueOf(note.getId()), String.valueOf(subNote.getId())),
                 recent.stream().map(Page::getId).toList());
    assertEquals(List.of(String.valueOf(note.getId())),
                 storage.getRecentPagesOfWiki("group", "/spaces/recentstorage", homeId, new Date(since), 1)
                        .stream()
                        .map(Page::getId)
                        .toList());
  }

  /**
   * The batches of the recent notes query are followed to the end: more than
   * one batch of pages outside the tree, all newer than the two notes of the
   * tree, still leaves exactly those two notes, each once, with a limit of 2;
   * and the home note itself, updated after the date, is listed. Mutants: the
   * walk started at the parent so that the home note is not in its own tree,
   * a page returned twice. The loop's own mutants (offset not advanced, short
   * batch not ending it) are killed by {@code NoteDataStorageRecentBatchesTest},
   * since this class runs under the JUnit 3 runner.
   *
   * @throws Exception when the notebook can't be created
   */
  @Test
  public void testGetRecentPagesOfWikiFollowsTheBatchesAndListsTheHome() throws Exception {
    Wiki wiki = new Wiki();
    wiki.setType("group");
    wiki.setOwner("/spaces/recentbatches");
    wiki = storage.createWiki(wiki);
    long homeId = Long.parseLong(wiki.getWikiHome().getId());
    org.exoplatform.wiki.jpa.entity.WikiEntity wikiEntity = wikiDAO.find(Long.parseLong(wiki.getId()));
    PageEntity home = pageDAO.find(homeId);
    long since = System.currentTimeMillis() + 86_400_000L;
    PageEntity noteA = pageDAO.create(recentPage(wikiEntity, home, "noteA", since + 2_000L));
    PageEntity noteB = pageDAO.create(recentPage(wikiEntity, home, "noteB", since + 1_000L));
    PageEntity articles = pageDAO.create(recentPage(wikiEntity, null, "Articles", since + 5_000L));
    for (int i = 0; i < 120; i++) {
      pageDAO.create(recentPage(wikiEntity, i % 2 == 0 ? articles : null, "article" + i, since + 10_000L + i));
    }

    List<Page> recent = storage.getRecentPagesOfWiki("group", "/spaces/recentbatches", homeId, new Date(since), 2);

    assertEquals(List.of(String.valueOf(noteA.getId()), String.valueOf(noteB.getId())),
                 recent.stream().map(Page::getId).toList());

    home.setUpdatedDate(new Date(since + 50_000L));
    pageDAO.update(home);
    List<Page> withHome = storage.getRecentPagesOfWiki("group", "/spaces/recentbatches", homeId, new Date(since), 3);

    assertEquals(List.of(String.valueOf(homeId), String.valueOf(noteA.getId()), String.valueOf(noteB.getId())),
                 withHome.stream().map(Page::getId).toList());
  }

  private PageEntity recentPage(org.exoplatform.wiki.jpa.entity.WikiEntity wiki, PageEntity parent, String name, long updated) {
    PageEntity page = new PageEntity();
    page.setWiki(wiki);
    page.setParentPage(parent);
    page.setName(name);
    page.setTitle(name);
    page.setDeleted(false);
    page.setCreatedDate(new Date(updated));
    page.setUpdatedDate(new Date(updated));
    return page;
  }

  @Test
  public void testParentPageOfPage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page parentPage = new Page();
    parentPage.setWikiId(wiki.getId());
    parentPage.setWikiType(wiki.getType());
    parentPage.setWikiOwner(wiki.getOwner());
    parentPage.setName("page0");
    parentPage.setTitle("Page 0");

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName("page1");
    page.setTitle("Page 1");

    // When
    storage.createPage(wiki, wiki.getWikiHome(), parentPage);
    storage.createPage(wiki, parentPage, page);
    Page pageOfWikiByName = storage.getPageOfWikiByName(WIKI_TYPE_PORTAL, WIKI_OWNER, "page1");

    // Then
    assertEquals(3, pageDAO.findAll().size());
    assertNotNull(pageOfWikiByName);
    assertEquals(WIKI_TYPE_PORTAL, pageOfWikiByName.getWikiType());
    assertEquals(WIKI_OWNER, pageOfWikiByName.getWikiOwner());
    assertEquals("page1", pageOfWikiByName.getName());
    assertEquals("Page 1", pageOfWikiByName.getTitle());
  }

  @Test
  public void testGetAllWikiPages() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner("wikiTest4");
    wiki = storage.createWiki(wiki);

    Page parentPage = new Page();
    parentPage.setWikiId(wiki.getId());
    parentPage.setWikiType(wiki.getType());
    parentPage.setWikiOwner(wiki.getType());
    parentPage.setName("page0");
    parentPage.setTitle("Page 0");

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName("page1");
    page.setTitle("Page 1");

    // When
    storage.createPage(wiki, wiki.getWikiHome(), parentPage);
    storage.createPage(wiki, parentPage, page);

    List<Page> pagesOfWiki = storage.getPagesOfWiki(wiki.getType(), wiki.getOwner());

    assertNotNull(pagesOfWiki);
    assertEquals(3, pagesOfWiki.size());
  }

  @Test
  public void testChildrenPagesOfPage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page parentPage = new Page();
    parentPage.setWikiId(wiki.getId());
    parentPage.setWikiType(wiki.getType());
    parentPage.setWikiOwner(wiki.getOwner());
    parentPage.setName("page0");
    parentPage.setTitle("Page 0");

    Page page1 = new Page();
    page1.setWikiId(wiki.getId());
    page1.setWikiType(wiki.getType());
    page1.setWikiOwner(wiki.getOwner());
    page1.setName("page1");
    page1.setTitle("Page 1");

    Page page2 = new Page();
    page2.setWikiId(wiki.getId());
    page2.setWikiType(wiki.getType());
    page2.setWikiOwner(wiki.getOwner());
    page2.setName("page2");
    page2.setTitle("Page 2");

    // When
    storage.createPage(wiki, wiki.getWikiHome(), parentPage);
    storage.createPage(wiki, parentPage, page1);
    storage.createPage(wiki, parentPage, page2);
    List<Page> childrenPages = storage.getChildrenPageOf(parentPage, true, true);

    // Then
    assertEquals(4, pageDAO.findAll().size());
    assertNotNull(childrenPages);
    assertEquals(2, childrenPages.size());
  }

  @Test
  public void testDeletePage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page1 = new Page();
    page1.setWikiId(wiki.getId());
    page1.setWikiType(wiki.getType());
    page1.setWikiOwner(wiki.getOwner());
    page1.setName("page1");
    page1.setTitle("Page 1");

    // When
    storage.createPage(wiki, wiki.getWikiHome(), page1);
    assertEquals(2, pageDAO.findAll().size());
    storage.deletePage(wiki.getType(), wiki.getOwner(), page1.getName());

    // Then
    assertEquals(1, pageDAO.findAllIds(0, 0).size());

    List<PageEntity> pages = pageDAO.getAllPagesOfWiki(wiki.getType(), wiki.getOwner());
    assertEquals(2, pages.size());

    pages = pageDAO.getPagesOfWiki(wiki.getType(), wiki.getOwner(), false);
    assertEquals(1, pages.size());
    assertEquals(NoteConstants.NOTE_HOME_NAME, pages.get(0).getName());

    pages = pageDAO.getPagesOfWiki(wiki.getType(), wiki.getOwner(), true);
    assertEquals(1, pages.size());
    assertEquals("page1", pages.get(0).getName());
  }

  @Test
  public void testDeletePageTree() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page1 = new Page();
    page1.setWikiId(wiki.getId());
    page1.setWikiType(wiki.getType());
    page1.setWikiOwner(wiki.getOwner());
    page1.setName("page1");
    page1.setTitle("Page 1");

    Page page2 = new Page();
    page2.setWikiId(wiki.getId());
    page2.setWikiType(wiki.getType());
    page2.setWikiOwner(wiki.getOwner());
    page2.setName("page2");
    page2.setTitle("Page 2");

    // When
    storage.createPage(wiki, wiki.getWikiHome(), page1);
    storage.createPage(wiki, page1, page2);
    assertEquals(3, pageDAO.findAll().size());
    storage.deletePage(wiki.getType(), wiki.getOwner(), page1.getName());

    // Then
    assertEquals(1, pageDAO.findAllIds(0, 0).size());
  }

  @Test
  public void testMovePageRefusesItselfAndDescendantsAsDestination() throws Exception {
    Wiki wiki = createWiki("moveTreeWiki");
    Page parent = storage.createPage(wiki, wiki.getWikiHome(), newPage("moveParent"));
    Page child = storage.createPage(wiki, parent, newPage("moveChild"));
    Page grandChild = storage.createPage(wiki, child, newPage("moveGrandChild"));

    for (Page destination : List.of(parent, child, grandChild)) {
      assertThrows(IllegalArgumentException.class,
                   () -> storage.movePage(params(wiki, parent), params(wiki, destination), (type, owner) -> true));
      assertThrows(IllegalArgumentException.class, () -> storage.movePage(params(wiki, parent), params(wiki, destination)));
      NoteReorder reorder = reorder(parent, wiki.getWikiHome(), destination);
      assertThrows(IllegalArgumentException.class, () -> storage.updateNotesPosition(reorder, (type, owner) -> true));
    }
    assertEquals(wiki.getWikiHome().getId(), storage.getPageById(parent.getId()).getParentPageId());
  }

  @Test
  public void testMovePageChecksTheDestinationWikiInTheTransaction() throws Exception {
    Wiki source = createWiki("moveSourceWiki");
    Wiki target = createWiki("moveTargetWiki");
    Page note = storage.createPage(source, source.getWikiHome(), newPage("moveChecked"));
    List<String[]> checked = new ArrayList<>();

    assertThrows(IllegalAccessException.class, () -> storage.movePage(params(source, note),
                                                                      new WikiPageParams(target.getType(),
                                                                                         target.getOwner(),
                                                                                         target.getWikiHome().getName()),
                                                                      (type, owner) -> !target.getOwner().equals(owner)));
    assertEquals(source.getWikiHome().getId(), storage.getPageById(note.getId()).getParentPageId());

    storage.movePage(params(source, note),
                     new WikiPageParams(target.getType(), target.getOwner(), target.getWikiHome().getName()),
                     (type, owner) -> checked.add(new String[] { type, owner }));
    assertEquals(2, checked.size());
    assertEquals(source.getOwner(), checked.get(0)[1]);
    assertEquals(target.getOwner(), checked.get(1)[1]);
    assertEquals(target.getWikiHome().getId(), storage.getPageById(note.getId()).getParentPageId());
  }

  @Test
  public void testUpdateNotesPositionChecksEveryWikiOfTheRequest() throws Exception {
    Wiki own = createWiki("reorderOwnWiki");
    Wiki foreign = createWiki("reorderForeignWiki");
    Page note = storage.createPage(own, own.getWikiHome(), newPage("reorderNote"));
    Page ownSibling = storage.createPage(own, own.getWikiHome(), newPage("reorderOwnSibling"));
    Page foreignNote = storage.createPage(foreign, foreign.getWikiHome(), newPage("reorderForeignNote"));
    java.util.function.BiPredicate<String, String> ownOnly = (type, owner) -> own.getOwner().equals(owner);

    NoteReorder withForeignTarget = reorder(note, own.getWikiHome(), own.getWikiHome());
    withForeignTarget.setTargetOrderedIds(List.of(note.getId(), foreignNote.getId()));
    assertThrows(IllegalAccessException.class, () -> storage.updateNotesPosition(withForeignTarget, ownOnly));

    NoteReorder withForeignSource = reorder(note, own.getWikiHome(), ownSibling);
    withForeignSource.setSourceOrderedIds(List.of(foreignNote.getId()));
    assertThrows(IllegalAccessException.class, () -> storage.updateNotesPosition(withForeignSource, ownOnly));
    assertEquals(own.getWikiHome().getId(), storage.getPageById(note.getId()).getParentPageId());

    NoteReorder ownOnlyIds = reorder(note, own.getWikiHome(), ownSibling);
    ownOnlyIds.setSourceOrderedIds(List.of(ownSibling.getId()));
    storage.updateNotesPosition(ownOnlyIds, ownOnly);
    assertEquals(ownSibling.getId(), storage.getPageById(note.getId()).getParentPageId());
  }

  @Test
  public void testUpdateNotesPositionChecksTheNotebookOfTheMovedNoteOncePerNotebook() throws Exception {
    Wiki own = createWiki("reorderSameBookWiki");
    Page note = storage.createPage(own, own.getWikiHome(), newPage("sameBookNote"));
    Page sibling = storage.createPage(own, own.getWikiHome(), newPage("sameBookSibling"));
    Page other = storage.createPage(own, own.getWikiHome(), newPage("sameBookOther"));

    NoteReorder insideTheNotebook = reorder(note, own.getWikiHome(), own.getWikiHome());
    insideTheNotebook.setSourceParentId(null);
    insideTheNotebook.setTargetOrderedIds(List.of(sibling.getId(), note.getId(), other.getId()));
    assertThrows(IllegalAccessException.class,
                 () -> storage.updateNotesPosition(insideTheNotebook, (type, owner) -> false));

    List<String> checked = new ArrayList<>();
    storage.updateNotesPosition(insideTheNotebook, (type, owner) -> checked.add(owner));
    assertEquals(List.of(own.getOwner()), checked);
  }

  @Test
  public void testUpdateNotesPositionChecksTheNotebookOfTheMovedNoteWithNoIdListNorTargetParent() throws Exception {
    Wiki own = createWiki("reorderBareRequestWiki");
    Page parent = storage.createPage(own, own.getWikiHome(), newPage("bareRequestParent"));
    Page note = storage.createPage(own, parent, newPage("bareRequestNote"));

    NoteReorder bare = reorder(note, parent, parent);
    bare.setTargetParentId(null);
    bare.setTargetOrderedIds(List.of());
    bare.setSourceOrderedIds(null);
    assertThrows(IllegalAccessException.class, () -> storage.updateNotesPosition(bare, (type, owner) -> false));
    assertEquals(parent.getId(), storage.getPageById(note.getId()).getParentPageId());
  }

  private Wiki createWiki(String owner) throws WikiException {
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(owner);
    return storage.createWiki(wiki);
  }

  private Page newPage(String name) {
    Page page = new Page();
    page.setName(name);
    page.setTitle(name);
    return page;
  }

  private WikiPageParams params(Wiki wiki, Page page) {
    return new WikiPageParams(wiki.getType(), wiki.getOwner(), page.getName());
  }

  private NoteReorder reorder(Page note, Page source, Page target) {
    NoteReorder reorder = new NoteReorder();
    reorder.setPageId(note.getId());
    reorder.setWikiType(WIKI_TYPE_PORTAL);
    reorder.setWikiOwner(WIKI_OWNER);
    reorder.setSourceParentId(source.getId());
    reorder.setTargetParentId(target.getId());
    reorder.setTargetOrderedIds(List.of(note.getId()));
    return reorder;
  }

  @Test
  public void testMovePage() throws WikiException {
    // Given
    Wiki wiki1 = new Wiki();
    wiki1.setType(WIKI_TYPE_PORTAL);
    wiki1.setOwner(WIKI_OWNER);
    wiki1 = storage.createWiki(wiki1);
    Wiki wiki2 = new Wiki();
    wiki2.setType(WIKI_TYPE_PORTAL);
    wiki2.setOwner("wiki2");
    wiki2 = storage.createWiki(wiki2);

    Page page1 = new Page();
    page1.setName("page1");
    page1.setTitle("Page 1");
    Page page11 = new Page();
    page11.setName("page11");
    page11.setTitle("Page 11");

    Page page2 = new Page();
    page2.setName("page2");
    page2.setTitle("Page 2");

    // When
    storage.createPage(wiki1, wiki1.getWikiHome(), page1);
    storage.createPage(wiki1, page1, page11);
    storage.createPage(wiki1, wiki1.getWikiHome(), page2);
    assertEquals(5, pageDAO.findAll().size());
    assertEquals(2, storage.getChildrenPageOf(wiki1.getWikiHome(), true, false).size());
    storage.movePage(new WikiPageParams(wiki1.getType(), wiki1.getOwner(), page1.getName()),
                     new WikiPageParams(wiki2.getType(), wiki2.getOwner(), wiki2.getWikiHome().getName()));

    // Then
    assertEquals(5, pageDAO.findAll().size());
    assertEquals(1, storage.getChildrenPageOf(wiki1.getWikiHome(), true, false).size());
    List<Page> wiki2HomeChildrenPages = storage.getChildrenPageOf(wiki2.getWikiHome(), true, false);
    assertEquals(1, wiki2HomeChildrenPages.size());
    Page movedPage1 = wiki2HomeChildrenPages.get(0);
    assertEquals("page1", movedPage1.getName());
    assertEquals("Page 1", movedPage1.getTitle());
    assertEquals(1, storage.getChildrenPageOf(movedPage1, true, false).size());
    Page fetchedPage11 = storage.getPageOfWikiByName(PortalConfig.PORTAL_TYPE, "wiki2", "page11");
    assertNotNull(fetchedPage11);
    assertEquals("page11", fetchedPage11.getName());
  }

  @Test
  public void testUpdatePage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page1 = new Page();
    page1.setWikiId(wiki.getId());
    page1.setWikiType(wiki.getType());
    page1.setWikiOwner(wiki.getOwner());
    page1.setName("page1");
    page1.setTitle("Page 1");

    // When
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page1);
    assertEquals(2, pageDAO.findAll().size());
    createdPage.setTitle("Page 1 updated");
    storage.updatePage(createdPage);

    // Then
    assertEquals(2, pageDAO.findAll().size());
    Page updatedPage = storage.getPageById(createdPage.getId());
    assertNotNull(updatedPage);
    assertEquals("page1", updatedPage.getName());
    assertEquals("Page 1 updated", updatedPage.getTitle());
  }

  @Test
  public void testRenamePage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page1 = new Page();
    page1.setWikiId(wiki.getId());
    page1.setWikiType(wiki.getType());
    page1.setWikiOwner(wiki.getOwner());
    page1.setName("page1");
    page1.setTitle("Page 1");

    // When
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page1);
    assertEquals(2, pageDAO.findAll().size());
    storage.renamePage(wiki.getType(), wiki.getOwner(), page1.getName(), "newName", "New Title");

    // Then
    assertEquals(2, pageDAO.findAll().size());
    Page renamedPage = storage.getPageById(createdPage.getId());
    assertNotNull(renamedPage);
    assertEquals("newName", renamedPage.getName());
    assertEquals("New Title", renamedPage.getTitle());
  }

  @Test
  public void testRelatedPagesOfPage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setName("page0");
    page.setTitle("Page 0");

    Page page1 = new Page();
    page1.setWikiId(wiki.getId());
    page1.setWikiType(wiki.getType());
    page1.setWikiOwner(wiki.getOwner());
    page1.setCreatedDate(new Date());
    page1.setUpdatedDate(new Date());
    page1.setName("page1");
    page1.setTitle("Page 1");

    Page page2 = new Page();
    page2.setWikiId(wiki.getId());
    page2.setWikiType(wiki.getType());
    page2.setWikiOwner(wiki.getOwner());
    page2.setCreatedDate(new Date());
    page2.setUpdatedDate(new Date());
    page2.setName("page2");
    page2.setTitle("Page 2");

    // When
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);
    Page createdPage1 = storage.createPage(wiki, wiki.getWikiHome(), page1);
    assertNotNull(createdPage1);
    Page createdPage2 = storage.createPage(wiki, wiki.getWikiHome(), page2);
    assertNotNull(createdPage2);
    storage.addRelatedPage(createdPage, createdPage1);
    storage.addRelatedPage(createdPage, createdPage2);

    // Then
    assertEquals(4, pageDAO.findAll().size());
    assertNotNull(createdPage);
    assertNotNull(storage.getRelatedPagesOfPage(createdPage));
    assertEquals(2, storage.getRelatedPagesOfPage(createdPage).size());
  }

  @Test
  public void testRemoveRelatedPagesOfPage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setName("page0");
    page.setTitle("Page 0");

    Page page1 = new Page();
    page1.setWikiId(wiki.getId());
    page1.setWikiType(wiki.getType());
    page1.setWikiOwner(wiki.getOwner());
    page1.setCreatedDate(new Date());
    page1.setUpdatedDate(new Date());
    page1.setName("page1");
    page1.setTitle("Page 1");

    Page page2 = new Page();
    page2.setWikiId(wiki.getId());
    page2.setWikiType(wiki.getType());
    page2.setWikiOwner(wiki.getOwner());
    page2.setCreatedDate(new Date());
    page2.setUpdatedDate(new Date());
    page2.setName("page2");
    page2.setTitle("Page 2");

    // When
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);
    assertNotNull(createdPage);
    Page createdPage1 = storage.createPage(wiki, wiki.getWikiHome(), page1);
    assertNotNull(createdPage1);
    Page createdPage2 = storage.createPage(wiki, wiki.getWikiHome(), page2);
    assertNotNull(createdPage2);
    storage.addRelatedPage(createdPage, page1);
    storage.addRelatedPage(createdPage, page2);
    List<Page> relatedPagesBeforeDeletion = storage.getRelatedPagesOfPage(page);
    storage.removeRelatedPage(createdPage, createdPage1);
    List<Page> relatedPagesAfterDeletion = storage.getRelatedPagesOfPage(page);

    // Then
    assertNotNull(relatedPagesBeforeDeletion);
    assertEquals(2, relatedPagesBeforeDeletion.size());
    assertNotNull(relatedPagesAfterDeletion);
    assertEquals(1, relatedPagesAfterDeletion.size());
  }

  @Test
  public void testGetDraftsOfPage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setContent("Content Page 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);

    Calendar calendar = Calendar.getInstance();
    Date now = calendar.getTime();
    calendar.add(Calendar.YEAR, -1);
    Date oneYearAgo = calendar.getTime();

    DraftPage draftPage1 = new DraftPage();
    draftPage1.setAuthor("user1");
    draftPage1.setName("DraftPage1");
    draftPage1.setTitle("DraftPage 1");
    draftPage1.setContent("Content Page 1 Updated");
    draftPage1.setTargetPageId(createdPage.getId());
    draftPage1.setTargetPageRevision("1");
    draftPage1.setUpdatedDate(oneYearAgo);
    draftPage1.setCreatedDate(oneYearAgo);

    DraftPage draftPage2 = new DraftPage();
    draftPage2.setAuthor("user1");
    draftPage2.setName("DraftPage1");
    draftPage2.setTitle("DraftPage 1");
    draftPage2.setContent("Content Page 1 Updated Again");
    draftPage2.setTargetPageId(createdPage.getId());
    draftPage2.setTargetPageRevision("2");
    draftPage2.setUpdatedDate(now);
    draftPage2.setCreatedDate(now);

    // When
    storage.createDraftPageForUser(draftPage1, "user1");
    storage.createDraftPageForUser(draftPage2, "user1");
    List<DraftPage> fetchedDrafts = storage.getDraftsOfPage(Long.valueOf(createdPage.getId()));

    // Then
    assertNotNull(fetchedDrafts);
    assertEquals(2, fetchedDrafts.size());

  }

  @Test
  public void testGetLatestDraftOfPage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setContent("Content Page 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);

    Calendar calendar = Calendar.getInstance();
    Date now = calendar.getTime();
    calendar.add(Calendar.YEAR, -1);
    Date oneYearAgo = calendar.getTime();

    DraftPage draftPage1 = new DraftPage();
    draftPage1.setAuthor("user1");
    draftPage1.setName("DraftPage1");
    draftPage1.setTitle("DraftPage 1");
    draftPage1.setContent("Content Page 1 Updated");
    draftPage1.setTargetPageId(createdPage.getId());
    draftPage1.setTargetPageRevision("1");
    draftPage1.setUpdatedDate(oneYearAgo);
    draftPage1.setCreatedDate(oneYearAgo);

    DraftPage draftPage2 = new DraftPage();
    draftPage2.setAuthor("user1");
    draftPage2.setName("DraftPage1");
    draftPage2.setTitle("DraftPage 1");
    draftPage2.setContent("Content Page 1 Updated Again");
    draftPage2.setTargetPageId(createdPage.getId());
    draftPage2.setTargetPageRevision("2");
    draftPage2.setUpdatedDate(now);
    draftPage2.setCreatedDate(now);

    // When
    storage.createDraftPageForUser(draftPage1, "user1");
    storage.createDraftPageForUser(draftPage2, "user1");
    DraftPage latestDraft = storage.getLatestDraftOfPage(createdPage);

    // Then
    assertNotNull(latestDraft);
    assertEquals(draftPage2.getName(), latestDraft.getName());

  }

  @Test
  public void testDraftPageByNameAndTargetPage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setContent("Content Page 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);

    Calendar calendar = Calendar.getInstance();
    Date now = calendar.getTime();
    calendar.roll(Calendar.YEAR, -1);
    Date oneYearAgo = calendar.getTime();

    DraftPage draftPage1 = new DraftPage();
    draftPage1.setAuthor("user1");
    draftPage1.setName("DraftPage1");
    draftPage1.setTitle("DraftPage 1");
    draftPage1.setContent("Content Page 1 Updated");
    draftPage1.setTargetPageId(createdPage.getId());
    draftPage1.setTargetPageRevision("1");
    draftPage1.setUpdatedDate(oneYearAgo);
    draftPage1.setCreatedDate(oneYearAgo);

    DraftPage draftPage2 = new DraftPage();
    draftPage2.setAuthor("user1");
    draftPage2.setName("DraftPage2");
    draftPage2.setTitle("DraftPage 2");
    draftPage2.setContent("Content Page 2 Updated");
    draftPage2.setTargetPageId(createdPage.getId());
    draftPage2.setTargetPageRevision("1");
    draftPage2.setUpdatedDate(now);
    draftPage2.setCreatedDate(now);

    // When
    storage.createDraftPageForUser(draftPage1, "user1");
    storage.createDraftPageForUser(draftPage2, "user1");
    DraftPage fetchedDraftPage = storage.getDraft(new WikiPageParams(WIKI_TYPE_PORTAL, WIKI_OWNER, "page1"));

    // Then
    assertNotNull(fetchedDraftPage);
    assertEquals("DraftPage2", fetchedDraftPage.getName());
  }

  @Test
  public void testGetExistingOrNewDraftPage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setContent("Content Page 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);
    assertNotNull(createdPage);

    // When
    Page page1 = storage.getExsitedOrNewDraftPageById(WIKI_TYPE_PORTAL, WIKI_OWNER, "page1", "user1");

    // Then
    assertNotNull(page1);
    assertTrue(page1 instanceof DraftPage);
    assertEquals(PortalConfig.USER_TYPE, page1.getWikiType());
    assertEquals("user1", page1.getWikiOwner());
    assertEquals("page1", page1.getName());
  }

  @Test
  public void testDeleteDraftPageByNameAndTargetPage() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setContent("Content Page 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);

    Calendar calendar = Calendar.getInstance();
    Date now = calendar.getTime();
    calendar.roll(Calendar.YEAR, -1);
    Date oneYearAgo = calendar.getTime();

    DraftPage draftPage1 = new DraftPage();
    draftPage1.setAuthor("user1");
    draftPage1.setName("DraftPage1");
    draftPage1.setTitle("DraftPage 1");
    draftPage1.setContent("Content Page 1 User1");
    draftPage1.setTargetPageId(createdPage.getId());
    draftPage1.setTargetPageRevision("1");
    draftPage1.setCreatedDate(oneYearAgo);
    draftPage1.setUpdatedDate(oneYearAgo);

    DraftPage draftPage2 = new DraftPage();
    draftPage2.setAuthor("user2");
    draftPage2.setName("DraftPage2");
    draftPage2.setTitle("DraftPage 2");
    draftPage2.setContent("Content Page 1 User 2");
    draftPage2.setTargetPageId(createdPage.getId());
    draftPage2.setTargetPageRevision("1");
    draftPage2.setCreatedDate(now);
    draftPage2.setUpdatedDate(now);

    // When
    storage.createDraftPageForUser(draftPage1, "user1");
    storage.createDraftPageForUser(draftPage2, "user2");
    storage.deleteDraftOfPage(createdPage);
    DraftPage initialDraftPage = storage.getDraft(new WikiPageParams(WIKI_TYPE_PORTAL, WIKI_OWNER, "page1"));

    // Then
    assertNull(initialDraftPage);
  }

  @Test
  public void testDeleteDraftPageByName() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setContent("Content Page 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);

    Calendar calendar = Calendar.getInstance();
    Date now = calendar.getTime();
    calendar.roll(Calendar.YEAR, -1);
    Date oneYearAgo = calendar.getTime();

    DraftPage draftPage1 = new DraftPage();
    draftPage1.setAuthor("user1");
    draftPage1.setName("DraftPage1");
    draftPage1.setTitle("DraftPage 1");
    draftPage1.setContent("Content Page 1 User1");
    draftPage1.setTargetPageId(createdPage.getId());
    draftPage1.setTargetPageRevision("1");
    draftPage1.setUpdatedDate(oneYearAgo);
    draftPage1.setCreatedDate(oneYearAgo);

    DraftPage draftPage2 = new DraftPage();
    draftPage2.setAuthor("user2");
    draftPage2.setName("DraftPage2");
    draftPage2.setTitle("DraftPage 2");
    draftPage2.setContent("Content Page 1 User 2");
    draftPage2.setTargetPageId(createdPage.getId());
    draftPage2.setTargetPageRevision("1");
    draftPage2.setUpdatedDate(now);
    draftPage2.setCreatedDate(now);

    // When
    storage.createDraftPageForUser(draftPage1, "user1");
    storage.createDraftPageForUser(draftPage2, "user2");
    storage.deleteDraftByName("DraftPage1");

    // Then
    DraftPage initialDraftPage = storage.getDraft(new WikiPageParams(WIKI_TYPE_PORTAL, WIKI_OWNER, "page1"));
    assertNotNull(initialDraftPage);

    // When
    storage.deleteDraftByName("DraftPage2");

    // Then
    initialDraftPage = storage.getDraft(new WikiPageParams(WIKI_TYPE_PORTAL, WIKI_OWNER, "page1"));
    assertNull(initialDraftPage);
  }

  @Test
  public void testPageVersions() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setContent("Content Page 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);
    org.exoplatform.social.core.identity.model.Identity identity =
                                                                 Mockito.mock(org.exoplatform.social.core.identity.model.Identity.class);
    // When
    storage.addPageVersion(createdPage, identity.getId());
    List<PageVersion> pageVersions1 = storage.getVersionsOfPage(createdPage);
    storage.addPageVersion(createdPage, identity.getId());
    List<PageVersion> pageVersions2 = storage.getVersionsOfPage(createdPage);

    // Then
    assertNotNull(pageVersions1);
    assertEquals(1, pageVersions1.size());
    assertEquals("1", pageVersions1.get(0).getName());
    assertNotNull(pageVersions2);
    assertEquals(2, pageVersions2.size());
    assertEquals("2", pageVersions2.get(0).getName());
    assertEquals("1", pageVersions2.get(1).getName());
  }

  @Test
  public void testPageVersionsHistory() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setContent("Content Page 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);
    org.exoplatform.social.core.identity.model.Identity identity =
                                                                 Mockito.mock(org.exoplatform.social.core.identity.model.Identity.class);
    // When
    storage.addPageVersion(createdPage, identity.getId());
    List<PageHistory> pageVersions1 = storage.getHistoryOfPage(createdPage);
    storage.addPageVersion(createdPage, identity.getId());
    List<PageHistory> pageVersions2 = storage.getHistoryOfPage(createdPage);

    // Then
    assertNotNull(pageVersions1);
    assertEquals(1, pageVersions1.size());
    assertEquals("1", Long.toString(pageVersions1.get(0).getVersionNumber()));
    assertNotNull(pageVersions2);
    assertEquals(2, pageVersions2.size());
    assertEquals("1", Long.toString(pageVersions2.get(0).getVersionNumber()));
    assertEquals("2", Long.toString(pageVersions2.get(1).getVersionNumber()));
  }

  @Test
  public void testRestorePageVersions() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName("page1");
    page.setTitle("Page 1");
    page.setContent("Content Page Version 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);
    org.exoplatform.social.core.identity.model.Identity identity =
                                                                 Mockito.mock(org.exoplatform.social.core.identity.model.Identity.class);

    storage.addPageVersion(createdPage, identity.getId());
    createdPage.setContent("Content Page Version 2");
    storage.updatePage(createdPage);
    storage.addPageVersion(createdPage, identity.getId());

    // When
    Page pageBeforeRestore = storage.getPageById(createdPage.getId());
    storage.restoreVersionOfPage("1", createdPage);
    Page pageAfterRestore = storage.getPageById(createdPage.getId());

    // Then
    assertNotNull(pageBeforeRestore);
    assertEquals("Content Page Version 2", pageBeforeRestore.getContent());
    assertNotNull(pageAfterRestore);
    assertEquals("Content Page Version 1", pageAfterRestore.getContent());
  }

  @Test
  public void testPageNames() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setName("page1");
    page.setTitle("Page 1");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);

    // When
    storage.renamePage(wiki.getType(), wiki.getOwner(), createdPage.getName(), "page2", "Page 1");
    storage.renamePage(wiki.getType(), wiki.getOwner(), "page2", "page3", "Page 1");

    // Then
    List<String> previousNames = storage.getPreviousNamesOfPage(createdPage);
    assertNotNull(previousNames);
    assertEquals(2, previousNames.size());
    assertTrue(previousNames.contains("page1"));
    assertTrue(previousNames.contains("page2"));
  }

  @Test
  public void testPageMoves() throws WikiException {
    // Given
    Wiki wiki1 = new Wiki();
    wiki1.setType(WIKI_TYPE_PORTAL);
    wiki1.setOwner(WIKI_OWNER);
    wiki1 = storage.createWiki(wiki1);
    Wiki wiki2 = new Wiki();
    wiki2.setType(WIKI_TYPE_PORTAL);
    wiki2.setOwner("wiki2");
    wiki2 = storage.createWiki(wiki2);

    Page page1 = new Page();
    page1.setName("page1");
    page1.setTitle("Page 1");
    Page createdPage1 = storage.createPage(wiki1, wiki1.getWikiHome(), page1);

    // When
    // rename the page (so we keep the page in the same wiki)
    storage.renamePage(wiki1.getType(), wiki1.getOwner(), createdPage1.getName(), "page2", "Page 1");
    // move the page to another wiki
    storage.movePage(new WikiPageParams(wiki1.getType(), wiki1.getOwner(), "page2"),
                     new WikiPageParams(wiki2.getType(), wiki2.getOwner(), wiki2.getWikiHome().getName()));

    Page relatedPage1 = storage.getRelatedPage(wiki1.getType(), wiki1.getOwner(), "page1");
    Page relatedPage2 = storage.getRelatedPage(wiki1.getType(), wiki1.getOwner(), "page2");
    Page relatedPage3 = storage.getRelatedPage(wiki1.getType(), wiki1.getOwner(), "page3");

    // Then
    assertNotNull(relatedPage1);
    assertEquals(WIKI_TYPE_PORTAL, relatedPage1.getWikiType());
    assertEquals("wiki2", relatedPage1.getWikiOwner());
    assertEquals("page2", relatedPage1.getName());
    assertNotNull(relatedPage2);
    assertEquals(WIKI_TYPE_PORTAL, relatedPage2.getWikiType());
    assertEquals("wiki2", relatedPage2.getWikiOwner());
    assertEquals("page2", relatedPage2.getName());
    assertNull(relatedPage3);
  }

  @Test
  public void testGetWatchers() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page1 = new Page();
    page1.setWikiId(wiki.getId());
    page1.setWikiType(wiki.getType());
    page1.setWikiOwner(wiki.getOwner());
    page1.setName("page1");
    page1.setTitle("Page 1");

    // When
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page1);
    List<String> initialWatchers = storage.getWatchersOfPage(createdPage);
    storage.addWatcherToPage("user1", page1);
    List<String> step1Watchers = storage.getWatchersOfPage(createdPage);
    storage.addWatcherToPage("user2", page1);
    List<String> step2Watchers = storage.getWatchersOfPage(createdPage);
    storage.deleteWatcherOfPage("user1", page1);
    List<String> step3Watchers = storage.getWatchersOfPage(createdPage);

    // Then
    assertNotNull(initialWatchers);
    assertEquals(0, initialWatchers.size());
    assertNotNull(step1Watchers);
    assertEquals(1, step1Watchers.size());
    assertTrue(step1Watchers.contains("user1"));
    assertNotNull(step2Watchers);
    assertEquals(2, step2Watchers.size());
    assertTrue(step2Watchers.contains("user1"));
    assertTrue(step2Watchers.contains("user2"));
    assertEquals(1, step3Watchers.size());
    assertTrue(step3Watchers.contains("user2"));
  }

  public void testDeleteOrphanDraftPagesByParentPage() throws Exception {
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner("root");
    wiki = storage.createWiki(wiki);
    PageEntity homePage = pageDAO.find(Long.valueOf(wiki.getWikiHome().getId()));
    DraftPageEntity draft = new DraftPageEntity();
    draft.setParentPage(homePage);
    draft.setName("orphanDraft");
    draft.setTargetPage(null);
    draft.setCreatedDate(new Date());
    draft.setUpdatedDate(new Date());

    draft = draftPageDAO.create(draft);
    assertNotNull(draft);
    storage.deleteOrphanDraftPagesByParentPage(Long.parseLong(wiki.getWikiHome().getId()));
    restartTransaction();
    assertNull(draftPageDAO.find(draft.getId()));
  }
  
  public void testGetVersionById() throws Exception {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName("testGetVersionById");
    page.setTitle("testGetVersionById");
    page.setContent("content");
    Page createdPage = storage.createPage(wiki, wiki.getWikiHome(), page);
    org.exoplatform.social.core.identity.model.Identity identity =
                                                                 Mockito.mock(org.exoplatform.social.core.identity.model.Identity.class);
    // When
    PageVersion pageVersion = storage.addPageVersion(createdPage, identity.getId());
    assertNotNull(storage.getPageVersionById(Long.parseLong(pageVersion.getId())));
  }

  @Test
  public void testUpdateNotesPosition() throws Exception {
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner(WIKI_OWNER);
    wiki = storage.createWiki(wiki);

    Page homePage = wiki.getWikiHome();

    Page folderA = new Page();
    folderA.setName("folderA");
    folderA.setTitle("Folder A");
    folderA = storage.createPage(wiki, homePage, folderA);

    Page note1 = new Page();
    note1.setName("note1");
    note1.setTitle("Note 1");
    note1 = storage.createPage(wiki, homePage, note1);

    Page note2 = new Page();
    note2.setName("note2");
    note2.setTitle("Note 2");
    note2 = storage.createPage(wiki, homePage, note2);

    assertNotNull(note1.getId());
    assertNotNull(note2.getId());

    NoteReorder sameFolderReorder = new NoteReorder();
    sameFolderReorder.setPageId(note1.getId());
    sameFolderReorder.setWikiType(WIKI_TYPE_PORTAL);
    sameFolderReorder.setWikiOwner(WIKI_OWNER);
    sameFolderReorder.setSourceParentId(homePage.getId());
    sameFolderReorder.setTargetParentId(homePage.getId());
    sameFolderReorder.setTargetOrderedIds(Arrays.asList(note2.getId(), note1.getId()));

    storage.updateNotesPosition(sameFolderReorder, null);

    restartTransaction();

    PageEntity updatedNote1 = pageDAO.find(Long.valueOf(note1.getId()));
    PageEntity updatedNote2 = pageDAO.find(Long.valueOf(note2.getId()));

    assertEquals(Integer.valueOf(2), updatedNote1.getPosition());
    assertEquals(Integer.valueOf(1), updatedNote2.getPosition());
    assertEquals(Long.parseLong(homePage.getId()), updatedNote1.getParentPage().getId());

    NoteReorder crossFolderReorder = new NoteReorder();
    crossFolderReorder.setPageId(note1.getId());
    crossFolderReorder.setWikiType(WIKI_TYPE_PORTAL);
    crossFolderReorder.setWikiOwner(WIKI_OWNER);
    crossFolderReorder.setSourceParentId(homePage.getId());
    crossFolderReorder.setTargetParentId(folderA.getId());

    crossFolderReorder.setTargetOrderedIds(Collections.singletonList(note1.getId()));
    crossFolderReorder.setSourceOrderedIds(Collections.singletonList(note2.getId()));

    storage.updateNotesPosition(crossFolderReorder, null);

    restartTransaction();

    PageEntity movedNote1 = pageDAO.find(Long.valueOf(note1.getId()));
    PageEntity remainingNote2 = pageDAO.find(Long.valueOf(note2.getId()));

    assertNotNull(movedNote1.getParentPage());
    assertEquals(Long.parseLong(folderA.getId()), movedNote1.getParentPage().getId());

    assertEquals(Integer.valueOf(1), movedNote1.getPosition());
    assertEquals(Integer.valueOf(1), remainingNote2.getPosition());

    assertNotNull(movedNote1.getMoves());
    assertFalse(movedNote1.getMoves().isEmpty());
    assertEquals(1, movedNote1.getMoves().size());
    assertEquals(WIKI_OWNER, movedNote1.getMoves().getFirst().getWikiOwner());
    assertEquals(note1.getName(), movedNote1.getMoves().getFirst().getPageName());
  }

  @Test
  public void testCreatePagePosition() throws WikiException {
    // Given
    Wiki wiki = new Wiki();
    wiki.setType(WIKI_TYPE_PORTAL);
    wiki.setOwner("wikiTestPosition");
    wiki = storage.createWiki(wiki);

    Page page1 = new Page();
    page1.setName("page1");
    page1.setTitle("Page 1");

    Page page2 = new Page();
    page2.setName("page2");
    page2.setTitle("Page 2");

    // When
    Page createdPage1 = storage.createPage(wiki, wiki.getWikiHome(), page1);
    Page createdPage2 = storage.createPage(wiki, wiki.getWikiHome(), page2);

    // Then
    assertEquals(Integer.valueOf(1), createdPage1.getPosition());
    assertEquals(Integer.valueOf(2), createdPage2.getPosition());
  }

  protected void startSessionAs(String user, Collection<MembershipEntry> memberships) {
    Identity identity = new Identity(user, memberships);
    ConversationState state = new ConversationState(identity);
    ConversationState.setCurrent(state);
  }
}
