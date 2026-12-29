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
package org.exoplatform.wiki.service;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.meeds.notes.rest.model.NoteReorder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.FixMethodOrder;
import org.junit.runners.MethodSorters;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.commons.file.model.FileItem;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.commons.persistence.impl.EntityManagerService;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.portal.mop.page.PageContext;
import org.exoplatform.portal.mop.page.PageKey;
import org.exoplatform.portal.mop.page.PageState;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.services.cache.CacheService;
import org.exoplatform.services.cache.ExoCache;
import org.exoplatform.services.listener.Event;
import org.exoplatform.services.listener.Listener;
import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.services.security.IdentityConstants;
import org.exoplatform.services.security.IdentityRegistry;
import org.exoplatform.services.security.MembershipEntry;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.common.service.HTMLUploadImageProcessor;
import org.exoplatform.social.core.manager.ActivityManager;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.SpaceUtils;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.upload.UploadResource;
import org.exoplatform.upload.UploadService;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.ext.impl.WikiSpaceActivityPublisher;
import org.exoplatform.wiki.jpa.BaseTest;
import org.exoplatform.wiki.jpa.dao.DraftPageDAO;
import org.exoplatform.wiki.jpa.entity.DraftPageEntity;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.NoteToExport;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageHistory;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.PermissionType;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.impl.NoteServiceImpl;
import org.exoplatform.wiki.service.listener.PageWikiListener;
import org.exoplatform.wiki.service.plugin.WikiDraftPageAttachmentPlugin;
import org.exoplatform.wiki.service.plugin.WikiPageAttachmentPlugin;
import org.exoplatform.wiki.storage.NoteDataStorage;
import org.exoplatform.wiki.utils.Utils;

import io.meeds.notes.model.NoteFeaturedImage;
import io.meeds.notes.model.NotePageProperties;
import io.meeds.notes.service.NotePageViewService;
import io.meeds.portal.plugin.AclPlugin;
import io.meeds.social.cms.service.CMSService;
import io.meeds.social.cms.service.CMSServiceImpl;

