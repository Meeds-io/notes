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
package io.meeds.notes.service;

import static org.junit.Assert.assertThrows;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.exoplatform.wiki.jpa.dao.PageVersionDAO;

import org.exoplatform.commons.ObjectAlreadyExistsException;
import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.commons.file.model.FileItem;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.portal.mop.page.PageContext;
import org.exoplatform.portal.mop.page.PageKey;
import org.exoplatform.portal.mop.page.PageState;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.portal.pom.spi.portlet.Portlet;
import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.security.IdentityRegistry;
import org.exoplatform.services.security.MembershipEntry;
import org.exoplatform.upload.UploadResource;
import org.exoplatform.upload.UploadService;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.metadata.MetadataService;
import org.exoplatform.social.metadata.model.MetadataItem;
import org.exoplatform.social.metadata.model.MetadataObject;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.jpa.BaseTest;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.NotesExportService;
import org.exoplatform.wiki.service.WikiService;
import org.exoplatform.wiki.service.plugin.WikiPageAttachmentPlugin;

import io.meeds.layout.model.PortletInstancePreference;
import io.meeds.notes.model.NotePageData;
import io.meeds.notes.plugin.layout.renderer.NoteSingleViewRenderPlugin;
import io.meeds.notes.model.NoteFeaturedImage;
import io.meeds.notes.model.NotePageProperties;
import io.meeds.social.cms.service.CMSService;
import io.meeds.social.cms.service.CMSServiceImpl;
import io.meeds.social.hidden.service.HiddenApplicationService;
import io.meeds.social.util.JsonUtils;

import lombok.SneakyThrows;

public class NotePageViewServiceTest extends BaseTest { // NOSONAR

  private static final String PAGE_NAME_PREFIX = "pageName";

  private static final String   PAGE_NOTE_NAME_PREFIX = "pageNoteName";

  protected static final Random RANDOM                = new Random();

  private static final long     USER_IDENTITY_ID      = 5l;

  private static final String   USERS_GROUP           = "*:/platform/users";

  private static final String   ADMINISTRATORS_GROUP  = "*:/platform/administrators";

  private static final String   USERNAME              = "testUser";

  private static final String   INTERNAL_USERNAME     = "testInternalUser";

  private NoteService           noteService;

  private NotePageViewService   notePageViewService;

  private CMSService            cmsService;

  private LayoutService         layoutService;

  private IdentityRegistry      identityRegistry;

  private OrganizationService  organizationService;

  private IdentityManager       identityManager;

  private AttachmentService     attachmentService;

  private FileService           fileService;

  private WikiService           wikiService;

  private MetadataService       metadataService;

  @Override
  public void setUp() throws Exception {
    super.setUp();
    this.notePageViewService = getContainer().getComponentInstanceOfType(NotePageViewService.class);
    this.cmsService = getContainer().getComponentInstanceOfType(CMSServiceImpl.class);
    this.layoutService = getContainer().getComponentInstanceOfType(LayoutService.class);
    this.identityRegistry = getContainer().getComponentInstanceOfType(IdentityRegistry.class);
    this.organizationService = getContainer().getComponentInstanceOfType(OrganizationService.class);
    this.noteService = getContainer().getComponentInstanceOfType(NoteService.class);
    this.identityManager = getContainer().getComponentInstanceOfType(IdentityManager.class);
    this.attachmentService = getContainer().getComponentInstanceOfType(AttachmentService.class);
    this.fileService = getContainer().getComponentInstanceOfType(FileService.class);
    this.wikiService = getContainer().getComponentInstanceOfType(WikiService.class);
    this.metadataService = getContainer().getComponentInstanceOfType(MetadataService.class);
    attachmentService.addPlugin(new WikiPageAttachmentPlugin(noteService,
                                                             getContainer().getComponentInstanceOfType(SpaceService.class)));
  }