import lombok.SneakyThrows;

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TestNoteService extends BaseTest {

  private static final Identity USER_IDENTITY = new Identity("mary");

  private static final Identity ROOT_IDENTITY = new Identity("root");

  private static final String   USERS_GROUP   = "/platform/users";

  private static final String   PORTAL_NAME   = "classic";

  private WikiService           wikiService;

  private NoteService           noteService;

  private NotesExportService    notesExportService;

  private IdentityManager       identityManager;

  private FileService           fileService;

  private SpaceService          spaceService;

  public void setUp() throws Exception {
    super.setUp();
    wikiService = getContainer().getComponentInstanceOfType(WikiService.class);
    noteService = getContainer().getComponentInstanceOfType(NoteService.class);
    notesExportService = getContainer().getComponentInstanceOfType(NotesExportService.class);
    identityManager = getContainer().getComponentInstanceOfType(IdentityManager.class);
    fileService = getContainer().getComponentInstanceOfType(FileService.class);
    spaceService = getContainer().getComponentInstanceOfType(SpaceService.class);
    getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    removeWikiPages(noteService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
  }

  @Override
  public void tearDown() throws Exception {
    super.tearDown();
  }

  /**
   * A personal note belongs to no space: a text holding an email address,
   * which matches the mention pattern, is created and then updated with the
   * broadcast both paths use, without the mention notification failing on the
   * missing space.
   */
  public void testPersonalNoteWithAnEmailAddressIsCreatedAndUpdated() throws Exception {
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "john");
    Identity john = new Identity("john");
    Page note = new Page("personalNoteWithEmail", "Personal note with an email");
    note.setContent("Write to john.doe@example.com");

    Page createdNote = noteService.createNote(wiki, "Home", note, john);
    assertNotNull(createdNote);

    createdNote.setContent("Write to jane.doe@example.com");
    noteService.updateNote(createdNote, PageUpdateType.EDIT_PAGE_CONTENT, john);

    assertEquals("Write to jane.doe@example.com", noteService.getNoteById(createdNote.getId()).getContent());
  }

  public void testGetGroupPageById() throws WikiException, IllegalAccessException {
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, USERS_GROUP);
    Identity root = ROOT_IDENTITY;

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.GROUP_TYPE, USERS_GROUP, "Home"));

    Page notePage = noteService.createNote(wiki, "Home", new Page("testGetGroupPageById-101", "testGetGroupPageById-101"), root);

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.GROUP_TYPE, USERS_GROUP, notePage.getName()));
    assertNull(noteService.getNoteOfNoteBookByName(PortalConfig.GROUP_TYPE, "unknown", "Home"));
  }

  public void testGetUserPageById() throws WikiException, IllegalAccessException {
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "john");
    Identity john = new Identity("john");
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "john", "Home"));

    Page notePage = noteService.createNote(wiki, "Home", new Page("testGetUserPageById-101", "testGetUserPageById-101"), john);

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "john", notePage.getName()));
    assertNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "unknown", "Home"));
  }

  public void testCreatePageAndSubNote() throws WikiException, IllegalAccessException {
    Wiki wiki = new Wiki(PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Identity root = ROOT_IDENTITY;
    Page parentNotePage = noteService.createNote(wiki, "Home", new Page("parentPage_", "parentPage_"), root);
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, parentNotePage.getName(), root));
    Page childNotePage = noteService.createNote(wiki, parentNotePage.getName(), new Page("childPage_", "childPage_"), root);
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, childNotePage.getName(), root));
  }

  public void testGetBreadcumb() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page breadcrumb1NotPage = noteService.createNote(portalWiki, "Home", new Page("Breadcrumb1_", "Breadcrumb1_"), root);
    Page breadcrumb2NotPage = noteService.createNote(portalWiki,
                                                     breadcrumb1NotPage.getName(),
                                                     new Page("Breadcrumb2_", "Breadcrumb2_"),
                                                     root);
    Page breadcrumb3NotPage = noteService.createNote(portalWiki,
                                                     breadcrumb2NotPage.getName(),
                                                     new Page("Breadcrumb3_", "Breadcrumb3_"),
                                                     root);
    List<BreadcrumbData> breadCumbs = noteService.getBreadCrumb(PortalConfig.PORTAL_TYPE,
                                                                PORTAL_NAME,
                                                                breadcrumb3NotPage.getName(),
                                                                false);
    assertEquals(4, breadCumbs.size());
    assertEquals("Home", breadCumbs.get(0).getId());
    assertEquals(breadcrumb1NotPage.getName(), breadCumbs.get(1).getId());
    assertEquals(breadcrumb2NotPage.getName(), breadCumbs.get(2).getId());
    assertEquals(breadcrumb3NotPage.getName(), breadCumbs.get(3).getId());
  }

  public void testGetBreadcumbWithLanguage() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note1 = noteService.createNote(portalWiki, "Home", new Page("Breadcumb1", "Breadcumb1"), root);
    Page note2 = noteService.createNote(portalWiki, note1.getName(), new Page("Breadcumb2", "Breadcumb2"), root);
    Page note3 = noteService.createNote(portalWiki, note2.getName(), new Page("Breadcumb3", "Breadcumb3"), root);

    note1.setLang("fr");
    note1.setTitle("Breadcumb1_fr");
    noteService.createVersionOfNote(note1, "root");
    note2.setLang("fr");
    note2.setTitle("Breadcumb2_fr");
    noteService.createVersionOfNote(note2, "root");
    note3.setLang("fr");
    note3.setTitle("Breadcumb3_fr");
    noteService.createVersionOfNote(note3, "root");
    List<BreadcrumbData> breadCumbs = noteService.getBreadCrumb(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note3.getName(), false);
    assertEquals(4, breadCumbs.size());
    assertEquals("Home", breadCumbs.get(0).getId());
    assertEquals("Breadcumb1", breadCumbs.get(1).getTitle());
    assertEquals("Breadcumb2", breadCumbs.get(2).getTitle());
    assertEquals("Breadcumb3", breadCumbs.get(3).getTitle());
    breadCumbs = noteService.getBreadCrumb(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note3.getName(), "fr", root, false);
    assertEquals(4, breadCumbs.size());
    assertEquals("Home", breadCumbs.get(0).getId());
    assertEquals("Breadcumb1_fr", breadCumbs.get(1).getTitle());
    assertEquals("Breadcumb2_fr", breadCumbs.get(2).getTitle());
    assertEquals("Breadcumb3_fr", breadCumbs.get(3).getTitle());
  }

  public void testMoveNote() throws WikiException, IllegalAccessException {
    // moving page in same space
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page oldParentNotePage = noteService.createNote(portalWiki, "Home", new Page("oldParent_", "oldParent_"), root);
    Page childNotePage = noteService.createNote(portalWiki, oldParentNotePage.getName(), new Page("child_", "child_"), root);
    Page newsParentNotPage = noteService.createNote(portalWiki, "Home", new Page("newParent_", "newParent_"), root);

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, oldParentNotePage.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, childNotePage.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, newsParentNotPage.getName()));

    WikiPageParams currentLocationParams = new WikiPageParams();
    WikiPageParams newLocationParams = new WikiPageParams();
    currentLocationParams.setPageName(childNotePage.getName());
    currentLocationParams.setType(PortalConfig.PORTAL_TYPE);
    currentLocationParams.setOwner(PORTAL_NAME);
    newLocationParams.setPageName(newsParentNotPage.getName());
    newLocationParams.setType(PortalConfig.PORTAL_TYPE);
    newLocationParams.setOwner(PORTAL_NAME);

    assertTrue(noteService.moveNote(currentLocationParams, newLocationParams, root));

    // moving page from different spaces
    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    Page acmeNotePage = noteService.createNote(userWiki, "Home", new Page("acmePage_", "acmePage_"), root);
    Page classicNotePage = noteService.createNote(portalWiki, "Home", new Page("classicPage_", "classicPage_"), root);

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", acmeNotePage.getName(), root));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, classicNotePage.getName(), root));

    currentLocationParams.setPageName(acmeNotePage.getName());
    currentLocationParams.setType(PortalConfig.USER_TYPE);
    currentLocationParams.setOwner("root");
    newLocationParams.setPageName(classicNotePage.getName());
    newLocationParams.setType(PortalConfig.PORTAL_TYPE);
    newLocationParams.setOwner(PORTAL_NAME);
    assertTrue(noteService.moveNote(currentLocationParams, newLocationParams, root));

    // moving a page to another read-only page
    Wiki demoWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    Page toMovedNotePage = noteService.createNote(demoWiki, "Home", new Page("toMovedPage_", "toMovedPage_"), root);
    Page privateNotePage = noteService.createNote(userWiki, "Home", new Page("privatePage_", "privatePage_"), root);

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", toMovedNotePage.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", privateNotePage.getName()));

    currentLocationParams.setPageName(toMovedNotePage.getName());
    currentLocationParams.setType(PortalConfig.PORTAL_TYPE);
    currentLocationParams.setOwner("root");
    newLocationParams.setPageName(privateNotePage.getName());
    newLocationParams.setType(PortalConfig.USER_TYPE);
    newLocationParams.setOwner("root");
  }

  public void testDeleteNote() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page notePage1 = noteService.createNote(portalWiki, "Home", new Page("deletePage_", "deletePage_"), root);
    assertTrue(noteService.deleteNote(PortalConfig.PORTAL_TYPE, PORTAL_NAME, notePage1.getName()));
    // wait(10) ;
    Page notePage2 = noteService.createNote(portalWiki, "Home", new Page("deletePage_", "deletePage_"), root);
    assertTrue(noteService.deleteNote(PortalConfig.PORTAL_TYPE, PORTAL_NAME, notePage2.getName()));
    assertNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, notePage2.getName()));
    assertFalse(noteService.deleteNote(PortalConfig.PORTAL_TYPE, PORTAL_NAME, "Home"));
  }

  public void testRenameNote() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page currentNotePage = noteService.createNote(portalWiki, "Home", new Page("currentPage_", "currentPage_"), root);
    assertTrue(noteService.renameNote(PortalConfig.PORTAL_TYPE,
                                      PORTAL_NAME,
                                      currentNotePage.getName(),
                                      "renamedPage_",
                                      "renamedPage_"));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, "renamedPage_"));
  }

  public void testRenamePageToExistingNote() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page currentNotePage = noteService.createNote(portalWiki, "Home", new Page("currentPage_", "currentPage_"), root);
    Page currentNotePage2 = noteService.createNote(portalWiki, "Home", new Page("currentPage2_", "currentPage2_"), root);
    try {
      noteService.renameNote(PortalConfig.PORTAL_TYPE,
                             PORTAL_NAME,
                             currentNotePage.getName(),
                             currentNotePage2.getName(),
                             "renamedPage2_");
      fail("Renaming page currentPage to the existing page " + currentNotePage2.getName() + " should throw an exception");
    } catch (WikiException e) {
      assertEquals("Note portal:classic:" + currentNotePage2.getName() + " already exists, cannot rename it.", e.getMessage());
    }
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, currentNotePage.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, currentNotePage2.getName()));
  }

  public void testHasPermisionOnSystemPage() throws Exception {
    NoteDataStorage storage = getContainer().getComponentInstanceOfType(NoteDataStorage.class);

    Wiki wiki = new Wiki();
    wiki.setType("portal");
    wiki.setOwner("testHasPermisionOnSystemPage");
    wiki = storage.createWiki(wiki);
    getContainer().getComponentInstanceOfType(CMSService.class)
                  .saveSettingName(NotePageViewService.CMS_CONTENT_TYPE,
                                   "page1",
                                   "portal::testHasPermisionOnSystemPage::sitePage",
                                   0L,
                                   1L);

    IdentityRegistry identityRegistry = getContainer().getComponentInstanceOfType(IdentityRegistry.class);

    Identity adminAclIdentity = new Identity("admin",
                                             Arrays.asList(
                                                           new MembershipEntry(USERS_GROUP, "*"),
                                                           new MembershipEntry("/platform/administrators", "*")));
    identityRegistry.register(adminAclIdentity);

    Identity userAclIdentity = new Identity("user",
                                            Arrays.asList(
                                                          new MembershipEntry(USERS_GROUP, "*")));
    identityRegistry.register(userAclIdentity);

    Page noPermissionPage = new Page();
    noPermissionPage.setWikiId(wiki.getId());
    noPermissionPage.setWikiType(wiki.getType());
    noPermissionPage.setWikiOwner(wiki.getOwner());
    noPermissionPage.setName("page1");
    noPermissionPage.setTitle("Page 1");
    noPermissionPage = storage.createPage(wiki, wiki.getWikiHome(), noPermissionPage);

    Page systemPermissionPage = new Page();
    systemPermissionPage.setWikiId(wiki.getId());
    systemPermissionPage.setWikiType(wiki.getType());
    systemPermissionPage.setWikiOwner(wiki.getOwner());
    systemPermissionPage.setName("page1");
    systemPermissionPage.setTitle("Page 1");
    systemPermissionPage.setOwner(IdentityConstants.SYSTEM);
    Page storedSystemPermissionPage = storage.createPage(wiki, wiki.getWikiHome(), systemPermissionPage);

    assertTrue(noteService.hasPermissionOnPage(noPermissionPage, PermissionType.VIEWPAGE, adminAclIdentity));
    assertFalse(noteService.hasPermissionOnPage(storedSystemPermissionPage, PermissionType.VIEWPAGE, adminAclIdentity));

    assertNotNull(noteService.getNoteById(storedSystemPermissionPage.getId(), adminAclIdentity));
    assertThrows(IllegalAccessException.class,
                 () -> noteService.getNoteById(storedSystemPermissionPage.getId(), userAclIdentity));
  }

  /**
   * The bulk check answers, note by note, as canViewNote does on the stored
   * note, for each kind of notebook, and reads the ids beyond its first chunk. A
   * deleted note is never answered.
   */
  public void testGetViewableNoteIdsAgreesWithCanViewNote() throws Exception {
    NoteDataStorage storage = getContainer().getComponentInstanceOfType(NoteDataStorage.class);
    IdentityRegistry identityRegistry = getContainer().getComponentInstanceOfType(IdentityRegistry.class);
    identityRegistry.register(new Identity("admin",
                                           Arrays.asList(new MembershipEntry(USERS_GROUP, "*"),
                                                         new MembershipEntry("/platform/administrators", "*"))));

    Space openSpace = createCoverSpace("viewableOpenSpace", "root");
    Page openSpaceNote = createViewableTestNote(getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, openSpace.getGroupId()),
                                                "viewableSpaceNote",
                                                ROOT_IDENTITY);
    Space otherSpace = createCoverSpace("viewableOtherSpace", "john");
    Page otherSpaceNote = createViewableTestNote(getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, otherSpace.getGroupId()),
                                                 "viewableOtherSpaceNote",
                                                 new Identity("john"));
    Page siteNote = createViewableTestNote(getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME),
                                           "viewableSiteNote",
                                           ROOT_IDENTITY);
    Page userNote = createViewableTestNote(getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "john"),
                                           "viewableUserNote",
                                           new Identity("john"));
    Page deletedNote = createViewableTestNote(getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, openSpace.getGroupId()),
                                              "viewableDeletedNote",
                                              ROOT_IDENTITY);
    noteService.deleteNote(deletedNote.getId());
    assertTrue(noteService.getNoteById(deletedNote.getId()).isDeleted());

    Wiki cmsWiki = new Wiki();
    cmsWiki.setType("portal");
    cmsWiki.setOwner("testGetViewableNoteIds");
    cmsWiki = storage.createWiki(cmsWiki);
    getContainer().getComponentInstanceOfType(CMSService.class)
                  .saveSettingName(NotePageViewService.CMS_CONTENT_TYPE,
                                   "viewableCmsPage",
                                   "portal::testGetViewableNoteIds::sitePage",
                                   0L,
                                   1L);
    Page cmsNote = createViewableTestPage(storage, cmsWiki, "viewableCmsPage", IdentityConstants.SYSTEM);
    // Named like the page content but owned by a user: the notebook rules apply
    Page ownedNote = createViewableTestPage(storage, cmsWiki, "viewableCmsPage", "mary");

    Wiki termsWiki = getOrCreateWiki(wikiService, "terms", IdentityConstants.SYSTEM);
    Page termsNote = createViewableTestPage(storage, termsWiki, "termsAndConditions", IdentityConstants.SYSTEM);

    List<Page> notes = Arrays.asList(openSpaceNote,
                                     otherSpaceNote,
                                     siteNote,
                                     userNote,
                                     cmsNote,
                                     ownedNote,
                                     termsNote,
                                     deletedNote);
    List<Long> noteIds = new ArrayList<>();
    for (long unknownId = 1; unknownId <= 600; unknownId++) {
      noteIds.add(1_000_000L + unknownId);
    }
    notes.forEach(note -> noteIds.add(Long.parseLong(note.getId())));

    for (String username : Arrays.asList("root", "mary", "john", "admin", IdentityConstants.ANONIM)) {
      Set<Long> viewableIds = noteService.getViewableNoteIds(noteIds, username);
      Set<Long> expectedIds = notes.stream()
                                   .filter(note -> !note.getId().equals(deletedNote.getId()))
                                   .map(note -> noteService.getNoteById(note.getId()))
                                   .filter(note -> canViewStoredNote(note, username))
                                   .map(note -> Long.parseLong(note.getId()))
                                   .collect(Collectors.toSet());
      assertEquals(username, expectedIds, viewableIds);
    }
    assertTrue(noteService.getViewableNoteIds(noteIds, "john").contains(Long.parseLong(userNote.getId())));
    assertFalse(noteService.getViewableNoteIds(noteIds, "mary").contains(Long.parseLong(userNote.getId())));
    assertFalse(noteService.getViewableNoteIds(noteIds, "mary").contains(Long.parseLong(otherSpaceNote.getId())));
    assertTrue(noteService.getViewableNoteIds(noteIds, "admin").contains(Long.parseLong(cmsNote.getId())));
    assertFalse(noteService.getViewableNoteIds(noteIds, "admin").contains(Long.parseLong(ownedNote.getId())));
    assertTrue(noteService.getViewableNoteIds(noteIds, IdentityConstants.ANONIM).contains(Long.parseLong(termsNote.getId())));
    assertTrue(noteService.getViewableNoteIds(Collections.emptyList(), "root").isEmpty());
  }

  /**
   * A note whose view right check fails is not answered and does not fail the
   * others. The failure is injected.
   */
  public void testGetViewableNoteIdsSkipsANoteWhoseRightCannotBeChecked() throws Exception {
    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "john");
    Page viewableNote = createViewableTestNote(userWiki, "viewableNextToBroken", new Identity("john"));
    Page brokenNote = createViewableTestNote(userWiki, "viewableBroken", new Identity("john"));
    NoteServiceImpl failingNoteService = spy((NoteServiceImpl) noteService);
    doAnswer(invocation -> {
      Page page = invocation.getArgument(0);
      if (brokenNote.getId().equals(page.getId())) {
        throw new IllegalStateException("The right of this note cannot be checked");
      }
      return invocation.callRealMethod();
    }).when(failingNoteService).canViewNote(nullable(Page.class), anyString());

    assertEquals(Collections.singleton(Long.parseLong(viewableNote.getId())),
                 failingNoteService.getViewableNoteIds(Arrays.asList(Long.parseLong(brokenNote.getId()),
                                                                     Long.parseLong(viewableNote.getId())),
                                                       "john"));
  }

  /**
   * The notes whose view right check fails make one warning per call, with their
   * number and the first failure. The failures are injected.
   */
  public void testGetViewableNoteIdsWarnsOnceForTheNotesItCannotCheck() throws Exception {
    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "john");
    Page viewableNote = createViewableTestNote(userWiki, "viewableNextToTwoBroken", new Identity("john"));
    Page firstBrokenNote = createViewableTestNote(userWiki, "viewableBrokenOne", new Identity("john"));
    Page secondBrokenNote = createViewableTestNote(userWiki, "viewableBrokenTwo", new Identity("john"));
    Set<String> brokenNoteIds = Set.of(firstBrokenNote.getId(), secondBrokenNote.getId());
    AtomicInteger failures = new AtomicInteger();
    NoteServiceImpl failingNoteService = spy((NoteServiceImpl) noteService);
    doAnswer(invocation -> {
      Page page = invocation.getArgument(0);
      if (brokenNoteIds.contains(page.getId())) {
        throw new IllegalStateException("Failure " + failures.incrementAndGet());
      }
      return invocation.callRealMethod();
    }).when(failingNoteService).canViewNote(nullable(Page.class), anyString());
    Set<Long> expectedIds = Collections.singleton(Long.parseLong(viewableNote.getId()));

    Logger logger = (Logger) LoggerFactory.getLogger(NoteServiceImpl.class);
    ListAppender<ILoggingEvent> logs = new ListAppender<>();
    logs.start();
    logger.addAppender(logs);
    try {
      assertEquals(expectedIds, failingNoteService.getViewableNoteIds(expectedIds, "john"));
      assertTrue(logs.list.stream().noneMatch(event -> event.getLevel() == Level.WARN));

      assertEquals(expectedIds,
                   failingNoteService.getViewableNoteIds(Arrays.asList(Long.parseLong(firstBrokenNote.getId()),
                                                                       Long.parseLong(viewableNote.getId()),
                                                                       Long.parseLong(secondBrokenNote.getId())),
                                                         "john"));
    } finally {
      logger.detachAppender(logs);
    }
    List<ILoggingEvent> warnings = logs.list.stream().filter(event -> event.getLevel() == Level.WARN).toList();
    assertEquals(1, warnings.size());
    assertTrue(warnings.get(0).getFormattedMessage(), warnings.get(0).getFormattedMessage().contains("on 2 note(s)"));
    assertEquals("Failure 1", warnings.get(0).getThrowableProxy().getMessage());
  }

  private boolean canViewStoredNote(Page note, String username) {
    try {
      return noteService.canViewNote(note, username);
    } catch (RuntimeException e) {
      return false;
    }
  }

  private Page createViewableTestNote(Wiki wiki, String name, Identity author) throws Exception {
    return noteService.createNote(wiki, "Home", new Page(name, name), author);
  }

  private Page createViewableTestPage(NoteDataStorage storage, Wiki wiki, String name, String owner) throws Exception {
    Page page = new Page();
    page.setWikiId(wiki.getId());
    page.setWikiType(wiki.getType());
    page.setWikiOwner(wiki.getOwner());
    page.setName(name);
    page.setTitle(name);
    page.setOwner(owner);
    return storage.createPage(wiki, wiki.getWikiHome(), page);
  }

  public void testUpdateNote() throws WikiException, IllegalAccessException, Exception {
    Identity root = ROOT_IDENTITY;
    // Get Home
    getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME).getWikiHome();

    // Create a wiki page for test
    Page page = new Page("new page_", "new page_");
    page.setContent("Page content");
    page = noteService.createNote(new Wiki(PortalConfig.PORTAL_TYPE, PORTAL_NAME), "Home", page, root);
    assertNotNull(page);
    assertEquals("Page content", page.getContent());
    assertEquals("new page_", page.getTitle());

    // update content of page
    page.setContent("Page content updated_");
    DraftPage draftPage = new DraftPage();
    draftPage.setContent("test");
    draftPage.setTitle("test");
    noteService.createDraftForExistPage(draftPage, page, "", new Date().getTime(), "root");
    noteService.updateNote(page, PageUpdateType.EDIT_PAGE_CONTENT, root);
    assertNotNull(page);
    assertEquals("Page content updated_", page.getContent());

    // update title of page
    page.setTitle("new page updated_");
    noteService.updateNote(page, PageUpdateType.EDIT_PAGE_CONTENT, root);
    assertNotNull(page);
    assertEquals("new page updated_", page.getTitle());
  }

  public void testDraftPage() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;

    // Test create draft for new page
    DraftPage draftOfNewPage = new DraftPage();
    draftOfNewPage.setTitle("Draft page");
    draftOfNewPage.setContent("Draft page content");
    long now = new Date().getTime();
    draftOfNewPage = noteService.createDraftForNewPage(new DraftPage(), now, getIdentityId(ROOT_IDENTITY.getUserId()));
    assertNotNull(draftOfNewPage);
    String draftNameForNewPage = draftOfNewPage.getName();
    assertTrue(draftOfNewPage.isNewPage());
    assertTrue(draftOfNewPage.isDraftPage());
    assertEquals("Untitled_" + getDraftNameSuffix(now), draftNameForNewPage);

    // Create a wiki page for test
    String pageName = "new page 10";
    Page targetPage = new Page(pageName, pageName);
    targetPage.setContent("Page content");
    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    targetPage = noteService.createNote(userWiki, "Home", new Page("TestPage", "TestPage"), root);

    // Test create draft for existing page
    DraftPage draftPageTosave = new DraftPage();
    String draftTitle = targetPage.getTitle() + "_draft";
    String draftContent = targetPage.getContent() + "_draft";
    draftPageTosave.setTitle(draftTitle);
    draftPageTosave.setContent(draftContent);
    String draftName = targetPage.getName() + "_" + getDraftNameSuffix(now);
    DraftPage draftOfExistingPage = noteService.createDraftForExistPage(draftPageTosave, targetPage, null, now, root.getUserId());
    assertNotNull(draftOfExistingPage);
    assertFalse(draftOfExistingPage.isNewPage());
    assertEquals(draftOfExistingPage.getName(), draftName);
    assertEquals(targetPage.getId(), draftOfExistingPage.getTargetPageId());
    assertEquals("1", draftOfExistingPage.getTargetPageRevision());

    // Test Update draft page
    draftOfNewPage.setTitle("Draft page updated");
    draftOfNewPage.setContent("Draft page content updated");
    DraftPage updatedDraftOfNewPage = noteService.updateDraftForNewPage(draftOfNewPage,
                                                                        now,
                                                                        getIdentityId(ROOT_IDENTITY.getUserId()));
    assertNotNull(updatedDraftOfNewPage);
    assertEquals(updatedDraftOfNewPage.getTitle(), draftOfNewPage.getTitle());
    assertEquals(updatedDraftOfNewPage.getContent(), draftOfNewPage.getContent());
    assertTrue(updatedDraftOfNewPage.isNewPage());
    assertTrue(updatedDraftOfNewPage.isDraftPage());

    // Test Update draft of existing page
    draftOfExistingPage.setTitle("Draft of page");
    draftOfExistingPage.setContent("Draft of page updated");
    DraftPage updatedDraftOfExistingPage = noteService.updateDraftForExistPage(draftOfExistingPage,
                                                                               targetPage,
                                                                               null,
                                                                               now,
                                                                               root.getUserId());
    assertNotNull(updatedDraftOfExistingPage);
    assertEquals(updatedDraftOfExistingPage.getTitle(), draftOfExistingPage.getTitle());
    assertEquals(updatedDraftOfExistingPage.getContent(), draftOfExistingPage.getContent());
    assertFalse(updatedDraftOfExistingPage.isNewPage());
    assertTrue(updatedDraftOfExistingPage.isDraftPage());

  }

  private String getDraftNameSuffix(long clientTime) {
    return new SimpleDateFormat("yyyyMMddHHmmssSSS").format(new Date(clientTime));
  }

  public void testGEtNoteById() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note1 = noteService.createNote(portalWiki, "Home", new Page("exported1", "exported1"), root);

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note1.getName()));

    Page note = noteService.getNoteById(note1.getId(), root, "");

    assertNotNull(note);
    assertEquals(note.getName(), note1.getName());

    assertFalse(note.isDeleted());

    noteService.deleteNote(note.getWikiType(), note.getWikiOwner(), note.getName());
    Page deletedNote = noteService.getNoteById(note1.getId(), root, "");

    assertNotNull(deletedNote);
    assertTrue(deletedNote.isDeleted());
  }

  public void testGetNoteByIdAndLang() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note1 = noteService.createNote(portalWiki, "Home", new Page("testPage", "testPage"), root);
    note1.setLang("en");
    noteService.createVersionOfNote(note1, "root");

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note1.getName()));

    Page note = noteService.getNoteByIdAndLang(Long.valueOf(note1.getId()), root, "", "en");

    assertNotNull(note);
    assertEquals(note.getName(), note1.getName());

    assertFalse(note.isDeleted());

    noteService.deleteNote(note.getWikiType(), note.getWikiOwner(), note.getName());
    Page deletedNote = noteService.getNoteById(note1.getId(), root, "");

    assertNotNull(deletedNote);
    assertTrue(deletedNote.isDeleted());
  }

  public void testGetPageAvailableTranslationLanguages() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("testLang", "testLang"), root);
    note.setLang("ar");
    noteService.createVersionOfNote(note, "root");
    noteService.createVersionOfNote(note, "root");
    note.setLang("en");
    noteService.createVersionOfNote(note, "root");
    note.setLang("fr");
    noteService.createVersionOfNote(note, "root");

    List<String> langs = noteService.getPageAvailableTranslationLanguages(Long.valueOf(note.getId()), false);

    assertNotNull(langs);
    assertEquals(3, langs.size());
  }

  public void testGetPageAvailableTranslationLanguagesForIdentity() throws Exception {
    IdentityRegistry identityRegistry = getContainer().getComponentInstanceOfType(IdentityRegistry.class);
    Identity adminIdentity = new Identity("admin",
                                          Arrays.asList(new MembershipEntry(USERS_GROUP, "*"),
                                                        new MembershipEntry("/platform/administrators", "*")));
    identityRegistry.register(adminIdentity);
    Identity userIdentity = new Identity("user", Arrays.asList(new MembershipEntry(USERS_GROUP, "*")));
    identityRegistry.register(userIdentity);

    NoteDataStorage storage = getContainer().getComponentInstanceOfType(NoteDataStorage.class);
    Wiki wiki = new Wiki();
    wiki.setType("portal");
    wiki.setOwner("testTranslationLanguagesOfNote");
    wiki = storage.createWiki(wiki);

    Page hiddenNote = new Page();
    hiddenNote.setWikiId(wiki.getId());
    hiddenNote.setWikiType(wiki.getType());
    hiddenNote.setWikiOwner(wiki.getOwner());
    hiddenNote.setName("hiddenNote");
    hiddenNote.setTitle("Hidden note");
    hiddenNote.setOwner(IdentityConstants.SYSTEM);
    hiddenNote = storage.createPage(wiki, wiki.getWikiHome(), hiddenNote);
    Long hiddenNoteId = Long.valueOf(hiddenNote.getId());

    Page viewableNote = noteService.createNote(new Wiki(PortalConfig.PORTAL_TYPE, PORTAL_NAME),
                                           "Home",
                                           new Page("langNote", "langNote"),
                                           ROOT_IDENTITY);
    viewableNote.setLang("fr");
    noteService.createVersionOfNote(viewableNote, "root");
    Long viewableNoteId = Long.valueOf(viewableNote.getId());
    DraftPage draft = new DraftPage();
    draft.setContent("draft");
    draft.setTitle("draft");
    draft.setLang("ar");
    noteService.createDraftForExistPage(draft, viewableNote, "", new Date().getTime(), "root");

    // Missing note
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getPageAvailableTranslationLanguages(Long.MAX_VALUE, adminIdentity, true));
    // A hidden note answers like a missing one, whatever the drafts flag
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getPageAvailableTranslationLanguages(hiddenNoteId, userIdentity, false));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getPageAvailableTranslationLanguages(hiddenNoteId, userIdentity, true));

    // An editor gets the languages of the note only when the drafts are not requested
    assertEquals(List.of("fr"), noteService.getPageAvailableTranslationLanguages(viewableNoteId, adminIdentity, false));
    // A viewer who cannot edit never gets the languages of the drafts
    assertFalse(noteService.canEditNote(viewableNote, userIdentity.getUserId()));
    assertEquals(List.of("fr"), noteService.getPageAvailableTranslationLanguages(viewableNoteId, userIdentity, true));
    // An editor gets them when requested
    assertTrue(noteService.canEditNote(viewableNote, adminIdentity.getUserId()));
    assertEquals(Set.of("fr", "ar"),
                 new HashSet<>(noteService.getPageAvailableTranslationLanguages(viewableNoteId, adminIdentity, true)));
  }

  public void testGetVersionsHistoryOfNoteByLang() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("testVersionHistory", "testVersionHistory"), root);
    List<PageHistory> pageHistories = noteService.getVersionsHistoryOfNoteByLang(note, "root", null);
    assertEquals(1, pageHistories.size());
    assertNull(pageHistories.get(0).getLang());
    note.setLang("ar");
    noteService.createVersionOfNote(note, "root");
    pageHistories = noteService.getVersionsHistoryOfNoteByLang(note, "root", "ar");
    assertEquals(1, pageHistories.size());
    assertNotNull(pageHistories.get(0).getLang());
    assertEquals("ar", pageHistories.get(0).getLang());
    pageHistories = noteService.getVersionsHistoryOfNoteByLang(note, "root", "en");
    assertEquals(0, pageHistories.size());
  }

  public void testGetLatestDraftPageByUserAndTargetPageAndLang() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("testLatestDraft", "testLatestDraft"), root);
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("test draft");
    draftPage.setContent(note.getContent());
    draftPage.setName("test draft");
    draftPage.setTargetPageId(note.getId());
    noteService.createDraftForExistPage(draftPage, note, null, new Date().getTime(), "root");
    DraftPage latestDraft = noteService.getLatestDraftPageByTargetPageAndLang(Long.valueOf(note.getId()), null);
    assertNotNull(latestDraft);
  }

  public void testGetNoteOfNoteBookByName() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note1 = noteService.createNote(portalWiki, "Home", new Page("test1", "test1"), root);

    assertNotNull(note1);
  }

  public void testExportNotes() throws Exception {
    Identity root = ROOT_IDENTITY;
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page page1 = new Page("exported1", "exported1");
    page1.setContent("<figure class=\"image\"><img src=\"/portal/rest/wiki/attachments/group/space//spaces/base_de_connaissances/page/4.01-_Profil_et_paramètres/Navigation paramètres.png\"></figure>");
    Page note1 = noteService.createNote(portalWiki, "Home", page1, root);

    Page page2 = new Page("exported2", "exported2");
    page2.setContent("<a class=\"noteLink\" href=\"exported1\" target=\"_blank\">Règles de rédaction des tutoriels </a>");
    Page note2 = noteService.createNote(portalWiki, "Home", page2, root);

    Page page3 = new Page("exported3", "exported3");
    page3.setContent("<a class=\"noteLink\" href=\"" + note2.getId() + "\">Home</a>");
    Page note3 = noteService.createNote(portalWiki, "Home", page3, root);

    bindMockedUploadService();
    note3.setContent(note3.getContent().concat("<img cke_upload_id=\"123\" >"));
    note3 = noteService.updateNote(note3, PageUpdateType.EDIT_PAGE_CONTENT, ROOT_IDENTITY);

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note1.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note2.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note3.getName()));
    assertTrue(note3.getContent().contains("src=\"/portal/rest/v1/social/attachments/wikiPage/"));

    String[] notes = new String[3];
    notes[0] = note1.getId();
    notes[1] = note2.getId();
    notes[2] = note3.getId();

    int exportId = notesExportService.startExportNotes(notes, true, root);
    boolean exportDone = false;
    while (!exportDone) {
      if (notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus().equals("ZIP_CREATED")) {
        exportDone = true;
      }
    }
    byte[] exportedNotes = notesExportService.getExportedNotes(exportId, ROOT_IDENTITY.getUserId());
    assertNotNull(exportedNotes);
  }

  public void testAnExportIsFoundAmongItsOwnersExportsOnly() throws Exception {
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("owned_export_note", "owned_export_note"), ROOT_IDENTITY);
    String[] notes = { note.getId() };

    int exportId = notesExportService.startExportNotes(notes, true, ROOT_IDENTITY);
    int otherExportId = notesExportService.startExportNotes(notes, true, ROOT_IDENTITY);

    // the server draws an id of its own for each export
    assertTrue(exportId > 0);
    assertTrue(otherExportId > 0);
    assertTrue(exportId != otherExportId);
    // under mary, or with no user, the id reads, cancels and fetches no export
    for (String userId : new String[] { "mary", null }) {
      assertNull(notesExportService.getStatus(exportId, userId));
      assertFalse(notesExportService.cancelExportNotes(exportId, userId));
      assertNull(notesExportService.getExportedNotes(exportId, userId));
    }
    // its owner does
    assertNotNull(notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()));
    assertNotNull(fetchExportedNotes(exportId));
    assertNull("a fetched export is no longer found", notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()));
    assertNotNull(fetchExportedNotes(otherExportId));
  }

  public void testAnExportNamesTheLinkedAndInsertedNotesItsUserCanView() throws Exception {
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Wiki rootWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    Wiki otherWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "demo");
    Page shown = noteService.createNote(rootWiki, "Home", new Page("shown_named_note", "shown_named_note"), ROOT_IDENTITY);
    // a note of demo's notebook, which root cannot view
    Page kept = noteService.createNote(otherWiki, "Home", new Page("kept_named_note", "kept_named_note"), new Identity("demo"));
    String keptLink = "class=\"noteLink\" href=\"/portal/meeds/notes/" + kept.getId() + "\"";
    Page source = new Page("naming_export_source", "naming_export_source");
    source.setContent("<p><a class=\"noteLink\" href=\"/portal/meeds/notes/" + shown.getId() + "\">shown link</a></p>"
        + "<p><a " + keptLink + ">kept link</a></p>"
        + "<p><content-link class=\"navigationContentLink\">/notes:" + shown.getId() + "</content-link></p>"
        + "<p><content-link class=\"navigationContentLink\">/notes:" + kept.getId() + "</content-link></p>");
    source = noteService.createNote(portalWiki, "Home", source, ROOT_IDENTITY);

    byte[] archive = exportNotes(new String[] { source.getId() }, false);

    String notesFile = getNotesFile(readArchiveEntries(archive));
    String content = new ObjectMapper().readTree(notesFile).get("notes").get(0).get("content").asText();
    assertTrue(content, content.contains("href=\"//-user-////-root-////-" + shown.getName() + "-//\""));
    assertTrue(content, content.contains("/notes:" + shown.getName() + "</--content--link-to-insert>"));
    assertTrue("a refused link stays as written: " + content, content.contains(keptLink));
    assertTrue(content, content.contains("noteNotFound"));
    assertFalse(notesFile, notesFile.contains("kept_named_note"));
    assertFalse(notesFile, notesFile.contains("demo"));

    File zipFile = File.createTempFile("notesExportNaming", ".zip");
    FileUtils.writeByteArrayToFile(zipFile, archive);
    noteService.importNotes(zipFile.getPath(), rootWiki.getWikiHome(), "update", ROOT_IDENTITY);
    assertTrue(zipFile.delete());

    Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", source.getName());
    assertNotNull(imported);
    assertTrue(imported.getContent(), imported.getContent().contains(keptLink));
    assertTrue(imported.getContent(), imported.getContent().contains("noteNotFound"));
    assertTrue(imported.getContent(), imported.getContent().contains("shown link"));
    assertFalse(imported.getContent(), imported.getContent().contains("/notes:" + kept.getId() + "</content-link>"));
  }

  public void testAnExportIsCancelledByItsOwner() throws Exception {
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("cancelled_export_note", "cancelled_export_note"), ROOT_IDENTITY);
    int exportId = notesExportService.startExportNotes(new String[] { note.getId() }, true, ROOT_IDENTITY);
    long deadline = System.currentTimeMillis() + 30_000;
    while (!"ZIP_CREATED".equals(notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus())) {
      if (System.currentTimeMillis() > deadline) {
        fail("The export " + exportId + " did not complete within 30 seconds");
      }
      Thread.sleep(20);
    }

    File archive = notesExportService.getExportRessourceById(exportId).getZipFile();
    assertTrue(archive.exists());

    assertFalse(notesExportService.cancelExportNotes(exportId, "mary"));
    assertEquals("ZIP_CREATED", notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus());
    assertTrue(archive.exists());
    assertTrue(notesExportService.cancelExportNotes(exportId, ROOT_IDENTITY.getUserId()));
    // the archive of an export cancelled once created is deleted with the export
    assertFalse(archive.exists());
    assertNull(notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()));
    assertNull(notesExportService.getExportedNotes(exportId, ROOT_IDENTITY.getUserId()));
  }

  public void testAnExportedThenImportedNoteKeepsItsFeaturedImage() throws Exception {
    startSessionAs("root");
    Page note = createTestNoteWithVersionLang("featuredRoundTrip", "fr", ROOT_IDENTITY);
    this.bindMockedUploadService();
    NotePageProperties properties = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()),
                                                                                          "alt",
                                                                                          "summary"),
                                                                 null,
                                                                 getIdentityId(ROOT_IDENTITY.getUserId()));
    Long coverId = properties.getFeaturedImage().getId();
    byte[] cover = fileService.getFile(coverId).getAsByte();
    assertTrue(cover.length > 0);

    for (boolean exportAll : new boolean[] { true, false }) {
      // the archive names the featured image after its id, in its folder
      Map<String, byte[]> entries = readArchiveEntries(exportNotes(new String[] { note.getId() }, exportAll));
      List<String> covers = entries.keySet().stream().filter(name -> name.startsWith("featuredImages/" + coverId + ".")).toList();
      assertEquals("exportAll=" + exportAll + ": " + entries.keySet(), 1, covers.size());
      assertArrayEquals(cover, entries.get(covers.get(0)));
    }

    // and the import gives the note back its featured image
    File zip = File.createTempFile("notesExportFeaturedImage", ".zip");
    try {
      Files.write(zip.toPath(), exportNotes(new String[] { note.getId() }, true));
      noteService.importNotes(zip.getPath(),
                              getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome(),
                              "update",
                              ROOT_IDENTITY);
    } finally {
      Files.deleteIfExists(zip.toPath());
    }
    Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", note.getName());
    assertNotNull(imported);
    NoteFeaturedImage importedCover = noteService.getNoteFeaturedImageInfo(Long.parseLong(imported.getId()),
                                                                           null,
                                                                           false,
                                                                           null,
                                                                           getIdentityId(ROOT_IDENTITY.getUserId()),
                                                                           null);
    assertNotNull(importedCover);
    assertArrayEquals(cover, fileService.getFile(importedCover.getId()).getAsByte());
  }

  public void testExportsStartedTogetherAreEachFoundByTheirOwnId() throws Exception {
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("concurrent_export_note", "concurrent_export_note"), ROOT_IDENTITY);
    String[] notes = { note.getId() };
    int starts = 16;
    ExecutorService starters = Executors.newFixedThreadPool(starts);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Integer>> startedExports = new ArrayList<>();
    try {
      for (int i = 0; i < starts; i++) {
        startedExports.add(starters.submit(() -> {
          go.await();
          return notesExportService.startExportNotes(notes, true, ROOT_IDENTITY);
        }));
      }
      go.countDown();
      Set<Integer> exportIds = new HashSet<>();
      for (Future<Integer> startedExport : startedExports) {
        exportIds.add(startedExport.get(30, TimeUnit.SECONDS));
      }

      // each export has an id of its own, under which its owner finds it
      assertEquals(starts, exportIds.size());
      for (int exportId : exportIds) {
        assertNotNull("export " + exportId, notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()));
      }
      for (int exportId : exportIds) {
        assertNotNull("export " + exportId, fetchExportedNotes(exportId));
      }
    } finally {
      starters.shutdownNow();
    }
  }

  public void testImportNotes() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    assertThrows(IllegalAccessException.class,
                 () -> noteService.createNote(portalWiki, "Home", new Page("to_be_imported1", "to_be_imported1"), USER_IDENTITY));
    Page note1 = noteService.createNote(portalWiki, "Home", new Page("to_be_imported1", "to_be_imported1"), ROOT_IDENTITY);
    Page note2 = noteService.createNote(portalWiki, "Home", new Page("to_be_imported2", "to_be_imported2"), ROOT_IDENTITY);
    Page note3 = noteService.createNote(portalWiki, "Home", new Page("to_be_imported3", "to_be_imported3"), ROOT_IDENTITY);

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note1.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note2.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note3.getName()));

    String[] notes = new String[3];
    notes[0] = note1.getId();
    notes[1] = note2.getId();
    notes[2] = note3.getId();
    File zipFile = File.createTempFile("notesExport", ".zip");
    int exportId = notesExportService.startExportNotes(notes, true, ROOT_IDENTITY);
    boolean exportDone = false;
    while (!exportDone) {
      if (notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus().equals("ZIP_CREATED")) {
        exportDone = true;
      }
    }
    byte[] exportedNotes = notesExportService.getExportedNotes(exportId, ROOT_IDENTITY.getUserId());
    assertNotNull(exportedNotes);
    FileUtils.writeByteArrayToFile(zipFile, exportedNotes);

    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");

    int childern = noteService.getChildrenNoteOf(userWiki.getWikiHome(), false, false).size();
    noteService.importNotes(zipFile.getPath(), userWiki.getWikiHome(), "update", ROOT_IDENTITY);
    assertTrue(zipFile.delete());
    assertEquals(noteService.getChildrenNoteOf(userWiki.getWikiHome(), false, false).size(), childern + 3);
  }

  public void testImportNotesReplaceAllWithNestedExistingNotes() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page newNote = noteService.createNote(portalWiki, "Home", new Page("replaceAll_new", "replaceAll_new"), ROOT_IDENTITY);

    String[] notes = new String[] { newNote.getId() };
    File zipFile = File.createTempFile("notesExportReplaceAll", ".zip");
    int exportId = notesExportService.startExportNotes(notes, true, ROOT_IDENTITY);
    boolean exportDone = false;
    while (!exportDone) {
      if (notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus().equals("ZIP_CREATED")) {
        exportDone = true;
      }
    }
    byte[] exportedNotes = notesExportService.getExportedNotes(exportId, ROOT_IDENTITY.getUserId());
    FileUtils.writeByteArrayToFile(zipFile, exportedNotes);

    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    Page existingParent = noteService.createNote(userWiki, "Home", new Page("existing_parent", "existing_parent"), ROOT_IDENTITY);
    Page existingChild =
                        noteService.createNote(userWiki, existingParent.getName(), new Page("existing_child", "existing_child"), ROOT_IDENTITY);

    // Deleting existingParent cascades to existingChild; the import loop must not
    // choke when it later reaches existingChild, already removed by that cascade.
    noteService.importNotes(zipFile.getPath(), userWiki.getWikiHome(), "replaceAll", ROOT_IDENTITY);
    assertTrue(zipFile.delete());

    assertNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", existingParent.getName()));
    assertNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", existingChild.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", newNote.getName()));
  }

  public void testImportNotesReplaceAllWithDeeplyNestedExistingNotes() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page newNote = noteService.createNote(portalWiki, "Home", new Page("replaceAll_new2", "replaceAll_new2"), ROOT_IDENTITY);

    String[] notes = new String[] { newNote.getId() };
    File zipFile = File.createTempFile("notesExportReplaceAllDeep", ".zip");
    int exportId = notesExportService.startExportNotes(notes, true, ROOT_IDENTITY);
    boolean exportDone = false;
    while (!exportDone) {
      if (notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus().equals("ZIP_CREATED")) {
        exportDone = true;
      }
    }
    byte[] exportedNotes = notesExportService.getExportedNotes(exportId, ROOT_IDENTITY.getUserId());
    FileUtils.writeByteArrayToFile(zipFile, exportedNotes);

    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    // Build a 3-level tree plus a sibling branch, so the flattened delete list mixes
    // several already-cascade-deleted descendants with independent ones.
    Page grandParent = noteService.createNote(userWiki, "Home", new Page("gp", "gp"), ROOT_IDENTITY);
    Page parent1 = noteService.createNote(userWiki, grandParent.getName(), new Page("p1", "p1"), ROOT_IDENTITY);
    Page child1 = noteService.createNote(userWiki, parent1.getName(), new Page("c1", "c1"), ROOT_IDENTITY);
    noteService.createNote(userWiki, child1.getName(), new Page("gc1", "gc1"), ROOT_IDENTITY);
    Page parent2 = noteService.createNote(userWiki, grandParent.getName(), new Page("p2", "p2"), ROOT_IDENTITY);
    noteService.createNote(userWiki, parent2.getName(), new Page("c2", "c2"), ROOT_IDENTITY);
    Page sibling = noteService.createNote(userWiki, "Home", new Page("sibling", "sibling"), ROOT_IDENTITY);

    int childrenBefore = noteService.getChildrenNoteOf(userWiki.getWikiHome(), false, false).size();
    noteService.importNotes(zipFile.getPath(), userWiki.getWikiHome(), "replaceAll", ROOT_IDENTITY);
    assertTrue(zipFile.delete());

    assertNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", grandParent.getName()));
    assertNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", sibling.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", newNote.getName()));
    // Only the imported note should remain as a direct child of Home
    assertEquals(1, noteService.getChildrenNoteOf(userWiki.getWikiHome(), false, false).size());
    assertTrue(childrenBefore > 1);
  }

  /**
   * An import needs the right to manage the notebook, in every conflict mode.
   */
  public void testImportNeedsTheRightToManageTheNotebook() throws Exception {
    Space space = createMarySpace("importRefused97346", true);
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    Page viewed = new Page("viewed97346", "Viewed 97346");
    viewed.setContent("original");
    viewed = noteService.createNote(wiki, "Home", viewed, ROOT_IDENTITY);
    String name = viewed.getName();
    Page home = wiki.getWikiHome();
    File zip = createNotesImportZip(name, "imported", Map.of());
    File notesFile = File.createTempFile("notesExport_refused97346", ".json");
    Files.writeString(notesFile.toPath(), notesExportJson(name, "imported"));
    try {
      for (String conflict : Arrays.asList("overwrite", "replaceAll", "update", "duplicate", null)) {
        assertThrows(IllegalAccessException.class,
                     () -> noteService.importNotes(zip.getPath(), home, conflict, USER_IDENTITY));
        assertThrows(IllegalAccessException.class,
                     () -> noteService.importNotes(List.of(notesFile.getPath()), home, conflict, USER_IDENTITY));
      }
      // A refused import doesn't open the archive: a missing one is refused too
      assertThrows(IllegalAccessException.class,
                   () -> noteService.importNotes(zip.getPath() + ".missing", home, "overwrite", USER_IDENTITY));
      assertThrows(IllegalAccessException.class, () -> noteService.importNotes(zip.getPath(), home, "overwrite", null));

      Page unchanged = noteService.getNoteOfNoteBookByName(PortalConfig.GROUP_TYPE, space.getGroupId(), name);
      assertNotNull(unchanged);
      assertEquals(viewed.getId(), unchanged.getId());
      assertEquals("Viewed 97346", unchanged.getTitle());
      assertEquals("original", unchanged.getContent());
      assertEquals(1, noteService.getChildrenNoteOf(home, false, false).size());
      assertTrue(notesFile.exists());
    } finally {
      assertTrue(zip.delete());
      Files.deleteIfExists(notesFile.toPath());
    }
  }

  /**
   * Who manages the notebook imports in every conflict mode, and a note replaced
   * by an import is deleted with the importer's identity, which announces the
   * deletion.
   */
  public void testImportOfWhoManagesTheNotebookInEveryConflictMode() throws Exception {
    Space space = createMarySpace("importManaged97346", true);
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    List<String> deletions = new ArrayList<>();
    getContainer().getComponentInstanceOfType(ListenerService.class)
                  .addListener("note.deleted", new Listener<Identity, Page>() {
                    @Override
                    public void onEvent(Event<Identity, Page> event) {
                      deletions.add(event.getSource().getUserId() + " " + event.getData().getName());
                    }
                  });
    Page existing = new Page("managed97346", "Existing title");
    existing.setContent("existing");
    existing = noteService.createNote(wiki, "Home", existing, ROOT_IDENTITY);
    String name = existing.getName();
    Page other = noteService.createNote(wiki, "Home", new Page("other97346", "other97346"), ROOT_IDENTITY);
    Page home = wiki.getWikiHome();
    File zip = createNotesImportZip(name, "imported", Map.of());
    try {
      // No conflict value: the note of the same name is kept
      noteService.importNotes(zip.getPath(), home, null, ROOT_IDENTITY);
      assertEquals(existing.getId(), spaceNote(space, name).getId());
      assertEquals("existing", spaceNote(space, name).getContent());
      assertEquals(2, noteService.getChildrenNoteOf(home, false, false).size());

      noteService.importNotes(zip.getPath(), home, "duplicate", ROOT_IDENTITY);
      assertEquals("existing", spaceNote(space, name).getContent());
      assertEquals(3, noteService.getChildrenNoteOf(home, false, false).size());

      noteService.importNotes(zip.getPath(), home, "update", ROOT_IDENTITY);
      assertEquals(existing.getId(), spaceNote(space, name).getId());
      assertEquals(name, spaceNote(space, name).getTitle());
      assertEquals("existing", spaceNote(space, name).getContent());
      assertTrue(deletions.isEmpty());

      noteService.importNotes(zip.getPath(), home, "overwrite", ROOT_IDENTITY);
      assertNotEquals(existing.getId(), spaceNote(space, name).getId());
      assertEquals("imported", spaceNote(space, name).getContent());
      assertEquals(List.of("root " + name), deletions);

      noteService.importNotes(zip.getPath(), home, "replaceAll", ROOT_IDENTITY);
      assertNull(spaceNote(space, other.getName()));
      assertEquals("imported", spaceNote(space, name).getContent());
      assertEquals(1, noteService.getChildrenNoteOf(home, false, false).size());
    } finally {
      assertTrue(zip.delete());
    }
  }

  /**
   * The automatic import runs as an administrator, who may manage a space's
   * notebook without being a member of the space.
   */
  public void testImportOfAnAdministratorWhoIsNotAMemberOfTheSpace() throws Exception {
    Space space = createCoverSpace("importAdministrator97346", "mary");
    assertFalse(spaceService.isMember(space, "root"));
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    File notesFile = File.createTempFile("notesExport_administrator97346", ".json");
    Files.writeString(notesFile.toPath(), notesExportJson("administrator97346", "imported"));
    try {
      noteService.importNotes(List.of(notesFile.getPath()), wiki.getWikiHome(), "replaceAll", ROOT_IDENTITY);
      assertEquals("imported", spaceNote(space, "administrator97346").getContent());
    } finally {
      Files.deleteIfExists(notesFile.toPath());
    }
  }

  /**
   * Who may manage a notebook imports into it, administrator or not.
   */
  public void testImportByWhoManagesTheNotebookWithoutBeingAnAdministrator() throws Exception {
    // A member of a space whose members may write notes, a redactor, the owner of a personal notebook
    Space open = createMarySpace("importMember97346", false);
    Space restricted = createMarySpace("importRedactor97346", false);
    restricted.setRedactors(new String[] { "mary" });
    restricted = spaceService.updateSpace(restricted);
    assertFalse(spaceService.isManager(restricted, "mary"));
    List<Wiki> wikis = List.of(getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, open.getGroupId()),
                               getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, restricted.getGroupId()),
                               getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "mary"));
    for (Wiki wiki : wikis) {
      Page existing = new Page("member97346", "member97346");
      existing.setContent("existing");
      existing = noteService.createNote(wiki, "Home", existing, USER_IDENTITY);
      File zip = createNotesImportZip(existing.getName(), "imported", Map.of());
      try {
        noteService.importNotes(zip.getPath(), wiki.getWikiHome(), "overwrite", USER_IDENTITY);
        Page replaced = noteService.getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), existing.getName());
        assertEquals("imported", replaced.getContent());
      } finally {
        assertTrue(zip.delete());
      }
    }
  }

  public void testANoteWhoseActivityNoLongerExistsIsOverwrittenAndDeleted() throws Exception {
    Space space = createMarySpace("importNoActivity97346", false);
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    Page overwritten = createNoteWithMissingActivity(wiki, "overwritten97346");
    Page deleted = createNoteWithMissingActivity(wiki, "deleted97346");
    File zip = createNotesImportZip(overwritten.getName(), "imported", Map.of());
    PageWikiListener publisher = addActivityPublisher();
    try {
      noteService.importNotes(zip.getPath(), wiki.getWikiHome(), "overwrite", ROOT_IDENTITY);
      assertEquals("imported", spaceNote(space, overwritten.getName()).getContent());

      assertTrue(noteService.deleteNote(wiki.getType(), wiki.getOwner(), deleted.getName(), ROOT_IDENTITY));
      assertNull(spaceNote(space, deleted.getName()));
    } finally {
      removePageListeners(publisher);
      assertTrue(zip.delete());
    }
  }

  private Page createNoteWithMissingActivity(Wiki wiki, String name) throws Exception {
    Page note = new Page(name, name);
    // No activity has this id
    note.setActivityId("97346000");
    note = noteService.createNote(wiki, "Home", note, ROOT_IDENTITY);
    assertEquals("97346000",
                 noteService.getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), note.getName()).getActivityId());
    return note;
  }

  public void testImportGoesOnWhenADeletionListenerFails() throws Exception {
    Space space = createMarySpace("importFailingListener97346", false);
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    String name = noteService.createNote(wiki, "Home", new Page("listened97346", "listened97346"), ROOT_IDENTITY).getName();
    List<String> heard = new ArrayList<>();
    PageWikiListener failing = new PageWikiListener() {
      @Override
      public void postDeletePage(String wikiType, String wikiOwner, String pageId, Page page) {
        throw new IllegalStateException("A listener that fails");
      }
    };
    // Registered after the failing one: still called
    PageWikiListener following = new PageWikiListener() {
      @Override
      public void postDeletePage(String wikiType, String wikiOwner, String pageId, Page page) {
        heard.add(page.getName());
      }
    };
    File zip = createNotesImportZip(name, "imported", Map.of());
    wikiService.addComponentPlugin(failing);
    wikiService.addComponentPlugin(following);
    try {
      noteService.importNotes(zip.getPath(), wiki.getWikiHome(), "overwrite", ROOT_IDENTITY);
      assertEquals("imported", spaceNote(space, name).getContent());
      assertEquals(List.of(name), heard);
    } finally {
      removePageListeners(failing, following);
      assertTrue(zip.delete());
    }
  }

  /**
   * A note created by the import has no activity and isn't published by it.
   */
  public void testImportedNoteHasNoActivity() throws Exception {
    Space space = createMarySpace("importActivity97346", false);
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    Page home = wiki.getWikiHome();
    ActivityManager activityManager = getContainer().getComponentInstanceOfType(ActivityManager.class);
    org.exoplatform.social.core.identity.model.Identity stream =
                                                               identityManager.getOrCreateSpaceIdentity(space.getPrettyName());
    int activities = activityManager.getActivitiesOfSpaceWithListAccess(stream).getSize();
    Page existing = noteService.createNote(wiki, "Home", new Page("activity97346", "activity97346"), ROOT_IDENTITY);
    // No activity has this id
    String values = ",\"content\":\"imported\",\"activityId\":\"999999999\",\"toBePublished\":true";
    File notesFile = File.createTempFile("notesExport_activity97346", ".json");
    Files.writeString(notesFile.toPath(),
                      "{\"notes\":[{\"name\":" + jsonString(existing.getName()) + ",\"title\":\"parent97346\"" + values
                          + ",\"children\":[{\"name\":\"child97346\",\"title\":\"child97346\"" + values + "}]}]}");
    ConversationState previousState = ConversationState.getCurrent();
    ConversationState.setCurrent(new ConversationState(ROOT_IDENTITY));
    PageWikiListener publisher = addActivityPublisher();
    try {
      noteService.importNotes(List.of(notesFile.getPath()), home, "duplicate", ROOT_IDENTITY);

      List<Page> imported = new ArrayList<>(noteService.getChildrenNoteOf(home, false, false));
      imported.removeIf(note -> note.getId().equals(existing.getId()));
      assertEquals(1, imported.size());
      Page parentNote = noteService.getNoteById(imported.get(0).getId());
      List<Page> children = noteService.getChildrenNoteOf(parentNote, false, false);
      assertEquals(1, children.size());
      assertNull(parentNote.getActivityId());
      assertNull(noteService.getNoteById(children.get(0).getId()).getActivityId());
      assertEquals(activities, activityManager.getActivitiesOfSpaceWithListAccess(stream).getSize());
    } finally {
      removePageListeners(publisher);
      ConversationState.setCurrent(previousState);
      Files.deleteIfExists(notesFile.toPath());
    }
  }

  /**
   * The images of a note created by the import are attached to it as a note's.
   */
  public void testImportedImagesAreAttachedAsTheImagesOfANote() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    Page home = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome();
    File image = File.createTempFile("attached97346", ".png");
    Files.write(image.toPath(), new byte[] { 1, 2, 3 });
    File notesFile = File.createTempFile("notesExport_attached97346", ".json");
    Files.writeString(notesFile.toPath(),
                      "{\"notes\":[{\"name\":\"imported_attached97346\",\"title\":\"imported_attached97346\",\"content\":"
                          + jsonString("<img src=\"//-" + image.getName() + "-//\" >")
                          + ",\"attachmentObjectType\":\"otherType\"}]}");
    try {
      noteService.importNotes(List.of(notesFile.getPath(), image.getPath()), home, "update", ROOT_IDENTITY);

      Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", "imported_attached97346");
      assertEquals(1, attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, imported.getId()).size());
    } finally {
      Files.deleteIfExists(image.toPath());
      Files.deleteIfExists(notesFile.toPath());
    }
  }

  public void testImportGoesOnWhenACreationListenerFails() throws Exception {
    Space space = createMarySpace("importFailingCreation97346", false);
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    List<String> heard = new ArrayList<>();
    PageWikiListener failing = new PageWikiListener() {
      @Override
      public void postAddPage(String wikiType, String wikiOwner, String pageId, Page page) {
        throw new IllegalStateException("A listener that fails");
      }
    };
    // Registered after the failing one: still called
    PageWikiListener following = new PageWikiListener() {
      @Override
      public void postAddPage(String wikiType, String wikiOwner, String pageId, Page page) {
        heard.add(page.getName());
      }
    };
    File notesFile = File.createTempFile("notesExport_creation97346", ".json");
    Files.writeString(notesFile.toPath(),
                      "{\"notes\":[{\"name\":\"first97346\",\"title\":\"first97346\",\"content\":\"first\"},"
                          + "{\"name\":\"second97346\",\"title\":\"second97346\",\"content\":\"second\"}]}");
    wikiService.addComponentPlugin(failing);
    wikiService.addComponentPlugin(following);
    try {
      noteService.importNotes(List.of(notesFile.getPath()), wiki.getWikiHome(), "update", ROOT_IDENTITY);
      assertNotNull(spaceNote(space, "first97346"));
      assertNotNull(spaceNote(space, "second97346"));
      assertEquals(List.of("first97346", "second97346"), heard);
    } finally {
      removePageListeners(failing, following);
      Files.deleteIfExists(notesFile.toPath());
    }
  }

  public void testImportGoesOnWhenAnUpdateListenerFails() throws Exception {
    Space space = createMarySpace("importFailingUpdate97346", false);
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    String first = noteService.createNote(wiki, "Home", new Page("first97346", "first97346"), ROOT_IDENTITY).getName();
    String second = noteService.createNote(wiki, "Home", new Page("second97346", "second97346"), ROOT_IDENTITY).getName();
    List<String> heard = new ArrayList<>();
    PageWikiListener failing = new PageWikiListener() {
      @Override
      public void postUpdatePage(String wikiType, String wikiOwner, String pageId, Page page, PageUpdateType wikiUpdateType) {
        throw new IllegalStateException("A listener that fails");
      }
    };
    // Registered after the failing one: still called
    PageWikiListener following = new PageWikiListener() {
      @Override
      public void postUpdatePage(String wikiType, String wikiOwner, String pageId, Page page, PageUpdateType wikiUpdateType) {
        heard.add(page.getName());
      }
    };
    File notesFile = File.createTempFile("notesExport_update97346", ".json");
    Files.writeString(notesFile.toPath(),
                      "{\"notes\":[{\"name\":" + jsonString(first) + ",\"title\":\"first renamed\",\"content\":\"\"},"
                          + "{\"name\":" + jsonString(second) + ",\"title\":\"second renamed\",\"content\":\"\"}]}");
    wikiService.addComponentPlugin(failing);
    wikiService.addComponentPlugin(following);
    try {
      noteService.importNotes(List.of(notesFile.getPath()), wiki.getWikiHome(), "update", ROOT_IDENTITY);
      assertEquals("first renamed", spaceNote(space, first).getTitle());
      assertEquals("second renamed", spaceNote(space, second).getTitle());
      assertTrue(heard.containsAll(List.of(first, second)));
    } finally {
      removePageListeners(failing, following);
      Files.deleteIfExists(notesFile.toPath());
    }
  }

  // The publisher of the space activities, as the product registers it
  private PageWikiListener addActivityPublisher() {
    PageWikiListener publisher =
                               new WikiSpaceActivityPublisher(noteService,
                                                              identityManager,
                                                              getContainer().getComponentInstanceOfType(ActivityManager.class),
                                                              spaceService);
    wikiService.addComponentPlugin(publisher);
    return publisher;
  }

  private void removePageListeners(PageWikiListener... listeners) {
    ((List<?>) ReflectionTestUtils.getField(wikiService, "plugins")).removeAll(Arrays.asList(listeners));
  }

  private Page spaceNote(Space space, String name) throws WikiException {
    return noteService.getNoteOfNoteBookByName(PortalConfig.GROUP_TYPE, space.getGroupId(), name);
  }

  public void testImportExtractsItsArchiveInAFolderOfItsOwnAndRemovesIt() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File tempFolder = Files.createTempDirectory("notesImportFolder97346").toFile();
    String imageName = "samename97346.png";
    File sameName = new File(tempFolder, imageName);
    Files.write(sameName.toPath(), new byte[] { 9 });
    String content = "<img src=\"//-" + imageName + "-//\" >";
    // An archive with sub-folders
    File zip = createNotesImportZip("imported_own_folder97346",
                                    content,
                                    Map.of(imageName,
                                           new byte[] { 1, 2, 3 },
                                           "featuredImages/97346.png",
                                           new byte[] { 4 },
                                           "images97346/nested97346.png",
                                           new byte[] { 5 }));
    // The last export file of the archive is the one read, and it can't be
    File failingZip = createNotesImportZip("imported_failing97346",
                                           content,
                                           Map.of(imageName,
                                                  new byte[] { 1, 2, 3 },
                                                  "notesExport_unreadable.json",
                                                  "not json".getBytes(StandardCharsets.UTF_8)));
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
    try {
      Page home = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome();
      noteService.importNotes(zip.getPath(), home, "update", ROOT_IDENTITY);

      Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", "imported_own_folder97346");
      List<String> attachedFiles = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, imported.getId());
      assertEquals(1, attachedFiles.size());
      assertEquals(3, fileService.getFile(Long.parseLong(attachedFiles.get(0))).getFileInfo().getSize());
      // The file of the same name is untouched, and nothing else is left
      assertArrayEquals(new byte[] { 9 }, Files.readAllBytes(sameName.toPath()));
      assertArrayEquals(new String[] { imageName }, tempFolder.list());

      assertThrows(IOException.class, () -> noteService.importNotes(failingZip.getPath(), home, "update", ROOT_IDENTITY));
      assertArrayEquals(new byte[] { 9 }, Files.readAllBytes(sameName.toPath()));
      assertArrayEquals(new String[] { imageName }, tempFolder.list());

      // An extraction that fails leaves no folder either
      String missingZip = new File(tempFolder, "missing97346.zip").getPath();
      assertThrows(IOException.class, () -> noteService.importNotes(missingZip, home, "update", ROOT_IDENTITY));
      assertArrayEquals(new String[] { imageName }, tempFolder.list());
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      assertTrue(zip.delete());
      assertTrue(failingZip.delete());
      FileUtils.deleteDirectory(tempFolder);
    }
  }

  /**
   * An archive with an entry leading outside the folder of the import is refused.
   */
  public void testImportRefusesAnEntryLeadingOutsideItsFolder() throws Exception {
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File tempFolder = Files.createTempDirectory("notesImportRefused97346").toFile();
    File zip = createNotesImportZip("imported_refused97346", "content", Map.of("../outside97346.txt", new byte[] { 1 }));
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
    try {
      Page home = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome();
      assertThrows(IOException.class, () -> noteService.importNotes(zip.getPath(), home, "update", ROOT_IDENTITY));
      // Nothing is written beside the folder of the import, and the folder is removed
      assertArrayEquals(new String[0], tempFolder.list());
      assertNull(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", "imported_refused97346"));
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      assertTrue(zip.delete());
      FileUtils.deleteDirectory(tempFolder);
    }
  }

  public void testImportSavesTheFeaturedImageOfItsArchive() throws Exception {
    String json = "{\"exportDate\":1,\"notes\":[{\"name\":\"featured97346\",\"title\":\"featured97346\",\"content\":\"featured\","
        + "\"properties\":{\"featuredImage\":{\"id\":97346,\"uploadId\":\"upload97346\"}}}]}";
    // The last export file of the archive is the one read
    File zip = createNotesImportZip("unread97346",
                                    "unread",
                                    Map.of("notesExport_featured97346.json",
                                           json.getBytes(StandardCharsets.UTF_8),
                                           "featuredImages/97346.png",
                                           new byte[] { 1, 2, 3 }));
    UploadService uploadService = mock(UploadService.class);
    Object realUploadService = ReflectionTestUtils.getField(noteService, "uploadService");
    ReflectionTestUtils.setField(noteService, "uploadService", uploadService);
    try {
      Page home = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome();
      noteService.importNotes(zip.getPath(), home, "update", ROOT_IDENTITY);

      Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", "featured97346");
      Page read = noteService.getNoteByIdAndLang(Long.parseLong(imported.getId()), ROOT_IDENTITY, null, null);
      Long imageId = read.getProperties().getFeaturedImage().getId();
      assertEquals(3, fileService.getFile(imageId).getFileInfo().getSize());
      // The upload the note of the archive names is not read
      verify(uploadService, never()).getUploadResource(anyString());
    } finally {
      ReflectionTestUtils.setField(noteService, "uploadService", realUploadService);
      assertTrue(zip.delete());
    }
  }

  public void testImportReadsNoUploadNamedByTheContentOfItsNotes() throws Exception {
    Space space = createMarySpace("importUploads97346", true);
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    // The Home note of the archive replaces the content of the notebook's one;
    // in its child, the attribute is inside the letters of another one
    String json = "{\"exportDate\":1,\"notes\":[{\"name\":\"Home\",\"title\":\"Home\","
        + "\"content\":\"<img cke_upload_id=\\\"home97346\\\" alt=\\\"home97346\\\">\","
        + "\"children\":[{\"name\":\"upload97346\",\"title\":\"upload97346\","
        + "\"content\":\"<img cke_upload_cke_upload_id=\\\"first\\\"id=\\\"second97346\\\">\"}]}]}";
    // The last export file of the archive is the one read
    File zip = createNotesImportZip("unread97346",
                                    "unread",
                                    Map.of("notesExport_uploads97346.json", json.getBytes(StandardCharsets.UTF_8)));
    UploadService uploadService = mock(UploadService.class);
    Object realUploadService = ReflectionTestUtils.getField(noteService, "uploadService");
    ReflectionTestUtils.setField(noteService, "uploadService", uploadService);
    try {
      noteService.importNotes(zip.getPath(), wiki.getWikiHome(), "update", ROOT_IDENTITY);

      verify(uploadService, never()).getUploadResource(anyString());
      assertTrue(spaceNote(space, "Home").getContent().contains("home97346"));
      assertFalse(spaceNote(space, "Home").getContent().contains("cke_upload_id="));
      assertFalse(spaceNote(space, "upload97346").getContent().contains("cke_upload_id="));
    } finally {
      ReflectionTestUtils.setField(noteService, "uploadService", realUploadService);
      assertTrue(zip.delete());
    }
  }

  public void testImportNotesReindexesInsertedNoteLinks() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page target = noteService.createNote(portalWiki, "Home", new Page("insert_target", "insert_target"), ROOT_IDENTITY);
    Page source = new Page("insert_source", "insert_source");
    // Note referencing another note through the "insert note" feature (content-link)
    source.setContent("<content-link class=\"navigationContentLink\">/notes:" + target.getId() + "</content-link>");
    source = noteService.createNote(portalWiki, "Home", source, ROOT_IDENTITY);

    // Export the whole notebook (exportAll = true)
    String[] notes = new String[] { target.getId(), source.getId() };
    File zipFile = File.createTempFile("notesExportInserted", ".zip");
    int exportId = notesExportService.startExportNotes(notes, true, ROOT_IDENTITY);
    boolean exportDone = false;
    while (!exportDone) {
      if (notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus().equals("ZIP_CREATED")) {
        exportDone = true;
      }
    }
    byte[] exportedNotes = notesExportService.getExportedNotes(exportId, ROOT_IDENTITY.getUserId());
    assertNotNull(exportedNotes);
    FileUtils.writeByteArrayToFile(zipFile, exportedNotes);

    // Import into another notebook
    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    noteService.importNotes(zipFile.getPath(), userWiki.getWikiHome(), "update", ROOT_IDENTITY);
    assertTrue(zipFile.delete());

    Page importedTarget = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", target.getName());
    Page importedSource = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", source.getName());
    assertNotNull(importedTarget);
    assertNotNull(importedSource);
    // The inserted note link must be reindexed to the imported target note id
    assertTrue("Inserted note link should be reindexed to the imported note id",
               importedSource.getContent().contains("/notes:" + importedTarget.getId() + "</content-link>"));
    // It must no longer point to the old (source environment) note id, which would render as "Content deleted"
    assertFalse("Inserted note link should not keep the old note id",
                importedSource.getContent().contains("/notes:" + target.getId() + "</content-link>"));
  }

  public void testImportReindexesContentLinkAnchors() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page target = noteService.createNote(portalWiki, "Home", new Page("anchor_target", "anchor_target"), ROOT_IDENTITY);
    Page source = new Page("anchor_source", "anchor_source");
    // "insert note" link in the anchor format: the note id is carried by the data-object and href attributes
    source.setContent("<a href=\"/portal/s/1/notes/" + target.getId() + "\" data-object=\"notes:" + target.getId()
        + "\" contenteditable=\"false\" class=\"content-link\" rel=\"nofollow\">Target</a>");
    source = noteService.createNote(portalWiki, "Home", source, ROOT_IDENTITY);

    String[] notes = new String[] { target.getId(), source.getId() };
    File zipFile = File.createTempFile("notesExportAnchor", ".zip");
    int exportId = notesExportService.startExportNotes(notes, true, ROOT_IDENTITY);
    boolean exportDone = false;
    while (!exportDone) {
      if (notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus().equals("ZIP_CREATED")) {
        exportDone = true;
      }
    }
    byte[] exportedNotes = notesExportService.getExportedNotes(exportId, ROOT_IDENTITY.getUserId());
    assertNotNull(exportedNotes);
    FileUtils.writeByteArrayToFile(zipFile, exportedNotes);

    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    noteService.importNotes(zipFile.getPath(), userWiki.getWikiHome(), "update", ROOT_IDENTITY);
    assertTrue(zipFile.delete());

    Page importedTarget = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", target.getName());
    Page importedSource = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", source.getName());
    assertNotNull(importedTarget);
    assertNotNull(importedSource);
    // The content-link anchor id must be reindexed to the imported target note id
    assertTrue("content-link anchor data-object should be reindexed to the imported note id",
               importedSource.getContent().contains("data-object=\"notes:" + importedTarget.getId() + "\""));
    // It must no longer reference the old (source environment) note id, which would render as "Content has been deleted"
    assertFalse("content-link anchor should not keep the old note id",
                importedSource.getContent().contains("data-object=\"notes:" + target.getId() + "\""));
  }

  public void testGetNotesOfWiki() throws WikiException, IllegalAccessException {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page toBeImported1NotPage = noteService.createNote(portalWiki,
                                                       "Home",
                                                       new Page("to_be_imported1", "to_be_imported1"),
                                                       ROOT_IDENTITY);
    Page toBeImported2NotPage = noteService.createNote(portalWiki,
                                                       "Home",
                                                       new Page("to_be_imported2", "to_be_imported2"),
                                                       ROOT_IDENTITY);
    Page toBeImported3NotPage = noteService.createNote(portalWiki,
                                                       "Home",
                                                       new Page("to_be_imported3", "to_be_imported3"),
                                                       ROOT_IDENTITY);

    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, toBeImported1NotPage.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, toBeImported2NotPage.getName()));
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, toBeImported3NotPage.getName()));

    List<Page> pages = noteService.getNotesOfWiki(portalWiki.getType(), portalWiki.getOwner());
    assertEquals(4, pages.size());
  }

  public void testDeleteNote1() throws Exception {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page notePage = noteService.createNote(portalWiki, "Home", new Page("note1", "note1"), root);
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, notePage.getName()));
    noteService.deleteNote(PortalConfig.PORTAL_TYPE, PORTAL_NAME, notePage.getName(), root);
    assertNull(noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, notePage.getName()));
  }

  public void testDeleteVersionsByNoteIdAndLang() throws Exception {
    Identity root = ROOT_IDENTITY;
    org.exoplatform.social.core.identity.model.Identity identity = identityManager.getOrCreateUserIdentity("root");
    Space space = new Space();
    space.setDisplayName("test2");
    space.setRegistration(Space.OPEN);
    space.setVisibility(Space.PUBLIC);
    space = spaceService.createSpace(space, "root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    Page note1 = noteService.createNote(portalWiki, "Home", new Page("testPage1", "testPage1"), root);
    assertNotNull(noteService.getNoteOfNoteBookByName(PortalConfig.GROUP_TYPE, space.getGroupId(), note1.getName()));
    note1 = noteService.getNoteById(note1.getId());
    note1.setLang("en");
    note1.setTitle("englishTitle");
    noteService.createVersionOfNote(note1, "root");
    note1.setLang("fr");
    note1.setTitle("frenchTitle");

    // Check delete properties
    this.bindMockedUploadService();
    NotePageProperties notePageProperties = createNotePageProperties(Long.parseLong(note1.getId()), "alt text", "summary test");
    note1.setProperties(notePageProperties);
    noteService.createVersionOfNote(note1, "root");
    NoteFeaturedImage featuredImage = noteService.getNoteFeaturedImageInfo(Long.valueOf(note1.getId()),
                                                                           "fr",
                                                                           false,
                                                                           null,
                                                                           Long.parseLong(identity.getId()),
                                                                           null);
    assertNotNull(featuredImage);
    noteService.deleteVersionsByNoteIdAndLang(Long.valueOf(note1.getId()), "en", true);
    Page note = noteService.getNoteByIdAndLang(Long.valueOf(note1.getId()), root, "", "en");
    assertEquals(note.getTitle(), "testPage1");
    note = noteService.getNoteByIdAndLang(Long.valueOf(note1.getId()), root, "", "fr");
    assertNotNull(note);
    assertEquals(note.getTitle(), "frenchTitle");
    noteService.deleteVersionsByNoteIdAndLang(Long.valueOf(note.getId()), "fr", true);
    assertNull(fileService.getFile(featuredImage.getId()));
    note = noteService.getNoteByIdAndLang(Long.valueOf(note1.getId()), root, "", "fr");
    assertEquals(note.getTitle(), "testPage1");
    noteService.deleteNote(note1.getWikiType(), note1.getWikiOwner(), note1.getName());
    Page deletedNote = noteService.getNoteById(note1.getId(), root, "");

    assertNotNull(deletedNote);
    assertTrue(deletedNote.isDeleted());
  }

  public void testGetChildrenNoteOf() throws WikiException, IllegalAccessException {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    noteService.createNote(portalWiki, "Home", new Page("imported1", "imported1"), ROOT_IDENTITY);
    noteService.createNote(portalWiki, "Home", new Page("imported2", "imported2"), ROOT_IDENTITY);
    Page home = portalWiki.getWikiHome();
    int childern = noteService.getChildrenNoteOf(home, false, false).size();
    NoteToExport note = new NoteToExport();
    note.setId(home.getId());
    note.setName(home.getName());
    note.setTitle(home.getTitle());
    note.setWikiId(home.getWikiId());
    note.setWikiOwner(home.getWikiOwner());
    note.setWikiType(home.getWikiType());
    int eXportCildren = noteService.getChildrenNoteOf(note).size();
    assertEquals(eXportCildren, childern);
  }

  public void testRemoveDraftOfNote() throws Exception {
    Identity root = ROOT_IDENTITY;
    startSessionAs("root");
    long now = new Date().getTime();
    // Create a wiki page for test
    String pageName = "new page 10";
    Page targetPage = new Page(pageName, pageName);
    targetPage.setContent("Page content");
    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    targetPage = noteService.createNote(userWiki, "Home", new Page("TestPage1", "TestPage1"), root);
    DraftPage draftPageTosave = new DraftPage();
    String draftTitle = targetPage.getTitle() + "_draft";
    String draftContent = targetPage.getContent() + "_draft";
    draftPageTosave.setTitle(draftTitle);
    draftPageTosave.setContent(draftContent);
    draftPageTosave.setLang("fr");
    String draftName = targetPage.getName() + "_" + getDraftNameSuffix(now);
    DraftPage draftOfExistingPage = noteService.createDraftForExistPage(draftPageTosave, targetPage, null, now, root.getUserId());
    assertNotNull(draftOfExistingPage);
    assertFalse(draftOfExistingPage.isNewPage());
    assertEquals(draftOfExistingPage.getName(), draftName);
    assertEquals(targetPage.getId(), draftOfExistingPage.getTargetPageId());
    assertEquals("1", draftOfExistingPage.getTargetPageRevision());

    DraftPage draft = noteService.getLatestDraftOfPage(targetPage);
    assertEquals(draft.getId(), draftOfExistingPage.getId());
    WikiPageParams noteParams = new WikiPageParams(targetPage.getWikiType(), targetPage.getWikiOwner(), targetPage.getName());
    noteService.removeDraftOfNote(noteParams, "en");

    draft = noteService.getLatestDraftOfPage(targetPage);
    assertEquals(draft.getId(), draftOfExistingPage.getId());

    noteService.removeDraftOfNote(noteParams, "fr");
    draft = noteService.getLatestDraftOfPage(targetPage);
    assertNull(draft);
  }

  public void testGetNoteOfNoteBookByNameWithLangMetadata() throws WikiException, IllegalAccessException {
    Identity user = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("testNoteLangMetadata", "testNoteLangMetadata"), user);
    assertNotNull(noteService.getNoteOfNoteBookByName(note.getWikiType(), note.getWikiOwner(), note.getName(), "en", user));
  }

  public void testGetPublishedVersionByPageIdAndLang() throws WikiException, IllegalAccessException {
    Identity root = ROOT_IDENTITY;
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("testNotee", "testNotee"), root);
    assertNull(noteService.getPublishedVersionByPageIdAndLang(Long.valueOf(note.getId()), "en"));
    note.setLang("en");
    note.setTitle("english title");
    note.setContent("english content");
    noteService.createVersionOfNote(note, root.getUserId());
    assertNotNull(noteService.getPublishedVersionByPageIdAndLang(Long.valueOf(note.getId()), "en"));
  }

  /**
   * Deleting a note removes the drafts of the note and of every note below it,
   * a draft of a new note under one of them included, and leaves the drafts of
   * the other notes in place.
   */
  public void testDeletingANoteRemovesTheDraftsOfItsWholeTree() throws Exception {
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page parent = noteService.createNote(portalWiki, "Home", new Page("draftTreeParent", "draftTreeParent"), ROOT_IDENTITY);
    Page child = noteService.createNote(portalWiki, parent.getName(), new Page("draftTreeChild", "draftTreeChild"), ROOT_IDENTITY);
    Page sibling = noteService.createNote(portalWiki, "Home", new Page("draftTreeSibling", "draftTreeSibling"), ROOT_IDENTITY);
    DraftPage draftOfParent = createDraftOf(parent);
    DraftPage draftOfChild = createDraftOf(child);
    DraftPage draftOfANewNoteUnderTheChild = createDraftOfANewNoteUnder(child);
    DraftPage draftOfSibling = createDraftOf(sibling);

    assertTrue(noteService.deleteNote(parent.getWikiType(), parent.getWikiOwner(), parent.getName(), ROOT_IDENTITY));
    restartTransaction();

    assertNull(noteService.getDraftNoteById(draftOfParent.getId()));
    assertNull(noteService.getDraftNoteById(draftOfChild.getId()));
    assertNull(noteService.getDraftNoteById(draftOfANewNoteUnderTheChild.getId()));
    assertNotNull(noteService.getDraftNoteById(draftOfSibling.getId()));
  }

  /**
   * The delete by id, which the assistant uses, removes the drafts of the note
   * and of the notes below it as well.
   */
  public void testDeletingANoteByIdRemovesTheDraftsOfItsWholeTree() throws Exception {
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page parent = noteService.createNote(portalWiki, "Home", new Page("draftTreeByIdParent", "draftTreeByIdParent"), ROOT_IDENTITY);
    Page child = noteService.createNote(portalWiki, parent.getName(), new Page("draftTreeByIdChild", "draftTreeByIdChild"), ROOT_IDENTITY);
    DraftPage draftOfParent = createDraftOf(parent);
    DraftPage draftOfChild = createDraftOf(child);

    noteService.deleteNote(parent.getId());
    restartTransaction();

    assertNull(noteService.getDraftNoteById(draftOfParent.getId()));
    assertNull(noteService.getDraftNoteById(draftOfChild.getId()));
  }

  private DraftPage createDraftOf(Page note) throws Exception {
    DraftPage draft = new DraftPage();
    draft.setTitle(note.getTitle() + " draft");
    draft.setContent("draft content");
    DraftPage created = noteService.createDraftForExistPage(draft, note, null, new Date().getTime(), "root");
    assertNotNull(created);
    return created;
  }

  private DraftPage createDraftOfANewNoteUnder(Page parent) throws Exception {
    DraftPage draft = new DraftPage();
    draft.setTitle("new note draft");
    draft.setContent("draft content");
    draft.setParentPageId(parent.getId());
    draft.setWikiType(parent.getWikiType());
    draft.setWikiOwner(parent.getWikiOwner());
    DraftPage created = noteService.createDraftForNewPage(draft, new Date().getTime(), getIdentityId("root"));
    assertNotNull(created);
    return created;
  }

  public void testRemoveOrphanDraftPagesByParentPage() throws Exception {
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, USERS_GROUP);
    Page homePage = noteService.getNoteById(portalWiki.getWikiHome().getId());
    DraftPage draft = new DraftPage();
    draft.setParentPageId(homePage.getId());
    draft.setTargetPageId(null);
    draft = noteService.createDraftForNewPage(draft, new Date().getTime(), getIdentityId(ROOT_IDENTITY.getUserId()));
    assertNotNull(draft);
    noteService.removeOrphanDraftPagesByParentPage(Long.parseLong(homePage.getId()));
    restartTransaction();
    assertNull(noteService.getDraftNoteById(draft.getId(), "root"));
  }

  @SneakyThrows
  private Page createTestNoteWithVersionLang(String name, String lang, Identity user) {
    identityManager.getOrCreateUserIdentity("root");
    Space space = spaceService.getSpaceByGroupId("/spaces/test");
    if (space == null) {
      space = new Space();
      space.setDisplayName("test");
      space.setPrettyName("test");
      space.setRegistration(Space.OPEN);
      space.setVisibility(Space.PUBLIC);
      space = spaceService.createSpace(space, "root");
    }
    Wiki spaceWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    Page note = noteService.createNote(spaceWiki, "Home", new Page(name, name), ROOT_IDENTITY);
    note.setLang(lang);
    note.setTitle("language title");
    note.setContent("language content");
    noteService.createVersionOfNote(note, user.getUserId());
    return note;
  }

  private void bindMockedUploadService() throws Exception {
    UploadService uploadService = mock(UploadService.class);
    UploadResource uploadResource = mock(UploadResource.class);
    when(uploadResource.getUploadedSize()).thenReturn(12548d);
    when(uploadResource.getStatus()).thenReturn(UploadResource.UPLOADED_STATUS);
    when(uploadService.getUploadResource(anyString())).thenReturn(uploadResource);
    String location = getClass().getResource("/images/John.png").getPath();
    when(uploadResource.getStoreLocation()).thenReturn(location);
    Field field = noteService.getClass().getDeclaredField("uploadService");
    field.setAccessible(true);
    field.set(noteService, uploadService);
  }

  private NotePageProperties createNotePageProperties(long noteId, String altText, String summary) {
    NotePageProperties notePageProperties = new NotePageProperties();
    NoteFeaturedImage featuredImage = new NoteFeaturedImage();
    featuredImage.setMimeType("image/png");
    featuredImage.setUploadId("123");
    featuredImage.setAltText(altText);
    notePageProperties.setFeaturedImage(featuredImage);
    notePageProperties.setNoteId(noteId);
    notePageProperties.setSummary(summary);
    return notePageProperties;
  }

  public void testSaveNoteFeaturedImage() throws Exception {
    Page note = createTestNoteWithVersionLang("testMetadata", "en", ROOT_IDENTITY);

    bindMockedUploadService();

    NotePageProperties notePageProperties = createNotePageProperties(Long.parseLong(note.getId()), "alt text", "summary test");
    NotePageProperties properties = noteService.saveNoteMetadata(notePageProperties,
                                                                 null,
                                                                 getIdentityId(ROOT_IDENTITY.getUserId()));
    assertEquals("summary test", properties.getSummary());

    notePageProperties.setSummary("version language summary");
    properties = noteService.saveNoteMetadata(notePageProperties, "en", getIdentityId(ROOT_IDENTITY.getUserId()));
    assertEquals("version language summary", properties.getSummary());
  }

  public void testRemoveNoteFeaturedImage() throws Exception {
    Page note = createTestNoteWithVersionLang("testMetadataRemove", "fr", ROOT_IDENTITY);

    this.bindMockedUploadService();

    NotePageProperties notePageProperties = createNotePageProperties(Long.parseLong(note.getId()), "alt text", "summary test");
    NotePageProperties properties = noteService.saveNoteMetadata(notePageProperties,
                                                                 null,
                                                                 getIdentityId(ROOT_IDENTITY.getUserId()));
    noteService.saveNoteMetadata(notePageProperties, "fr", getIdentityId(ROOT_IDENTITY.getUserId()));

    assertNotNull(properties.getFeaturedImage().getId());
    NoteFeaturedImage noteFeaturedImageInfo = noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()),
                                                                                   null,
                                                                                   false,
                                                                                   null,
                                                                                   getIdentityId(ROOT_IDENTITY.getUserId()),
                                                                                   null);
    NoteFeaturedImage noteFeaturedImageInfoFr = noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()),
                                                                                     "fr",
                                                                                     false,
                                                                                     null,
                                                                                     getIdentityId(ROOT_IDENTITY.getUserId()),
                                                                                     null);

    assertNotNull(noteFeaturedImageInfo);
    assertNotNull(noteFeaturedImageInfoFr);
    assertEquals(noteFeaturedImageInfoFr.getId(), noteFeaturedImageInfo.getId());

    noteService.removeNoteFeaturedImage(Long.parseLong(note.getId()),
                                        properties.getFeaturedImage().getId(),
                                        null,
                                        false,
                                        getIdentityId(ROOT_IDENTITY.getUserId()));

    assertNull(noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()),
                                                    null,
                                                    false,
                                                    null,
                                                    getIdentityId(ROOT_IDENTITY.getUserId()),
                                                    null));
    // the translation still shows the file, which is kept while it does
    assertEquals(noteFeaturedImageInfoFr.getId(),
                 noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()),
                                                      "fr",
                                                      false,
                                                      null,
                                                      getIdentityId(ROOT_IDENTITY.getUserId()),
                                                      null)
                            .getId());
    noteService.removeNoteFeaturedImage(Long.parseLong(note.getId()),
                                        noteFeaturedImageInfoFr.getId(),
                                        "fr",
                                        false,
                                        getIdentityId(ROOT_IDENTITY.getUserId()));
    assertNull(noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()),
                                                    "fr",
                                                    false,
                                                    null,
                                                    getIdentityId(ROOT_IDENTITY.getUserId()),
                                                    null));
  }

  public void testSaveNoteMetadataKeepsAnotherNotesCoverOut() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testCoverOwner", null, ROOT_IDENTITY);
    Page otherNote = createTestNoteWithVersionLang("testCoverOther", null, ROOT_IDENTITY);
    bindMockedUploadService();
    Long coverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                null,
                                                rootIdentityId)
                              .getFeaturedImage()
                              .getId();

    NotePageProperties pointing = createNotePageProperties(Long.parseLong(otherNote.getId()), "alt", "summary");
    pointing.getFeaturedImage().setUploadId(null);
    pointing.getFeaturedImage().setId(coverId);
    noteService.saveNoteMetadata(pointing, null, rootIdentityId);
    assertNull(noteService.getNoteFeaturedImageInfo(Long.parseLong(otherNote.getId()), null, false, null, rootIdentityId, null));

    NotePageProperties uploading = createNotePageProperties(Long.parseLong(otherNote.getId()), "alt", "summary");
    uploading.getFeaturedImage().setId(coverId);
    Long otherCoverId = noteService.saveNoteMetadata(uploading, null, rootIdentityId).getFeaturedImage().getId();
    assertNotNull(otherCoverId);
    assertFalse(coverId.equals(otherCoverId));

    NotePageProperties deleting = createNotePageProperties(Long.parseLong(otherNote.getId()), "alt", "summary");
    deleting.getFeaturedImage().setUploadId(null);
    deleting.getFeaturedImage().setId(coverId);
    deleting.getFeaturedImage().setToDelete(true);
    noteService.saveNoteMetadata(deleting, null, rootIdentityId);
    assertNotNull(fileService.getFileInfo(coverId));
    assertNotNull(fileService.getFileInfo(otherCoverId));
    assertEquals(otherCoverId,
                 noteService.getNoteFeaturedImageInfo(Long.parseLong(otherNote.getId()), null, false, null, rootIdentityId, null)
                            .getId());
    assertEquals(coverId,
                 noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()), null, false, null, rootIdentityId, null)
                            .getId());
  }

  public void testSaveNoteMetadataWritesEachUploadToANewFile() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testCoverTranslation", "fr", ROOT_IDENTITY);
    bindMockedUploadService();
    Long coverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                null,
                                                rootIdentityId)
                              .getFeaturedImage()
                              .getId();

    NotePageProperties replacing = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    replacing.getFeaturedImage().setId(coverId);
    Long replacedCoverId = noteService.saveNoteMetadata(replacing, null, rootIdentityId).getFeaturedImage().getId();
    assertFalse(coverId.equals(replacedCoverId));
    assertNotNull(fileService.getFileInfo(coverId));
    coverId = replacedCoverId;

    NotePageProperties sharing = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    sharing.getFeaturedImage().setUploadId(null);
    sharing.getFeaturedImage().setId(coverId);
    assertEquals(coverId, noteService.saveNoteMetadata(sharing, "fr", rootIdentityId).getFeaturedImage().getId());

    NotePageProperties translating = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    translating.getFeaturedImage().setId(coverId);
    Long translationCoverId = noteService.saveNoteMetadata(translating, "fr", rootIdentityId).getFeaturedImage().getId();
    assertFalse(coverId.equals(translationCoverId));

    NotePageProperties deleting = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    deleting.getFeaturedImage().setUploadId(null);
    deleting.getFeaturedImage().setId(coverId);
    deleting.getFeaturedImage().setToDelete(true);
    noteService.saveNoteMetadata(deleting, "fr", rootIdentityId);
    assertNotNull(fileService.getFileInfo(coverId));
    assertNotNull(fileService.getFileInfo(translationCoverId));

    NotePageProperties deletingOwn = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    deletingOwn.getFeaturedImage().setUploadId(null);
    deletingOwn.getFeaturedImage().setId(coverId);
    deletingOwn.getFeaturedImage().setToDelete(true);
    noteService.saveNoteMetadata(deletingOwn, null, rootIdentityId);
    assertNull(fileService.getFileInfo(coverId));
  }

  public void testDraftOfATranslationShowsTheTranslationsCover() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testCoverDraftTranslation", "fr", ROOT_IDENTITY);
    bindMockedUploadService();
    Long translationCoverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                           "fr",
                                                           rootIdentityId)
                                         .getFeaturedImage()
                                         .getId();

    NotePageProperties draftProperties = createNotePageProperties(0L, "alt", "summary");
    draftProperties.setDraft(true);
    draftProperties.getFeaturedImage().setUploadId(null);
    draftProperties.getFeaturedImage().setId(translationCoverId);
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("draft title");
    draftPage.setContent("draft content");
    draftPage.setLang("fr");
    draftPage.setProperties(draftProperties);
    draftPage = noteService.createDraftForExistPage(draftPage, note, null, new Date().getTime(), "root");

    assertEquals(translationCoverId, draftPage.getProperties().getFeaturedImage().getId());
  }

  public void testPublishingTheUsersOwnDraftKeepsItsCover() throws Exception {
    startSessionAs("root");
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    bindMockedUploadService();
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);

    DraftPage newPageDraft = new DraftPage();
    newPageDraft.setTitle("draft of a new page");
    newPageDraft.setContent("content");
    NotePageProperties newPageDraftProperties = createNotePageProperties(0L, "alt", "summary");
    newPageDraftProperties.setDraft(true);
    newPageDraft.setProperties(newPageDraftProperties);
    newPageDraft = noteService.createDraftForNewPage(newPageDraft, new Date().getTime(), rootIdentityId);
    Long newPageDraftCoverId = newPageDraft.getProperties().getFeaturedImage().getId();
    assertTrue(newPageDraftCoverId > 0);

    Page page = new Page("testPublishedDraftCover", "testPublishedDraftCover");
    page.setContent("content");
    newPageDraft.getProperties().setDraft(true);
    page.setProperties(newPageDraft.getProperties());
    Page note = noteService.createNote(portalWiki, "Home", page, ROOT_IDENTITY);
    assertEquals(newPageDraftCoverId, note.getProperties().getFeaturedImage().getId());

    DraftPage pageDraft = new DraftPage();
    pageDraft.setTitle("draft of the page");
    pageDraft.setContent("new content");
    NotePageProperties pageDraftProperties = createNotePageProperties(0L, "alt", "summary");
    pageDraftProperties.setDraft(true);
    pageDraft.setProperties(pageDraftProperties);
    pageDraft = noteService.createDraftForExistPage(pageDraft, note, null, new Date().getTime(), "root");
    Long pageDraftCoverId = pageDraft.getProperties().getFeaturedImage().getId();
    assertFalse(newPageDraftCoverId.equals(pageDraftCoverId));

    note.setContent("new content");
    pageDraft.getProperties().setDraft(true);
    note.setProperties(pageDraft.getProperties());
    note = noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE, ROOT_IDENTITY);
    assertEquals(pageDraftCoverId, note.getProperties().getFeaturedImage().getId());
  }

  public void testPublishingADraftOfAnotherPageLeavesItsCoverOut() throws Exception {
    startSessionAs("root");
    bindMockedUploadService();
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page otherPage = noteService.createNote(portalWiki, "Home", new Page("testOtherPageDraftCover", "testOtherPageDraftCover"), ROOT_IDENTITY);
    DraftPage otherPageDraft = createCoverDraft(otherPage, null, "root");
    Long otherPageDraftCoverId = otherPageDraft.getProperties().getFeaturedImage().getId();

    Page page = new Page("testNewPageFromOtherDraft", "testNewPageFromOtherDraft");
    page.setContent("content");
    otherPageDraft.getProperties().setDraft(true);
    page.setProperties(otherPageDraft.getProperties());
    Page note = noteService.createNote(portalWiki, "Home", page, ROOT_IDENTITY);
    assertFalse(otherPageDraftCoverId.equals(note.getProperties().getFeaturedImage().getId()));
  }

  public void testADraftShowsThePagesCoverOnlyForAUserWhoCanEditThePage() throws Exception {
    startSessionAs("root");
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    identityManager.getOrCreateUserIdentity(USER_IDENTITY.getUserId());
    bindMockedUploadService();
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page page = noteService.createNote(portalWiki, "Home", new Page("testPageCoverForDrafts", "testPageCoverForDrafts"), ROOT_IDENTITY);
    Long coverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(page.getId()), "alt", "summary"),
                                                null,
                                                rootIdentityId)
                              .getFeaturedImage()
                              .getId();
    assertFalse(noteService.canEditNote(page, USER_IDENTITY.getUserId()));

    assertEquals(coverId, createPageCoverDraft(page, coverId, "root").getProperties().getFeaturedImage().getId());
    assertFalse(coverId.equals(createPageCoverDraft(page, coverId, USER_IDENTITY.getUserId()).getProperties()
                                                                                              .getFeaturedImage()
                                                                                              .getId()));
  }

  public void testPublishingATranslationDraftKeepsItsCover() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testTranslationDraftCover", "fr", ROOT_IDENTITY);
    bindMockedUploadService();

    DraftPage draft = createCoverDraft(note, "fr", "root");
    Long draftCoverId = draft.getProperties().getFeaturedImage().getId();
    Page translation = noteService.getNoteByIdAndLang(Long.valueOf(note.getId()), "fr");
    draft.getProperties().setDraft(true);
    translation.setProperties(draft.getProperties());
    noteService.createVersionOfNote(translation, "root");
    assertEquals(draftCoverId,
                 noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()), "fr", false, null, rootIdentityId, null)
                            .getId());

    // the properties of a client that does not name the draft
    draft = createCoverDraft(note, "fr", "root");
    draftCoverId = draft.getProperties().getFeaturedImage().getId();
    translation = noteService.getNoteByIdAndLang(Long.valueOf(note.getId()), "fr");
    draft.getProperties().setDraft(false);
    draft.getProperties().setNoteId(Long.parseLong(note.getId()));
    translation.setProperties(draft.getProperties());
    noteService.createVersionOfNote(translation, "root");
    assertEquals(draftCoverId,
                 noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()), "fr", false, null, rootIdentityId, null)
                            .getId());
  }

  public void testRemovingACoverASharingLanguageStillUsesKeepsItsFile() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testCoverSharedRemoval", "fr", ROOT_IDENTITY);
    bindMockedUploadService();
    Long coverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                null,
                                                rootIdentityId)
                              .getFeaturedImage()
                              .getId();
    NotePageProperties sharing = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    sharing.getFeaturedImage().setUploadId(null);
    sharing.getFeaturedImage().setId(coverId);
    assertEquals(coverId, noteService.saveNoteMetadata(sharing, "fr", rootIdentityId).getFeaturedImage().getId());

    NotePageProperties deleting = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    deleting.getFeaturedImage().setUploadId(null);
    deleting.getFeaturedImage().setId(coverId);
    deleting.getFeaturedImage().setToDelete(true);
    noteService.saveNoteMetadata(deleting, null, rootIdentityId);

    assertNotNull(fileService.getFileInfo(coverId));
    assertEquals(coverId,
                 noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()), "fr", false, null, rootIdentityId, null)
                            .getId());
  }

  public void testDeletingATranslationKeepsTheCoverFileItSharesWithTheDefaultLanguage() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testCoverSharedTranslation", "fr", ROOT_IDENTITY);
    bindMockedUploadService();
    Long coverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                null,
                                                rootIdentityId)
                              .getFeaturedImage()
                              .getId();
    NotePageProperties sharing = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    sharing.getFeaturedImage().setUploadId(null);
    sharing.getFeaturedImage().setId(coverId);
    noteService.saveNoteMetadata(sharing, "fr", rootIdentityId);

    noteService.deleteVersionsByNoteIdAndLang(Long.valueOf(note.getId()), "fr", false);

    assertNotNull(fileService.getFileInfo(coverId));
    assertEquals(coverId,
                 noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()), null, false, null, rootIdentityId, null)
                            .getId());
  }

  public void testReplacingADraftsCoverReleasesItsPreviousFile() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testDraftCoverReplaced", null, ROOT_IDENTITY);
    bindMockedUploadService();
    DraftPage draft = createCoverDraft(note, null, "root");
    Long firstCoverId = draft.getProperties().getFeaturedImage().getId();
    assertTrue(firstCoverId > 0);

    NotePageProperties replacing = createNotePageProperties(Long.parseLong(draft.getId()), "alt", "summary");
    replacing.setDraft(true);
    replacing.getFeaturedImage().setId(firstCoverId);
    Long secondCoverId = noteService.saveNoteMetadata(replacing, null, rootIdentityId).getFeaturedImage().getId();

    assertFalse(firstCoverId.equals(secondCoverId));
    assertNull(fileService.getFileInfo(firstCoverId));
    assertNotNull(fileService.getFileInfo(secondCoverId));
  }

  private Space createCoverSpace(String displayName, String manager) {
    Space space = new Space();
    space.setDisplayName(displayName);
    space.setPrettyName(displayName);
    space.setRegistration(Space.OPEN);
    space.setVisibility(Space.PUBLIC);
    return spaceService.createSpace(space, manager);
  }

  /** A draft of a new page of the space's wiki, written by root, with a cover. */
  private DraftPage createSpaceWikiCoverDraft(Space space) throws Exception {
    bindMockedUploadService();
    Wiki spaceWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    DraftPage draft = new DraftPage();
    draft.setTitle("a draft of another member");
    draft.setContent("content");
    draft.setParentPageId(noteService.getNoteOfNoteBookByName(spaceWiki.getType(), spaceWiki.getOwner(), "Home").getId());
    NotePageProperties properties = createNotePageProperties(0L, "alt", "summary");
    properties.setDraft(true);
    draft.setProperties(properties);
    draft = noteService.createDraftForNewPage(draft, new Date().getTime(), getIdentityId(ROOT_IDENTITY.getUserId()));
    assertTrue(draft.getProperties().getFeaturedImage().getId() > 0);
    return draft;
  }

  private Page publishDraft(DraftPage draft, Wiki wiki, String name, Identity publisher) throws Exception {
    Page page = new Page(name, name);
    page.setContent("content");
    draft.getProperties().setDraft(true);
    page.setProperties(draft.getProperties());
    return noteService.createNote(wiki, "Home", page, publisher);
  }

  private DraftPage forkDraft(DraftPage draft, Long coverId, String username) throws Exception {
    DraftPage edited = new DraftPage();
    edited.setId(draft.getId());
    edited.setTitle("edited");
    edited.setContent("content");
    NotePageProperties properties = createNotePageProperties(Long.parseLong(draft.getId()), "alt", "summary");
    properties.setDraft(true);
    properties.getFeaturedImage().setUploadId(null);
    properties.getFeaturedImage().setId(coverId);
    edited.setProperties(properties);
    return noteService.updateDraftForNewPage(edited, new Date().getTime(), getIdentityId(username));
  }

  public void testARedactorWhoIsNotAdministratorKeepsTheCoverOfAnotherMembersDraft() throws Exception {
    startSessionAs("root");
    Space space = createCoverSpace("coverRedactors", "root");
    identityManager.getOrCreateUserIdentity("mary");
    spaceService.addMember(space, "mary");
    spaceService.addRedactor(space, "mary");
    assertFalse(spaceService.isSuperManager("mary"));
    DraftPage draft = createSpaceWikiCoverDraft(space);
    Long coverId = draft.getProperties().getFeaturedImage().getId();
    Wiki spaceWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    assertTrue(noteService.canEditNote(noteService.getDraftNoteById(draft.getId()), "mary"));

    // publication
    Page note = publishDraft(draft, spaceWiki, "testRedactorPublishesCover", USER_IDENTITY);
    assertEquals(coverId, note.getProperties().getFeaturedImage().getId());

    // edition of the draft by the redactor
    DraftPage fork = forkDraft(draft, coverId, "mary");
    assertFalse(draft.getId().equals(fork.getId()));
    assertEquals(coverId, fork.getProperties().getFeaturedImage().getId());
  }

  public void testAMemberWhoCannotRedactLeavesTheCoverOfAnotherMembersDraftOut() throws Exception {
    startSessionAs("root");
    Space space = createCoverSpace("coverMembers", "root");
    identityManager.getOrCreateUserIdentity("mary");
    identityManager.getOrCreateUserIdentity("demo");
    spaceService.addMember(space, "mary");
    spaceService.addRedactor(space, "mary");
    spaceService.addMember(space, "demo");
    DraftPage draft = createSpaceWikiCoverDraft(space);
    Long coverId = draft.getProperties().getFeaturedImage().getId();
    assertTrue(spaceService.isRedactor(space, "mary"));
    assertTrue(spaceService.hasRedactor(space));
    assertFalse(wikiService.canManageWiki(PortalConfig.GROUP_TYPE, space.getGroupId(), "demo"));
    assertFalse(noteService.canEditNote(noteService.getDraftNoteById(draft.getId()), "demo"));

    DraftPage fork = forkDraft(draft, coverId, "demo");
    assertFalse(draft.getId().equals(fork.getId()));
    assertFalse(coverId.equals(fork.getProperties().getFeaturedImage().getId()));
  }

  public void testAUserOfAnotherWikiLeavesTheCoverOfADraftOut() throws Exception {
    startSessionAs("root");
    Space space = createCoverSpace("coverDraftWiki", "root");
    identityManager.getOrCreateUserIdentity("demo");
    Space otherSpace = createCoverSpace("coverOtherWiki", "demo");
    DraftPage draft = createSpaceWikiCoverDraft(space);
    Long coverId = draft.getProperties().getFeaturedImage().getId();
    Wiki otherWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, otherSpace.getGroupId());
    assertTrue(wikiService.canManageWiki(otherWiki.getType(), otherWiki.getOwner(), "demo"));
    assertFalse(noteService.canEditNote(noteService.getDraftNoteById(draft.getId()), "demo"));

    // publication into the wiki the user manages
    Page note = publishDraft(draft, otherWiki, "testOtherWikiPublishesCover", new Identity("demo"));
    assertFalse(coverId.equals(note.getProperties().getFeaturedImage().getId()));

    // edition of the draft
    DraftPage fork = forkDraft(draft, coverId, "demo");
    assertFalse(coverId.equals(fork.getProperties().getFeaturedImage().getId()));
  }

  public void testReplacingADraftsCoverKeepsTheFileAVersionOfItsPageStillNames() throws Exception {
    startSessionAs("root");
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testDraftCoverNamedByVersion", null, ROOT_IDENTITY);
    bindMockedUploadService();
    Long oldCoverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                   null,
                                                   rootIdentityId)
                                 .getFeaturedImage()
                                 .getId();
    noteService.createVersionOfNote(noteService.getNoteById(note.getId()), "root");
    DraftPage draft = createPageCoverDraft(note, oldCoverId, "root");
    assertEquals(oldCoverId, draft.getProperties().getFeaturedImage().getId());
    // the page moves on: its old cover is now named by its version only
    noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"), null, rootIdentityId);

    NotePageProperties replacing = createNotePageProperties(Long.parseLong(draft.getId()), "alt", "summary");
    replacing.setDraft(true);
    replacing.getFeaturedImage().setId(oldCoverId);
    Long newCoverId = noteService.saveNoteMetadata(replacing, null, rootIdentityId).getFeaturedImage().getId();

    assertFalse(oldCoverId.equals(newCoverId));
    assertNotNull(fileService.getFileInfo(oldCoverId));
  }

  public void testRemovingTheDefaultLanguagesCoverKeepsTheFileATranslationShares() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testCoverRemovedByService", "fr", ROOT_IDENTITY);
    bindMockedUploadService();
    Long coverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                null,
                                                rootIdentityId)
                              .getFeaturedImage()
                              .getId();
    NotePageProperties sharing = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    sharing.getFeaturedImage().setUploadId(null);
    sharing.getFeaturedImage().setId(coverId);
    noteService.saveNoteMetadata(sharing, "fr", rootIdentityId);

    noteService.removeNoteFeaturedImage(Long.parseLong(note.getId()), coverId, null, false, rootIdentityId);

    assertNotNull(fileService.getFileInfo(coverId));
    assertEquals(coverId,
                 noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()), "fr", false, null, rootIdentityId, null)
                            .getId());
  }

  public void testReplacingATranslationsCoverReleasesItsPreviousFile() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testTranslationCoverReplaced", "fr", ROOT_IDENTITY);
    bindMockedUploadService();
    Long defaultCoverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                       null,
                                                       rootIdentityId)
                                     .getFeaturedImage()
                                     .getId();
    Long firstCoverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                     "fr",
                                                     rootIdentityId)
                                   .getFeaturedImage()
                                   .getId();
    NotePageProperties replacing = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    replacing.getFeaturedImage().setId(firstCoverId);
    Long secondCoverId = noteService.saveNoteMetadata(replacing, "fr", rootIdentityId).getFeaturedImage().getId();
    assertFalse(firstCoverId.equals(secondCoverId));
    assertNull(fileService.getFileInfo(firstCoverId));
    assertNotNull(fileService.getFileInfo(secondCoverId));

    // a translation that shows the default language's cover leaves its file
    NotePageProperties sharing = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    sharing.getFeaturedImage().setUploadId(null);
    sharing.getFeaturedImage().setId(defaultCoverId);
    noteService.saveNoteMetadata(sharing, "fr", rootIdentityId);
    NotePageProperties replacingShared = createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary");
    replacingShared.getFeaturedImage().setId(defaultCoverId);
    noteService.saveNoteMetadata(replacingShared, "fr", rootIdentityId);
    assertNotNull(fileService.getFileInfo(defaultCoverId));
  }

  private DraftPage createCoverDraft(Page page, String lang, String username) throws Exception {
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("draft title");
    draftPage.setContent("draft content");
    draftPage.setLang(lang);
    NotePageProperties properties = createNotePageProperties(0L, "alt", "summary");
    properties.setDraft(true);
    draftPage.setProperties(properties);
    return noteService.createDraftForExistPage(draftPage, page, null, new Date().getTime(), username);
  }

  private DraftPage createPageCoverDraft(Page page, Long coverId, String username) throws Exception {
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("draft title");
    draftPage.setContent("draft content");
    NotePageProperties properties = createNotePageProperties(0L, "alt", "summary");
    properties.setDraft(true);
    properties.getFeaturedImage().setUploadId(null);
    properties.getFeaturedImage().setId(coverId);
    draftPage.setProperties(properties);
    return noteService.createDraftForExistPage(draftPage, page, null, new Date().getTime(), username);
  }

  public void testAnUploadThatCannotBeReadKeepsTheCurrentCover() throws Exception {
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    Page note = createTestNoteWithVersionLang("testCoverMissingUpload", null, ROOT_IDENTITY);
    bindMockedUploadService();
    Long coverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()), "alt", "summary"),
                                                null,
                                                rootIdentityId)
                              .getFeaturedImage()
                              .getId();

    UploadService uploadService = mock(UploadService.class);
    Field field = noteService.getClass().getDeclaredField("uploadService");
    field.setAccessible(true);
    field.set(noteService, uploadService);
    NotePageProperties saved = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(note.getId()),
                                                                                     "alt",
                                                                                     "summary"),
                                                            null,
                                                            rootIdentityId);

    assertEquals(coverId, saved.getFeaturedImage().getId());
    assertEquals(coverId,
                 noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()), null, false, null, rootIdentityId, null)
                            .getId());
  }

  public void testADraftOfAPageIsNotTurnedIntoADraftOfANewPage() throws Exception {
    startSessionAs("root");
    long rootIdentityId = getIdentityId(ROOT_IDENTITY.getUserId());
    bindMockedUploadService();
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page page = noteService.createNote(portalWiki, "Home", new Page("testPageDraftKeepsTarget", "testPageDraftKeepsTarget"), ROOT_IDENTITY);
    Long coverId = noteService.saveNoteMetadata(createNotePageProperties(Long.parseLong(page.getId()), "alt", "summary"),
                                                null,
                                                rootIdentityId)
                              .getFeaturedImage()
                              .getId();
    DraftPage pageDraft = createPageCoverDraft(page, coverId, "root");
    assertEquals(coverId, pageDraft.getProperties().getFeaturedImage().getId());

    String pageDraftId = pageDraft.getId();
    pageDraft.setTargetPageId(null);
    pageDraft.getProperties().setDraft(true);
    DraftPage newPageDraft = noteService.updateDraftForNewPage(pageDraft, new Date().getTime(), rootIdentityId);

    assertFalse(pageDraftId.equals(newPageDraft.getId()));
    assertEquals(page.getId(), noteService.getDraftNoteById(pageDraftId).getTargetPageId());
    Page newPage = new Page("testNewPageFromRetargetedDraft", "testNewPageFromRetargetedDraft");
    newPage.setContent("content");
    newPageDraft.getProperties().setDraft(true);
    newPage.setProperties(newPageDraft.getProperties());
    Page note = noteService.createNote(portalWiki, "Home", newPage, ROOT_IDENTITY);
    assertFalse(coverId.equals(note.getProperties().getFeaturedImage().getId()));
  }

  public void testGetNoteFeaturedImageInfo() throws Exception {
    Page note = createTestNoteWithVersionLang("testGetMetadataInfo", "ar", ROOT_IDENTITY);

    this.bindMockedUploadService();

    NotePageProperties notePageProperties = createNotePageProperties(Long.parseLong(note.getId()), "alt text", "summary Test");
    noteService.saveNoteMetadata(notePageProperties, null, getIdentityId(ROOT_IDENTITY.getUserId()));
    notePageProperties = createNotePageProperties(Long.parseLong(note.getId()), "alt text", "summary Test");
    noteService.saveNoteMetadata(notePageProperties, "ar", getIdentityId(ROOT_IDENTITY.getUserId()));
    NoteFeaturedImage featuredImage = noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()),
                                                                           null,
                                                                           false,
                                                                           "150x150",
                                                                           getIdentityId(ROOT_IDENTITY.getUserId()),
                                                                           null);
    NoteFeaturedImage versionLanguageFeaturedImage = noteService.getNoteFeaturedImageInfo(Long.parseLong(note.getId()),
                                                                                          "ar",
                                                                                          false,
                                                                                          "150x150",
                                                                                          getIdentityId(ROOT_IDENTITY.getUserId()),
                                                                                          null);

    assertNotNull(featuredImage);
    assertTrue(featuredImage.getLastUpdated() > 0L);
    assertNotSame(featuredImage.getId(), versionLanguageFeaturedImage.getId());
  }

  public void testCreatePageWithProperties() throws Exception {
    startSessionAs("root");
    this.bindMockedUploadService();
    NotePageProperties notePageProperties = createNotePageProperties(0L, "alt text", "summary Test");
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("test");
    draftPage.setContent("test");
    draftPage.setProperties(notePageProperties);
    draftPage = noteService.createDraftForNewPage(draftPage, new Date().getTime(), getIdentityId(ROOT_IDENTITY.getUserId()));
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);

    // case save properties of new page from new page draft
    Page page = new Page();
    page.setTitle("testSaveProperties1");
    page.setName("testSaveProperties1");
    page.setContent("test");
    page.setProperties(draftPage.getProperties());

    assertThrows(IllegalAccessException.class, () -> noteService.createNote(portalWiki, "Home", page, USER_IDENTITY));

    Page note = noteService.createNote(portalWiki, "Home", page, ROOT_IDENTITY);
    assertNotNull(note);
    assertNotNull(note.getProperties());

    notePageProperties.setFeaturedImage(null);
    page.setTitle("testSaveProperties2");
    page.setName("testSaveProperties2");
    page.setProperties(notePageProperties);
    note = noteService.createNote(portalWiki, "Home", page, ROOT_IDENTITY);
    assertNotNull(note);
    assertNotNull(note.getProperties());
  }

  public void testCreateDraftForNewPageWithProperties() throws Exception {
    this.bindMockedUploadService();
    NotePageProperties notePageProperties = createNotePageProperties(0L, "alt text", "summary Test");
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("test");
    draftPage.setContent("test");
    draftPage.setProperties(notePageProperties);
    draftPage = noteService.createDraftForNewPage(draftPage, new Date().getTime(), getIdentityId(ROOT_IDENTITY.getUserId()));
    assertNotNull(draftPage);
    assertNotNull(draftPage.getProperties());
  }

  public void testCreateDraftForExistPageWithProperties() throws Exception {
    this.bindMockedUploadService();
    NotePageProperties notePageProperties = createNotePageProperties(0L, "alt text", "summary Test");
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("test");
    draftPage.setContent("test");
    draftPage.setProperties(notePageProperties);
    Page page = new Page();
    page.setTitle("testSaveProperties3");
    page.setName("testSaveProperties3");
    page.setContent("test");
    page.setProperties(draftPage.getProperties());
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", page, ROOT_IDENTITY);
    // Case copy from target page
    draftPage = noteService.createDraftForExistPage(draftPage, note, null, new Date().getTime(), "root");
    assertNotNull(draftPage);
    assertNotNull(draftPage.getProperties());

    // Case save from the draft page
    draftPage.setId("0");
    notePageProperties.getFeaturedImage().setId(0L);
    draftPage.setProperties(notePageProperties);
    draftPage = noteService.createDraftForExistPage(draftPage, note, null, new Date().getTime(), "root");
    assertNotNull(draftPage);
    assertNotNull(draftPage.getProperties());
  }

  public void testGetVersionById() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("testGetVersionById", "testGetVersionById"), ROOT_IDENTITY);
    note.setLang("en");
    note.setTitle("english title");
    note.setContent("english content");
    noteService.createVersionOfNote(note, USER_IDENTITY.getUserId());
    PageVersion pageVersion = noteService.getPublishedVersionByPageIdAndLang(Long.valueOf(note.getId()), "en");
    assertNotNull(noteService.getPageVersionById(Long.valueOf(pageVersion.getId())));
  }

  public void testFeaturedImageWhenRemoveDraftById() throws Exception {
    startSessionAs("root");
    Space space = new Space();
    space.setDisplayName("test");
    space.setRegistration(Space.OPEN);
    space.setVisibility(Space.PUBLIC);
    space = spaceService.createSpace(space, "root");
    this.bindMockedUploadService();
    NotePageProperties notePageProperties = createNotePageProperties(0L, "alt text", "summary Test");
    notePageProperties.setDraft(true);
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("test");
    draftPage.setContent("test");
    draftPage.setWikiOwner(space.getGroupId());
    draftPage.setProperties(notePageProperties);

    // Draft not related to page
    draftPage = noteService.createDraftForNewPage(draftPage, new Date().getTime(), getIdentityId(ROOT_IDENTITY.getUserId()));
    NoteFeaturedImage featuredImage =
                                    noteService.getNoteFeaturedImageInfo(Long.valueOf(draftPage.getId()),
                                                                         null,
                                                                         true,
                                                                         null,
                                                                         getIdentityId(ROOT_IDENTITY.getUserId()),
                                                                         null);
    assertNotNull(featuredImage);
    noteService.removeDraftById(draftPage.getId());
    assertNull(fileService.getFile(featuredImage.getId()));

    // Draft related to page
    // Once deleted we should be aware of illustration assigned to parent page
    // or not
    Page page = new Page();
    page.setTitle("testRemoveImageWhenDraftRemoved");
    page.setName("testRemoveImageWhenDraftRemoved");
    page.setContent("testRemoveImageWhenDraftRemoved");
    page.setWikiOwner(space.getGroupId());

    notePageProperties = createNotePageProperties(0L, "alt text", "summary Test");
    page.setProperties(notePageProperties);
    Wiki spaceWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    Page note = noteService.createNote(spaceWiki, "Home", page, ROOT_IDENTITY);

    // Draft has same associated file with parent, it should not be deleted
    draftPage.setTargetPageId(note.getId());
    draftPage.setId(null);
    notePageProperties = note.getProperties();
    notePageProperties.setDraft(true);
    draftPage.setProperties(notePageProperties);
    draftPage = noteService.createDraftForExistPage(draftPage, note, null, new Date().getTime(), "root");
    featuredImage = noteService.getNoteFeaturedImageInfo(Long.valueOf(draftPage.getId()),
                                                         null,
                                                         true,
                                                         null,
                                                         getIdentityId(ROOT_IDENTITY.getUserId()),
                                                         null);
    assertNotNull(featuredImage);
    noteService.removeDraftById(draftPage.getId());
    assertNotNull(fileService.getFile(featuredImage.getId()));

    // Draft has different associated file, it should be deleted
    draftPage = noteService.createDraftForExistPage(draftPage, note, null, new Date().getTime(), "root");
    notePageProperties = createNotePageProperties(Long.parseLong(draftPage.getId()), "alt text", "summary Test");
    notePageProperties.setDraft(true);
    draftPage.setProperties(notePageProperties);
    draftPage = noteService.updateDraftForExistPage(draftPage, note, null, new Date().getTime(), "root");
    featuredImage = noteService.getNoteFeaturedImageInfo(Long.valueOf(draftPage.getId()),
                                                         null,
                                                         true,
                                                         null,
                                                         getIdentityId(ROOT_IDENTITY.getUserId()),
                                                         null);
    assertNotNull(featuredImage);
    noteService.removeDraftById(draftPage.getId());
    assertNull(fileService.getFile(featuredImage.getId()));
  }

  public void testGetDraftsOfWiki() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("testGetDraftsOfWiki", "testGetDraftsOfWiki"), ROOT_IDENTITY);
    Page note2 =
               noteService.createNote(portalWiki, "Home", new Page("testGetDraftsOfWiki", "testGetDraftsOfWiki"), ROOT_IDENTITY);
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("test");
    draftPage.setContent("test");
    draftPage.setWikiOwner(portalWiki.getId());
    draftPage.setParentPageId(note.getId());
    noteService.createDraftForExistPage(draftPage, note, null, new Date().getTime(), "root");
    draftPage.setParentPageId(note2.getId());
    noteService.createDraftForExistPage(draftPage, note, null, new Date().getTime(), "root");
    assertEquals(2,
                 noteService.getDraftsOfWiki(portalWiki.getOwner(), portalWiki.getType(), portalWiki.getWikiHome().getName())
                            .size());
  }

  public void testSaveHideAuthorAndHideReactionProperties() throws Exception {
    Page note = createTestNoteWithVersionLang("testMetadataHideAuthorAndHideReaction", null, ROOT_IDENTITY);

    this.bindMockedUploadService();

    NotePageProperties notePageProperties = createNotePageProperties(Long.parseLong(note.getId()), "alt text", "summary test");
    notePageProperties.setHideAuthor(true);
    notePageProperties.setHideReaction(true);
    NotePageProperties properties = noteService.saveNoteMetadata(notePageProperties,
                                                                 null,
                                                                 getIdentityId(ROOT_IDENTITY.getUserId()));
    assertEquals("summary test", properties.getSummary());
    assertTrue(properties.isHideAuthor());
    assertTrue(properties.isHideReaction());

    note.setLang("en");
    note.setTitle("en title");
    note.setContent("en content");
    noteService.createVersionOfNote(note, ROOT_IDENTITY.getUserId());
    notePageProperties = createNotePageProperties(Long.parseLong(note.getId()), "alt text en", "summary test en");
    notePageProperties.setHideAuthor(false);
    noteService.saveNoteMetadata(notePageProperties, "en", getIdentityId(ROOT_IDENTITY.getUserId()));

    // when fetch version language metadata properties we should return the
    // original note properties values in case of shared original properties
    // values
    Page savedNote = noteService.getNoteByIdAndLang(Long.valueOf(note.getId()), "en");
    assertTrue(savedNote.getProperties().isHideAuthor());
    assertTrue(properties.isHideReaction());
  }

  public void testProcessingNoteContentImages() throws Exception {
    this.bindMockedUploadService();
    // processing draft content images
    DraftPage draftPage = new DraftPage();
    draftPage.setTitle("test");
    draftPage.setContent("content include image <img cke_upload_id=\"123\" >");
    draftPage.setAttachmentObjectType(WikiDraftPageAttachmentPlugin.OBJECT_TYPE);
    draftPage = noteService.createDraftForNewPage(draftPage, new Date().getTime(), getIdentityId(ROOT_IDENTITY.getUserId()));
    assertNotNull(draftPage);
    assertNotNull(draftPage.getContent());
    String imageSrcTagSuffix = "src=\"/portal/rest/v1/social/attachments/";
    assertTrue(draftPage.getContent()
                        .contains(imageSrcTagSuffix.concat(WikiDraftPageAttachmentPlugin.OBJECT_TYPE)
                                                   .concat("/")
                                                   .concat(draftPage.getId())));
    //
    Page note = new Page();
    note.setTitle(draftPage.getTitle());
    note.setContent(draftPage.getContent());
    note.setProperties(new NotePageProperties(Long.parseLong(draftPage.getId()), null, null, false, false, true));
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    note = noteService.createNote(portalWiki, "Home", note, ROOT_IDENTITY);

    // processing note version content images
    assertNotNull(note);
    assertNotNull(note.getId());
    assertTrue(note.getContent()
                   .contains(imageSrcTagSuffix.concat(WikiPageAttachmentPlugin.OBJECT_TYPE).concat("/").concat(note.getId())));
    // processing draft for existing page content images
    DraftPage draftForExistingPage = new DraftPage();
    draftForExistingPage.setTitle(note.getTitle());
    draftForExistingPage.setContent(note.getContent());
    draftForExistingPage.setParentPageId(note.getId());
    draftForExistingPage = noteService.createDraftForExistPage(draftForExistingPage,
                                                               note,
                                                               null,
                                                               System.currentTimeMillis(),
                                                               "root");
    assertNotNull(draftForExistingPage);
    assertNotNull(draftForExistingPage.getId());
    assertTrue(draftForExistingPage.getContent()
                                   .contains(imageSrcTagSuffix.concat(WikiPageAttachmentPlugin.OBJECT_TYPE)
                                                              .concat("/".concat(note.getId()))));
  }

  public void testProcessingNoteImportedContentImages() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    String imageName = "imported96497.png";
    File extractedImage = new File(System.getProperty("java.io.tmpdir"), imageName);
    File zip = createNotesImportZip("imported_image_note",
                                    "<p>imported</p><img src=\"//-" + imageName + "-//\" >",
                                    Map.of(imageName, new byte[] { 1, 2, 3 }));
    try {
      noteService.importNotes(zip.getPath(),
                              getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome(),
                              "update",
                              ROOT_IDENTITY);

      Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", "imported_image_note");
      assertNotNull(imported);
      assertFalse(imported.getContent().contains("//-"));
      assertTrue(imported.getContent()
                         .contains("src=\"/portal/rest/v1/social/attachments/" + WikiPageAttachmentPlugin.OBJECT_TYPE + "/"
                             + imported.getId() + "/"));
      assertEquals(1, attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, imported.getId()).size());

      // The files of an imported list stay, but the import is over: no later note
      // content can import them
      Files.write(extractedImage.toPath(), new byte[] { 1, 2, 3 });
      File notesFile = File.createTempFile("notesExport_listed97346", ".json");
      Files.writeString(notesFile.toPath(), notesExportJson("listed_image_note97346", "listed"));
      noteService.importNotes(List.of(notesFile.getPath(), extractedImage.getPath()),
                              getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome(),
                              "update",
                              ROOT_IDENTITY);
      Page created = createUserNoteWithContent("root", ROOT_IDENTITY, "imported_image_reuse", "<img src=\"//-" + imageName + "-//\" >");
      assertEquals("<img src=\"//-" + imageName + "-//\" >", created.getContent());
      assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, created.getId()).isEmpty());
    } finally {
      assertTrue(zip.delete());
      Files.deleteIfExists(extractedImage.toPath());
    }
  }

  public void testImportedImageAddressOfAFileTheImportDidNotExtractIsIgnored() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    String leftoverName = "leftover96497.png";
    String ownName = "archived96497.png";
    File leftover = new File(System.getProperty("java.io.tmpdir"), leftoverName);
    File extractedImage = new File(System.getProperty("java.io.tmpdir"), ownName);
    Files.write(leftover.toPath(), new byte[] { 1, 2, 3, 4, 5 });
    Files.write(extractedImage.toPath(), new byte[] { 1, 2, 3 });
    String leftoverAddress = "<img src=\"//-" + leftoverName + "-//\" >";
    File notesFile = File.createTempFile("notesExport_leftover96497", ".json");
    Files.writeString(notesFile.toPath(),
                      notesExportJson("imported_image_leftover",
                                      leftoverAddress + "<img src=\"//-" + ownName + "-//\" >"));
    try {
      // The file of the temporary folder is not in the list: only the listed image is imported
      noteService.importNotes(List.of(notesFile.getPath(), extractedImage.getPath()),
                              getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome(),
                              "update",
                              ROOT_IDENTITY);

      Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", "imported_image_leftover");
      assertNotNull(imported);
      assertTrue(imported.getContent().startsWith(leftoverAddress));
      List<String> attachedFiles = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, imported.getId());
      assertEquals(1, attachedFiles.size());
      assertEquals(3, fileService.getFile(Long.parseLong(attachedFiles.get(0))).getFileInfo().getSize());
    } finally {
      Files.deleteIfExists(notesFile.toPath());
      Files.deleteIfExists(leftover.toPath());
      Files.deleteIfExists(extractedImage.toPath());
    }
  }

  public void testImportedImageAddressOutsideAnImportIsIgnored() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    String imageName = "notImported96497.png";
    File tempFile = new File(System.getProperty("java.io.tmpdir"), imageName);
    Files.write(tempFile.toPath(), new byte[] { 1, 2, 3 });
    String content = "<img src=\"//-" + imageName + "-//\" >";
    try {
      // A file of the temporary folder that no import extracted is not read on a note creation...
      Page note = createUserNoteWithContent("root", ROOT_IDENTITY, "imported_image_creation", content);
      assertEquals(content, note.getContent());
      assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId()).isEmpty());

      // ... nor on a content update
      note.setContent("<p>updated</p>" + content);
      note = noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT, ROOT_IDENTITY);
      assertEquals("<p>updated</p>" + content, note.getContent());
      assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId()).isEmpty());
    } finally {
      Files.deleteIfExists(tempFile.toPath());
    }
  }

  public void testImportedImageAddressLeavingTheTemporaryFolderIsIgnored() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notes96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    File secret = new File(base, "secret96497.png");
    Files.write(secret.toPath(), new byte[] { 1, 2, 3 });
    String ownImageName = "own96497.png";
    File zip = null;
    File notesFile = null;
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
    try {
      String outsideAddresses = "<img src=\"//-../secret96497.png-//\" >"
          + "<img src=\"//-" + secret.getPath() + "-//\" >"
          + "<img src=\"//-..%2fsecret96497.png-//\" >"
          + "<img src=\"//-%2e%2e%2fsecret96497.png-//\" >"
          + "<img src=\"//-..\\secret96497.png-//\" >"
          + "<img src=\"//-..-//\" >"
          + "<img src=\"//-nested96497/nested.png-//\" >";

      // From an import archive: no address leaves the folder, and the image of the archive is still imported
      zip = createNotesImportZip("imported_image_outside",
                                 outsideAddresses + "<img src=\"//-" + ownImageName + "-//\" >",
                                 Map.of(ownImageName, new byte[] { 1, 2, 3 }, "nested96497/nested.png", new byte[] { 4, 5, 6 }));
      noteService.importNotes(zip.getPath(),
                              getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome(),
                              "update",
                              ROOT_IDENTITY);
      Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", "imported_image_outside");
      assertNotNull(imported);
      assertTrue(imported.getContent().startsWith(outsideAddresses));
      assertTrue(imported.getContent()
                         .contains("src=\"/portal/rest/v1/social/attachments/" + WikiPageAttachmentPlugin.OBJECT_TYPE + "/"
                             + imported.getId() + "/"));
      List<String> attachedFiles = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, imported.getId());
      assertEquals(1, attachedFiles.size());
      assertEquals(3, fileService.getFile(Long.parseLong(attachedFiles.get(0))).getFileInfo().getSize());

      // From a list of extracted files that includes a file outside the folder, named directly or through a link
      // of the folder: still not read
      Files.createSymbolicLink(new File(tempFolder, "link96497.png").toPath(), secret.toPath());
      String listedContent = "<img src=\"//-../secret96497.png-//\" ><img src=\"//-link96497.png-//\" >";
      notesFile = new File(tempFolder, "notesExport_96497.json");
      Files.writeString(notesFile.toPath(), notesExportJson("imported_image_listed", listedContent));
      noteService.importNotes(List.of(notesFile.getPath(), secret.getPath()),
                              getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome(),
                              "update",
                              ROOT_IDENTITY);
      Page listed = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", "imported_image_listed");
      assertNotNull(listed);
      assertEquals(listedContent, listed.getContent());
      assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, listed.getId()).isEmpty());
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      if (zip != null) {
        Files.deleteIfExists(zip.toPath());
      }
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportAddsOnlyTheImagesItWrote() throws Exception {
    registerNoteAttachmentPlugins();
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("exported_images", "exported_images"), ROOT_IDENTITY);
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId(), "root", new byte[] { 1, 2, 3 });
    String leftoverName = "exportLeftover96497.png";
    File leftover = new File(System.getProperty("java.io.tmpdir"), leftoverName);
    Files.write(leftover.toPath(), new byte[] { 9, 9 });
    String leftoverAddress = "<img src=\"//-" + leftoverName + "-//\">";
    note.setContent("<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + note.getId() + "/" + fileId + "\">"
        + leftoverAddress);
    noteService.updateNote(note);
    assertTrue(noteService.getNoteById(note.getId()).getContent().contains(leftoverAddress));
    try {
      for (boolean exportAll : new boolean[] { true, false }) {
        // The attachment of the note is exported, the file of the temporary folder named by the content is not
        Map<String, byte[]> entries = readArchiveEntries(exportNotes(new String[] { note.getId() },
                                                                     exportAll));
        assertArrayEquals("exportAll=" + exportAll, new byte[] { 1, 2, 3 }, getExportedImage(entries, fileId + ".png"));
        assertFalse("exportAll=" + exportAll, entries.containsKey(leftoverName));
        assertEquals("exportAll=" + exportAll, 2, entries.size());
        // and the export does not delete it as one of its own temporary files
        assertTrue("exportAll=" + exportAll, leftover.exists());
      }
    } finally {
      Files.deleteIfExists(leftover.toPath());
    }
  }

  public void testExportIgnoresAnImageAddressLeavingTheTemporaryFolder() throws Exception {
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesExport96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    File secret = new File(base, "exportSecret96497.png");
    Files.write(secret.toPath(), new byte[] { 1, 2, 3 });
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page page = new Page("exported_outside", "exported_outside");
    page.setContent("<img src=\"//-../exportSecret96497.png-//\">"
        + "<img src=\"//-" + secret.getPath() + "-//\">"
        + "<img src=\"//-..%2fexportSecret96497.png-//\">"
        + "<img src=\"//-..-//\">");
    Page note = noteService.createNote(portalWiki, "Home", page, ROOT_IDENTITY);
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
    try {
      for (boolean exportAll : new boolean[] { true, false }) {
        Map<String, byte[]> entries = readArchiveEntries(exportNotes(new String[] { note.getId() },
                                                                     exportAll));
        // Only the notes file is in the archive, and the file outside the folder is still there
        assertEquals("exportAll=" + exportAll, 1, entries.size());
        assertTrue("exportAll=" + exportAll, entries.keySet().iterator().next().startsWith("notesExport_"));
        assertTrue("exportAll=" + exportAll, secret.exists());
      }
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportedImageIsImportedBackWhenTheTemporaryFolderIsReachedThroughALink() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    startSessionAs("root");
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesExportLink96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("linked_folder_note", "linked_folder_note"), ROOT_IDENTITY);
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId(), "root", new byte[] { 4, 5, 6 });
    note.setContent("<p>linked</p><img src=\"/portal/rest/v1/social/attachments/wikiPage/" + note.getId() + "/" + fileId
        + "\">");
    noteService.updateNote(note);
    // The export and the import write their files through the link, and register the real paths of the files
    System.setProperty("java.io.tmpdir", linkTo(tempFolder, "tmpLink").getPath());
    try {
      byte[] archive = exportNotes(new String[] { note.getId() }, true);
      assertArrayEquals(new byte[] { 4, 5, 6 }, getExportedImage(readArchiveEntries(archive), fileId + ".png"));

      File zip = File.createTempFile("notesExportLinkedFolder", ".zip");
      Files.write(zip.toPath(), archive);
      noteService.importNotes(zip.getPath(),
                              getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome(),
                              "update",
                              ROOT_IDENTITY);
      Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", note.getName());
      assertNotNull(imported);
      assertNotEquals(note.getId(), imported.getId());
      List<String> attachedFiles = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, imported.getId());
      assertEquals(1, attachedFiles.size());
      assertEquals(3, fileService.getFile(Long.parseLong(attachedFiles.get(0))).getFileInfo().getSize());
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportedImageIsImportedBack() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    startSessionAs("root");
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesExportRoundTrip96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("round_trip_note", "round_trip_note"), ROOT_IDENTITY);
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId(), "root", new byte[] { 1, 2, 3 });
    note.setContent("<p>round trip</p><img src=\"/portal/rest/v1/social/attachments/wikiPage/" + note.getId() + "/" + fileId
        + "\">");
    noteService.updateNote(note);
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
    try {
      File zip = new File(base, "notesExportRoundTrip.zip");
      Files.write(zip.toPath(), exportNotes(new String[] { note.getId() }, true));
      noteService.importNotes(zip.getPath(),
                              getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome(),
                              "update",
                              ROOT_IDENTITY);

      Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", note.getName());
      assertNotNull(imported);
      assertNotEquals(note.getId(), imported.getId());
      assertFalse(imported.getContent().contains("//-"));
      List<String> attachedFiles = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, imported.getId());
      assertEquals(1, attachedFiles.size());
      assertEquals(3, fileService.getFile(Long.parseLong(attachedFiles.get(0))).getFileInfo().getSize());
      assertTrue(imported.getContent()
                         .contains("src=\"/portal/rest/v1/social/attachments/" + WikiPageAttachmentPlugin.OBJECT_TYPE + "/"
                             + imported.getId() + "/" + attachedFiles.get(0) + "\""));
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportDeletesTheImagesItWroteWhenTheProcessingOfANoteFails() throws Exception {
    registerNoteAttachmentPlugins();
    startSessionAs("root");
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesExportFailure96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("failing_export_note", "failing_export_note"), ROOT_IDENTITY);
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId(), "root", new byte[] { 7, 7 });
    note.setContent("<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + note.getId() + "/" + fileId + "\">");
    noteService.updateNote(note);
    // The processor of the content fails once the image of the note is written to the temporary folder: the
    // note is exported without the image address, or not at all
    AtomicInteger imagesWrittenBeforeTheFailure = new AtomicInteger();
    HTMLUploadImageProcessor processor = mock(HTMLUploadImageProcessor.class);
    when(processor.processImagesForExport(anyString())).thenAnswer(invocation -> {
      if (imagesOf(tempFolder, fileId).length == 1) {
        imagesWrittenBeforeTheFailure.incrementAndGet();
      }
      throw new IllegalArgumentException("Cannot process the content");
    });
    Object initialProcessor = setExportImageProcessor(processor);
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
    try {
      for (boolean exportAll : new boolean[] { true, false }) {
        exportNotes(new String[] { note.getId() }, exportAll);
        assertNoImageSoon("exportAll=" + exportAll, tempFolder, fileId);
      }
      assertEquals(2, imagesWrittenBeforeTheFailure.get());
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      setExportImageProcessor(initialProcessor);
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportAddsTheImagesTheContentProcessorWrote() throws Exception {
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesProcessor96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    File secret = new File(base, "processorSecret96497.png");
    Files.write(secret.toPath(), new byte[] { 1, 2, 3 });
    String leftoverName = "processorLeftover96497.png";
    File leftover = new File(tempFolder, leftoverName);
    Files.write(leftover.toPath(), new byte[] { 9, 9 });
    String linkName = "processorLink96497.png";
    File link = new File(tempFolder, linkName);
    Files.createSymbolicLink(link.toPath(), secret.toPath());
    String writtenName = "processorWritten96497.png";
    File written = new File(tempFolder, writtenName);
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page page = new Page("exported_processor_images", "exported_processor_images");
    page.setContent("<img src=\"//-" + leftoverName + "-//\">");
    Page created = noteService.createNote(portalWiki, "Home", page, ROOT_IDENTITY);
    // The processor of the content writes a file of the temporary folder and adds its marker to the content,
    // and its output also names, by markers that its input did not hold, a file outside the folder and a link
    // of the folder to a file outside it
    HTMLUploadImageProcessor processor = mock(HTMLUploadImageProcessor.class);
    when(processor.processImagesForExport(anyString())).thenAnswer(invocation -> {
      Files.write(new File(System.getProperty("java.io.tmpdir"), writtenName).toPath(), new byte[] { 7, 8 });
      return invocation.getArgument(0, String.class) + "<img src=\"//-" + writtenName + "-//\">"
          + "<img src=\"//-../processorSecret96497.png-//\">" + "<img src=\"//-" + linkName + "-//\">";
    });
    Object initialProcessor = setExportImageProcessor(processor);
    // The temporary folder is reached through a link, as the real path of a file is what an export registers
    System.setProperty("java.io.tmpdir", linkTo(tempFolder, "tmpLink").getPath());
    try {
      for (boolean exportAll : new boolean[] { true, false }) {
        Map<String, byte[]> entries = readArchiveEntries(exportNotes(new String[] { created.getId() },
                                                                     exportAll));
        // The file the processor wrote is exported and then deleted as a temporary file of the export...
        assertArrayEquals("exportAll=" + exportAll, new byte[] { 7, 8 }, getExportedImage(entries, writtenName));
        assertFalse("exportAll=" + exportAll, written.exists());
        assertEquals("exportAll=" + exportAll, 0, tempFolder.listFiles((folder, name) -> name.endsWith(writtenName)).length);
        // ... the marker the content already held, and the ones that leave the folder, name no file of the export
        assertEquals("exportAll=" + exportAll, 2, entries.size());
        assertFalse("exportAll=" + exportAll, entries.containsKey(leftoverName));
        assertTrue("exportAll=" + exportAll, leftover.exists());
        assertTrue("exportAll=" + exportAll, secret.exists());
        assertTrue("exportAll=" + exportAll, Files.isSymbolicLink(link.toPath()));
      }
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      setExportImageProcessor(initialProcessor);
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportAddsOnlyTheFilesTheContentProcessorWroteWhateverSurroundsTheirMarkers() throws Exception {
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesProcessorText96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    String victimName = "victim96497.png";
    File victim = new File(tempFolder, victimName);
    Files.write(victim.toPath(), new byte[] { 9, 9 });
    String address1 = "/portal/rest/images/repository/collaboration/0a1b2c3d4e5f60718293a4b5c6d7e8f9";
    String address2 = "/portal/rest/images/repository/collaboration/f9e8d7c6b5a4938271605f4e3d2c1b0a";
    Map<String, String> writtenNames = Map.of(address1, "written1_96497.png", address2, "written2_96497.png");
    // The text of a note that, with the markers of the processor, forms the marker of a file it did not write:
    // the start of a marker before an address, a marker right after an address, and the start of a marker that
    // swallows the marker of an address. Each address is followed by a quote, as the processor expects
    String[] contents = { "<img src=\"//-" + victimName + "-" + address1 + "\">",
        "<img src=\"" + address1 + "\">//-" + victimName + "-//",
        "//-a-" + address1 + "\"-" + victimName + "-" + address2 + "\"" };
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Object initialProcessor = setExportImageProcessor(imageProcessorWriting(writtenNames));
    System.setProperty("java.io.tmpdir", linkTo(tempFolder, "tmpLink").getPath());
    try {
      for (int i = 0; i < contents.length; i++) {
        Page page = new Page("exported_processor_text_" + i, "exported_processor_text_" + i);
        page.setContent(contents[i]);
        Page created = noteService.createNote(portalWiki, "Home", page, ROOT_IDENTITY);
        assertEquals(contents[i], noteService.getNoteById(created.getId()).getContent());
        for (boolean exportAll : new boolean[] { true, false }) {
          String message = "content " + i + ", exportAll=" + exportAll;
          Map<String, byte[]> entries = readArchiveEntries(exportNotes(new String[] { created.getId() },
                                                                       exportAll));
          int writtenFiles = 0;
          for (Map.Entry<String, String> image : writtenNames.entrySet()) {
            if (contents[i].contains(image.getKey())) {
              // The files of the processor are exported, and deleted as temporary files of the export
              writtenFiles++;
              assertArrayEquals(message,
                                image.getKey().getBytes(StandardCharsets.UTF_8),
                                getExportedImage(entries, image.getValue()));
              assertEquals(message, 0, tempFolder.listFiles((folder, name) -> name.endsWith(image.getValue())).length);
            }
          }
          // The file the text of the note names is not exported, and not deleted
          assertFalse(message, entries.containsKey(victimName));
          assertEquals(message, 1 + writtenFiles, entries.size());
          assertTrue(message, victim.exists());
        }
      }
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      setExportImageProcessor(initialProcessor);
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportKeepsApartTheImagesOfTheSameNameTheContentProcessorWrote() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    startSessionAs("root");
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesProcessorNames96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    String imageName = "sameName96497.png";
    String addressOfA = "/portal/rest/images/repository/collaboration/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    String addressOfB = "/portal/rest/images/repository/collaboration/bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page pageA = new Page("same_image_name_a", "same_image_name_a");
    pageA.setContent("<p>a</p><img src=\"" + addressOfA + "\">");
    Page noteA = noteService.createNote(portalWiki, "Home", pageA, ROOT_IDENTITY);
    Page pageB = new Page("same_image_name_b", "same_image_name_b");
    pageB.setContent("<p>b</p><img src=\"" + addressOfB + "\">");
    Page noteB = noteService.createNote(portalWiki, "Home", pageB, ROOT_IDENTITY);
    // The processor writes the images of two notes under the same name
    Object initialProcessor = setExportImageProcessor(imageProcessorWriting(Map.of(addressOfA, imageName, addressOfB, imageName)));
    System.setProperty("java.io.tmpdir", linkTo(tempFolder, "tmpLink").getPath());
    try {
      byte[] archive = exportNotes(new String[] { noteA.getId(), noteB.getId() }, true);

      // Each image is in the archive, with its bytes, under a name of its own, and no file is left behind
      Map<String, byte[]> entries = readArchiveEntries(archive);
      assertEquals(3, entries.size());
      assertFalse(entries.containsKey(imageName));
      assertEquals(Set.of(addressOfA, addressOfB),
                   entries.entrySet()
                          .stream()
                          .filter(entry -> entry.getKey().endsWith("_" + imageName))
                          .map(entry -> new String(entry.getValue(), StandardCharsets.UTF_8))
                          .collect(Collectors.toSet()));
      assertEquals(0, tempFolder.listFiles((folder, name) -> name.endsWith(imageName)).length);

      // and the archive, imported, gives each note the image it was exported with
      File zip = File.createTempFile("notesExportSameName", ".zip");
      Files.write(zip.toPath(), archive);
      noteService.importNotes(zip.getPath(),
                              getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root").getWikiHome(),
                              "update",
                              ROOT_IDENTITY);
      Page[] exportedNotes = { noteA, noteB };
      String[] exportedAddresses = { addressOfA, addressOfB };
      for (int i = 0; i < exportedNotes.length; i++) {
        Page imported = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "root", exportedNotes[i].getName());
        assertNotNull(imported);
        assertFalse(imported.getContent().contains("//-"));
        List<String> attachedFiles = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, imported.getId());
        assertEquals(1, attachedFiles.size());
        assertEquals(exportedAddresses[i],
                     new String(fileService.getFile(Long.parseLong(attachedFiles.get(0))).getAsStream().readAllBytes(),
                                StandardCharsets.UTF_8));
      }
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      setExportImageProcessor(initialProcessor);
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportGivesTheAttachmentImageOfEachExportAFileNameOfItsOwn() throws Exception {
    registerNoteAttachmentPlugins();
    startSessionAs("root");
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesImageNames96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("own_name_note", "own_name_note"), ROOT_IDENTITY);
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId(), "root", new byte[] { 1, 2, 3 });
    note.setContent("<p>shared</p><img src=\"/portal/rest/v1/social/attachments/wikiPage/" + note.getId() + "/" + fileId + "\">");
    noteService.updateNote(note);
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
    try {
      Set<String> imageNames = new HashSet<>();
      for (int i = 0; i < 4; i++) {
        Map<String, byte[]> entries = readArchiveEntries(exportNotes(new String[] { note.getId() }, i % 2 == 0));
        // Each export archives the image under a name no other export gives it, and its notes file names that entry
        String imageName = getExportedImageName(entries, fileId + ".png");
        assertArrayEquals("export " + i, new byte[] { 1, 2, 3 }, entries.get(imageName));
        assertTrue("export " + i, getNotesFile(entries).contains("//-" + imageName + "-//"));
        assertTrue("export " + i + " gave the image a name that another export gave", imageNames.add(imageName));
      }
      assertEquals(0, imagesOf(tempFolder, fileId).length);
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportKeepsItsAttachmentImageWhenAnotherExportOfTheSameImageEnds() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    startSessionAs("root");
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesImageEnds96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("kept_image_note", "kept_image_note"), ROOT_IDENTITY);
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId(), "root", new byte[] { 1, 2, 3 });
    note.setContent("<p>shared</p><img src=\"/portal/rest/v1/social/attachments/wikiPage/" + note.getId() + "/" + fileId + "\">");
    noteService.updateNote(note);
    String[] noteIds = { note.getId() };
    Object initialProcessor = setExportImageProcessor(mock(HTMLUploadImageProcessor.class));
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
    try {
      for (boolean exportAll : new boolean[] { true, false }) {
        int exportId = exportAll ? 296550 : 296551;
        int otherExportId = exportId + 10;
        AtomicBoolean otherExportPending = new AtomicBoolean(true);
        AtomicReference<String> otherExportImage = new AtomicReference<>();
        AtomicInteger imagesWhileBothExportsRun = new AtomicInteger();
        HTMLUploadImageProcessor processor = mock(HTMLUploadImageProcessor.class);
        // The export has written the image of the note when its content reaches the processor: another export of the
        // same note, running at that moment, writes its own image and ends, which deletes the files it wrote
        when(processor.processImagesForExport(anyString())).thenAnswer(invocation -> {
          if (otherExportPending.getAndSet(false)) {
            ExportThread otherExport = new ExportThread(noteService,
                                                        wikiService,
                                                        notesExportService,
                                                        processor,
                                                        new ExportData(otherExportId, noteIds, exportAll, ROOT_IDENTITY),
                                                        fileService,
                                                        attachmentService);
            otherExportImage.set(otherExport.processImagesForExport(note));
            imagesWhileBothExportsRun.set(imagesOf(tempFolder, fileId).length);
            otherExport.processExport(otherExportId, noteIds, exportAll, ROOT_IDENTITY);
          }
          return invocation.getArgument(0, String.class);
        });
        setExportImageProcessor(processor);

        Map<String, byte[]> entries = readArchiveEntries(exportNotes(noteIds, exportAll));

        // The archive of the export holds its image, which the end of the other export did not delete or replace,
        // and the other export wrote the image under another name
        String message = "exportAll=" + exportAll;
        String imageName = StringUtils.substringBetween(getNotesFile(entries), "//-", "-//");
        assertNotNull(message, imageName);
        assertArrayEquals(message, new byte[] { 1, 2, 3 }, entries.get(imageName));
        assertEquals(message, 0, imagesOf(tempFolder, fileId).length);
        // and the two exports did hold their images at the same time, under two names
        assertNotNull(message, otherExportImage.get());
        assertFalse(message, otherExportImage.get().contains(imageName));
        assertEquals(message, 2, imagesWhileBothExportsRun.get());
      }
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      setExportImageProcessor(initialProcessor);
      FileUtils.deleteDirectory(base);
    }
  }

  public void testExportDeletesTheAttachmentImageItFailedToWrite() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    startSessionAs("root");
    String initialTempFolder = System.getProperty("java.io.tmpdir");
    File base = Files.createTempDirectory("notesImageFailedWrite96497").toFile();
    File tempFolder = new File(base, "tmp");
    assertTrue(tempFolder.mkdir());
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("failed_write_note", "failed_write_note"), ROOT_IDENTITY);
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId(), "root", new byte[] { 1, 2, 3 });
    String address = "/portal/rest/v1/social/attachments/wikiPage/" + note.getId() + "/" + fileId;
    note.setContent("<img src=\"" + address + "\">");
    noteService.updateNote(note);
    // The storage of the image fails once the first byte is read
    FileItem failingImage = mock(FileItem.class);
    when(failingImage.getFileInfo()).thenReturn(fileService.getFileInfo(Long.parseLong(fileId)));
    when(failingImage.getAsStream()).thenReturn(streamFailingAfterOneByte());
    FileService failingFileService = mock(FileService.class);
    when(failingFileService.getFile(Long.parseLong(fileId))).thenReturn(failingImage);
    HTMLUploadImageProcessor processor = mock(HTMLUploadImageProcessor.class);
    when(processor.processImagesForExport(anyString())).thenAnswer(invocation -> invocation.getArgument(0, String.class));
    System.setProperty("java.io.tmpdir", tempFolder.getPath());
    try {
      ExportThread export = new ExportThread(noteService,
                                             wikiService,
                                             notesExportService,
                                             processor,
                                             new ExportData(296560, new String[] { note.getId() }, true, ROOT_IDENTITY),
                                             failingFileService,
                                             attachmentService);
      // The note is exported with the address of its image, as no image was written, and the export that ends deletes
      // the part of the image it wrote
      assertTrue(export.processImagesForExport(note).contains(address));
      assertEquals(1, imagesOf(tempFolder, fileId).length);
      export.processExport(296560, new String[] { note.getId() }, true, ROOT_IDENTITY);
      assertEquals(0, imagesOf(tempFolder, fileId).length);
    } finally {
      System.setProperty("java.io.tmpdir", initialTempFolder);
      FileUtils.deleteDirectory(base);
    }
  }

  private Object setExportImageProcessor(Object processor) throws ReflectiveOperationException {
    Field processorField = notesExportService.getClass().getDeclaredField("htmlUploadImageProcessor");
    processorField.setAccessible(true);
    Object initialProcessor = processorField.get(notesExportService);
    processorField.set(notesExportService, processor);
    return initialProcessor;
  }

  private static File linkTo(File folder, String linkName) throws IOException {
    return Files.createSymbolicLink(new File(folder.getParentFile(), linkName).toPath(), folder.toPath()).toFile();
  }

  private static File[] imagesOf(File folder, String fileId) {
    return folder.listFiles((dir, name) -> name.endsWith(fileId + ".png"));
  }

  private static InputStream streamFailingAfterOneByte() {
    return new InputStream() {
      private boolean read;

      @Override
      public int read() throws IOException {
        if (read) {
          throw new IOException("Cannot read the image");
        }
        read = true;
        return 1;
      }
    };
  }

  private static void assertNoImageSoon(String message, File folder, String fileId) throws InterruptedException {
    long deadline = System.currentTimeMillis() + 10_000;
    while (imagesOf(folder, fileId).length > 0 && System.currentTimeMillis() < deadline) {
      Thread.sleep(20);
    }
    assertEquals(message + ": " + Arrays.toString(imagesOf(folder, fileId)) + " is still in the temporary folder",
                 0,
                 imagesOf(folder, fileId).length);
  }

  private byte[] exportNotes(String[] noteIds, boolean exportAll) throws Exception {
    return fetchExportedNotes(notesExportService.startExportNotes(noteIds, exportAll, ROOT_IDENTITY));
  }

  private byte[] fetchExportedNotes(int exportId) throws Exception {
    long deadline = System.currentTimeMillis() + 30_000;
    while (!"ZIP_CREATED".equals(notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus())) {
      if (System.currentTimeMillis() > deadline) {
        fail("The export " + exportId + " did not complete within 30 seconds");
      }
      Thread.sleep(20);
    }
    return notesExportService.getExportedNotes(exportId, ROOT_IDENTITY.getUserId());
  }

  /**
   * A content processor that writes the image of each address it finds into the
   * temporary folder, and replaces each exact address with the marker of that
   * file. The bytes of an image are its address.
   */
  private HTMLUploadImageProcessor imageProcessorWriting(Map<String, String> fileNamesByAddress) {
    HTMLUploadImageProcessor processor = mock(HTMLUploadImageProcessor.class);
    when(processor.processImagesForExport(anyString())).thenAnswer(invocation -> {
      String content = invocation.getArgument(0, String.class);
      for (Map.Entry<String, String> image : fileNamesByAddress.entrySet()) {
        if (content.contains(image.getKey())) {
          Files.write(new File(System.getProperty("java.io.tmpdir"), image.getValue()).toPath(),
                      image.getKey().getBytes(StandardCharsets.UTF_8));
          content = content.replace(image.getKey(), "//-" + image.getValue() + "-//");
        }
      }
      return content;
    });
    return processor;
  }

  private static byte[] getExportedImage(Map<String, byte[]> entries, String fileName) {
    return entries.get(getExportedImageName(entries, fileName));
  }

  private static String getExportedImageName(Map<String, byte[]> entries, String fileName) {
    List<String> names = entries.keySet().stream().filter(name -> name.endsWith("_" + fileName)).toList();
    assertEquals("The entries named after " + fileName + ": " + names, 1, names.size());
    return names.get(0);
  }

  private static String getNotesFile(Map<String, byte[]> entries) {
    List<String> names = entries.keySet().stream().filter(name -> name.endsWith(".json")).toList();
    assertEquals("The notes files of the archive: " + names, 1, names.size());
    return new String(entries.get(names.get(0)), StandardCharsets.UTF_8);
  }

  private static Map<String, byte[]> readArchiveEntries(byte[] zip) throws IOException {
    Map<String, byte[]> contents = new HashMap<>();
    try (ZipInputStream entries = new ZipInputStream(new ByteArrayInputStream(zip))) {
      ZipEntry entry;
      while ((entry = entries.getNextEntry()) != null) {
        if (!entry.isDirectory()) {
          contents.put(entry.getName(), entries.readAllBytes());
        }
      }
    }
    return contents;
  }

  private File createNotesImportZip(String noteName, String content, Map<String, byte[]> files) throws IOException {
    File zip = File.createTempFile("notesExportImages", ".zip");
    try (ZipOutputStream zipOut = new ZipOutputStream(new FileOutputStream(zip))) {
      zipOut.putNextEntry(new ZipEntry("notesExport_" + new Date().getTime() + ".json"));
      zipOut.write(notesExportJson(noteName, content).getBytes(StandardCharsets.UTF_8));
      zipOut.closeEntry();
      for (Map.Entry<String, byte[]> file : files.entrySet()) {
        zipOut.putNextEntry(new ZipEntry(file.getKey()));
        zipOut.write(file.getValue());
        zipOut.closeEntry();
      }
    }
    return zip;
  }

  private static String notesExportJson(String noteName, String content) {
    return "{\"exportDate\":" + new Date().getTime() + ",\"notes\":[{\"name\":" + jsonString(noteName) + ",\"title\":"
        + jsonString(noteName) + ",\"content\":" + jsonString(content) + "}]}";
  }

  private static String jsonString(String value) {
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }

  private Page createUserNoteWithContent(String username, Identity identity, String name, String content) throws Exception {
    Page note = new Page(name, name);
    note.setContent(content);
    return noteService.createNote(getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, username), "Home", note, identity);
  }

  @SneakyThrows
  public void testUpdateNotesPosition() {
    Identity root = ROOT_IDENTITY;
    Identity mary = USER_IDENTITY;

    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);

    Page note1 = new Page("dragged_note", "dragged_note");
    note1 = noteService.createNote(portalWiki, "Home", note1, root);

    Page note2 = new Page("other_note", "other_note");
    note2 = noteService.createNote(portalWiki, "Home", note2, root);

    assertNotNull(noteService.getNoteById(note1.getId()));

    NoteReorder validReorder = new NoteReorder();
    validReorder.setPageId(note1.getId());
    validReorder.setWikiType(PortalConfig.PORTAL_TYPE);
    validReorder.setWikiOwner(PORTAL_NAME);
    validReorder.setSourceParentId("1");
    validReorder.setTargetParentId("1");
    validReorder.setTargetOrderedIds(Arrays.asList(note2.getId(), note1.getId()));

    noteService.updateNotesPosition(validReorder, root);

    NoteReorder reorder1 = new NoteReorder();
    reorder1.setPageId(String.valueOf(Long.MAX_VALUE));

    Exception notFoundException = assertThrows(Exception.class, () -> {
      noteService.updateNotesPosition(reorder1, root);
    });
    assertEquals("Note to update not found", notFoundException.getMessage());

    NoteReorder reorder2 = new NoteReorder();
    reorder2.setPageId(note1.getId());

    IllegalAccessException accessException = assertThrows(IllegalAccessException.class, () -> {
      noteService.updateNotesPosition(reorder2, mary);
    });
    assertEquals("User does not have edit the note.", accessException.getMessage());
  }

  public void testSaveNoteMetadataChecksEditPermission() throws Exception {
    Wiki wiki = new Wiki(PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(wiki, "Home", new Page("testMetadataAcl", "testMetadataAcl"), ROOT_IDENTITY);

    IdentityRegistry identityRegistry = getContainer().getComponentInstanceOfType(IdentityRegistry.class);
    Identity plainUser = new Identity("plainUser", Arrays.asList(new MembershipEntry(USERS_GROUP, "*")));
    identityRegistry.register(plainUser);

    // sanity: the plain user can view the note (classic's access permission) but is not its manager
    assertNotNull(noteService.getNoteById(note.getId(), plainUser));

    NotePageProperties adminProps = new NotePageProperties();
    adminProps.setNoteId(Long.parseLong(note.getId()));
    adminProps.setSummary("root's summary");
    NotePageProperties saved = noteService.saveNoteMetadata(adminProps, null, ROOT_IDENTITY);
    assertEquals("root's summary", saved.getSummary());

    NotePageProperties userProps = new NotePageProperties();
    userProps.setNoteId(Long.parseLong(note.getId()));
    userProps.setSummary("denied");
    assertThrows(IllegalAccessException.class, () -> noteService.saveNoteMetadata(userProps, null, plainUser));
  }

  public void testDeleteTranslationChecksEditPermission() throws Exception {
    Wiki wiki = new Wiki(PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(wiki, "Home", new Page("testTranslationAcl", "testTranslationAcl"), ROOT_IDENTITY);
    note.setLang("fr");
    noteService.createVersionOfNote(note, "root");
    Long noteId = Long.valueOf(note.getId());
    Page rootNote = createUserNote("root", ROOT_IDENTITY, "hiddenTranslationNote");

    IdentityRegistry identityRegistry = getContainer().getComponentInstanceOfType(IdentityRegistry.class);
    Identity plainUser = new Identity("plainUser", Arrays.asList(new MembershipEntry(USERS_GROUP, "*")));
    identityRegistry.register(plainUser);
    // sanity: the plain user can view the portal note but is not its manager
    assertNotNull(noteService.getNoteById(note.getId(), plainUser));

    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.deleteTranslation(Long.valueOf(rootNote.getId()), "fr", plainUser));
    assertThrows(ObjectNotFoundException.class, () -> noteService.deleteTranslation(Long.MAX_VALUE, "fr", plainUser));
    assertThrows(IllegalAccessException.class, () -> noteService.deleteTranslation(noteId, "fr", plainUser));
    assertTrue(noteService.getPageAvailableTranslationLanguages(noteId, false).contains("fr"));

    noteService.deleteTranslation(noteId, "fr", ROOT_IDENTITY);
    assertFalse(noteService.getPageAvailableTranslationLanguages(noteId, false).contains("fr"));

    // A page note, owned by the system, is decided on the page's settings rights
    LayoutService layoutService = getContainer().getComponentInstanceOfType(LayoutService.class);
    CMSService cmsService = getContainer().getComponentInstanceOfType(CMSServiceImpl.class);
    String pageName = "testTranslationPage";
    PageKey pageKey = new PageKey("portal", PORTAL_NAME, pageName);
    layoutService.save(new PageContext(pageKey,
                                       new PageState(pageName,
                                                     null,
                                                     false,
                                                     null,
                                                     Collections.singletonList(UserACL.EVERYONE),
                                                     "*:/platform/web-contributors")));
    Page pageNote = new Page("testTranslationPageNote", "testTranslationPageNote");
    pageNote.setOwner(IdentityConstants.SYSTEM);
    // the 3-argument creation keeps the owner, as NotePageViewService creates a page note
    Page home = noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, PORTAL_NAME, "Home");
    pageNote = noteService.createNote(wiki, home, pageNote);
    assertEquals(IdentityConstants.SYSTEM, pageNote.getOwner());
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE,
                               pageNote.getName(),
                               pageKey.format(),
                               0l,
                               getIdentityId("root"));
    pageNote.setLang("fr");
    noteService.createVersionOfNote(pageNote, "root");
    Long pageNoteId = Long.valueOf(pageNote.getId());
    Identity pageEditor = new Identity("pageEditor", Arrays.asList(new MembershipEntry("/platform/web-contributors", "*")));
    identityRegistry.register(pageEditor);
    // sanity: the page's editor has no edit right on the portal, only the page setting's
    assertFalse(noteService.canEditNote(note, "pageEditor"));
    assertTrue(noteService.canEditNote(pageNote, "pageEditor"));

    assertThrows(IllegalAccessException.class, () -> noteService.deleteTranslation(pageNoteId, "fr", plainUser));
    assertTrue(noteService.getPageAvailableTranslationLanguages(pageNoteId, false).contains("fr"));
    noteService.deleteTranslation(pageNoteId, "fr", pageEditor);
    assertFalse(noteService.getPageAvailableTranslationLanguages(pageNoteId, false).contains("fr"));
  }

  public void testUserNoteMoveRefusedUnderNoteTheUserCannotEdit() throws Exception {
    Page maryNote = createUserNote("mary", USER_IDENTITY, "moveRefusedOwn");
    Page rootNote = createUserNote("root", ROOT_IDENTITY, "moveRefusedForeign");

    assertThrows(IllegalAccessException.class,
                 () -> noteService.moveNote(noteParams("mary", maryNote), noteParams("root", rootNote), USER_IDENTITY));
    assertEquals(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "mary", "Home").getId(),
                 noteService.getNoteById(maryNote.getId()).getParentPageId());

    NoteReorder reorder = reorder(maryNote, noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "mary", "Home"), rootNote);
    assertThrows(IllegalAccessException.class, () -> noteService.updateNotesPosition(reorder, USER_IDENTITY));
    assertEquals(noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "mary", "Home").getId(),
                 noteService.getNoteById(maryNote.getId()).getParentPageId());
  }

  public void testUserNoteMoveRefusedUnderItselfOrItsDescendants() throws Exception {
    Page parent = createUserNote("mary", USER_IDENTITY, "moveTreeParent");
    Page home = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "mary", "Home");
    Wiki maryWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "mary");
    Page child = noteService.createNote(maryWiki, parent.getName(), new Page("moveTreeChild", "moveTreeChild"), USER_IDENTITY);
    Page grandChild = noteService.createNote(maryWiki, child.getName(), new Page("moveTreeGrandChild", "moveTreeGrandChild"), USER_IDENTITY);

    for (Page destination : List.of(parent, child, grandChild)) {
      assertThrows(IllegalArgumentException.class,
                   () -> noteService.moveNote(noteParams("mary", parent), noteParams("mary", destination), USER_IDENTITY));
      NoteReorder reorder = reorder(parent, home, destination);
      assertThrows(IllegalArgumentException.class, () -> noteService.updateNotesPosition(reorder, USER_IDENTITY));
    }
    assertEquals(home.getId(), noteService.getNoteById(parent.getId()).getParentPageId());
    assertEquals(parent.getId(), noteService.getNoteById(child.getId()).getParentPageId());
    assertEquals(child.getId(), noteService.getNoteById(grandChild.getId()).getParentPageId());
  }

  public void testUserNoteMoveAllowedBetweenNotesTheUserCanEdit() throws Exception {
    Page moved = createUserNote("mary", USER_IDENTITY, "moveAllowedMoved");
    Page target = createUserNote("mary", USER_IDENTITY, "moveAllowedTarget");
    Page reordered = createUserNote("mary", USER_IDENTITY, "moveAllowedReordered");
    Page home = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "mary", "Home");

    assertTrue(noteService.moveNote(noteParams("mary", moved), noteParams("mary", target), USER_IDENTITY));
    assertEquals(target.getId(), noteService.getNoteById(moved.getId()).getParentPageId());

    noteService.updateNotesPosition(reorder(reordered, home, target), USER_IDENTITY);
    assertEquals(target.getId(), noteService.getNoteById(reordered.getId()).getParentPageId());
  }

  public void testUserNoteMoveIntoSpaceNotebookFollowsTheRedactRight() throws Exception {
    Space restricted = createMarySpace("moveRestrictedSpace", true);
    Space open = createMarySpace("moveOpenSpace", false);
    Wiki restrictedWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, restricted.getGroupId());
    Wiki openWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, open.getGroupId());
    Page restrictedNote = noteService.createNote(restrictedWiki, "Home", new Page("moveSpaceRestricted", "moveSpaceRestricted"), ROOT_IDENTITY);
    Page openNote = noteService.createNote(openWiki, "Home", new Page("moveSpaceOpen", "moveSpaceOpen"), ROOT_IDENTITY);
    Page refused = createUserNote("mary", USER_IDENTITY, "moveToRestrictedSpace");
    Page home = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "mary", "Home");
    Page allowed = createUserNote("mary", USER_IDENTITY, "moveToOpenSpace");

    assertThrows(IllegalAccessException.class,
                 () -> noteService.moveNote(noteParams("mary", refused),
                                            spaceNoteParams(restricted, restrictedNote),
                                            USER_IDENTITY));
    assertThrows(IllegalAccessException.class,
                 () -> noteService.updateNotesPosition(reorder(refused, home, restrictedNote), USER_IDENTITY));
    assertEquals(home.getId(), noteService.getNoteById(refused.getId()).getParentPageId());

    assertTrue(noteService.moveNote(noteParams("mary", allowed), spaceNoteParams(open, openNote), USER_IDENTITY));
    assertEquals(openNote.getId(), noteService.getNoteById(allowed.getId()).getParentPageId());
  }

  public void testUserNoteMoveIntoSpaceNotebookAllowsAPlatformPublisherWhoIsNotAMember() throws Exception {
    Space restricted = createMarySpace("movePublisherSpace", true);
    Wiki restrictedWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, restricted.getGroupId());
    Page spaceNote = noteService.createNote(restrictedWiki, "Home", new Page("movePublisherTarget", "movePublisherTarget"), ROOT_IDENTITY);
    IdentityRegistry identityRegistry = getContainer().getComponentInstanceOfType(IdentityRegistry.class);
    Identity publisher = new Identity("movePublisher",
                                      Arrays.asList(new MembershipEntry(SpaceUtils.PLATFORM_PUBLISHER_GROUP, "publisher")));
    identityRegistry.register(publisher);
    assertFalse(spaceService.canRedactOnSpace(restricted, "movePublisher"));
    assertTrue(spaceService.canPublishOnSpace(restricted, "movePublisher"));
    Page note = createUserNote("movePublisher", publisher, "moveByPublisher");

    assertTrue(noteService.moveNote(noteParams("movePublisher", note), spaceNoteParams(restricted, spaceNote), publisher));
    assertEquals(spaceNote.getId(), noteService.getNoteById(note.getId()).getParentPageId());
  }

  public void testUserNoteMoveIntoSiteNotebookNeedsItsEditPermission() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page siteNote = noteService.createNote(portalWiki, "Home", new Page("moveSiteTarget", "moveSiteTarget"), ROOT_IDENTITY);
    Page maryNote = createUserNote("mary", USER_IDENTITY, "moveToSite");
    Page home = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "mary", "Home");
    WikiPageParams site = new WikiPageParams(PortalConfig.PORTAL_TYPE, PORTAL_NAME, siteNote.getName());

    assertThrows(IllegalAccessException.class, () -> noteService.moveNote(noteParams("mary", maryNote), site, USER_IDENTITY));
    assertThrows(IllegalAccessException.class,
                 () -> noteService.updateNotesPosition(reorder(maryNote, home, siteNote), USER_IDENTITY));
    assertEquals(home.getId(), noteService.getNoteById(maryNote.getId()).getParentPageId());
  }

  public void testUserNoteMoveRefusedOutOfANotebookTheUserCannotEdit() throws Exception {
    NoteDataStorage storage = getContainer().getComponentInstanceOfType(NoteDataStorage.class);
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page systemNote = new Page();
    systemNote.setWikiId(portalWiki.getId());
    systemNote.setWikiType(portalWiki.getType());
    systemNote.setWikiOwner(portalWiki.getOwner());
    systemNote.setName("movePageNote");
    systemNote.setTitle("movePageNote");
    systemNote.setOwner(IdentityConstants.SYSTEM);
    Page pageNote = storage.createPage(portalWiki, portalWiki.getWikiHome(), systemNote);
    // the note holds a site page's content: a CMS setting of the site's notebook names it
    PageKey pageKey = new PageKey(PortalConfig.PORTAL_TYPE, PORTAL_NAME, "movePageNotePage");
    getContainer().getComponentInstanceOfType(LayoutService.class)
                  .save(new PageContext(pageKey,
                                        new PageState("movePageNotePage",
                                                      null,
                                                      false,
                                                      null,
                                                      Collections.singletonList(UserACL.EVERYONE),
                                                      "*:" + SpaceUtils.PLATFORM_PUBLISHER_GROUP)));
    getContainer().getComponentInstanceOfType(CMSService.class)
                  .saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNote.getName(), pageKey.format(), 0L, getIdentityId("root"));
    IdentityRegistry identityRegistry = getContainer().getComponentInstanceOfType(IdentityRegistry.class);
    Identity editor = new Identity("movePageNoteEditor",
                                   Arrays.asList(new MembershipEntry(SpaceUtils.PLATFORM_PUBLISHER_GROUP, SpaceUtils.PUBLISHER)));
    identityRegistry.register(editor);
    Page editorNote = createUserNote("movePageNoteEditor", editor, "movePageNoteTarget");
    // a page note's editor who cannot edit the site notebook
    assertTrue(noteService.canEditNote(pageNote, "movePageNoteEditor"));
    assertFalse(wikiService.canManageWiki(PortalConfig.PORTAL_TYPE, PORTAL_NAME, "movePageNoteEditor"));

    assertThrows(IllegalAccessException.class,
                 () -> noteService.moveNote(new WikiPageParams(PortalConfig.PORTAL_TYPE, PORTAL_NAME, pageNote.getName()),
                                            noteParams("movePageNoteEditor", editorNote),
                                            editor));
    assertEquals(portalWiki.getWikiHome().getId(), noteService.getNoteById(pageNote.getId()).getParentPageId());
  }

  public void testUserNoteReorderRefusedWithNotesOfAnotherNotebook() throws Exception {
    Page maryNote = createUserNote("mary", USER_IDENTITY, "reorderOwn");
    Page marySibling = createUserNote("mary", USER_IDENTITY, "reorderOwnSibling");
    Page rootNote = createUserNote("root", ROOT_IDENTITY, "reorderForeign");
    Page home = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "mary", "Home");

    NoteReorder foreignTarget = reorder(maryNote, home, home);
    foreignTarget.setTargetOrderedIds(List.of(maryNote.getId(), rootNote.getId()));
    assertThrows(IllegalAccessException.class, () -> noteService.updateNotesPosition(foreignTarget, USER_IDENTITY));

    NoteReorder foreignSource = reorder(maryNote, home, marySibling);
    foreignSource.setSourceOrderedIds(List.of(rootNote.getId()));
    assertThrows(IllegalAccessException.class, () -> noteService.updateNotesPosition(foreignSource, USER_IDENTITY));
    assertEquals(home.getId(), noteService.getNoteById(maryNote.getId()).getParentPageId());

    NoteReorder ownIds = reorder(maryNote, home, marySibling);
    ownIds.setSourceOrderedIds(List.of(marySibling.getId()));
    noteService.updateNotesPosition(ownIds, USER_IDENTITY);
    assertEquals(marySibling.getId(), noteService.getNoteById(maryNote.getId()).getParentPageId());
  }

  private Space createMarySpace(String name, boolean restrictedToRedactors) throws Exception {
    Space space = new Space();
    space.setDisplayName(name);
    space.setPrettyName(name);
    space.setRegistration(Space.OPEN);
    space.setVisibility(Space.PUBLIC);
    space = spaceService.createSpace(space, "root");
    spaceService.addMember(space, "mary");
    if (restrictedToRedactors) {
      space.setRedactors(new String[] { "root" });
      space = spaceService.updateSpace(space);
    }
    return space;
  }

  private WikiPageParams spaceNoteParams(Space space, Page note) {
    WikiPageParams params = new WikiPageParams();
    params.setType(PortalConfig.GROUP_TYPE);
    params.setOwner(space.getGroupId());
    params.setPageName(note.getName());
    return params;
  }

  private WikiPageParams noteParams(String owner, Page note) {
    WikiPageParams params = new WikiPageParams();
    params.setType(PortalConfig.USER_TYPE);
    params.setOwner(owner);
    params.setPageName(note.getName());
    return params;
  }

  private NoteReorder reorder(Page note, Page source, Page target) {
    NoteReorder reorder = new NoteReorder();
    reorder.setPageId(note.getId());
    reorder.setWikiType(note.getWikiType());
    reorder.setWikiOwner(note.getWikiOwner());
    reorder.setSourceParentId(source.getId());
    reorder.setTargetParentId(target.getId());
    reorder.setTargetOrderedIds(List.of(note.getId()));
    return reorder;
  }

  public void testCopiedImageOfAnUnreadableNoteIsNotLinked() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    Page rootNote = createUserNote("root", ROOT_IDENTITY, "unreadableSource");
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, rootNote.getId(), "root");
    String copiedImage = "<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + rootNote.getId() + "/" + fileId + "\">";

    DraftPage maryDraft = new DraftPage();
    maryDraft.setTitle("maryDraft");
    maryDraft.setContent(copiedImage);
    maryDraft.setAttachmentObjectType(WikiDraftPageAttachmentPlugin.OBJECT_TYPE);
    maryDraft = noteService.createDraftForNewPage(maryDraft, System.currentTimeMillis(), getIdentityId("mary"));
    assertTrue(attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, maryDraft.getId()).isEmpty());
    assertEquals(copiedImage, maryDraft.getContent());

    Page maryNote = createUserNote("mary", USER_IDENTITY, "unreadableTarget");
    maryNote.setContent(copiedImage);
    maryNote = noteService.updateNote(maryNote, PageUpdateType.EDIT_PAGE_CONTENT, USER_IDENTITY);
    assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, maryNote.getId()).isEmpty());
    assertEquals(copiedImage, noteService.getNoteById(maryNote.getId()).getContent());
    assertEquals(List.of(fileId), attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, rootNote.getId()));
  }

  public void testCopiedImageOfAReadableNoteIsLinkedAsACopy() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    Page sourceNote = createUserNote("root", ROOT_IDENTITY, "readableSource");
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, sourceNote.getId(), "root");

    Page targetNote = createUserNote("root", ROOT_IDENTITY, "readableTarget");
    targetNote.setContent("<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + sourceNote.getId() + "/" + fileId + "\">");
    noteService.updateNote(targetNote, PageUpdateType.EDIT_PAGE_CONTENT, ROOT_IDENTITY);

    List<String> targetFileIds = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE,
                                                                        targetNote.getId());
    assertEquals(1, targetFileIds.size());
    String copiedFileId = targetFileIds.get(0);
    assertNotEquals(fileId, copiedFileId);
    assertEquals(fileService.getFile(Long.parseLong(fileId)).getFileInfo().getName(),
                 fileService.getFile(Long.parseLong(copiedFileId)).getFileInfo().getName());
    assertEquals(List.of(fileId), attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, sourceNote.getId()));
    String imageSrcTagSuffix = "src=\"/portal/rest/v1/social/attachments/";
    assertTrue(noteService.getNoteById(targetNote.getId())
                          .getContent()
                          .contains(imageSrcTagSuffix.concat(WikiPageAttachmentPlugin.OBJECT_TYPE)
                                                     .concat("/")
                                                     .concat(targetNote.getId())
                                                     .concat("/")
                                                     .concat(copiedFileId)
                                                     .concat("\"")));
  }

  /**
   * A copy whose attachment to the target fails is deleted, and the content
   * keeps the pasted address: no orphan file is left behind, and the source
   * file, whose content the copy shares, stays readable
   */
  public void testCopiedImageWhoseAttachmentFailsIsDeleted() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    Page sourceNote = createUserNote("root", ROOT_IDENTITY, "failedCopySource");
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, sourceNote.getId(), "root");
    Page targetNote = createUserNote("root", ROOT_IDENTITY, "failedCopyTarget");
    String copiedImage = "<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + sourceNote.getId() + "/" + fileId + "\">";

    List<String> copiedFileIds = new ArrayList<>();
    AttachmentService failingAttachmentService = spy(attachmentService);
    doAnswer(invocation -> {
      copiedFileIds.add(invocation.getArgument(0));
      throw new IllegalStateException("Attachment refused");
    }).when(failingAttachmentService)
      .createAttachment(anyString(), eq(WikiPageAttachmentPlugin.OBJECT_TYPE), eq(targetNote.getId()), nullable(String.class), anyLong(), anyMap());
    Field field = noteService.getClass().getDeclaredField("attachmentService");
    field.setAccessible(true);
    field.set(noteService, failingAttachmentService);
    try {
      targetNote.setContent(copiedImage);
      noteService.updateNote(targetNote, PageUpdateType.EDIT_PAGE_CONTENT, ROOT_IDENTITY);
    } finally {
      field.set(noteService, attachmentService);
    }

    assertEquals(1, copiedFileIds.size());
    assertNotEquals(fileId, copiedFileIds.get(0));
    assertNull(fileService.getFile(Long.parseLong(copiedFileIds.get(0))));
    assertNotNull(fileService.getFile(Long.parseLong(fileId)));
    assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, targetNote.getId()).isEmpty());
    assertEquals(copiedImage, noteService.getNoteById(targetNote.getId()).getContent());
  }

  public void testCreateNoteMovesImagesOnlyFromADraftOfTheCreatingUser() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    List<String> draftEvents = recordDraftVersionEvents();

    DraftPage rootDraft = createNewPageDraft("rootDraft", getIdentityId("root"));
    String fileId = attachImage(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, rootDraft.getId(), "root");

    Page maryNote = createNoteFromDraft("mary", USER_IDENTITY, "maryFromRootDraft", rootDraft, fileId);
    assertEquals(List.of(fileId),
                 attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, rootDraft.getId()));
    assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, maryNote.getId()).isEmpty());
    assertFalse(draftEvents.contains(rootDraft.getId()));

    Page rootNote = createNoteFromDraft("root", ROOT_IDENTITY, "rootFromRootDraft", rootDraft, fileId);
    assertTrue(attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, rootDraft.getId()).isEmpty());
    assertEquals(List.of(fileId), attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, rootNote.getId()));
    assertTrue(rootNote.getContent().contains("/attachments/wikiPage/" + rootNote.getId() + "/" + fileId));
    assertTrue(draftEvents.contains(rootDraft.getId()));
  }

  public void testDraftWithoutAuthorIsNobodysDraft() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    DraftPage legacyDraft = createNewPageDraft("legacyDraft", getIdentityId("root"));
    String fileId = attachImage(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, legacyDraft.getId(), "root");
    DraftPageDAO draftPageDAO = getContainer().getComponentInstanceOfType(DraftPageDAO.class);
    DraftPageEntity legacyDraftEntity = draftPageDAO.find(Long.parseLong(legacyDraft.getId()));
    legacyDraftEntity.setAuthor(null);
    draftPageDAO.update(legacyDraftEntity);

    Page rootNote = createNoteFromDraft("root", ROOT_IDENTITY, "rootFromLegacyDraft", legacyDraft, fileId);
    assertEquals(List.of(fileId),
                 attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, legacyDraft.getId()));
    assertFalse(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, rootNote.getId()).contains(fileId));

    DraftPage update = new DraftPage();
    update.setId(legacyDraft.getId());
    update.setTitle("legacyDraftUpdated");
    update.setContent("legacyDraftUpdated");
    DraftPage updatedDraft = noteService.updateDraftForNewPage(update, System.currentTimeMillis(), getIdentityId("root"));
    assertNotEquals(legacyDraft.getId(), updatedDraft.getId());
    assertNull(noteService.getDraftNoteById(legacyDraft.getId()).getAuthor());
    assertEquals("legacyDraft", noteService.getDraftNoteById(legacyDraft.getId()).getTitle());
  }

  public void testUpdateDraftForNewPageLeavesAnotherUsersDraftUntouched() throws Exception {
    DraftPage rootDraft = createNewPageDraft("rootDraftToKeep", getIdentityId("root"));

    DraftPage update = new DraftPage();
    update.setId(rootDraft.getId());
    update.setTitle("maryTitle");
    update.setContent("maryContent");
    DraftPage maryDraft = noteService.updateDraftForNewPage(update, System.currentTimeMillis(), getIdentityId("mary"));

    assertNotEquals(rootDraft.getId(), maryDraft.getId());
    assertEquals("mary", noteService.getDraftNoteById(maryDraft.getId()).getAuthor());
    assertEquals("maryContent", noteService.getDraftNoteById(maryDraft.getId()).getContent());
    DraftPage storedRootDraft = noteService.getDraftNoteById(rootDraft.getId());
    assertEquals("root", storedRootDraft.getAuthor());
    assertEquals("rootDraftToKeep", storedRootDraft.getTitle());
    assertEquals("rootDraftToKeep", storedRootDraft.getContent());

    update = new DraftPage();
    update.setId(rootDraft.getId());
    update.setTitle("rootTitle");
    update.setContent("rootContent");
    DraftPage updatedRootDraft = noteService.updateDraftForNewPage(update, System.currentTimeMillis(), getIdentityId("root"));
    assertEquals(rootDraft.getId(), updatedRootDraft.getId());
    assertEquals("rootContent", noteService.getDraftNoteById(rootDraft.getId()).getContent());
  }

  public void testUpdateDraftForExistPageLeavesADraftOfAnotherNoteUntouched() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    DraftPage rootDraft = createNewPageDraft("rootNewPageDraft", getIdentityId("root"));
    String fileId = attachImage(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, rootDraft.getId(), "root");
    Page maryNote = createUserNote("mary", USER_IDENTITY, "maryExistingNote");

    DraftPage update = new DraftPage();
    update.setId(rootDraft.getId());
    update.setTargetPageId(maryNote.getId());
    update.setTitle("maryTitle");
    update.setContent("maryContent");
    DraftPage maryDraft = noteService.updateDraftForExistPage(update, maryNote, null, System.currentTimeMillis(), "mary");

    assertNotEquals(rootDraft.getId(), maryDraft.getId());
    assertEquals(maryNote.getId(), noteService.getDraftNoteById(maryDraft.getId()).getTargetPageId());
    DraftPage storedRootDraft = noteService.getDraftNoteById(rootDraft.getId());
    assertEquals("root", storedRootDraft.getAuthor());
    assertEquals("rootNewPageDraft", storedRootDraft.getTitle());
    assertNull(storedRootDraft.getTargetPageId());
    Page maryNewNote = createNoteFromDraft("mary", USER_IDENTITY, "maryFromRewrittenDraft", rootDraft, fileId);
    assertEquals(List.of(fileId),
                 attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, rootDraft.getId()));
    assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, maryNewNote.getId()).isEmpty());

    Page rootNote = createUserNote("root", ROOT_IDENTITY, "rootExistingNote");
    DraftPage rootNoteDraft = new DraftPage();
    rootNoteDraft.setTitle("rootNoteDraft");
    rootNoteDraft.setContent("rootNoteDraft");
    rootNoteDraft = noteService.createDraftForExistPage(rootNoteDraft, rootNote, null, System.currentTimeMillis(), "root");
    update = new DraftPage();
    update.setId(rootNoteDraft.getId());
    update.setTargetPageId(maryNote.getId());
    update.setTitle("maryTitle");
    update.setContent("maryContent");
    DraftPage maryOtherDraft = noteService.updateDraftForExistPage(update, maryNote, null, System.currentTimeMillis(), "mary");
    assertNotEquals(rootNoteDraft.getId(), maryOtherDraft.getId());
    DraftPage storedRootNoteDraft = noteService.getDraftNoteById(rootNoteDraft.getId());
    assertEquals("root", storedRootNoteDraft.getAuthor());
    assertEquals("rootNoteDraft", storedRootNoteDraft.getTitle());
    assertEquals(rootNote.getId(), storedRootNoteDraft.getTargetPageId());

    update = new DraftPage();
    update.setId(maryDraft.getId());
    update.setTargetPageId(maryNote.getId());
    update.setTitle("maryTitleUpdated");
    update.setContent("maryContentUpdated");
    DraftPage updatedMaryDraft = noteService.updateDraftForExistPage(update, maryNote, null, System.currentTimeMillis(), "mary");
    assertEquals(maryDraft.getId(), updatedMaryDraft.getId());
    assertEquals("maryContentUpdated", noteService.getDraftNoteById(maryDraft.getId()).getContent());
  }

  public void testCopiedImageSavedAgainReusesItsCopy() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    Page sourceNote = createUserNote("root", ROOT_IDENTITY, "reusedCopySource");
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, sourceNote.getId(), "root");
    String copiedImage = "<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + sourceNote.getId() + "/" + fileId + "\">";

    DraftPage draft = new DraftPage();
    draft.setTitle("reusedCopyDraft");
    draft.setContent(copiedImage + copiedImage);
    draft.setAttachmentObjectType(WikiDraftPageAttachmentPlugin.OBJECT_TYPE);
    draft = noteService.createDraftForNewPage(draft, System.currentTimeMillis(), getIdentityId("root"));
    List<String> draftFileIds = attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, draft.getId());
    assertEquals(1, draftFileIds.size());
    String copiedFileId = draftFileIds.get(0);

    // The editor sends the pasted address again on the next save
    DraftPage update = new DraftPage();
    update.setId(draft.getId());
    update.setTitle("reusedCopyDraft");
    update.setContent(copiedImage);
    update.setAttachmentObjectType(WikiDraftPageAttachmentPlugin.OBJECT_TYPE);
    DraftPage updatedDraft = noteService.updateDraftForNewPage(update, System.currentTimeMillis(), getIdentityId("root"));
    assertEquals(List.of(copiedFileId),
                 attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, draft.getId()));
    assertTrue(updatedDraft.getContent().contains("/attachments/wikiDraft/" + draft.getId() + "/" + copiedFileId + "\""));
  }

  public void testCopiedImageIsNotMistakenForAnotherFileOfTheSameNameAndSize() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    Page sourceNote = createUserNote("root", ROOT_IDENTITY, "sameSizeSource");
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, sourceNote.getId(), "root");
    Page targetNote = createUserNote("root", ROOT_IDENTITY, "sameSizeTarget");
    String otherFileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, targetNote.getId(), "root", new byte[] { 4, 5, 6 });

    targetNote.setContent("<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + sourceNote.getId() + "/" + fileId + "\">");
    noteService.updateNote(targetNote, PageUpdateType.EDIT_PAGE_CONTENT, ROOT_IDENTITY);

    List<String> targetFileIds = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, targetNote.getId());
    assertEquals(2, targetFileIds.size());
    String copiedFileId = targetFileIds.stream().filter(id -> !id.equals(otherFileId)).findFirst().orElseThrow();
    assertTrue(noteService.getNoteById(targetNote.getId())
                          .getContent()
                          .contains("/attachments/wikiPage/" + targetNote.getId() + "/" + copiedFileId + "\""));
  }

  public void testUnreadableImageIsNotMatchedWithAFileOfTheTarget() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    Page rootNote = createUserNote("root", ROOT_IDENTITY, "unreadableMatchSource");
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, rootNote.getId(), "root");
    Page maryNote = createUserNote("mary", USER_IDENTITY, "unreadableMatchTarget");
    String maryFileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, maryNote.getId(), "mary");
    String copiedImage = "<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + rootNote.getId() + "/" + fileId + "\">";

    maryNote.setContent(copiedImage);
    noteService.updateNote(maryNote, PageUpdateType.EDIT_PAGE_CONTENT, USER_IDENTITY);

    assertEquals(copiedImage, noteService.getNoteById(maryNote.getId()).getContent());
    assertEquals(List.of(maryFileId), attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, maryNote.getId()));
  }

  public void testNoteCreatedFromADraftPointsToItsCopiedImage() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    Page sourceNote = createUserNote("root", ROOT_IDENTITY, "publishedCopySource");
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, sourceNote.getId(), "root");
    String copiedImage = "<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + sourceNote.getId() + "/" + fileId + "\">";
    DraftPage draft = new DraftPage();
    draft.setTitle("publishedCopyDraft");
    draft.setContent(copiedImage);
    draft.setAttachmentObjectType(WikiDraftPageAttachmentPlugin.OBJECT_TYPE);
    draft = noteService.createDraftForNewPage(draft, System.currentTimeMillis(), getIdentityId("root"));
    String copiedFileId = attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, draft.getId()).get(0);

    // The editor publishes the pasted address, not the draft's rewritten one
    Wiki rootWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    Page note = new Page("publishedCopyNote", "publishedCopyNote");
    note.setContent(copiedImage);
    note.setProperties(new NotePageProperties(Long.parseLong(draft.getId()), null, null, false, false, true));
    note = noteService.createNote(rootWiki, "Home", note, ROOT_IDENTITY);

    assertEquals(List.of(copiedFileId), attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId()));
    String noteContent = noteService.getNoteById(note.getId()).getContent();
    assertTrue(noteContent.contains("src=\"/portal/rest/v1/social/attachments/wikiPage/" + note.getId() + "/" + copiedFileId + "\""));
    assertFalse(noteContent.contains("/wikiPage/" + sourceNote.getId() + "/"));
  }

  public void testPublishedDraftRewritesOnlyItsOwnImageLinks() throws Exception {
    registerNoteAttachmentPlugins();
    DraftPage draft = createNewPageDraft("publishedDraft", getIdentityId("root"));
    String draftId = draft.getId();
    // another draft whose id starts with the same digits as the published one
    String otherDraftId = draftId + "3";
    String ownImage = "<img src=\"/portal/rest/v1/social/attachments/wikiDraft/" + draftId + "/11\">";
    String otherImage = "<img src=\"/portal/rest/v1/social/attachments/wikiDraft/" + otherDraftId + "/22\">";

    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    Page note = new Page("publishedDraftNote", "publishedDraftNote");
    note.setContent(ownImage + otherImage);
    note.setProperties(new NotePageProperties(Long.parseLong(draftId), null, null, false, false, true));
    Page created = noteService.createNote(userWiki, "Home", note, ROOT_IDENTITY);

    String content = noteService.getNoteById(created.getId()).getContent();
    assertTrue(content.contains("/attachments/wikiPage/" + created.getId() + "/11"));
    assertFalse(content.contains("/attachments/wikiDraft/" + draftId + "/"));
    assertTrue(content.contains("/attachments/wikiDraft/" + otherDraftId + "/22"));
  }

  public void testSavingAVersionRunsAsManyStatementsWithTwentyVersionsAsWithOne() throws Exception {
    Page noteWithOneVersion = createNoteWithVersions("oneVersion", 1);
    Page noteWithTwentyVersions = createNoteWithVersions("twentyVersions", 20);
    // a first save of each, not counted: what a save runs on the version before it
    // depends on the ids that earlier test classes used
    countStatementsOfASave(noteWithOneVersion);
    countStatementsOfASave(noteWithTwentyVersions);

    assertEquals(countStatementsOfASave(noteWithOneVersion), countStatementsOfASave(noteWithTwentyVersions));
  }

  /**
   * The spy gives the saved version the id of its note, under which the images
   * are attached, for the save to have images to remove.
   */
  public void testSavingAVersionRemovesOnlyTheImagesThatNoVersionOfTheNoteUses() throws Exception {
    Page note = createNoteWithVersions("imagesOfVersions", 1);
    String formerImage = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId(), "root");
    // an image that no version uses
    attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId(), "root");
    note.setContent(imageTag(note.getId(), formerImage));
    noteService.createVersionOfNote(note, "root");
    note.setContent("No image");
    NoteDataStorage storage = getContainer().getComponentInstanceOfType(NoteDataStorage.class);
    NoteDataStorage completingStorage = spy(storage);
    doAnswer(invocation -> {
      PageVersion version = (PageVersion) invocation.callRealMethod();
      version.setParentPageId(version.getParent().getId());
      return version;
    }).when(completingStorage).addPageVersion(any(), anyString());
    setNoteServiceStorage(completingStorage);
    try {
      noteService.createVersionOfNote(note, "root");
    } finally {
      setNoteServiceStorage(storage);
    }

    assertEquals(List.of(formerImage),
                 getContainer().getComponentInstanceOfType(AttachmentService.class)
                               .getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, note.getId()));
  }

  /**
   * The publisher of the space's activity counts the versions of the note
   * without reading them: an update runs as many statements on a note with 21
   * former versions as on one with 2. Mutant: the versions read again to be
   * counted.
   */
  public void testUpdatingAPublishedNoteRunsAsManyStatementsWithTwentyOneVersionsAsWithTwo() throws Exception {
    startSessionAs("root");
    Wiki spaceWiki = getOrCreateWiki(wikiService,
                                     PortalConfig.GROUP_TYPE,
                                     createCoverSpace("countedVersions", "root").getGroupId());
    WikiSpaceActivityPublisher publisher = registerActivityPublisher();
    try {
      Page noteWithTwoVersions = createPublishedNoteWithVersions(spaceWiki, "twoVersions", 1);
      Page noteWithTwentyOneVersions = createPublishedNoteWithVersions(spaceWiki, "twentyOneVersions", 20);
      // a first update of each, for what only a first update runs not to count
      countStatementsOfAnUpdate(noteWithTwoVersions);
      countStatementsOfAnUpdate(noteWithTwentyOneVersions);

      assertEquals(countStatementsOfAnUpdate(noteWithTwoVersions), countStatementsOfAnUpdate(noteWithTwentyOneVersions));
    } finally {
      unregisterActivityPublisher(publisher);
    }
  }

  /**
   * The activity of a space note carries the number of its versions, in every
   * language, and the address that compares the next one, after an add, an
   * update and a move: an add counts none, the first version being saved after.
   * Mutants: one more or one less counted; the count kept to one language; the
   * address given on an add; a missing note counted as having no version.
   */
  public void testTheActivityOfASpaceNoteCarriesItsNumberOfVersions() throws Exception {
    startSessionAs("root");
    String groupId = createCoverSpace("versionedActivity", "root").getGroupId();
    Wiki spaceWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, groupId);
    WikiSpaceActivityPublisher publisher = registerActivityPublisher();
    try {
      Page newNote = new Page("versionedNote", "versionedNote");
      newNote.setContent("versionedNote");
      newNote.setToBePublished(true);
      Page note = noteService.createNote(spaceWiki, "Home", newNote, ROOT_IDENTITY);
      Page target = noteService.createNote(spaceWiki, "Home", new Page("versionedTarget", "versionedTarget"), ROOT_IDENTITY);

      // add
      Map<String, String> params = activityParams(note);
      assertEquals("0", params.get(WikiSpaceActivityPublisher.WIKI_PAGE_VERSION));
      assertNull(params.get(WikiSpaceActivityPublisher.VIEW_CHANGE_URL_KEY));

      // update, with two versions, one of them a translation
      note = noteService.getNoteById(note.getId());
      note.setLang("fr");
      noteService.createVersionOfNote(note, "root");
      note = noteService.getNoteById(note.getId());
      note.setContent("updated");
      noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT, ROOT_IDENTITY);
      params = activityParams(note);
      assertEquals("2", params.get(WikiSpaceActivityPublisher.WIKI_PAGE_VERSION));
      assertTrue(params.get(WikiSpaceActivityPublisher.VIEW_CHANGE_URL_KEY).endsWith("&" + Utils.VER_NAME + "=3"));

      // move, after one more version
      noteService.createVersionOfNote(noteService.getNoteById(note.getId()), "root");
      assertTrue(noteService.moveNote(new WikiPageParams(PortalConfig.GROUP_TYPE, groupId, note.getName()),
                                      new WikiPageParams(PortalConfig.GROUP_TYPE, groupId, target.getName()),
                                      ROOT_IDENTITY));
      params = activityParams(note);
      assertEquals("3", params.get(WikiSpaceActivityPublisher.WIKI_PAGE_VERSION));
      assertTrue(params.get(WikiSpaceActivityPublisher.VIEW_CHANGE_URL_KEY).endsWith("&" + Utils.VER_NAME + "=4"));

      Page missingNote = new Page("noSuchNote", "noSuchNote");
      missingNote.setWikiType(PortalConfig.GROUP_TYPE);
      missingNote.setWikiOwner(groupId);
      assertThrows(WikiException.class, () -> noteService.countVersionsOfNote(missingNote));
    } finally {
      unregisterActivityPublisher(publisher);
    }
  }

  // The publisher of the space activities, which the product registers in its "all" profile
  private WikiSpaceActivityPublisher registerActivityPublisher() {
    WikiSpaceActivityPublisher publisher = new WikiSpaceActivityPublisher(noteService,
                                                                          identityManager,
                                                                          getService(ActivityManager.class),
                                                                          spaceService);
    wikiService.addComponentPlugin(publisher);
    return publisher;
  }

  private void unregisterActivityPublisher(WikiSpaceActivityPublisher publisher) throws ReflectiveOperationException {
    Field field = wikiService.getClass().getDeclaredField("plugins");
    field.setAccessible(true);
    ((List<?>) field.get(wikiService)).remove(publisher);
  }

  private Map<String, String> activityParams(Page note) throws Exception {
    restartTransaction();
    String activityId = noteService.getNoteById(note.getId()).getActivityId();
    assertNotNull(activityId);
    return getService(ActivityManager.class).getActivity(activityId).getTemplateParams();
  }

  private Page createNoteWithVersions(String name, int versions) throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    return createNoteWithVersions(portalWiki, newNote(name), versions);
  }

  private Page createPublishedNoteWithVersions(Wiki wiki, String name, int versions) throws Exception {
    Page newNote = newNote(name);
    newNote.setToBePublished(true);
    return createNoteWithVersions(wiki, newNote, versions);
  }

  private static Page newNote(String name) {
    Page newNote = new Page(name, name);
    newNote.setContent(name);
    return newNote;
  }

  private Page createNoteWithVersions(Wiki wiki, Page newNote, int versions) throws Exception {
    Page note = noteService.createNote(wiki, "Home", newNote, ROOT_IDENTITY);
    // a summary, copied on each version: what a version read again looks up
    NotePageProperties properties = new NotePageProperties();
    properties.setNoteId(Long.parseLong(note.getId()));
    properties.setSummary(newNote.getName());
    noteService.saveNoteMetadata(properties, null, getIdentityId(ROOT_IDENTITY.getUserId()));
    for (int i = 0; i < versions; i++) {
      noteService.createVersionOfNote(note, "root");
    }
    return note;
  }

  private long countStatementsOfASave(Page note) throws Exception {
    restartTransaction();
    Page savedNote = noteService.getNoteById(note.getId());
    return countStatements(() -> {
      noteService.createVersionOfNote(savedNote, "root");
      return null;
    });
  }

  private long countStatementsOfAnUpdate(Page note) throws Exception {
    restartTransaction();
    Page savedNote = noteService.getNoteById(note.getId());
    // published: the update runs the publisher of the space's activity
    assertNotNull(savedNote.getActivityId());
    savedNote.setContent(savedNote.getContent() + " updated");
    return countStatements(() -> noteService.updateNote(savedNote, PageUpdateType.EDIT_PAGE_CONTENT, ROOT_IDENTITY));
  }

  private long countStatements(Callable<?> save) throws Exception {
    // cold caches: what the creation of the versions cached would hide the
    // statements of a version that is read again
    getContainer().getComponentInstanceOfType(CacheService.class).getAllCacheInstances().forEach(ExoCache::clearCache);
    Statistics statistics = getContainer().getComponentInstanceOfType(EntityManagerService.class)
                                          .getEntityManager()
                                          .getEntityManagerFactory()
                                          .unwrap(SessionFactory.class)
                                          .getStatistics();
    statistics.setStatisticsEnabled(true);
    statistics.clear();
    try {
      save.call();
      return statistics.getPrepareStatementCount();
    } finally {
      statistics.setStatisticsEnabled(false);
    }
  }

  private void setNoteServiceStorage(NoteDataStorage storage) throws ReflectiveOperationException {
    Field field = noteService.getClass().getDeclaredField("dataStorage");
    field.setAccessible(true);
    field.set(noteService, storage);
  }

  private static String imageTag(String noteId, String fileId) {
    return "<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + noteId + "/" + fileId + "\">";
  }

  private AttachmentService registerNoteAttachmentPlugins() {
    // The webapp's configuration registers them, which the test container
    // lacks; they stay registered for the next tests, as in production
    AttachmentService attachmentService = getContainer().getComponentInstanceOfType(AttachmentService.class);
    attachmentService.addPlugin(new WikiPageAttachmentPlugin(noteService, spaceService));
    attachmentService.addPlugin(new WikiDraftPageAttachmentPlugin(noteService, spaceService));
    return attachmentService;
  }

  private Page createUserNote(String username, Identity identity, String name) throws Exception {
    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, username);
    return noteService.createNote(userWiki, "Home", new Page(name, name), identity);
  }

  private DraftPage createNewPageDraft(String title, long userIdentityId) throws Exception {
    DraftPage draft = new DraftPage();
    draft.setTitle(title);
    draft.setContent(title);
    draft.setAttachmentObjectType(WikiDraftPageAttachmentPlugin.OBJECT_TYPE);
    return noteService.createDraftForNewPage(draft, System.currentTimeMillis(), userIdentityId);
  }

  private Page createNoteFromDraft(String username,
                                   Identity identity,
                                   String name,
                                   DraftPage draft,
                                   String fileId) throws Exception {
    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, username);
    Page note = new Page(name, name);
    note.setContent("<img src=\"/portal/rest/v1/social/attachments/wikiDraft/" + draft.getId() + "/" + fileId + "\">");
    note.setProperties(new NotePageProperties(Long.parseLong(draft.getId()), null, null, false, false, true));
    return noteService.createNote(userWiki, "Home", note, identity);
  }

  private String attachImage(String objectType, String objectId, String username) throws Exception {
    return attachImage(objectType, objectId, username, new byte[] { 1, 2, 3 });
  }

  private String attachImage(String objectType, String objectId, String username, byte[] content) throws Exception {
    FileItem fileItem = fileService.writeFile(new FileItem(null,
                                                           "image.png",
                                                           "image/png",
                                                           "attachment",
                                                           content.length,
                                                           new Date(),
                                                           username,
                                                           false,
                                                           new ByteArrayInputStream(content)));
    String fileId = String.valueOf(fileItem.getFileInfo().getId());
    getContainer().getComponentInstanceOfType(AttachmentService.class)
                  .createAttachment(fileId, objectType, objectId, null, getIdentityId(username), Collections.emptyMap());
    return fileId;
  }

  // ListenerService can't remove a listener: this one stays registered and
  // only records the draft ids of the events
  private List<String> recordDraftVersionEvents() {
    List<String> draftIds = new ArrayList<>();
    getContainer().getComponentInstanceOfType(ListenerService.class)
                  .addListener("note.page.version.created", new Listener<Object, Map<String, String>>() {
                    @Override
                    public void onEvent(Event<Object, Map<String, String>> event) {
                      draftIds.add(event.getData().get("draftPageId"));
                    }
                  });
    return draftIds;
  }

  /**
   * A note moves, through the REST move as through the tree's reorder, under
   * neither itself nor one of its sub-notes at any depth: the storage would
   * re-parent it into a cycle. A new parent elsewhere is accepted. Mutants:
   * the check removed from either path, or the walk stopped at the new parent.
   */
  public void testMoveNoteNeverUnderItselfOrItsSubNotes() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page parent = noteService.createNote(portalWiki, "Home", new Page("moveCycleParent", "moveCycleParent"), ROOT_IDENTITY);
    Page child = noteService.createNote(portalWiki, parent.getName(), new Page("moveCycleChild", "moveCycleChild"), ROOT_IDENTITY);
    Page grandChild = noteService.createNote(portalWiki,
                                             child.getName(),
                                             new Page("moveCycleGrandChild", "moveCycleGrandChild"),
                                             ROOT_IDENTITY);
    Page sibling = noteService.createNote(portalWiki, "Home", new Page("moveCycleSibling", "moveCycleSibling"), ROOT_IDENTITY);
    WikiPageParams parentLocation = new WikiPageParams(PortalConfig.PORTAL_TYPE, PORTAL_NAME, parent.getName());

    for (Page target : List.of(parent, child, grandChild)) {
      WikiPageParams targetLocation = new WikiPageParams(PortalConfig.PORTAL_TYPE, PORTAL_NAME, target.getName());
      assertThrows(target.getName(),
                   IllegalArgumentException.class,
                   () -> noteService.moveNote(parentLocation, targetLocation, ROOT_IDENTITY));
    }
    NoteReorder reorder = new NoteReorder();
    reorder.setPageId(parent.getId());
    reorder.setWikiType(PortalConfig.PORTAL_TYPE);
    reorder.setWikiOwner(PORTAL_NAME);
    String parentParentId = noteService.getNoteById(parent.getId()).getParentPageId();
    reorder.setSourceParentId(parentParentId);
    reorder.setTargetParentId(grandChild.getId());
    assertThrows(IllegalArgumentException.class, () -> noteService.updateNotesPosition(reorder, ROOT_IDENTITY));
    assertEquals(parentParentId, noteService.getNoteById(parent.getId()).getParentPageId());
    assertEquals(child.getId(), noteService.getNoteById(grandChild.getId()).getParentPageId());

    assertTrue(noteService.moveNote(parentLocation,
                                    new WikiPageParams(PortalConfig.PORTAL_TYPE, PORTAL_NAME, sibling.getName()),
                                    ROOT_IDENTITY));
    assertEquals(sibling.getId(), noteService.getNoteById(parent.getId()).getParentPageId());
    String homeId = noteService.getNoteById(sibling.getId()).getParentPageId();
    reorder.setSourceParentId(sibling.getId());
    reorder.setTargetParentId(homeId);
    noteService.updateNotesPosition(reorder, ROOT_IDENTITY);
    assertEquals(homeId, noteService.getNoteById(parent.getId()).getParentPageId());
  }

  /**
   * A note moves, through the REST move as through the tree's reorder, only
   * under a new parent the user can edit: editing the moved note is not
   * enough. A new parent the user can edit is accepted. Mutants: the check
   * removed from either path, or made on the moved note again.
   */
  public void testMoveNoteOnlyUnderANoteTheUserCanEdit() throws Exception {
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page readOnlyTarget = noteService.createNote(portalWiki, "Home", new Page("moveReadOnlyTarget", "moveReadOnlyTarget"), ROOT_IDENTITY);
    IdentityRegistry identityRegistry = getContainer().getComponentInstanceOfType(IdentityRegistry.class);
    Identity mover = new Identity("noteMover", Arrays.asList(new MembershipEntry(USERS_GROUP, "*")));
    identityRegistry.register(mover);
    Wiki moverWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "noteMover");
    Page moved = noteService.createNote(moverWiki, "Home", new Page("moveMine", "moveMine"), mover);
    Page ownTarget = noteService.createNote(moverWiki, "Home", new Page("moveMineTarget", "moveMineTarget"), mover);
    // sanity: the user sees the read-only target and edits the moved note
    assertNotNull(noteService.getNoteById(readOnlyTarget.getId(), mover));
    assertTrue(noteService.canEditNote(moved, "noteMover"));
    assertFalse(noteService.canEditNote(readOnlyTarget, "noteMover"));
    WikiPageParams movedLocation = new WikiPageParams(PortalConfig.USER_TYPE, "noteMover", moved.getName());

    assertThrows(IllegalAccessException.class,
                 () -> noteService.moveNote(movedLocation,
                                            new WikiPageParams(PortalConfig.PORTAL_TYPE, PORTAL_NAME, readOnlyTarget.getName()),
                                            mover));
    NoteReorder reorder = new NoteReorder();
    reorder.setPageId(moved.getId());
    reorder.setWikiType(PortalConfig.USER_TYPE);
    reorder.setWikiOwner("noteMover");
    String movedParentId = noteService.getNoteById(moved.getId()).getParentPageId();
    reorder.setSourceParentId(movedParentId);
    reorder.setTargetParentId(readOnlyTarget.getId());
    assertThrows(IllegalAccessException.class, () -> noteService.updateNotesPosition(reorder, mover));
    assertEquals(movedParentId, noteService.getNoteById(moved.getId()).getParentPageId());

    assertTrue(noteService.moveNote(movedLocation,
                                    new WikiPageParams(PortalConfig.USER_TYPE, "noteMover", ownTarget.getName()),
                                    mover));
    assertEquals(ownTarget.getId(), noteService.getNoteById(moved.getId()).getParentPageId());
  }

  public void testADeletedNoteGivesNoTranslationRight() throws Exception {
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page note = noteService.createNote(portalWiki, "Home", new Page("translatedDeletedNote", "translatedDeletedNote"), ROOT_IDENTITY);
    note.setLang("fr");
    noteService.createVersionOfNote(note, "root");
    Long noteId = Long.valueOf(note.getId());
    assertEquals(List.of("fr"), noteService.getPageAvailableTranslationLanguages(noteId, ROOT_IDENTITY, false));

    assertTrue(noteService.deleteNote(PortalConfig.PORTAL_TYPE, PORTAL_NAME, note.getName()));

    // The author, who could view and edit the note, gets neither its languages nor a translation delete
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getPageAvailableTranslationLanguages(noteId, ROOT_IDENTITY, false));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getPageAvailableTranslationLanguages(noteId, ROOT_IDENTITY, true));
    assertThrows(ObjectNotFoundException.class, () -> noteService.deleteTranslation(noteId, "fr", ROOT_IDENTITY));
    assertTrue(noteService.getPageAvailableTranslationLanguages(noteId, false).contains("fr"));
  }

  public void testANoteIllustrationNeedsALiveNoteAndAReorderALiveDestination() throws Exception {
    startSessionAs("root");
    long rootIdentityId = getIdentityId("root");
    long maryIdentityId = getIdentityId("mary");
    Wiki userWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    Page note = noteService.createNote(userWiki, "Home", new Page("illustratedPrivateNote", "illustratedPrivateNote"), ROOT_IDENTITY);
    Page parent = noteService.createNote(userWiki, "Home", new Page("deletedReorderParent", "deletedReorderParent"), ROOT_IDENTITY);
    Long noteId = Long.valueOf(note.getId());
    String sourceParentId = noteService.getNoteById(note.getId()).getParentPageId();

    // The owner gets the illustration, and a user who is not a viewer of the notebook does not
    this.bindMockedUploadService();
    noteService.saveNoteMetadata(createNotePageProperties(noteId, "alt text", "summary"), null, rootIdentityId);
    assertNotNull(noteService.getNoteFeaturedImageInfo(noteId, null, false, null, rootIdentityId, null));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(noteId, null, false, null, maryIdentityId, null));

    // A reorder that moves the note under a deleted note is refused, and the note stays where it was
    assertTrue(noteService.deleteNote(PortalConfig.USER_TYPE, "root", parent.getName()));
    NoteReorder underDeletedParent = new NoteReorder();
    underDeletedParent.setPageId(note.getId());
    underDeletedParent.setWikiType(PortalConfig.USER_TYPE);
    underDeletedParent.setWikiOwner("root");
    underDeletedParent.setSourceParentId(sourceParentId);
    underDeletedParent.setTargetParentId(parent.getId());
    assertThrows(IllegalArgumentException.class, () -> noteService.updateNotesPosition(underDeletedParent, ROOT_IDENTITY));
    assertEquals(sourceParentId, noteService.getNoteById(note.getId()).getParentPageId());
    NoteReorder amongDeletedSiblings = new NoteReorder();
    amongDeletedSiblings.setPageId(note.getId());
    amongDeletedSiblings.setSourceParentId(parent.getId());
    amongDeletedSiblings.setTargetParentId(parent.getId());
    assertThrows(IllegalArgumentException.class, () -> noteService.updateNotesPosition(amongDeletedSiblings, ROOT_IDENTITY));

    // Once deleted, the note gives its owner neither its illustration info nor a reorder
    assertTrue(noteService.deleteNote(PortalConfig.USER_TYPE, "root", note.getName()));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(noteId, null, false, null, rootIdentityId, null));
    NoteReorder deletedNote = new NoteReorder();
    deletedNote.setPageId(note.getId());
    deletedNote.setSourceParentId(sourceParentId);
    deletedNote.setTargetParentId(sourceParentId);
    Exception notFound = assertThrows(Exception.class, () -> noteService.updateNotesPosition(deletedNote, ROOT_IDENTITY));
    assertEquals("Note to update not found", notFound.getMessage());
  }

  /**
   * The cover of a published note is served to a user who can view the note, and
   * only to such a user, but for the cover an article publishes: the Content
   * addon's article rights admit a user who reads the article without being a
   * member of its space, and one who edits it (a content publisher), and an
   * anonymous visitor gets the cover of an article Content shows them (published
   * to all), and nothing else. Anyone else is answered as for a missing note, the
   * article rights are not asked for a deleted note, and the edit right is asked
   * of a signed-in user only: Content resolves the security identity of the user
   * it is asked about, which an anonymous visitor has none of, and fails.
   * Mutants: the view check removed; the article rights asked with no check of
   * their plugin; extended to a version's cover; the edit right dropped; an
   * anonymous visitor never asked; the edit right asked for an anonymous
   * visitor; a deleted note asked.
   *
   * @throws Exception never
   */
  public void testANoteCoverIsServedOnlyToItsViewersAndToTheReadersOfItsArticle() throws Exception {
    startSessionAs("root");
    long rootIdentityId = getIdentityId("root");
    long maryIdentityId = getIdentityId("mary");
    this.bindMockedUploadService();

    // A cover in the personal notebook of root, and one in a space mary is not a member of
    Page rootNote = createUserNote("root", ROOT_IDENTITY, "coverOfARootNote");
    Long rootNoteId = Long.valueOf(rootNote.getId());
    Long rootCoverId = noteService.saveNoteMetadata(createNotePageProperties(rootNoteId, "alt text", "summary"),
                                                    null,
                                                    rootIdentityId)
                                  .getFeaturedImage()
                                  .getId();
    Space space = new Space();
    space.setDisplayName("coverReaders");
    space.setRegistration(Space.CLOSED);
    space.setVisibility(Space.PRIVATE);
    space = spaceService.createSpace(space, "root");
    Wiki spaceWiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    Page spaceNote = noteService.createNote(spaceWiki, "Home", new Page("coverOfASpaceNote", "coverOfASpaceNote"), ROOT_IDENTITY);
    Long spaceNoteId = Long.valueOf(spaceNote.getId());
    Long spaceCoverId = noteService.saveNoteMetadata(createNotePageProperties(spaceNoteId, "alt text", "summary"),
                                                     null,
                                                     rootIdentityId)
                                   .getFeaturedImage()
                                   .getId();

    // Without the Content addon: a viewer gets the cover, a user with no right and an anonymous
    // user do not, as for a note that does not exist
    unregisterArticleAclPlugin();
    assertEquals(rootCoverId, noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, rootIdentityId, null).getId());
    assertEquals(spaceCoverId, noteService.getNoteFeaturedImageInfo(spaceNoteId, null, false, null, rootIdentityId, null).getId());
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, maryIdentityId, null));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(spaceNoteId, null, false, null, maryIdentityId, null));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(spaceNoteId, null, false, null, 0L, null));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(Long.MAX_VALUE, null, false, null, maryIdentityId, null));

    // A member of the space views its notes, so gets their cover
    spaceService.addMember(space, "mary");
    assertEquals(spaceCoverId, noteService.getNoteFeaturedImageInfo(spaceNoteId, null, false, null, maryIdentityId, null).getId());
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, maryIdentityId, null));

    // An article's readers: Content's right is asked by the page's id, for a view
    Set<String> articlesPublishedToAll = new HashSet<>();
    Set<String> articleReaders = new HashSet<>();
    Set<String> articleEditors = new HashSet<>();
    List<String> askedPermissions = new ArrayList<>();
    registerArticleAclPlugin(articlesPublishedToAll, articleReaders, articleEditors, askedPermissions);
    try {
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, maryIdentityId, null));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, 0L, null));
      articleReaders.add("mary:" + rootNoteId);
      assertEquals(rootCoverId, noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, maryIdentityId, null).getId());
      assertTrue(askedPermissions.contains(AclPlugin.VIEW_PERMISSION_TYPE + ":mary:" + rootNoteId));

      // A reader of one article gets no other note's cover, nor the cover of an older version
      Page otherNote = createUserNote("root", ROOT_IDENTITY, "coverOfAnotherRootNote");
      Long otherNoteId = Long.valueOf(otherNote.getId());
      noteService.saveNoteMetadata(createNotePageProperties(otherNoteId, "alt text", "summary"), null, rootIdentityId);
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(otherNoteId, null, false, null, maryIdentityId, null));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, maryIdentityId, 1L));

      // An article published to all is shown to any user, and to an anonymous visitor: the right is
      // asked of Content with no identity. A plain note, a space's note and a version stay refused
      articleReaders.clear();
      articlesPublishedToAll.add(String.valueOf(rootNoteId));
      assertEquals(rootCoverId, noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, maryIdentityId, null).getId());
      assertEquals(rootCoverId, noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, 0L, null).getId());
      assertTrue(askedPermissions.contains(AclPlugin.VIEW_PERMISSION_TYPE + ":null:" + rootNoteId));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, 0L, 1L));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(otherNoteId, null, false, null, 0L, null));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(otherNoteId, null, false, null, maryIdentityId, null));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(spaceNoteId, null, false, null, 0L, null));

      // A user who edits an article, a content publisher who is not a member of its space, gets its cover
      // as the editor shows it; the edit right is not an anonymous visitor's (it is not even asked of
      // Content for a visitor), nor another article's, nor an older version's
      Page editedNote = createUserNote("root", ROOT_IDENTITY, "coverOfAnEditedArticle");
      Long editedNoteId = Long.valueOf(editedNote.getId());
      Long editedCoverId = noteService.saveNoteMetadata(createNotePageProperties(editedNoteId, "alt text", "summary"),
                                                        null,
                                                        rootIdentityId)
                                      .getFeaturedImage()
                                      .getId();
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(editedNoteId, null, false, null, maryIdentityId, null));
      articleEditors.add("mary:" + editedNoteId);
      assertEquals(editedCoverId,
                   noteService.getNoteFeaturedImageInfo(editedNoteId, null, false, null, maryIdentityId, null).getId());
      assertTrue(askedPermissions.contains(AclPlugin.EDIT_PERMISSION_TYPE + ":mary:" + editedNoteId));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(editedNoteId, null, false, null, 0L, null));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(editedNoteId, null, false, null, maryIdentityId, 1L));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(otherNoteId, null, false, null, maryIdentityId, null));

      // A deleted article answers as a missing note, for its readers and editors too, and Content is
      // not asked about it
      articleEditors.add("mary:" + rootNoteId);
      assertTrue(noteService.deleteNote(PortalConfig.USER_TYPE, "root", rootNote.getName()));
      int askedBeforeDeletedNote = askedPermissions.size();
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, maryIdentityId, null));
      assertThrows(ObjectNotFoundException.class,
                   () -> noteService.getNoteFeaturedImageInfo(rootNoteId, null, false, null, 0L, null));
      assertEquals(askedBeforeDeletedNote, askedPermissions.size());

      // Whatever the anonymous visitor asked above, Content was never asked for its edit right
      assertTrue(askedPermissions.stream().anyMatch(asked -> asked.startsWith(AclPlugin.VIEW_PERMISSION_TYPE + ":null:")));
      assertTrue(askedPermissions.stream().noneMatch(asked -> asked.startsWith(AclPlugin.EDIT_PERMISSION_TYPE + ":null:")));
    } finally {
      unregisterArticleAclPlugin();
    }
  }

  /**
   * The cover of a draft is served to who can view the draft, and a user who
   * cannot, or an anonymous one, is answered as for a missing draft, not by a
   * refusal that tells the draft exists. Mutant: the refusal let through.
   *
   * @throws Exception never
   */
  public void testADraftCoverIsAnsweredAsMissingToWhoCannotViewTheDraft() throws Exception {
    startSessionAs("root");
    long rootIdentityId = getIdentityId("root");
    long maryIdentityId = getIdentityId("mary");
    this.bindMockedUploadService();
    Space space = new Space();
    space.setDisplayName("draftCoverReaders");
    space.setRegistration(Space.CLOSED);
    space.setVisibility(Space.PRIVATE);
    space = spaceService.createSpace(space, "root");
    NotePageProperties properties = createNotePageProperties(0L, "alt text", "summary");
    properties.setDraft(true);
    DraftPage draft = new DraftPage();
    draft.setTitle("draftWithACover");
    draft.setContent("draftWithACover");
    draft.setWikiOwner(space.getGroupId());
    draft.setProperties(properties);
    draft = noteService.createDraftForNewPage(draft, new Date().getTime(), rootIdentityId);
    Long draftId = Long.valueOf(draft.getId());

    assertNotNull(noteService.getNoteFeaturedImageInfo(draftId, null, true, null, rootIdentityId, null));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(draftId, null, true, null, maryIdentityId, null));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(draftId, null, true, null, 0L, null));
    assertThrows(ObjectNotFoundException.class,
                 () -> noteService.getNoteFeaturedImageInfo(Long.MAX_VALUE, null, true, null, maryIdentityId, null));
  }

  /**
   * Registers, as the Content addon's plugin does on the ACL service, the
   * rights on an article of the "news" object type, decided by the identifier
   * of the article's page. As Content does, the view right is decided for an
   * anonymous visitor too (a null identity): an article published to all is
   * read by anyone. The edit right is not: Content resolves the security
   * identity of the user it is asked about, and fails on a null one. Each right
   * asked is recorded as permission:user:page, with the user "null" for an
   * anonymous visitor.
   */
  private void registerArticleAclPlugin(Set<String> publishedToAll,
                                        Set<String> readers,
                                        Set<String> editors,
                                        List<String> asked) {
    getContainer().getComponentInstanceOfType(UserACL.class).addAclPlugin(new AclPlugin() {
      @Override
      public String getObjectType() {
        return "news";
      }

      @Override
      public boolean hasPermission(String objectId, String permissionType, Identity identity) {
        String user = identity == null ? null : identity.getUserId();
        asked.add(permissionType + ":" + user + ":" + objectId);
        if (AclPlugin.VIEW_PERMISSION_TYPE.equals(permissionType)) {
          return publishedToAll.contains(objectId) || (user != null && readers.contains(user + ":" + objectId));
        } else if (AclPlugin.EDIT_PERMISSION_TYPE.equals(permissionType)) {
          if (user == null) {
            throw new IllegalStateException("Error occurred while retrieving security identity of user null");
          }
          return editors.contains(user + ":" + objectId);
        } else {
          return false;
        }
      }
    });
  }

  // The ACL service holds no way to remove a plugin, which then stays registered for the next
  // tests, where a platform without the Content addon is the case this test case starts from
  private void unregisterArticleAclPlugin() throws Exception {
    UserACL userAcl = getContainer().getComponentInstanceOfType(UserACL.class);
    Field field = UserACL.class.getDeclaredField("aclPlugins");
    field.setAccessible(true);
    ((Map<?, ?>) field.get(userAcl)).remove("news");
  }

  public void testADeletedNoteIsNeitherExportedNorEdited() throws Exception {
    startSessionAs("root");
    Wiki portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    Page kept = noteService.createNote(portalWiki, "Home", new Page("exportKeptNote", "exportKeptNote"), ROOT_IDENTITY);
    Page deleted = noteService.createNote(portalWiki, "Home", new Page("exportDeletedNote", "exportDeletedNote"), ROOT_IDENTITY);
    assertTrue(noteService.deleteNote(PortalConfig.PORTAL_TYPE, PORTAL_NAME, deleted.getName()));

    String[] notes = new String[] { kept.getId(), deleted.getId() };
    for (boolean exportAll : new boolean[] { true, false }) {
      int exportId = notesExportService.startExportNotes(notes, exportAll, ROOT_IDENTITY);
      long deadline = System.currentTimeMillis() + 30_000;
      while (!"ZIP_CREATED".equals(notesExportService.getStatus(exportId, ROOT_IDENTITY.getUserId()).getStatus())) {
        if (System.currentTimeMillis() > deadline) {
          fail("The export " + exportId + " did not complete within 30 seconds");
        }
        Thread.onSpinWait();
      }
      String archive = readArchive(notesExportService.getExportedNotes(exportId, ROOT_IDENTITY.getUserId()));
      assertTrue(archive.contains("exportKeptNote"));
      assertFalse("exportAll=" + exportAll, archive.contains("exportDeletedNote"));
    }

    NotePageProperties properties = new NotePageProperties();
    properties.setNoteId(Long.parseLong(deleted.getId()));
    properties.setSummary("edited after its deletion");
    assertThrows(ObjectNotFoundException.class, () -> noteService.saveNoteMetadata(properties, null, ROOT_IDENTITY));
  }

  private static String readArchive(byte[] zip) throws IOException {
    StringBuilder content = new StringBuilder();
    try (ZipInputStream entries = new ZipInputStream(new ByteArrayInputStream(zip))) {
      ZipEntry entry;
      while ((entry = entries.getNextEntry()) != null) {
        content.append(entry.getName()).append('\n').append(new String(entries.readAllBytes(), StandardCharsets.UTF_8));
      }
    }
    return content.toString();
  }

  public void testViewRightsOfSpaceHomeNote() throws Exception {
    startSessionAs("root");
    Space space = createHiddenSpace("homeNoteRights");
    getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    Page home = noteService.getNoteOfNoteBookByName(PortalConfig.GROUP_TYPE, space.getGroupId(), "Home");
    assertNotNull(home);
    assertTrue(StringUtils.isBlank(home.getOwner()));
    spaceService.addMember(space, "mary");

    createUserWithMembership("homeNotePublisher", "/platform/web-contributors", "publisher");
    assertFalse(noteService.canViewNote(home, "homeNotePublisher"));
    // canManageWiki grants edit through the space publishing right; the paths that load the note with the user's identity refuse it, since canViewNote is false
    assertTrue(noteService.canEditNote(home, "homeNotePublisher"));

    createUserWithMembership("homeNoteAdministrator", "/platform/administrators", "member");
    assertFalse(noteService.canViewNote(home, "homeNoteAdministrator"));
    assertFalse(noteService.canEditNote(home, "homeNoteAdministrator"));

    assertTrue(noteService.canViewNote(home, "mary"));
    assertTrue(noteService.canViewNote(home, "root"));
    assertTrue(noteService.canEditNote(home, "root"));
  }

  public void testViewRightsOfSiteNoteOfSpace() throws Exception {
    startSessionAs("root");
    Space space = createHiddenSpace("siteNoteRights");
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    String noteName = "siteNote" + System.nanoTime();
    Page note = new Page(noteName, noteName);
    note.setOwner(IdentityConstants.SYSTEM);
    note = noteService.createNote(wiki, wiki.getWikiHome(), note);
    getContainer().getComponentInstanceOfType(CMSService.class)
                  .saveSettingName(NotePageViewService.CMS_CONTENT_TYPE,
                                   noteName,
                                   "group::" + space.getGroupId() + "::sitePage",
                                   0L,
                                   1L);

    createUserWithMembership("siteNotePublisher", "/platform/web-contributors", "publisher");
    assertTrue(noteService.canViewNote(note, "siteNotePublisher"));
    assertTrue(noteService.canEditNote(note, "siteNotePublisher"));

    createUserWithMembership("siteNoteAdministrator", "/platform/administrators", "member");
    assertFalse(wikiService.canManageWiki(wiki.getType(), wiki.getOwner(), "siteNoteAdministrator"));
    assertTrue(noteService.canEditNote(note, "siteNoteAdministrator"));
  }

  public void testViewRightsOfSpaceNoteNamedLikeSettingOfAnotherSite() throws Exception {
    startSessionAs("root");
    Space space = createHiddenSpace("otherSiteRights");
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    String noteName = "otherSiteNote" + System.nanoTime();
    Page note = new Page(noteName, noteName);
    note.setOwner(IdentityConstants.SYSTEM);
    note = noteService.createNote(wiki, wiki.getWikiHome(), note);
    getContainer().getComponentInstanceOfType(CMSService.class)
                  .saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, noteName, "portal::" + space.getGroupId() + "::otherSitePage", 0L, 1L);

    createUserWithMembership("otherSitePublisher", "/platform/web-contributors", "publisher");
    assertFalse(noteService.canViewNote(note, "otherSitePublisher"));
  }

  public void testViewRightsOfSpaceNoteNamedLikeSettingOfAnotherSpace() throws Exception {
    startSessionAs("root");
    Space space = createHiddenSpace("sameNameSpaceRights");
    Space otherSpace = createHiddenSpace("sameNameOtherSpaceRights");
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, space.getGroupId());
    String noteName = "otherSpaceNote" + System.nanoTime();
    Page note = new Page(noteName, noteName);
    note.setOwner(IdentityConstants.SYSTEM);
    note = noteService.createNote(wiki, wiki.getWikiHome(), note);
    getContainer().getComponentInstanceOfType(CMSService.class)
                  .saveSettingName(NotePageViewService.CMS_CONTENT_TYPE,
                                   noteName,
                                   "group::" + otherSpace.getGroupId() + "::page",
                                   0L,
                                   1L);

    createUserWithMembership("otherSpacePublisher", "/platform/web-contributors", "publisher");
    assertFalse(noteService.canViewNote(note, "otherSpacePublisher"));
  }

  public void testRightsOfSiteNoteOfPortalNotebook() throws Exception {
    startSessionAs("root");
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    String noteName = "portalSiteNote" + System.nanoTime();
    Page note = new Page(noteName, noteName);
    note.setOwner(IdentityConstants.SYSTEM);
    note = noteService.createNote(wiki, wiki.getWikiHome(), note);
    getContainer().getComponentInstanceOfType(CMSService.class)
                  .saveSettingName(NotePageViewService.CMS_CONTENT_TYPE,
                                   noteName,
                                   "portal::" + PORTAL_NAME + "::sitePage",
                                   0L,
                                   1L);

    createUserWithMembership("portalNotePublisher", "/platform/web-contributors", "publisher");
    assertFalse(wikiService.canManageWiki(wiki.getType(), wiki.getOwner(), "portalNotePublisher"));
    assertTrue(noteService.canEditNote(note, "portalNotePublisher"));
    assertTrue(noteService.canViewNote(note, "portalNotePublisher"));
  }

  public void testRightsOfHomeNoteOfUserNotebook() throws Exception {
    startSessionAs("root");
    createUserWithMembership("userHomePublisher", "/platform/web-contributors", "publisher");
    createUserWithMembership("userHomeAdministrator", "/platform/administrators", "member");
    createUserWithMembership("userHomeOwner", "/platform/users", "member");
    getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "userHomeOwner");
    Page home = noteService.getNoteOfNoteBookByName(PortalConfig.USER_TYPE, "userHomeOwner", "Home");
    assertNotNull(home);
    assertTrue(StringUtils.isBlank(home.getOwner()));

    assertFalse(noteService.canViewNote(home, "userHomePublisher"));
    assertFalse(noteService.canEditNote(home, "userHomePublisher"));
    assertFalse(noteService.canViewNote(home, "userHomeAdministrator"));
    assertFalse(noteService.canEditNote(home, "userHomeAdministrator"));
    assertTrue(noteService.canViewNote(home, "userHomeOwner"));
    assertTrue(noteService.canEditNote(home, "userHomeOwner"));
  }

  public void testRightsOfHomeNoteOfPortalNotebook() throws Exception {
    startSessionAs("root");
    // A site of this test's own: the site "classic" is created open to Everyone by other
    // test classes of the module and is never removed, so it cannot pin a refusal.
    String siteName = "homeRightsSite" + System.nanoTime();
    LayoutService layoutService = getContainer().getComponentInstanceOfType(LayoutService.class);
    PortalConfig site = new PortalConfig();
    site.setType(PortalConfig.PORTAL_TYPE);
    site.setName(siteName);
    site.setLocale("en");
    site.setLabel(siteName);
    site.setAccessPermissions(new String[] { "*:/platform/administrators" });
    site.setEditPermission("*:/platform/administrators");
    layoutService.create(site);
    try {
      getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, siteName);
      Page home = noteService.getNoteOfNoteBookByName(PortalConfig.PORTAL_TYPE, siteName, "Home");
      assertNotNull(home);
      assertTrue(StringUtils.isBlank(home.getOwner()));

      createUserWithMembership("portalHomePublisher", "/platform/web-contributors", "publisher");
      assertFalse(wikiService.canManageWiki(PortalConfig.PORTAL_TYPE, siteName, "portalHomePublisher"));
      assertFalse(noteService.canEditNote(home, "portalHomePublisher"));
      assertFalse(noteService.canViewNote(home, "portalHomePublisher"));
      createUserWithMembership("portalHomeAdministrator", "/platform/administrators", "member");
      assertTrue(noteService.canViewNote(home, "portalHomeAdministrator"));
      assertTrue(noteService.canEditNote(home, "portalHomeAdministrator"));
    } finally {
      layoutService.remove(site);
    }
  }

  public void testRightsOfTermsAndConditionsNote() throws Exception {
    startSessionAs("root");
    Wiki wiki = getOrCreateWiki(wikiService, "terms", IdentityConstants.SYSTEM);
    Page note = new Page("termsAndConditions", "");
    note.setOwner(IdentityConstants.SYSTEM);
    note = noteService.createNote(wiki, wiki.getWikiHome(), note);

    createUserWithMembership("termsAdministrator", "/platform/administrators", "manager");
    assertTrue(noteService.canViewNote(note, "termsAdministrator"));
    assertTrue(noteService.canEditNote(note, "termsAdministrator"));
  }

  public void testRightsOfOtherNoteOfTermsAndConditionsNotebook() throws Exception {
    startSessionAs("root");
    Wiki wiki = getOrCreateWiki(wikiService, "terms", IdentityConstants.SYSTEM);
    String noteName = "otherTermsNote" + System.nanoTime();
    Page note = new Page(noteName, noteName);
    note.setOwner(IdentityConstants.SYSTEM);
    note = noteService.createNote(wiki, wiki.getWikiHome(), note);

    createUserWithMembership("otherTermsAdministrator", "/platform/administrators", "manager");
    assertFalse(noteService.canEditNote(note, "otherTermsAdministrator"));
  }

  public void testEditRightsOfNotebookNoteWithoutSetting() throws Exception {
    startSessionAs("root");
    String groupId = "/platform/notebookWithoutSpace";
    Wiki wiki = getOrCreateWiki(wikiService, PortalConfig.GROUP_TYPE, groupId);
    Page home = noteService.getNoteOfNoteBookByName(PortalConfig.GROUP_TYPE, groupId, "Home");
    assertNotNull(home);

    createUserWithMembership("notebookPublisher", "/platform/web-contributors", "publisher");
    assertFalse(wikiService.canManageWiki(wiki.getType(), wiki.getOwner(), "notebookPublisher"));
    assertFalse(noteService.canEditNote(home, "notebookPublisher"));
  }

  private Space createHiddenSpace(String displayName) {
    Space space = new Space();
    space.setDisplayName(displayName);
    space.setRegistration(Space.CLOSED);
    space.setVisibility(Space.HIDDEN);
    return spaceService.createSpace(space, "root");
  }

  private void createUserWithMembership(String username, String groupId, String membershipType) throws Exception {
    OrganizationService organizationService = getContainer().getComponentInstanceOfType(OrganizationService.class);
    if (organizationService.getUserHandler().findUserByName(username) == null) {
      organizationService.getUserHandler().createUser(organizationService.getUserHandler().createUserInstance(username), true);
    }
    org.exoplatform.services.organization.Group group = organizationService.getGroupHandler().findGroupById(groupId);
    if (group == null) {
      group = organizationService.getGroupHandler().createGroupInstance();
      group.setGroupName(groupId.substring(groupId.lastIndexOf('/') + 1));
      organizationService.getGroupHandler().addChild(organizationService.getGroupHandler().findGroupById("/platform"), group, true);
    }
    org.exoplatform.services.organization.MembershipType type =
                                                              organizationService.getMembershipTypeHandler()
                                                                                 .findMembershipType(membershipType);
    if (type == null) {
      type = organizationService.getMembershipTypeHandler().createMembershipTypeInstance();
      type.setName(membershipType);
      organizationService.getMembershipTypeHandler().createMembershipType(type, true);
    }
    organizationService.getMembershipHandler()
                       .linkMembership(organizationService.getUserHandler().findUserByName(username), group, type, true);
  }

  private Long getIdentityId(String username) {
    return Long.parseLong(identityManager.getOrCreateUserIdentity(username).getId());
  }

}