  /**
   * An import of a window's data.init writes every language as the user and
   * attaches to the target, as the user, only the named files attached to a
   * note the user can read, leaving the other links as named. The mutants
   * that clone every named file, none, or as the super user fail it.
   */
  public void testImportNotePageDataClonesTheReadableAttachments() throws Exception {
    String sourceName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String targetName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String restrictedTargetName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, USERS_GROUP);
    String restrictedPageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, sourceName, pageReference, 0l, USER_IDENTITY_ID);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, targetName, pageReference, 0l, USER_IDENTITY_ID);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, restrictedTargetName, restrictedPageReference, 0l, USER_IDENTITY_ID);
    createUser(USERNAME);
    createUser(INTERNAL_USERNAME);
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    org.exoplatform.services.security.Identity internalUser = registerInternalUser(INTERNAL_USERNAME);
    long adminIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(USERNAME).getId());

    String readableId = notePageViewService.saveNotePage(sourceName, "source", null, administrator).getId();
    String readableFileId = writeFile();
    attachmentService.createAttachment(readableFileId, WikiPageAttachmentPlugin.OBJECT_TYPE, readableId, null, adminIdentityId, Collections.emptyMap());
    Wiki personalWiki = getOrCreateWiki(wikiService, "user", USERNAME);
    Page personalNote = new Page("personal" + RANDOM.nextLong(), "personal");
    personalNote.setContent("private");
    personalNote.setOwner(USERNAME);
    String restrictedId = noteService.createNote(personalWiki, personalWiki.getWikiHome(), personalNote).getId();
    String restrictedFileId = writeFile();
    attachmentService.createAttachment(restrictedFileId, WikiPageAttachmentPlugin.OBJECT_TYPE, restrictedId, null, adminIdentityId, Collections.emptyMap());
    assertTrue(noteService.canViewNote(noteService.getNoteById(readableId), INTERNAL_USERNAME));
    assertFalse(noteService.canViewNote(noteService.getNoteById(restrictedId), INTERNAL_USERNAME));

    Map<String, String> pages = new HashMap<>();
    String defaultContent = String.format("<p>d</p><img src=\"/wikiPage/%s/%s\"><img src=\"/wikiPage/%s/%s\"><img src=\"/wikiPage/%s/888\">",
                                          readableId,
                                          readableFileId,
                                          restrictedId,
                                          restrictedFileId,
                                          readableId);
    String frContent = String.format("<p>fr</p><img src=\"/wikiPage/%s/%s\">", readableId, readableFileId);
    pages.put("", defaultContent);
    pages.put("fr", frContent);
    NotePageData data = new NotePageData(pages);

    assertThrows(ObjectNotFoundException.class, () -> notePageViewService.importNotePageData(targetName + "22", data, internalUser));
    assertThrows(IllegalAccessException.class,
                 () -> notePageViewService.importNotePageData(restrictedTargetName, data, internalUser));
    assertNull(notePageViewService.importNotePageData(targetName, null, internalUser));
    assertNull(notePageViewService.importNotePageData(targetName, new NotePageData(new HashMap<>()), internalUser));
    assertNull(notePageViewService.importNotePageData(targetName, new NotePageData(Map.of("fr", frContent)), internalUser));
    assertNull(notePageViewService.getNotePage(targetName, null, internalUser));

    Page target = notePageViewService.importNotePageData(targetName, data, internalUser);
    String targetId = target.getId();
    String expectedDefault = String.format("<p>d</p><img src=\"/wikiPage/%s/%s\"><img src=\"/wikiPage/%s/%s\"><img src=\"/wikiPage/%s/888\">",
                                           targetId,
                                           readableFileId,
                                           restrictedId,
                                           restrictedFileId,
                                           readableId);
    assertEquals(expectedDefault, target.getContent());
    assertEquals(expectedDefault, notePageViewService.getNotePage(targetName, null, internalUser).getContent());
    assertEquals(String.format("<p>fr</p><img src=\"/wikiPage/%s/%s\">", targetId, readableFileId),
                 notePageViewService.getNotePage(targetName, "fr", internalUser).getContent());
    assertNotNull(attachmentService.getAttachment(WikiPageAttachmentPlugin.OBJECT_TYPE, targetId, readableFileId));
    List<MetadataItem> attachmentItems = metadataService.getMetadataItemsByObject(new MetadataObject(WikiPageAttachmentPlugin.OBJECT_TYPE,
                                                                                                    targetId));
    assertEquals(1, attachmentItems.size());
    assertEquals(Long.parseLong(identityManager.getOrCreateUserIdentity(INTERNAL_USERNAME).getId()),
                 attachmentItems.get(0).getCreatorId());
    assertNull(attachmentService.getAttachment(WikiPageAttachmentPlugin.OBJECT_TYPE, targetId, restrictedFileId));
    assertNull(attachmentService.getAttachment(WikiPageAttachmentPlugin.OBJECT_TYPE, targetId, "888"));
    assertEquals(List.of("fr"), noteService.getPageAvailableTranslationLanguages(Long.parseLong(targetId), false));
  }

  /**
   * An import copies no file of a deleted note, even one the user could view
   * before the deletion: the link keeps naming the deleted note. A mutant
   * that drops the deleted check copies the file and rewrites the link.
   */
  public void testImportNotePageDataCopiesNoFileOfADeletedNote() throws Exception {
    String sourceName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String targetName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, USERS_GROUP);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, sourceName, pageReference, 0l, USER_IDENTITY_ID);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, targetName, pageReference, 0l, USER_IDENTITY_ID);
    createUser(USERNAME);
    createUser(INTERNAL_USERNAME);
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    org.exoplatform.services.security.Identity internalUser = registerInternalUser(INTERNAL_USERNAME);
    long adminIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(USERNAME).getId());

    Page source = notePageViewService.saveNotePage(sourceName, "source", null, administrator);
    String sourceId = source.getId();
    String fileId = writeFile();
    attachmentService.createAttachment(fileId, WikiPageAttachmentPlugin.OBJECT_TYPE, sourceId, null, adminIdentityId, Collections.emptyMap());
    assertTrue(noteService.canViewNote(noteService.getNoteById(sourceId), INTERNAL_USERNAME));
    noteService.deleteNote(source.getWikiType(), source.getWikiOwner(), source.getName());
    assertTrue(noteService.getNoteById(sourceId).isDeleted());

    String content = String.format("<p>d</p><img src=\"/wikiPage/%s/%s\">", sourceId, fileId);
    Page target = notePageViewService.importNotePageData(targetName, new NotePageData(Map.of("", content)), internalUser);

    assertEquals(content, target.getContent());
    assertNull(attachmentService.getAttachment(WikiPageAttachmentPlugin.OBJECT_TYPE, target.getId(), fileId));
  }

  /**
   * A Block of content's deletion leaves nothing of it: its note is deleted
   * for good, not only marked deleted, with its versions in every language
   * and its attachment's file, then its hide option, the choices of those who
   * hid it and its setting. One who may not edit it deletes nothing, and
   * another block of the same page keeps everything. The mutants that mark
   * the note deleted, keep its versions, its attachment or its setting, or
   * skip the right, fail it.
   */
  public void testDeleteNotePageLeavesNothingOfTheBlock() throws Exception {
    String name = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String otherName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, name, pageReference, 0l, USER_IDENTITY_ID);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, otherName, pageReference, 0l, USER_IDENTITY_ID);
    createUser(USERNAME);
    createUser(INTERNAL_USERNAME);
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    org.exoplatform.services.security.Identity internalUser = registerInternalUser(INTERNAL_USERNAME);
    long userIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(USERNAME).getId());
    PageVersionDAO pageVersionDAO = getContainer().getComponentInstanceOfType(PageVersionDAO.class);

    String noteId = notePageViewService.saveNotePage(name, "first", null, administrator).getId();
    notePageViewService.saveNotePage(name, "second", null, administrator);
    notePageViewService.createNoteTranslation(name, "fr content", "fr", administrator);
    String fileId = writeFile();
    attachmentService.createAttachment(fileId, WikiPageAttachmentPlugin.OBJECT_TYPE, noteId, null, userIdentityId, Collections.emptyMap());
    String otherId = notePageViewService.saveNotePage(otherName, "other first", null, administrator).getId();
    notePageViewService.saveNotePage(otherName, "other", null, administrator);
    notePageViewService.createNoteTranslation(otherName, "other fr", "fr", administrator);
    String otherFileId = writeFile();
    attachmentService.createAttachment(otherFileId, WikiPageAttachmentPlugin.OBJECT_TYPE, otherId, null, userIdentityId, Collections.emptyMap());
    assertFalse(pageVersionDAO.findVersionsByPage(Long.parseLong(noteId)).isEmpty());
    int otherVersions = pageVersionDAO.findVersionsByPage(Long.parseLong(otherId)).size();
    assertTrue(otherVersions > 0);
    // Social's hidden applications are a Spring service this container does
    // not hold: the service resolves it at first use, stubbed here on a spy
    HiddenApplicationService hiddenApplicationService = mock(HiddenApplicationService.class);
    NotePageViewService service = spy(notePageViewService);
    doReturn(hiddenApplicationService).when(service).getHiddenApplicationService();

    assertThrows(ObjectNotFoundException.class, () -> service.deleteNotePage(name + "22", administrator));
    assertThrows(IllegalAccessException.class, () -> service.deleteNotePage(name, internalUser));
    assertEquals("second", notePageViewService.getNotePage(name, null).getContent());
    verifyNoInteractions(hiddenApplicationService);

    service.deleteNotePage(name, administrator);

    verify(hiddenApplicationService).clearHiddenChoices(NotePageViewService.CMS_CONTENT_TYPE, name);
    verify(hiddenApplicationService).setHideAllowed(NotePageViewService.CMS_CONTENT_TYPE, name, false);
    verifyNoMoreInteractions(hiddenApplicationService);

    restartTransaction();
    assertFalse(cmsService.isSettingNameExists(NotePageViewService.CMS_CONTENT_TYPE, name));
    assertNull("deleted for good: a note only marked deleted is still read by its id", noteService.getNoteById(noteId));
    assertTrue(pageVersionDAO.findVersionsByPage(Long.parseLong(noteId)).isEmpty());
    assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, noteId).isEmpty());
    assertNull(fileService.getFile(Long.parseLong(fileId)));

    assertTrue(cmsService.isSettingNameExists(NotePageViewService.CMS_CONTENT_TYPE, otherName));
    assertEquals("other", notePageViewService.getNotePage(otherName, null).getContent());
    assertEquals(otherVersions, pageVersionDAO.findVersionsByPage(Long.parseLong(otherId)).size());
    assertEquals(List.of(otherFileId), attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, otherId));
  }

  /**
   * A translation write creates the version of its language, in the stored
   * form of the code, and leaves the default content as stored; a second
   * write in that language updates the version. The mutant that writes the
   * default content for a missing language fails on the English content.
   */
  public void testCreateNoteTranslationLeavesTheDefaultContentUnchanged() throws Exception {
    String pageNoteName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName, pageReference, 0l, USER_IDENTITY_ID);
    createUser(USERNAME);
    createUser(INTERNAL_USERNAME);
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    org.exoplatform.services.security.Identity internalUser = registerInternalUser(INTERNAL_USERNAME);

    assertThrows(ObjectNotFoundException.class,
                 () -> notePageViewService.createNoteTranslation(pageNoteName + "22", "fr content", "fr", administrator));
    assertThrows(IllegalAccessException.class,
                 () -> notePageViewService.createNoteTranslation(pageNoteName, "fr content", "fr", internalUser));
    assertThrows(IllegalArgumentException.class,
                 () -> notePageViewService.createNoteTranslation(pageNoteName, "fr content", "fr", administrator));

    notePageViewService.saveNotePage(pageNoteName, "en content", null, administrator);
    assertThrows(IllegalArgumentException.class,
                 () -> notePageViewService.createNoteTranslation(pageNoteName, "fr content", " ", administrator));

    Page frPage = notePageViewService.createNoteTranslation(pageNoteName, "fr content", "fr", administrator);
    assertEquals("fr content", frPage.getContent());
    assertEquals("fr", frPage.getLang());
    long pageId = Long.parseLong(frPage.getId());
    assertEquals("en content", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals(List.of("fr"), noteService.getPageAvailableTranslationLanguages(pageId, false));
    assertEquals("en content", notePageViewService.getNotePage(pageNoteName, null, internalUser).getContent());
    assertEquals("fr content", notePageViewService.getNotePage(pageNoteName, "fr", internalUser).getContent());

    notePageViewService.createNoteTranslation(pageNoteName, "fr content 2", "fr", administrator);
    assertEquals("fr content 2", notePageViewService.getNotePage(pageNoteName, "fr", internalUser).getContent());
    assertEquals("en content", notePageViewService.getNotePage(pageNoteName, null, internalUser).getContent());
    assertEquals(List.of("fr"), noteService.getPageAvailableTranslationLanguages(pageId, false));

    notePageViewService.createNoteTranslation(pageNoteName, "es content", "es_ES", administrator);
    assertEquals("es content", notePageViewService.getNotePage(pageNoteName, "es_ES", internalUser).getContent());
    assertEquals("en content", notePageViewService.getNotePage(pageNoteName, "es-ES", internalUser).getContent());
    assertEquals("en content", notePageViewService.getNotePage(pageNoteName, null, internalUser).getContent());
  }

  /**
   * A copy carries the default content and every published translation onto
   * the target note, clones the source note's own attachments the content
   * names, recorded with the copying user's identity, and leaves the source
   * as stored. The mutants that clone every named file, skip the
   * translations, or record the clones as the super user, fail it.
   */
  public void testCopyNotePageCopiesEveryLanguageAndTheSourceAttachments() throws Exception {
    String sourceName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String targetName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String emptySourceName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String restrictedSourceName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String sourcePageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);
    String targetPageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);
    String restrictedPageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(),
                                                ADMINISTRATORS_GROUP,
                                                ADMINISTRATORS_GROUP);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, sourceName, sourcePageReference, 0l, USER_IDENTITY_ID);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, targetName, targetPageReference, 0l, USER_IDENTITY_ID);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, emptySourceName, sourcePageReference, 0l, USER_IDENTITY_ID);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE,
                               restrictedSourceName,
                               restrictedPageReference,
                               0l,
                               USER_IDENTITY_ID);
    createUser(USERNAME);
    createUser(INTERNAL_USERNAME);
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    org.exoplatform.services.security.Identity internalUser = registerInternalUser(INTERNAL_USERNAME);
    long userIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(USERNAME).getId());

    String sourceId = notePageViewService.saveNotePage(sourceName, "first", null, administrator).getId();
    String fileId = writeFile();
    attachmentService.createAttachment(fileId,
                                       WikiPageAttachmentPlugin.OBJECT_TYPE,
                                       sourceId,
                                       null,
                                       userIdentityId,
                                       Collections.emptyMap());
    String content = String.format("<p>default</p><img src=\"/wikiPage/%s/%s\"><img src=\"/wikiPage/%s/888\"><img src=\"/wikiPage/999999/%s\">",
                                   sourceId,
                                   fileId,
                                   sourceId,
                                   fileId);
    notePageViewService.saveNotePage(sourceName, content, null, administrator);
    notePageViewService.createNoteTranslation(sourceName, "fr content", "fr", administrator);
    notePageViewService.saveNotePage(restrictedSourceName, "restricted", null, administrator);

    assertThrows(ObjectNotFoundException.class,
                 () -> notePageViewService.copyNotePage(sourceName + "22", targetName, administrator));
    assertThrows(ObjectNotFoundException.class,
                 () -> notePageViewService.copyNotePage(sourceName, targetName + "22", administrator));
    assertThrows(IllegalAccessException.class, () -> notePageViewService.copyNotePage(sourceName, targetName, internalUser));
    assertThrows(IllegalAccessException.class,
                 () -> notePageViewService.copyNotePage(restrictedSourceName, targetName, internalUser));
    assertNull(notePageViewService.copyNotePage(emptySourceName, targetName, administrator));
    assertNull(notePageViewService.getNotePage(targetName, null, administrator));

    Page targetPage = notePageViewService.copyNotePage(sourceName, targetName, administrator);
    String targetId = targetPage.getId();
    assertNotSame(sourceId, targetId);
    String expectedContent = String.format("<p>default</p><img src=\"/wikiPage/%s/%s\"><img src=\"/wikiPage/%s/888\"><img src=\"/wikiPage/999999/%s\">",
                                           targetId,
                                           fileId,
                                           sourceId,
                                           fileId);
    assertEquals(expectedContent, targetPage.getContent());
    assertEquals(expectedContent, notePageViewService.getNotePage(targetName, null, internalUser).getContent());
    assertNotNull(attachmentService.getAttachment(WikiPageAttachmentPlugin.OBJECT_TYPE, targetId, fileId));
    List<MetadataItem> attachmentItems = metadataService.getMetadataItemsByObject(new MetadataObject(WikiPageAttachmentPlugin.OBJECT_TYPE,
                                                                                                    targetId));
    assertEquals(1, attachmentItems.size());
    assertEquals(userIdentityId, attachmentItems.get(0).getCreatorId());
    assertNull(attachmentService.getAttachment(WikiPageAttachmentPlugin.OBJECT_TYPE, targetId, "888"));
    assertEquals("fr content", notePageViewService.getNotePage(targetName, "fr", internalUser).getContent());
    assertEquals(List.of("fr"), noteService.getPageAvailableTranslationLanguages(Long.parseLong(targetId), false));
    assertEquals(content, notePageViewService.getNotePage(sourceName, null, internalUser).getContent());
    assertEquals("fr content", notePageViewService.getNotePage(sourceName, "fr", internalUser).getContent());
  }

  /**
   * A write to an existing translation versions that language's content
   * only: its own summary and cover, and the default content's, stay as
   * stored. The mutant that versions the default page's in-memory
   * properties under the translation writes the default's summary and a
   * cover id of 0 over them.
   */
  public void testSaveNotePageTranslationKeepsItsOwnSummaryAndCover() throws Exception {
    String pageNoteName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName, pageReference, 0l, USER_IDENTITY_ID);
    createUser(USERNAME);
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    long userIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(USERNAME).getId());

    notePageViewService.saveNotePage(pageNoteName, "default content", null, administrator);
    Page page = notePageViewService.getNotePage(pageNoteName, null, administrator);
    long pageId = Long.parseLong(page.getId());
    page.setLang("fr");
    page.setContent("fr content");
    noteService.createVersionOfNote(page, USERNAME);
    noteService.saveNoteMetadata(new NotePageProperties(pageId, "default summary", null, false, false, false),
                                 null,
                                 userIdentityId);
    // the cover is the translation's own: a note keeps only a cover it holds, so
    // it is written through an upload rather than pointed at by an id
    NoteFeaturedImage frCover = new NoteFeaturedImage(0L, "image/png", "123", "fr cover", 0L, false);
    UploadService uploadService = mock(UploadService.class);
    UploadResource uploadResource = mock(UploadResource.class);
    when(uploadResource.getStatus()).thenReturn(UploadResource.UPLOADED_STATUS);
    when(uploadResource.getStoreLocation()).thenReturn(getClass().getResource("/images/John.png").getPath());
    when(uploadService.getUploadResource(anyString())).thenReturn(uploadResource);
    Field uploadServiceField = noteService.getClass().getDeclaredField("uploadService");
    uploadServiceField.setAccessible(true);
    Object originalUploadService = uploadServiceField.get(noteService);
    long frCoverId;
    try {
      uploadServiceField.set(noteService, uploadService);
      frCoverId = noteService.saveNoteMetadata(new NotePageProperties(pageId, "fr summary", frCover, false, false, false),
                                               "fr",
                                               userIdentityId)
                             .getFeaturedImage()
                             .getId();
    } finally {
      uploadServiceField.set(noteService, originalUploadService);
    }
    assertTrue(frCoverId > 0);

    notePageViewService.saveNotePage(pageNoteName, "fr content 2", "fr", administrator);

    Page frPage = noteService.getNoteByIdAndLang(pageId, "fr");
    assertEquals("fr content 2", frPage.getContent());
    assertEquals("fr summary", frPage.getProperties().getSummary());
    assertEquals(frCoverId, frPage.getProperties().getFeaturedImage().getId().longValue());
    Page defaultPage = noteService.getNoteByIdAndLang(pageId, null);
    assertEquals("default content", defaultPage.getContent());
    assertEquals("default summary", defaultPage.getProperties().getSummary());
    assertEquals("fr content 2", notePageViewService.getNotePage(pageNoteName, "fr", administrator).getContent());
  }

  public void testGetNotePageWithAnonim() throws IllegalAccessException, ObjectAlreadyExistsException, ObjectNotFoundException {
    assertNull(notePageViewService.getNotePage("notExistingPage", null, null));

    String pageNoteName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String pageContent = "pageContent" + RANDOM.nextLong();
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), UserACL.EVERYONE, ADMINISTRATORS_GROUP);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName, pageReference, 0l, USER_IDENTITY_ID);

    Page notePage = notePageViewService.getNotePage(pageNoteName, null, null);
    assertNull(notePage);
    assertThrows(IllegalAccessException.class, () -> notePageViewService.saveNotePage(pageNoteName, pageContent, null, null));
    assertThrows(ObjectNotFoundException.class,
                 () -> notePageViewService.saveNotePage(pageNoteName + "22", pageContent, null, null));
    notePageViewService.saveNotePage(pageNoteName, pageContent, null, registerAdministratorUser(USERNAME));

    notePage = notePageViewService.getNotePage(pageNoteName, null, null);
    assertNotNull(notePage);
    assertEquals(pageContent, notePage.getContent());
  }

  public void testGetNotePageWithAuthenticated() throws IllegalAccessException,
                                                 ObjectAlreadyExistsException,
                                                 ObjectNotFoundException,
                                                 WikiException {
    String pageNoteName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    String pageContentEn = "pageContentEn" + RANDOM.nextLong();
    String pageContentFr = "pageContentFr" + RANDOM.nextLong();
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName, pageReference, 0l, USER_IDENTITY_ID);

    assertThrows(IllegalAccessException.class, () -> notePageViewService.getNotePage(pageNoteName, null, null));
    Page notePage = notePageViewService.getNotePage(pageNoteName, null, registerInternalUser(USERNAME));
    assertNull(notePage);
    assertThrows(ObjectNotFoundException.class,
                 () -> notePageViewService.saveNotePage(pageNoteName + "22", pageContentEn, null, null));
    assertThrows(IllegalAccessException.class, () -> notePageViewService.saveNotePage(pageNoteName, pageContentEn, null, null));
    assertThrows(IllegalAccessException.class,
                 () -> notePageViewService.saveNotePage(pageNoteName, pageContentEn, null, registerInternalUser(USERNAME)));
    notePageViewService.saveNotePage(pageNoteName, pageContentFr, null, registerAdministratorUser(USERNAME));
    // Test save a language not saved, which has to change the default lang
    createUser(USERNAME);
    notePageViewService.saveNotePage(pageNoteName, pageContentEn, "fr", registerAdministratorUser(USERNAME));

    assertThrows(IllegalAccessException.class, () -> notePageViewService.getNotePage(pageNoteName, null, null));
    notePage = notePageViewService.getNotePage(pageNoteName, null, registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContentEn, notePage.getContent());
    notePage = notePageViewService.getNotePage(pageNoteName, "fr", registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContentEn, notePage.getContent());

    notePageViewService.saveNotePage(pageNoteName, pageContentFr, "fr", registerAdministratorUser(USERNAME));

    notePage.setLang(null);
    notePage.setUpdatedDate(new Date());
    noteService.updateNote(notePage);
    notePage.setLang("fr");
    notePage.setContent(pageContentFr);
    noteService.createVersionOfNote(notePage, USERNAME);

    notePage = notePageViewService.getNotePage(pageNoteName, "fr", registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContentFr, notePage.getContent());

    notePage = notePageViewService.getNotePage(pageNoteName, "it", registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContentEn, notePage.getContent());
  }

  /**
   * A Block of content of a site page belongs to no space: a text holding an
   * email address, which matches the mention pattern, saves as plain text and
   * as a mail link. The first save creates the note without an author, so only
   * the next one, an update by its writer, reaches the mention notification.
   */
  @SneakyThrows
  public void testSaveNotePageWithAnEmailAddress() {
    createUser(USERNAME);
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);
    String pageNoteName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName, pageReference, 0l, USER_IDENTITY_ID);

    String plainEmail = "<p>Write to john.doe@example.com</p>";
    notePageViewService.saveNotePage(pageNoteName, plainEmail, null, registerAdministratorUser(USERNAME));
    assertEquals(plainEmail, notePageViewService.getNotePage(pageNoteName, null, registerInternalUser(USERNAME)).getContent());

    String mailLink = "<p>Write to <a href=\"mailto:jane.doe@example.com\">jane.doe@example.com</a></p>";
    notePageViewService.saveNotePage(pageNoteName, mailLink, null, registerAdministratorUser(USERNAME));
    assertEquals(mailLink, notePageViewService.getNotePage(pageNoteName, null, registerInternalUser(USERNAME)).getContent());
  }

  @SneakyThrows
  public void testGetNotePageNoLang() {
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);

    String pageContent = "pageContent" + RANDOM.nextLong();
    String pageContentModified = "pageContentModified" + RANDOM.nextLong();

    String pageNoteName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName, pageReference, 0l, USER_IDENTITY_ID);

    notePageViewService.saveNotePage(pageNoteName, pageContent, null, registerAdministratorUser(USERNAME));

    Page notePage = notePageViewService.getNotePage(pageNoteName, null, registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContent, notePage.getContent());
    notePage = notePageViewService.getNotePage(pageNoteName, "fr", registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContent, notePage.getContent());

    createUser(USERNAME);
    notePageViewService.saveNotePage(pageNoteName, pageContentModified, null, registerAdministratorUser(USERNAME));

    notePage = notePageViewService.getNotePage(pageNoteName, "fr", registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContentModified, notePage.getContent());

    notePage = notePageViewService.getNotePage(pageNoteName, null, registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContentModified, notePage.getContent());

    NotePageData notePageData = notePageViewService.getNotePageData(pageNoteName);
    assertNotNull(notePageData);
    assertEquals(pageContentModified, notePageData.getPages().get(""));
    assertEquals(1, notePageData.getPages().size());

    pageNoteName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName, pageReference, 0l, USER_IDENTITY_ID);
    notePageViewService.savePageData(pageNoteName, notePageData);

    notePageViewService.saveNotePage(pageNoteName, pageContent, null, registerAdministratorUser(USERNAME));

    notePage = notePageViewService.getNotePage(pageNoteName, "fr", registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContent, notePage.getContent());

    notePage = notePageViewService.getNotePage(pageNoteName, null, registerInternalUser(USERNAME));
    assertNotNull(notePage);
    assertEquals(pageContent, notePage.getContent());

    notePageData = notePageViewService.getNotePageData(pageNoteName);
    assertNotNull(notePageData);
    assertEquals(pageContent, notePageData.getPages().get(""));
    assertEquals(1, notePageData.getPages().size());
  }

  /**
   * The first-render import of a duplicated section's or a site template's data attaches no file to
   * the new note and writes the content as exported, whatever note or file it
   * names. A mutant that clones the named files attaches them to the new note
   * and rewrites the references.
   */
  @SneakyThrows
  public void testSavePageDataClonesNoFileFromAnyNote() {
    AttachmentService attachmentService = getContainer().getComponentInstanceOfType(AttachmentService.class);
    WikiService wikiService = getContainer().getComponentInstanceOfType(WikiService.class);
    org.exoplatform.services.security.Identity root = new org.exoplatform.services.security.Identity("root");
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);

    String sourceName = PAGE_NOTE_NAME_PREFIX + Math.abs(RANDOM.nextLong());
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, sourceName, pageReference, 0l, USER_IDENTITY_ID);
    Page sourcePage = notePageViewService.saveNotePage(sourceName, "source", null, registerAdministratorUser(USERNAME));
    String sourceImageId = attachImage(attachmentService, sourcePage.getId());
    String unattachedFileId = writeImage();

    Wiki rootWiki = getOrCreateWiki(wikiService, PortalConfig.USER_TYPE, "root");
    String userNoteName = PAGE_NOTE_NAME_PREFIX + Math.abs(RANDOM.nextLong());
    Page userNote = noteService.createNote(rootWiki, "Home", new Page(userNoteName, userNoteName), root);
    String userNoteImageId = attachImage(attachmentService, userNote.getId());

    String content = imageTag(sourcePage.getId(), sourceImageId) + imageTag(sourcePage.getId(), unattachedFileId)
        + imageTag(userNote.getId(), userNoteImageId);
    sourcePage.setContent(content);
    noteService.updateNote(sourcePage);

    // The section duplication and the site templates write the note page data into the data.init
    // preference, which the new window's first render passes to savePageData
    List<PortletInstancePreference> exportedPreferences =
                                                        new NoteSingleViewRenderPlugin(notePageViewService).generatePreferences(null,
                                                                                                                                new Portlet().setValue("name",
                                                                                                                                                       sourceName),
                                                                                                                                null);
    NotePageData pageData = JsonUtils.fromJsonString(exportedPreferences.get(0).getValue(), NotePageData.class);
    String targetName = PAGE_NOTE_NAME_PREFIX + Math.abs(RANDOM.nextLong());
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, targetName, pageReference, 0l, USER_IDENTITY_ID);
    Page targetPage = notePageViewService.savePageData(targetName, pageData);

    assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, targetPage.getId()).isEmpty());
    assertEquals(content, noteService.getNoteById(targetPage.getId()).getContent());
  }

  /**
   * The first-render import writes nothing on a setting whose note already
   * exists: no file is attached to it and its stored content is unchanged.
   * The note attachment plugin is registered so that a write processing the
   * content's images would copy the readable file. A mutant that writes the
   * existing note attaches a copy of the file to it.
   */
  @SneakyThrows
  public void testSavePageDataWritesNothingOnAnExistingNote() {
    AttachmentService attachmentService = getContainer().getComponentInstanceOfType(AttachmentService.class);
    String pageReference = createPage(PAGE_NAME_PREFIX + RANDOM.nextLong(), USERS_GROUP, ADMINISTRATORS_GROUP);

    String sourceName = PAGE_NOTE_NAME_PREFIX + Math.abs(RANDOM.nextLong());
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, sourceName, pageReference, 0l, USER_IDENTITY_ID);
    Page sourcePage = notePageViewService.saveNotePage(sourceName, "source", null, registerAdministratorUser(USERNAME));
    String sourceImageId = attachImage(attachmentService, sourcePage.getId());

    String targetName = PAGE_NOTE_NAME_PREFIX + Math.abs(RANDOM.nextLong());
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, targetName, pageReference, 0l, USER_IDENTITY_ID);
    Page targetPage = notePageViewService.saveNotePage(targetName, "target", null, registerAdministratorUser(USERNAME));

    Page savedPage = notePageViewService.savePageData(targetName,
                                                      new NotePageData(Map.of("", imageTag(sourcePage.getId(), sourceImageId))));

    assertEquals(targetPage.getId(), savedPage.getId());
    assertTrue(attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, targetPage.getId()).isEmpty());
    assertEquals("target", noteService.getNoteById(targetPage.getId()).getContent());
  }

  public void testAnExportNamesTheNotesAroundAPageNoteThatItsUserCanView() throws Exception {
    // a page note of a site that only the administrators access, on a page that the users access
    String siteName = "exportParentSite";
    PortalConfig portal = new PortalConfig();
    portal.setType("portal");
    portal.setName(siteName);
    portal.setLocale("en");
    portal.setLabel("Test");
    portal.setDescription("Test");
    portal.setAccessPermissions(new String[] { ADMINISTRATORS_GROUP });
    layoutService.create(portal);
    String pageName = PAGE_NAME_PREFIX + RANDOM.nextLong();
    PageKey pageKey = new PageKey("portal", siteName, pageName);
    layoutService.save(new PageContext(pageKey,
                                       new PageState(pageName,
                                                     null,
                                                     false,
                                                     null,
                                                     Collections.singletonList(USERS_GROUP),
                                                     ADMINISTRATORS_GROUP)));
    String pageNoteName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName, pageKey.format(), 0l, USER_IDENTITY_ID);
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser("exportAdministrator");
    notePageViewService.saveNotePage(pageNoteName, "page content", null, administrator);
    Page notePage = noteService.getNoteOfNoteBookByName("portal", siteName, pageNoteName);
    Page below = noteService.createNote(wikiService.getWikiByTypeAndOwner("portal", siteName),
                                        notePage.getName(),
                                        new Page("note_below_page_note", "note_below_page_note"),
                                        administrator);
    createUser("exportInternalUser");
    org.exoplatform.services.security.Identity internalUser = registerInternalUser("exportInternalUser");

    File archive = exportWholeNote(notePage.getId(), internalUser);
    JsonNode exported = exportedNote(archive);
    assertEquals(pageNoteName, exported.get("name").asText());
    assertTrue(exported.get("parent").toString(), exported.get("parent").isNull());
    assertEquals(exported.get("children").toString(), 0, exported.get("children").size());

    File administratorArchive = exportWholeNote(notePage.getId(), administrator);
    JsonNode exportedForAdministrator = exportedNote(administratorArchive);
    assertEquals("Home", exportedForAdministrator.get("parent").get("name").asText());
    assertEquals(below.getName(), exportedForAdministrator.get("children").get(0).get("name").asText());

    // an archive that names no parent is imported as any other
    Wiki userWiki = getOrCreateWiki(wikiService, "user", "exportInternalUser");
    noteService.importNotes(archive.getPath(), userWiki.getWikiHome(), "update", internalUser);
    assertNotNull(noteService.getNoteOfNoteBookByName("user", "exportInternalUser", pageNoteName));
    assertTrue(archive.delete());
    assertTrue(administratorArchive.delete());
  }

  private File exportWholeNote(String noteId, org.exoplatform.services.security.Identity identity) throws Exception {
    NotesExportService notesExportService = getContainer().getComponentInstanceOfType(NotesExportService.class);
    int exportId = notesExportService.startExportNotes(new String[] { noteId }, true, identity);
    long deadline = System.currentTimeMillis() + 30_000;
    while (!"ZIP_CREATED".equals(notesExportService.getStatus(exportId, identity.getUserId()).getStatus())) {
      if (System.currentTimeMillis() > deadline) {
        fail("The export " + exportId + " did not complete within 30 seconds");
      }
      Thread.sleep(20);
    }
    File archive = File.createTempFile("notesExportParent", ".zip");
    Files.write(archive.toPath(), notesExportService.getExportedNotes(exportId, identity.getUserId()));
    return archive;
  }

  private JsonNode exportedNote(File archive) throws Exception {
    try (ZipFile zip = new ZipFile(archive)) {
      ZipEntry notesFile = zip.stream().filter(entry -> entry.getName().endsWith(".json")).findFirst().orElseThrow();
      return new ObjectMapper().readTree(zip.getInputStream(notesFile)).get("notes").get(0);
    }
  }

  private String imageTag(String noteId, String fileId) {
    return "<img src=\"/portal/rest/v1/social/attachments/wikiPage/" + noteId + "/" + fileId + "\">";
  }

  @SneakyThrows
  private String writeImage() {
    byte[] content = { 1, 2, 3 };
    FileItem fileItem = getContainer().getComponentInstanceOfType(FileService.class)
                                      .writeFile(new FileItem(null,
                                                              "image.png",
                                                              "image/png",
                                                              "attachment",
                                                              content.length,
                                                              new Date(),
                                                              "root",
                                                              false,
                                                              new ByteArrayInputStream(content)));
    return String.valueOf(fileItem.getFileInfo().getId());
  }

  @SneakyThrows
  private String attachImage(AttachmentService attachmentService, String noteId) {
    String fileId = writeImage();
    long rootIdentityId = Long.parseLong(getContainer().getComponentInstanceOfType(IdentityManager.class)
                                                       .getOrCreateUserIdentity("root")
                                                       .getId());
    attachmentService.createAttachment(fileId,
                                       WikiPageAttachmentPlugin.OBJECT_TYPE,
                                       noteId,
                                       null,
                                       rootIdentityId,
                                       Collections.emptyMap());
    return fileId;
  }

  private String writeFile() throws Exception {
    return String.valueOf(fileService.writeFile(new FileItem(null,
                                                             "image.png",
                                                             "image/png",
                                                             "wiki",
                                                             3,
                                                             new Date(),
                                                             USERNAME,
                                                             false,
                                                             new ByteArrayInputStream(new byte[] { 1, 2, 3 })))
                                     .getFileInfo()
                                     .getId());
  }

  /**
   * On a site with languages, a save under a language other than the site's
   * default one writes that language's version, created then updated, and
   * leaves the default content; a save under the site's default language
   * changes the default content only. The mutant that writes the default
   * content for a language with no version fails on the English content.
   */
  public void testSaveNotePageUnderASiteLanguageWritesThatLanguageVersion() throws Exception {
    String pageNoteName = createSiteNoteSetting("en", "en,fr");
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);

    notePageViewService.saveNotePage(pageNoteName, "en content", "en", administrator);
    Page frPage = notePageViewService.saveNotePage(pageNoteName, "fr content", "fr", administrator);
    assertEquals("fr content", frPage.getContent());
    assertEquals("fr", frPage.getLang());
    long pageId = Long.parseLong(frPage.getId());
    assertEquals("en content", noteService.getNoteByIdAndLang(pageId, null).getContent());

    notePageViewService.saveNotePage(pageNoteName, "fr content 2", "fr", administrator);
    assertEquals("fr content 2", notePageViewService.getNotePage(pageNoteName, "fr").getContent());
    assertEquals("en content", noteService.getNoteByIdAndLang(pageId, null).getContent());

    notePageViewService.saveNotePage(pageNoteName, "en content 2", "en", administrator);
    assertEquals("en content 2", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals("fr content 2", notePageViewService.getNotePage(pageNoteName, "fr").getContent());
    assertEquals(List.of("fr"), noteService.getPageAvailableTranslationLanguages(pageId, false));
  }

  /**
   * A block with no content yet takes its first text, written under any
   * language, as its default content and as that language's version, so that
   * a later save under the site's default language leaves that language's
   * readers the text they read. The mutant that skips the version fails on the
   * French content.
   */
  public void testFirstSaveUnderASiteLanguageIsAlsoThatLanguageVersion() throws Exception {
    String pageNoteName = createSiteNoteSetting("en", "en,fr");
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);

    long pageId = Long.parseLong(notePageViewService.saveNotePage(pageNoteName, "premier", "fr", administrator).getId());
    assertEquals("premier", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals("premier", notePageViewService.getNotePage(pageNoteName, "fr").getContent());

    notePageViewService.saveNotePage(pageNoteName, "first", "en", administrator);
    assertEquals("first", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals("premier", notePageViewService.getNotePage(pageNoteName, "fr").getContent());
  }

  /**
   * The editor saves an empty text when it opens on a block with no note: a
   * blank default content is no content yet, so the first text written under
   * another site language is still the default content and that language's
   * version. The mutant that counts only a missing note as empty fails on the
   * default content.
   */
  public void testFirstTextAfterTheEditorEmptySaveIsAlsoTheDefaultContent() throws Exception {
    String pageNoteName = createSiteNoteSetting("en", "en,fr");
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);

    long pageId = Long.parseLong(notePageViewService.saveNotePage(pageNoteName, "", "fr", administrator).getId());
    notePageViewService.saveNotePage(pageNoteName, "premier", "fr", administrator);
    assertEquals("premier", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals("premier", notePageViewService.getNotePage(pageNoteName, "fr").getContent());

    notePageViewService.saveNotePage(pageNoteName, "second", "fr", administrator);
    assertEquals("premier", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals("second", notePageViewService.getNotePage(pageNoteName, "fr").getContent());
  }

  /**
   * A block opened in the editor and never filled, or whose texts were all
   * removed, is exported with blank texts, which the first render imports as
   * a blank default content, its own version stored under a blank language,
   * and blank versions: the block holds no text, so its first text under
   * another site language is its default content and that language's
   * version.
   */
  public void testImportedBlankBlockIsStillAnEmptyBlock() throws Exception {
    String pageNoteName = createSiteNoteSetting("en", "en,fr");
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    Map<String, String> pages = new HashMap<>();
    pages.put("", "");
    pages.put("de", "");
    long pageId = Long.parseLong(notePageViewService.savePageData(pageNoteName, new NotePageData(pages)).getId());

    notePageViewService.saveNotePage(pageNoteName, "premier", "fr", administrator);
    assertEquals("premier", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals("premier", notePageViewService.getNotePage(pageNoteName, "fr").getContent());
  }

  /**
   * A block whose texts are all blank, one of them a version of the language
   * being edited, as removing a text then undoing it leaves it, writes that
   * language's version, which the language then reads back: on a site
   * without languages the default content stays as stored and a blank save
   * still writes the blank version, as before; on a site with languages the
   * default content takes the text too. The mutant that skips the version
   * lookup of an empty block fails on the version's content, the one that
   * skips a blank save on a site without languages on the version count.
   */
  public void testEmptyBlockWithABlankVersionWritesThatVersion() throws Exception {
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    String withoutLanguages = createSiteNoteSetting("en", null);
    Map<String, String> pages = new HashMap<>();
    pages.put("", "");
    pages.put("fr", "");
    Page withoutLanguagesPage = notePageViewService.savePageData(withoutLanguages, new NotePageData(pages));
    long pageId = Long.parseLong(withoutLanguagesPage.getId());
    int frVersions = noteService.getVersionsHistoryOfNoteByLang(withoutLanguagesPage, USERNAME, "fr").size();
    notePageViewService.saveNotePage(withoutLanguages, "", "fr", administrator);
    assertEquals(frVersions + 1, noteService.getVersionsHistoryOfNoteByLang(withoutLanguagesPage, USERNAME, "fr").size());
    notePageViewService.saveNotePage(withoutLanguages, "texte", "fr", administrator);
    assertEquals("texte", notePageViewService.getNotePage(withoutLanguages, "fr").getContent());
    assertEquals("", noteService.getNoteByIdAndLang(pageId, null).getContent());

    String withLanguages = createSiteNoteSetting("en", "en,fr");
    pages = new HashMap<>();
    pages.put("", "");
    pages.put("en", "");
    pageId = Long.parseLong(notePageViewService.savePageData(withLanguages, new NotePageData(pages)).getId());
    notePageViewService.saveNotePage(withLanguages, "text", "en", administrator);
    assertEquals("text", notePageViewService.getNotePage(withLanguages, "en").getContent());
    assertEquals("text", noteService.getNoteByIdAndLang(pageId, null).getContent());
  }

  /**
   * The editor's empty save writes no version: a first text written under the
   * site's default language after it is the content every language reads.
   */
  public void testEditorEmptySaveWritesNoVersion() throws Exception {
    String pageNoteName = createSiteNoteSetting("en", "en,fr");
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);

    long pageId = Long.parseLong(notePageViewService.saveNotePage(pageNoteName, "", "fr", administrator).getId());
    assertEquals(List.of(), noteService.getPageAvailableTranslationLanguages(pageId, false));
    notePageViewService.saveNotePage(pageNoteName, "hello", "en", administrator);
    assertEquals("hello", notePageViewService.getNotePage(pageNoteName, "fr").getContent());
    assertEquals(List.of(), noteService.getPageAvailableTranslationLanguages(pageId, false));
  }

  /**
   * A blank default content beside a version is not an empty block: once the
   * default text is removed, a save under a language with a version writes
   * that version only, on a site with languages as on a site without. The
   * mutant that counts any blank default content as empty fails on the
   * default content.
   */
  public void testBlankDefaultContentBesideAVersionIsNotAnEmptyBlock() throws Exception {
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    for (String siteLanguages : Arrays.asList("en,fr", null)) {
      String pageNoteName = createSiteNoteSetting("en", siteLanguages);
      long pageId = Long.parseLong(notePageViewService.saveNotePage(pageNoteName, "hello", "en", administrator).getId());
      notePageViewService.createNoteTranslation(pageNoteName, "bonjour", "fr", administrator);
      notePageViewService.saveNotePage(pageNoteName, "", null, administrator);

      notePageViewService.saveNotePage(pageNoteName, "salut", "fr", administrator);
      assertEquals(siteLanguages, "", noteService.getNoteByIdAndLang(pageId, null).getContent());
      assertEquals(siteLanguages, "salut", notePageViewService.getNotePage(pageNoteName, "fr").getContent());
    }
  }

  /**
   * A save under a language the page's site does not offer is refused and
   * writes nothing, so no version no visitor reads is stored; a site with no
   * languages accepts any language.
   */
  public void testSaveNotePageRefusesALanguageTheSiteDoesNotOffer() throws Exception {
    String pageNoteName = createSiteNoteSetting("en", "en,fr");
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);
    long pageId = Long.parseLong(notePageViewService.saveNotePage(pageNoteName, "hello", "en", administrator).getId());

    IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                                                    () -> notePageViewService.saveNotePage(pageNoteName, "hallo", "ru", administrator));
    assertEquals(NotePageViewService.LANG_NOT_OFFERED, refusal.getMessage());
    assertEquals(List.of(), noteService.getPageAvailableTranslationLanguages(pageId, false));
    assertEquals("hello", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertFalse(notePageViewService.isSiteLanguage(pageReference(pageNoteName), "ru"));
    assertTrue(notePageViewService.isSiteLanguage(pageReference(pageNoteName), "fr"));
    assertTrue(notePageViewService.isSiteLanguage(pageReference(createSiteNoteSetting("en", null)), "ru"));
  }

  /**
   * The site's default language is the site's own, not the platform's: on a
   * site whose default language is French, a save under English writes the
   * English version, and a save under French the default content.
   */
  public void testSaveNotePageFollowsTheSiteDefaultLanguage() throws Exception {
    String pageNoteName = createSiteNoteSetting("fr", "fr,en");
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);

    long pageId = Long.parseLong(notePageViewService.saveNotePage(pageNoteName, "bonjour", "fr", administrator).getId());
    notePageViewService.saveNotePage(pageNoteName, "hello", "en", administrator);
    assertEquals("bonjour", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals("hello", notePageViewService.getNotePage(pageNoteName, "en").getContent());
    assertTrue(notePageViewService.isSiteDefaultLanguage(pageReference(pageNoteName), "fr"));
    assertFalse(notePageViewService.isSiteDefaultLanguage(pageReference(pageNoteName), "en"));
  }

  /**
   * A region-qualified language, sent as the page sends it ({@code pt-BR}),
   * is read in its stored form ({@code pt_BR}) against the languages the site
   * offers, and its version is stored under that form. The test platform
   * supports no region-qualified language, so the test adds it to the
   * supported ones for its run. The mutant that drops the conversion fails on
   * the refusal of the save.
   */
  public void testSaveNotePageUnderARegionQualifiedSiteLanguage() throws Exception {
    java.util.Locale brazilian = new java.util.Locale("pt", "BR");
    boolean added = org.exoplatform.portal.localization.LocaleContextInfoUtils.getSupportedLocales().add(brazilian);
    try {
      String pageNoteName = createSiteNoteSetting("en", "en,pt-BR");
      org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);

      long pageId = Long.parseLong(notePageViewService.saveNotePage(pageNoteName, "hello", "en", administrator).getId());
      Page ptPage = notePageViewService.saveNotePage(pageNoteName, "olá", "pt-BR", administrator);
      assertEquals("olá", ptPage.getContent());
      assertEquals("pt_BR", ptPage.getLang());
      assertEquals("hello", noteService.getNoteByIdAndLang(pageId, null).getContent());
      assertEquals(List.of("pt_BR"), noteService.getPageAvailableTranslationLanguages(pageId, false));
      assertTrue(notePageViewService.isSiteLanguage(pageReference(pageNoteName), "pt_BR"));
    } finally {
      if (added) {
        org.exoplatform.portal.localization.LocaleContextInfoUtils.getSupportedLocales().remove(brazilian);
      }
    }
  }



  /**
   * A save under the site's default language writes that language's version
   * when the note holds one, and leaves the default content. The test
   * platform supports no region-qualified language, so a site cannot take one
   * as its default here without adding it to the supported ones, which
   * {@link #testSaveNotePageUnderARegionQualifiedSiteLanguage} does for the
   * stored form of a region-qualified language. The
   * mutant that writes the default content for the site's default language
   * fails on the version's content.
   */
  public void testSaveNotePageUnderTheSiteDefaultLanguageWritesItsVersion() throws Exception {
    String pageNoteName = createSiteNoteSetting("fr", "fr,en");
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);

    long pageId = Long.parseLong(notePageViewService.saveNotePage(pageNoteName, "bonjour", "fr", administrator).getId());
    assertEquals(List.of(), noteService.getPageAvailableTranslationLanguages(pageId, false));
    notePageViewService.createNoteTranslation(pageNoteName, "bonjour version", "fr", administrator);

    notePageViewService.saveNotePage(pageNoteName, "bonjour version 2", "fr", administrator);
    assertEquals("bonjour version 2", notePageViewService.getNotePage(pageNoteName, "fr").getContent());
    assertEquals("bonjour", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals(List.of("fr"), noteService.getPageAvailableTranslationLanguages(pageId, false));
  }

  /**
   * On a site with no languages, a save under a language that has no version
   * writes the default content, as before.
   */
  public void testSaveNotePageOnASiteWithoutLanguagesWritesTheDefaultContent() throws Exception {
    String pageNoteName = createSiteNoteSetting("en", null);
    org.exoplatform.services.security.Identity administrator = registerAdministratorUser(USERNAME);

    long pageId = Long.parseLong(notePageViewService.saveNotePage(pageNoteName, "first", "en", administrator).getId());
    notePageViewService.saveNotePage(pageNoteName, "second", "fr", administrator);
    assertEquals("second", noteService.getNoteByIdAndLang(pageId, null).getContent());
    assertEquals(List.of(), noteService.getPageAvailableTranslationLanguages(pageId, false));
    assertTrue(notePageViewService.isSiteDefaultLanguage(pageReference(pageNoteName), "en"));
  }

  private String pageReference(String pageNoteName) {
    return cmsService.getSetting(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName).getPageReference();
  }

  private String createSiteNoteSetting(String siteLocale, String siteLanguages) throws Exception {
    String siteName = "site" + RANDOM.nextLong();
    PortalConfig portal = new PortalConfig();
    portal.setType("portal");
    portal.setName(siteName);
    portal.setLocale(siteLocale);
    portal.setLabel(siteName);
    portal.setAccessPermissions(new String[] { UserACL.EVERYONE });
    if (siteLanguages != null) {
      portal.setProperty("languages", siteLanguages);
    }
    layoutService.create(portal);
    String pageName = PAGE_NAME_PREFIX + RANDOM.nextLong();
    PageKey pageKey = new PageKey("portal", siteName, pageName);
    layoutService.save(new PageContext(pageKey,
                                       new PageState(pageName,
                                                     null,
                                                     false,
                                                     null,
                                                     Collections.singletonList(USERS_GROUP),
                                                     ADMINISTRATORS_GROUP)));
    String pageNoteName = PAGE_NOTE_NAME_PREFIX + RANDOM.nextLong();
    cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE, pageNoteName, pageKey.format(), 0l, USER_IDENTITY_ID);
    createUser(USERNAME);
    return pageNoteName;
  }

  private String createPage(String pageName, String accessPermission, String editPermission) {
    String siteType = "portal";
    String siteName = "classic";
    if (layoutService.getPortalConfig(siteName) == null) {
      PortalConfig portal = new PortalConfig();
      portal.setType(siteType);
      portal.setName(siteName);
      portal.setLocale("en");
      portal.setLabel("Test");
      portal.setDescription("Test");
      portal.setAccessPermissions(new String[] { UserACL.EVERYONE });
      layoutService.create(portal);
    }

    PageKey pageKey = new PageKey(siteType, siteName, pageName);
    PageState pageState = new PageState(pageName,
                                        null,
                                        false,
                                        null,
                                        Collections.singletonList(accessPermission),
                                        editPermission);
    layoutService.save(new PageContext(pageKey, pageState));
    return pageKey.format();
  }

  private org.exoplatform.services.security.Identity registerAdministratorUser(String user) {
    org.exoplatform.services.security.Identity identity =
                                                        new org.exoplatform.services.security.Identity(user,
                                                                                                       Arrays.asList(new MembershipEntry("/platform/administrators")));
    identityRegistry.register(identity);
    return identity;
  }

  private void createUser(String username) {
    try {
      organizationService.getUserHandler().createUser(
              organizationService.getUserHandler().createUserInstance(username), true);
    } catch (Exception e) {
      //Nothing
    }
  }

  private org.exoplatform.services.security.Identity registerInternalUser(String username) {
    org.exoplatform.services.security.Identity identity =
                                                        new org.exoplatform.services.security.Identity(username,
                                                                                                       Arrays.asList(new MembershipEntry("/platform/users")));
    identityRegistry.register(identity);
    return identity;
  }

}
