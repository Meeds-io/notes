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
package org.exoplatform.wiki.service.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.reset;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import javax.ws.rs.core.CacheControl;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.CacheControl;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.gatein.api.EntityNotFoundException;
import org.junit.After;
import org.mockito.ArgumentCaptor;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.commons.utils.HTMLEntityEncoder;
import org.exoplatform.commons.utils.HTMLSanitizer;
import org.exoplatform.commons.utils.PageList;
import org.exoplatform.component.test.AbstractKernelTest;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.services.organization.Group;
import org.exoplatform.services.organization.GroupHandler;
import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.resources.ResourceBundleService;
import org.exoplatform.services.rest.impl.EnvironmentContext;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.social.rest.api.EntityBuilder;
import org.exoplatform.social.rest.api.RestUtils;
import org.exoplatform.social.rest.entity.IdentityEntity;
import org.exoplatform.upload.UploadService;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.BreadcrumbData;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.NotesExportService;
import org.exoplatform.wiki.service.PageUpdateType;
import org.exoplatform.wiki.service.WikiPageParams;
import org.exoplatform.wiki.service.WikiService;
import org.exoplatform.wiki.service.impl.BeanToJsons;
import org.exoplatform.wiki.service.search.NoteSearchResult;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.service.search.WikiSearchData;
import org.exoplatform.wiki.tree.JsonNodeData;
import org.exoplatform.wiki.utils.NoteConstants;
import org.exoplatform.wiki.utils.Utils;

import io.meeds.notes.rest.model.NoteReorder;
import io.meeds.notes.model.NoteFeaturedImage;
import io.meeds.notes.model.NotePageProperties;
import io.meeds.notes.rest.model.DraftPageEntity;
import io.meeds.notes.rest.model.FeaturedImageEntity;
import io.meeds.notes.rest.model.NoteReorder;
import io.meeds.notes.rest.model.PageEntity;
import io.meeds.notes.rest.model.PagePropertiesEntity;
import io.meeds.social.search.model.SearchFieldMatch;
import io.meeds.social.search.model.SearchFieldMatches;

import jakarta.servlet.http.HttpServletRequest;

@RunWith(MockitoJUnitRunner.Silent.class)
public class NotesRestServiceTest extends AbstractKernelTest {

  @Mock
  private NoteService                       noteService;

  @Mock
  private WikiService                       noteBookService;

  @Mock
  private UploadService                     uploadService;
  @Mock
  private IdentityManager identityManager;
  @Mock
  private NotesExportService                notesExportService;

  private NotesRestService                  notesRestService;

  private ResourceBundleService             resourceBundleService;

  @Mock
  private Identity                          identity;

  @Mock
  private SpaceService                      spaceService;

  @Mock
  private OrganizationService               organizationService;

  private MockedStatic<ConversationState>   conversationStateStatic;

  private MockedStatic<EnvironmentContext>  environmentContextStatic;

  private MockedStatic<Utils>               utilsStatic;

  private MockedStatic<RestUtils>           REST_UTILS;

  private MockedStatic<EntityBuilder>       ENTITY_BUILDER;

  private MockedStatic<ExoContainerContext> containerContextStatic;

  @Override
  @Before
  public void setUp() throws Exception {
    super.setUp();
    conversationStateStatic = mockStatic(ConversationState.class);
    environmentContextStatic = mockStatic(EnvironmentContext.class);
    utilsStatic = mockStatic(Utils.class);
    utilsStatic.when(() -> Utils.isReadableLang(any())).thenCallRealMethod();
    REST_UTILS = mockStatic(RestUtils.class);
    ENTITY_BUILDER = mockStatic(EntityBuilder.class);
    containerContextStatic = mockStatic(ExoContainerContext.class);

    this.resourceBundleService = mock(ResourceBundleService.class);
    ResourceBundle resourceBundle = mock(ResourceBundle.class);
    when(resourceBundle.getString(anyString())).thenReturn("Notes" + System.currentTimeMillis());
    when(resourceBundleService.getResourceBundle(anyString(), any())).thenReturn(resourceBundle);

    this.notesRestService = new NotesRestService(noteService,
                                                 noteBookService,
                                                 uploadService,
            identityManager,
                                                 resourceBundleService,
                                                 notesExportService);

    ConversationState currentConversationState = mock(ConversationState.class);
    conversationStateStatic.when(() -> ConversationState.getCurrent()).thenReturn(currentConversationState);
    conversationStateStatic.when(() -> ConversationState.getCurrent().getIdentity()).thenReturn(identity);

    EnvironmentContext environmentContext = mock(EnvironmentContext.class);
    environmentContextStatic.when(() -> EnvironmentContext.getCurrent()).thenReturn(environmentContext);

    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getLocale()).thenReturn(new Locale("en"));
    when(environmentContext.get(HttpServletRequest.class)).thenReturn(request);

    ExoContainer exoContainer = mock(ExoContainer.class);
    containerContextStatic.when(() -> ExoContainerContext.getCurrentContainer()).thenReturn(exoContainer);
    when(exoContainer.getComponentInstanceOfType(WikiService.class)).thenReturn(noteBookService);
    when(exoContainer.getComponentInstanceOfType(NoteService.class)).thenReturn(noteService);
    when(exoContainer.getComponentInstanceOfType(SpaceService.class)).thenReturn(spaceService);
    when(exoContainer.getComponentInstanceOfType(OrganizationService.class)).thenReturn(organizationService);
    when(exoContainer.getComponentInstanceOfType(ResourceBundleService.class)).thenReturn(resourceBundleService);
  }

  @Override
  @After
  public void tearDown() throws Exception {
    conversationStateStatic.close();
    environmentContextStatic.close();
    utilsStatic.close();
    REST_UTILS.close();
    ENTITY_BUILDER.close();
    containerContextStatic.close();
    super.tearDown();
  }
  
  @Test
  public void testGetNote() throws WikiException, IllegalAccessException {
    Page homePage = new Page("home");
    homePage.setWikiOwner("user");
    homePage.setWikiType("WIKIHOME");
    homePage.setOwner("user");
    homePage.setId("1");
    homePage.setParentPageId("0");
    homePage.setHasChild(true);
    Wiki noteBook = new Wiki();
    noteBook.setOwner("user");
    noteBook.setType("WIKI");
    noteBook.setId("0");
    noteBook.setWikiHome(homePage);
    when(noteBookService.getWikiByTypeAndOwner("group", "/spaces/test")).thenReturn(noteBook);
    Page page = new Page();
    page.setId("1");
    page.setName("note1");
    page.setActivityId("1");
    page.setLang("en");
    page.setUrl("/space/test/notes/1");
    page.setContent("<h3>test</h3>");
    when(noteService.getNoteOfNoteBookByName("group", "/spaces/test", "1", identity, "source")).thenReturn(page);
    List<BreadcrumbData> breadcrumb = new ArrayList<>();
    breadcrumb.add(new BreadcrumbData("1", "test", "note", "user"));
    when(noteService.getNoteByIdAndLang(1L, identity, "source", "en")).thenReturn(page);

    when(noteService.getBreadCrumb("group", "/spaces/test", "1", "en", identity, false)).thenReturn(breadcrumb);
    Response response = notesRestService.getNote("group", "/spaces/test", "1", "source", "en");
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    Page fetchedNote = (Page) response.getEntity();
    assertEquals(page.getName(), fetchedNote.getName());

    doThrow(new IllegalAccessException("Fake Exception")).when(noteService).getNoteByIdAndLang(1L, identity, "source", "en");
    Response response1 = notesRestService.getNote("group", "/spaces/test", "1", "source", "en");
    assertEquals(Response.Status.UNAUTHORIZED.getStatusCode(), response1.getStatus());

    doThrow(new IllegalStateException("Fake Exception")).when(noteService).getNoteByIdAndLang(1L, identity, "source", "en");
    Response response2 = notesRestService.getNote("group", "/spaces/test", "1", "source", "en");
    assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response2.getStatus());
  }

  @Test
  public void testGetNoteById() throws WikiException, IllegalAccessException {
    Page page = new Page();
    List<Page> children = new ArrayList<>();
    children.add(new Page("child1"));
    List<BreadcrumbData> breadcrumb = new ArrayList<>();
    breadcrumb.add(new BreadcrumbData("1", "test", "note", "user"));
    page.setDeleted(true);
    when(noteService.getNoteByIdAndLang(1L, identity, "source", null)).thenReturn(null);
    Response response = notesRestService.getNoteById("1", "note", "user", true, "source", "en", false);
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response.getStatus());
    when(noteService.getNoteByIdAndLang(1L, identity, "source", "en")).thenReturn(page);
    Response response1 = notesRestService.getNoteById("1", "note", "user", true, "source", "en", false);
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response1.getStatus());
    page.setDeleted(false);
    page.setWikiType("type");
    Response response2 = notesRestService.getNoteById("1", "note", "user", true, "source", "en", false);
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response2.getStatus());
    page.setWikiType("note");
    page.setWikiOwner("owner");
    Response response3 = notesRestService.getNoteById("1", "note", "user", true, "source", "en", false);
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response3.getStatus());

    page.setWikiOwner("user");
    page.setContent("any wiki-children-pages ck-widget any");
    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getChildrenNoteOf(page, false, true)).thenReturn(children);

    when(noteService.getBreadCrumb("note", "user", "1", false)).thenReturn(breadcrumb);
    when(noteService.updateNote(page)).thenReturn(page);
    Response response4 = notesRestService.getNoteById("1", "note", "user", true, "source", "en", false);
    assertEquals(Response.Status.OK.getStatusCode(), response4.getStatus());

    doThrow(new IllegalAccessException("Fake Exception")).when(noteService).getNoteByIdAndLang(1L, identity, "source", "en");
    Response response5 = notesRestService.getNoteById("1", "note", "user", true, "source", "en", false);
    assertEquals(Response.Status.UNAUTHORIZED.getStatusCode(), response5.getStatus());

    doThrow(new IllegalStateException("Fake Exception")).when(noteService).getNoteByIdAndLang(1L, identity, "source", "en");
    Response response6 = notesRestService.getNoteById("1", "note", "user", true, "source", "en", false);
    assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response6.getStatus());
  }
  
  @Test
  public void testGetNoteByIdReturnsSanitizedContent() throws Exception {
    when(noteService.getNoteByIdAndLang(1L, identity, "source", "en")).thenReturn(newReadableNote());

    Response response = notesRestService.getNoteById("1", "note", "user", false, "source", "en", false);

    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    assertEquals("<p>Body</p>", ((Page) response.getEntity()).getContent());
  }

  @Test
  public void testGetNoteByIdReturnsEscapedContentWhenSanitizingFails() throws Exception {
    when(noteService.getNoteByIdAndLang(1L, identity, "source", "en")).thenReturn(newReadableNote());

    try (MockedStatic<HTMLSanitizer> sanitizer = mockStatic(HTMLSanitizer.class)) {
      sanitizer.when(() -> HTMLSanitizer.sanitize(anyString())).thenThrow(new IllegalStateException("sanitizer failure"));

      Response response = notesRestService.getNoteById("1", "note", "user", false, "source", "en", false);

      assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
      assertEquals(HTMLEntityEncoder.getInstance().encodeHTML("<p>Body</p>"), ((Page) response.getEntity()).getContent());
    }
  }

  @Test
  public void testNoteEndpointsAnswerBadRequestToAnUnreadableLang() throws Exception {
    PageEntity note = new PageEntity();
    note.setWikiType("group");
    note.setWikiOwner("/spaces/test");
    note.setLang("x");
    DraftPageEntity draft = new DraftPageEntity();
    draft.setWikiType("group");
    draft.setWikiOwner("/spaces/test");
    draft.setLang("x");
    Page version = new Page("note");
    version.setLang("x");

    List<Response> responses = List.of(notesRestService.getNote("group", "/spaces/test", "1", "source", "x"),
                                       notesRestService.getNoteById("1", "note", "user", false, "source", "x", false),
                                       notesRestService.getDraftNoteById(1L, "x"),
                                       notesRestService.getLatestDraftOfPage("1", "x"),
                                       notesRestService.getNoteVersions("1", "x"),
                                       notesRestService.createNote(note),
                                       notesRestService.saveDraft(draft),
                                       notesRestService.updateNote("group", "/spaces/test", "1", note),
                                       notesRestService.updateNoteById("1", note),
                                       notesRestService.RestoreNoteVersion("1", version));

    responses.forEach(response -> {
      assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
      assertEquals(Utils.UNREADABLE_LANG_BODY, response.getEntity());
      assertEquals(MediaType.APPLICATION_JSON, String.valueOf(response.getMetadata().getFirst(HttpHeaders.CONTENT_TYPE)));
    });
    verifyNoInteractions(noteService, noteBookService);
  }

  private Page newReadableNote() {
    Page page = new Page("note");
    page.setId("1");
    page.setWikiType("note");
    page.setWikiOwner("user");
    page.setContent("<p>Body</p>");
    return page;
  }

  // a note that never carried a summary nor a featured image has null properties
  @Test
  public void testUpdateNoteByIdAddsPropertiesToNoteWithoutProperties() throws Exception {
    Page storedNote = new Page("Note", "Note");
    storedNote.setId("1");
    storedNote.setWikiType("group");
    storedNote.setWikiOwner("/spaces/team");
    storedNote.setContent("<p>content</p>");
    storedNote.setCanManage(true);
    storedNote.setProperties(null);

    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteById("1", identity)).thenReturn(storedNote);
    when(noteService.updateNote(any(Page.class), any(PageUpdateType.class), any(org.exoplatform.services.security.Identity.class)))
                                                                                                                                  .thenReturn(storedNote);

    PageEntity updateRequest = new PageEntity();
    updateRequest.setId("1");
    updateRequest.setName("Note");
    updateRequest.setTitle("Note");
    updateRequest.setContent("<p>content</p>");
    updateRequest.setWikiType("group");
    updateRequest.setWikiOwner("/spaces/team");
    PagePropertiesEntity properties = new PagePropertiesEntity();
    properties.setNoteId(1L);
    properties.setSummary("a brand new summary");
    properties.setFeaturedImage(new FeaturedImageEntity(null, null, null, null, null, false));
    updateRequest.setProperties(properties);

    Response response = notesRestService.updateNoteById("1", updateRequest);

    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    verify(noteService).updateNote(storedNote, PageUpdateType.EDIT_PAGE_PROPERTIES, identity);
    assertEquals("a brand new summary", storedNote.getProperties().getSummary());
  }

  // comparing against the original version's properties answers "unchanged" whenever the
  // translation happens to agree with it
  @Test
  public void testUpdateNoteByIdComparesPropertiesOfTheTargetedLanguage() throws Exception {
    Page storedNote = new Page("Note", "Note");
    storedNote.setId("1");
    storedNote.setWikiType("group");
    storedNote.setWikiOwner("/spaces/team");
    storedNote.setContent("<p>content</p>");
    storedNote.setCanManage(true);
    NotePageProperties originalProperties = new NotePageProperties();
    originalProperties.setNoteId(1L);
    originalProperties.setSummary("shared summary");
    originalProperties.setFeaturedImage(new NoteFeaturedImage(0L, null, null, null, 0L, false));
    storedNote.setProperties(originalProperties);

    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteById("1", identity)).thenReturn(storedNote);
    // a version exists for "fr" but has no metadata item, so its properties are null
    when(noteService.getPublishedVersionByPageIdAndLang(1L, "fr")).thenReturn(new PageVersion());
    when(noteService.updateNote(any(Page.class), any(PageUpdateType.class), any(org.exoplatform.services.security.Identity.class)))
                                                                                                                                  .thenReturn(storedNote);

    PageEntity updateRequest = new PageEntity();
    updateRequest.setId("1");
    updateRequest.setName("Note");
    updateRequest.setTitle("Note");
    updateRequest.setContent("<p>content</p>");
    updateRequest.setWikiType("group");
    updateRequest.setWikiOwner("/spaces/team");
    updateRequest.setLang("fr");
    PagePropertiesEntity properties = new PagePropertiesEntity();
    properties.setNoteId(1L);
    properties.setSummary("shared summary"); // the one the original already carries
    properties.setFeaturedImage(new FeaturedImageEntity(null, null, null, null, null, false));
    updateRequest.setProperties(properties);

    Response response = notesRestService.updateNoteById("1", updateRequest);

    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    verify(noteService).updateNote(storedNote, PageUpdateType.EDIT_PAGE_PROPERTIES, identity);
    assertEquals("fr", storedNote.getLang());
    assertEquals("shared summary", storedNote.getProperties().getSummary());
  }

  @Test
  public void testSaveNoteMetadataDoesNotTouchTheNoteItself() throws Exception {
    when(noteService.saveNoteMetadata(any(NotePageProperties.class), eq("fr"), eq(identity))).thenReturn(new NotePageProperties());

    PagePropertiesEntity properties = new PagePropertiesEntity();
    properties.setNoteId(1L);
    properties.setSummary("a brand new summary");

    Response response = notesRestService.saveNoteMetadata(properties, "fr");

    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    // pins the language the round 1 fix was for: the note's own translation, not the default
    verify(noteService).saveNoteMetadata(any(NotePageProperties.class), eq("fr"), eq(identity));
    verify(noteService, never()).updateNote(any(Page.class), any(PageUpdateType.class), any(org.exoplatform.services.security.Identity.class));
    verify(noteService, never()).createVersionOfNote(any(Page.class), anyString(), anyBoolean());
    verify(noteService, never()).removeDraftOfNote(any(WikiPageParams.class), any());
  }

  // The ACL decision itself now lives in NoteService.saveNoteMetadata(..., Identity) (EXO-90344
  // round 2); this pins only the REST exception-to-status mapping, per backend-spring.md §5.
  @Test
  public void testSaveNoteMetadataIsForbiddenWithoutManagePermission() throws Exception {
    when(noteService.saveNoteMetadata(any(NotePageProperties.class), any(), eq(identity)))
                                                                                          .thenThrow(new IllegalAccessException("User does not have edit permissions on the note."));

    PagePropertiesEntity properties = new PagePropertiesEntity();
    properties.setNoteId(1L);
    properties.setSummary("a brand new summary");

    Response response = notesRestService.saveNoteMetadata(properties, null);

    assertEquals(Response.Status.FORBIDDEN.getStatusCode(), response.getStatus());
  }

  @Test
  public void testSaveNoteMetadataReturnsNotFoundForAMissingNote() throws Exception {
    when(noteService.saveNoteMetadata(any(NotePageProperties.class), any(), eq(identity)))
                                                                                          .thenThrow(new ObjectNotFoundException("note not found"));

    PagePropertiesEntity properties = new PagePropertiesEntity();
    properties.setNoteId(1L);
    properties.setSummary("a brand new summary");

    Response response = notesRestService.saveNoteMetadata(properties, null);

    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response.getStatus());
  }

  @Test
  public void testSaveDraftOfAnExistingNoteRequiresEditPermission() throws Exception {
    when(identity.getUserId()).thenReturn("john");
    when(noteBookService.getWikiByTypeAndOwner("group", "/spaces/test")).thenReturn(new Wiki("group", "/spaces/test"));
    DraftPageEntity draft = new DraftPageEntity();
    draft.setWikiType("group");
    draft.setWikiOwner("/spaces/test");
    draft.setLang("en");
    draft.setContent("draft content");

    draft.setTargetPageId("1");
    when(noteService.getNoteById("1", identity)).thenThrow(new IllegalAccessException("User does not have view the note."));
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notesRestService.saveDraft(draft).getStatus());

    Page readOnlyNote = new Page("readOnly");
    readOnlyNote.setId("2");
    readOnlyNote.setCanView(true);
    readOnlyNote.setCanManage(false);
    when(noteService.getNoteById("2", identity)).thenReturn(readOnlyNote);
    draft.setTargetPageId("2");
    assertEquals(Response.Status.FORBIDDEN.getStatusCode(), notesRestService.saveDraft(draft).getStatus());
    verify(noteService, never()).getLatestDraftPageByTargetPageAndLang(any(), any());
    verify(noteService, never()).updateDraftForExistPage(any(), any(), any(), anyLong(), any());
    verify(noteService, never()).createDraftForExistPage(any(), any(), any(), anyLong(), any());

    Page editableNote = new Page("editable");
    editableNote.setId("3");
    editableNote.setCanView(true);
    editableNote.setCanManage(true);
    when(noteService.getNoteById("3", identity)).thenReturn(editableNote);
    draft.setTargetPageId("3");
    DraftPage createdDraft = new DraftPage();
    createdDraft.setContent("draft content");
    when(noteService.createDraftForExistPage(any(), eq(editableNote), any(), anyLong(), eq("john"))).thenReturn(createdDraft);
    assertEquals(Response.Status.OK.getStatusCode(), notesRestService.saveDraft(draft).getStatus());
    verify(noteService).createDraftForExistPage(any(), eq(editableNote), any(), anyLong(), eq("john"));

    DraftPage existingDraft = new DraftPage();
    existingDraft.setId("7");
    when(noteService.getLatestDraftPageByTargetPageAndLang(3L, "en")).thenReturn(existingDraft);
    DraftPage updatedDraft = new DraftPage();
    updatedDraft.setContent("draft content");
    when(noteService.updateDraftForExistPage(argThat(savedDraft -> "7".equals(savedDraft.getId())),
                                             eq(editableNote),
                                             any(),
                                             anyLong(),
                                             eq("john"))).thenReturn(updatedDraft);
    assertEquals(Response.Status.OK.getStatusCode(), notesRestService.saveDraft(draft).getStatus());
  }

  @Test
  public void testSaveDraftUnderAHiddenParentNoteIsNotFound() throws Exception {
    when(identity.getUserId()).thenReturn("john");
    DraftPageEntity draft = new DraftPageEntity();
    draft.setLang("en");
    draft.setContent("draft content");
    draft.setParentPageId("9");
    when(noteService.getNoteById("9", identity)).thenThrow(new IllegalAccessException("User cannot view the parent note."));

    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notesRestService.saveDraft(draft).getStatus());
    verify(noteService, never()).createDraftForNewPage(any(), anyLong(), anyLong());
  }

  @Test
  public void testGetLatestDraftOfPageRequiresEditPermission() throws Exception {
    when(noteService.getNoteById("1", identity)).thenThrow(new IllegalAccessException("User does not have view the note."));
    Response notFound = notesRestService.getLatestDraftOfPage("1", "en");
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notFound.getStatus());
    assertTrue(String.valueOf(notFound.getMetadata().getFirst("Cache-Control")).contains("no-store"));
    assertEquals("a missing note answers as a hidden one",
                 Response.Status.NOT_FOUND.getStatusCode(),
                 notesRestService.getLatestDraftOfPage("404", "en").getStatus());

    Page readOnlyNote = new Page("readOnly");
    readOnlyNote.setId("2");
    readOnlyNote.setCanView(true);
    readOnlyNote.setCanManage(false);
    when(noteService.getNoteById("2", identity)).thenReturn(readOnlyNote);
    Response forbidden = notesRestService.getLatestDraftOfPage("2", "en");
    assertEquals(Response.Status.FORBIDDEN.getStatusCode(), forbidden.getStatus());
    assertTrue(String.valueOf(forbidden.getMetadata().getFirst("Cache-Control")).contains("no-store"));
    verify(noteService, never()).getLatestDraftPageByTargetPageAndLang(any(), any());

    Page editableNote = new Page("editable");
    editableNote.setId("3");
    editableNote.setCanView(true);
    editableNote.setCanManage(true);
    when(noteService.getNoteById("3", identity)).thenReturn(editableNote);
    DraftPage draft = new DraftPage();
    draft.setContent("draft content");
    when(noteService.getLatestDraftPageByTargetPageAndLang(3L, "en")).thenReturn(draft);
    Response response = notesRestService.getLatestDraftOfPage("3", "en");
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    assertEquals(draft, response.getEntity());
    assertTrue(String.valueOf(response.getMetadata().getFirst("Cache-Control")).contains("no-store"));
  }

  @Test
  public void testGetNoteByIdOfNotebookStoredWithUpperCaseType() throws Exception {
    Page page = new Page();
    page.setWikiType("GROUP");
    page.setWikiOwner("/spaces/test");
    page.setContent("content");
    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteByIdAndLang(1L, identity, "source", "en")).thenReturn(page);

    Response response = notesRestService.getNoteById("1", "group", "/spaces/test", false, "source", "en", false);
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());

    Response otherTypeResponse = notesRestService.getNoteById("1", "user", "/spaces/test", false, "source", "en", false);
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), otherTypeResponse.getStatus());
  }

  @Test
  public void testGetNoteTreeDataOfNotebookStoredWithUpperCaseType() throws Exception {
    Page homePage = new Page("home");
    homePage.setWikiOwner("/spaces/test");
    homePage.setWikiType("GROUP");
    homePage.setOwner("user");
    homePage.setId("1");
    homePage.setParentPageId("0");
    homePage.setHasChild(true);
    Wiki noteBook = new Wiki();
    noteBook.setOwner("/spaces/test");
    noteBook.setType("GROUP");
    noteBook.setId("0");
    noteBook.setWikiHome(homePage);
    Page child = new Page("child");
    child.setTitle("child");
    child.setId("10");
    child.setParentPageId("1");
    child.setWikiType("GROUP");
    child.setWikiOwner("/spaces/test");
    WikiPageParams pageParams = new WikiPageParams("GROUP", "/spaces/test", "home");
    @SuppressWarnings("unchecked")
    Deque<Object> paramsDeque = mock(Deque.class);
    when(paramsDeque.pop()).thenReturn(pageParams);
    when(identity.getUserId()).thenReturn("1");
    GroupHandler groupHandler = mock(GroupHandler.class);
    when(groupHandler.findGroupById("/spaces/test")).thenReturn(mock(Group.class));
    when(organizationService.getGroupHandler()).thenReturn(groupHandler);
    when(noteService.getNoteOfNoteBookByName("GROUP", "/spaces/test", "home", identity)).thenReturn(homePage);
    when(noteBookService.getWikiByTypeAndOwner("GROUP", "/spaces/test")).thenReturn(noteBook);
    when(noteService.hasChildren(Long.parseLong(homePage.getId()))).thenReturn(true);
    when(noteService.getChildrenNoteOf(homePage, false, false)).thenReturn(new ArrayList<>(List.of(child)));
    utilsStatic.when(() -> Utils.getStackParams(homePage)).thenReturn(paramsDeque);
    utilsStatic.when(() -> Utils.validateWikiOwner(homePage.getWikiType(), homePage.getWikiOwner())).thenCallRealMethod();
    utilsStatic.when(() -> Utils.getObjectFromParams(pageParams)).thenReturn(homePage);
    utilsStatic.when(() -> Utils.isDescendantPage(homePage, child)).thenReturn(true);
    when(spaceService.getSpaceByGroupId(anyString())).thenReturn(mock(Space.class));

    Response response = notesRestService.getNoteTreeData("all", "notes", "GROUP/spaces/test/home");

    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    JsonNodeData root = (JsonNodeData) ((BeanToJsons<?>) response.getEntity()).getJsonList().getFirst();
    assertEquals(1, root.getChildren().size());
    verify(noteService).getNoteOfNoteBookByName("GROUP", "/spaces/test", "home", identity);
  }

  @Test
  public void testGetNoteTreeDataOfMissingNote() throws Exception {
    GroupHandler groupHandler = mock(GroupHandler.class);
    when(groupHandler.findGroupById("/spaces/test")).thenReturn(mock(Group.class));
    when(organizationService.getGroupHandler()).thenReturn(groupHandler);
    when(noteService.getNoteOfNoteBookByName("group", "/spaces/test", "missing", identity))
                                                                                         .thenThrow(new EntityNotFoundException("page not found"));

    Response response = notesRestService.getNoteTreeData("all", "notes", "group/spaces/test/missing");

    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response.getStatus());
  }

  @Test
  public void testGetFullTreeData() throws Exception {
    Page homePage = new Page("home");
    homePage.setWikiOwner("user");
    homePage.setWikiType("WIKIHOME");
    homePage.setOwner("user");
    homePage.setId("1");
    homePage.setParentPageId("0");
    homePage.setHasChild(true);
    Wiki noteBook = new Wiki();
    noteBook.setOwner("user");
    noteBook.setType("WIKI");
    noteBook.setId("0");
    noteBook.setWikiHome(homePage);
    Page page = new Page("testPage");
    page.setName("testPage");
    page.setTitle("testPage");
    page.setId("10");
    page.setParentPageId("1");
    page.setWikiType("PAGE");
    Page page1 = new Page("testPage 1");
    page1.setName("testPage 1");
    page1.setTitle("testPage 1");
    page1.setId("11");
    page1.setParentPageId("1");
    page1.setWikiType("PAGE");
    Page page2 = new Page("testPage 2");
    page2.setName("testPage 22");
    page2.setTitle("testPage 22");
    page2.setId("12");
    page2.setParentPageId("1");
    page2.setWikiType("PAGE");
    Page page10 = new Page("testPage 10");
    page10.setName("testPage 10");
    page10.setTitle("testPage 10");
    page10.setId("13");
    page10.setParentPageId("1");
    page10.setWikiType("PAGE");
    Page page12 = new Page("testPage 12");
    page12.setName("testPage 2");
    page12.setTitle("testPage 2");
    page12.setId("14");
    page12.setParentPageId("1");
    page12.setWikiType("PAGE");
    Page draftPage = new DraftPage();
    draftPage.setId("3");
    draftPage.setName("testPageDraft");
    page.setWikiType("PAGE");
    draftPage.setParentPageId("1");
    draftPage.setDraftPage(true);
    draftPage.setWikiType("PAGE");
    WikiPageParams pageParams = new WikiPageParams();
    pageParams.setPageName("home");
    pageParams.setOwner("/spaces/test");
    pageParams.setType("group");
    List<Page> childrenWithDraft = new ArrayList<>(List.of(page, draftPage, page10, page12, page2, page1));
    List<Page> childrenWithoutDrafts = new ArrayList<>(List.of(page12, page10, page1, page, page2)); // return
                                                                                                     // an
                                                                                                     // unordered
                                                                                                     // list
    @SuppressWarnings("unchecked")
    Deque<Object> paramsDeque = mock(Deque.class);
    when(identity.getUserId()).thenReturn("1");
    GroupHandler groupHandler = mock(GroupHandler.class);
    Group group = mock(Group.class);
    when(groupHandler.findGroupById(anyString())).thenReturn(null, group, null, group, null, group, null, group);
    when (organizationService.getGroupHandler()).thenReturn(groupHandler);
    utilsStatic.when(() -> Utils.getStackParams(homePage)).thenReturn(paramsDeque);
    when(paramsDeque.pop()).thenReturn(pageParams);
    when(noteService.getNoteOfNoteBookByName(pageParams.getType(),
                                             pageParams.getOwner(),
                                             pageParams.getPageName(),
                                             identity)).thenReturn(null);
    when(noteService.getNoteOfNoteBookByName(pageParams.getType(),
                                             pageParams.getOwner(),
                                             NoteConstants.NOTE_HOME_NAME)).thenReturn(homePage);

    when(noteBookService.getWikiByTypeAndOwner(pageParams.getType(), pageParams.getOwner())).thenReturn(noteBook);
    when(noteBookService.getWikiByTypeAndOwner(homePage.getWikiType(), homePage.getWikiOwner())).thenReturn(noteBook);
    when(noteService.hasChildren(Long.parseLong(homePage.getId()))).thenReturn(true);
    when(noteService.getChildrenNoteOf(homePage, true, false)).thenReturn(childrenWithDraft);
    when(noteService.getChildrenNoteOf(homePage, false, false)).thenReturn(childrenWithoutDrafts);

    utilsStatic.when(() -> Utils.validateWikiOwner(homePage.getWikiType(), homePage.getWikiOwner())).thenCallRealMethod();
    utilsStatic.when(() -> Utils.getObjectFromParams(pageParams)).thenReturn(homePage);
    utilsStatic.when(() -> Utils.isDescendantPage(homePage, page)).thenReturn(true);
    utilsStatic.when(() -> Utils.isDescendantPage(homePage, page1)).thenReturn(true);
    utilsStatic.when(() -> Utils.isDescendantPage(homePage, page2)).thenReturn(true);
    utilsStatic.when(() -> Utils.isDescendantPage(homePage, page10)).thenReturn(true);
    utilsStatic.when(() -> Utils.isDescendantPage(homePage, page12)).thenReturn(true);
    utilsStatic.when(() -> Utils.isDescendantPage(homePage, draftPage)).thenReturn(true);
    when(spaceService.getSpaceByGroupId(anyString())).thenReturn(mock(Space.class));
    Response response = notesRestService.getNoteTreeData("all","drafts", "group/spaces/test/home");
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());

    Response response3 = notesRestService.getNoteTreeData("all", "notes", "group/spaces/test/home");
    assertEquals(Response.Status.OK.getStatusCode(), response3.getStatus());
    assertEquals(5, ((JsonNodeData)((BeanToJsons) response3.getEntity()).getJsonList().getFirst()).getChildren().size());
    JsonNodeData jsonNodeData = ((JsonNodeData)((BeanToJsons) response3.getEntity()).getJsonList().getFirst());
    assertEquals(5, jsonNodeData.getChildren().size());

    doThrow(new IllegalAccessException()).when(noteService)
                                         .getNoteOfNoteBookByName(pageParams.getType(),
                                                                  pageParams.getOwner(),
                                                                  pageParams.getPageName(),
                                                                  identity);
    Response response1 = notesRestService.getNoteTreeData("all","drafts", "group/spaces/test/home");
    assertEquals(Response.Status.UNAUTHORIZED.getStatusCode(), response1.getStatus());

    doThrow(new RuntimeException()).when(noteService)
                                   .getNoteOfNoteBookByName(pageParams.getType(),
                                                            pageParams.getOwner(),
                                                            pageParams.getPageName(),
                                                            identity);
    Response response2 = notesRestService.getNoteTreeData("all","drafts", "group/spaces/test/home");
    assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response2.getStatus());
  }

  @Test
  public void testGetDraftsTreeShowsDraftUnderNoteWithoutPublishedChildren() throws Exception {
    Page homePage = new Page("home");
    homePage.setWikiOwner("user");
    homePage.setWikiType("WIKIHOME");
    homePage.setOwner("user");
    homePage.setId("1");
    homePage.setParentPageId("0");
    homePage.setHasChild(true);
    Wiki noteBook = new Wiki();
    noteBook.setOwner("user");
    noteBook.setType("WIKI");
    noteBook.setId("0");
    noteBook.setWikiHome(homePage);
    Page parentNote = new Page("note1");
    parentNote.setName("note1");
    parentNote.setTitle("note1");
    parentNote.setId("10");
    parentNote.setParentPageId("1");
    parentNote.setWikiType("PAGE");
    DraftPage childDraft = new DraftPage();
    childDraft.setId("3");
    childDraft.setName("note2");
    childDraft.setTitle("note2");
    childDraft.setParentPageId("10");
    childDraft.setDraftPage(true);
    childDraft.setWikiType("PAGE");
    WikiPageParams pageParams = new WikiPageParams();
    pageParams.setPageName("home");
    pageParams.setOwner("/spaces/test");
    pageParams.setType("group");
    @SuppressWarnings("unchecked")
    Deque<Object> paramsDeque = mock(Deque.class);
    when(identity.getUserId()).thenReturn("1");
    GroupHandler groupHandler = mock(GroupHandler.class);
    Group group = mock(Group.class);
    when(groupHandler.findGroupById(anyString())).thenAnswer(invocation -> "/spaces/test".equals(invocation.getArgument(0)) ? group
                                                                                                                          : null);
    when(organizationService.getGroupHandler()).thenReturn(groupHandler);
    utilsStatic.when(() -> Utils.getStackParams(homePage)).thenReturn(paramsDeque);
    when(paramsDeque.pop()).thenReturn(pageParams);
    when(noteService.getNoteOfNoteBookByName(pageParams.getType(),
                                             pageParams.getOwner(),
                                             pageParams.getPageName(),
                                             identity)).thenReturn(homePage);
    when(noteBookService.getWikiByTypeAndOwner(pageParams.getType(), pageParams.getOwner())).thenReturn(noteBook);
    when(noteBookService.getWikiByTypeAndOwner(homePage.getWikiType(), homePage.getWikiOwner())).thenReturn(noteBook);
    when(noteService.hasChildren(Long.parseLong(homePage.getId()))).thenReturn(true);
    // note1 has no published child: its only child is the draft of note2
    when(noteService.hasChildren(Long.parseLong(parentNote.getId()))).thenReturn(false);
    when(noteService.getDraftsOfWiki(pageParams.getOwner(), pageParams.getType(), pageParams.getPageName()))
                                                                                                          .thenReturn(List.of(childDraft));
    when(noteService.getNoteById(parentNote.getId())).thenReturn(parentNote);
    utilsStatic.when(() -> Utils.validateWikiOwner(homePage.getWikiType(), homePage.getWikiOwner())).thenCallRealMethod();
    utilsStatic.when(() -> Utils.getObjectFromParams(pageParams)).thenReturn(homePage);
    when(spaceService.getSpaceByGroupId(anyString())).thenReturn(mock(Space.class));

    Response response = notesRestService.getNoteTreeData("all", "drafts", "group/spaces/test/home");

    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    JsonNodeData rootNode = (JsonNodeData) ((BeanToJsons) response.getEntity()).getJsonList().getFirst();
    JsonNodeData parentNode = rootNode.getChildren()
                                      .stream()
                                      .filter(node -> parentNote.getId().equals(node.getNoteId()))
                                      .findFirst()
                                      .orElseThrow();
    assertTrue(parentNode.isHasChild());
    assertEquals(1, parentNode.getChildren().size());
    assertEquals(childDraft.getId(), parentNode.getChildren().getFirst().getNoteId());
  }

  @Test
  public void testMoveNoteAnswersTheDescendantCodeAnd403() throws Exception {
    Page note = new Page("moved", "moved");
    note.setWikiType("group");
    note.setWikiOwner("/spaces/a");
    Page destination = new Page("destination", "destination");
    destination.setWikiType("group");
    destination.setWikiOwner("/spaces/a");
    when(noteService.getNoteById("1", identity)).thenReturn(note);
    when(noteService.getNoteById("2")).thenReturn(destination);

    when(noteService.moveNote(any(WikiPageParams.class), any(WikiPageParams.class), eq(identity)))
                                                                                                  .thenThrow(new IllegalArgumentException("notes.move.destination.isDescendant"));
    Response response = notesRestService.moveNote("1", "2");
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    assertEquals("notes.move.destination.isDescendant", response.getEntity());

    when(noteService.moveNote(any(WikiPageParams.class), any(WikiPageParams.class), eq(identity)))
                                                                                                  .thenThrow(new NumberFormatException("For input string: \"<script>\""));
    response = notesRestService.moveNote("1", "2");
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    assertNull("another refusal's message may echo the request", response.getEntity());

    when(noteService.moveNote(any(WikiPageParams.class), any(WikiPageParams.class), eq(identity)))
                                                                                                  .thenThrow(new IllegalAccessException());
    response = notesRestService.moveNote("1", "2");
    assertEquals(Response.Status.FORBIDDEN.getStatusCode(), response.getStatus());
  }

  @Test
  public void testReorderNotesAnswersRefusals() throws Exception {
    NoteReorder request = new NoteReorder();
    request.setPageId("1");

    doThrow(new IllegalAccessException()).when(noteService).updateNotesPosition(eq(request), any());
    assertEquals(Response.Status.FORBIDDEN.getStatusCode(), notesRestService.reorderNotes(request).getStatus());

    doThrow(new IllegalArgumentException("notes.move.destination.isDescendant")).when(noteService)
                                                                                .updateNotesPosition(eq(request), any());
    Response response = notesRestService.reorderNotes(request);
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    assertEquals("notes.move.destination.isDescendant", response.getEntity());
  }

  @Test
  public void testGetPageAvailableTranslationLanguages() throws Exception {
    List<String> langs = new ArrayList<>();
    langs.add("ar");
    langs.add("en");
    Response response = notesRestService.getPageAvailableTranslationLanguages(null, false);
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    assertTrue(((CacheControl) response.getMetadata().getFirst("Cache-Control")).isNoStore());
    when(identity.getUserId()).thenReturn("1");
    when(noteService.getPageAvailableTranslationLanguages(1L, identity, false)).thenReturn(langs);
    response = notesRestService.getPageAvailableTranslationLanguages(1L, false);
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    assertEquals(langs, response.getEntity());
    assertTrue(((CacheControl) response.getMetadata().getFirst("Cache-Control")).isNoStore());
    doThrow(new WikiException()).when(noteService).getPageAvailableTranslationLanguages(2L, identity, false);
    response = notesRestService.getPageAvailableTranslationLanguages(2L, false);
    assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response.getStatus());
    assertTrue(((CacheControl) response.getMetadata().getFirst("Cache-Control")).isNoStore());
  }

  @Test
  public void testGetPageAvailableTranslationLanguagesNotFound() throws Exception {
    when(identity.getUserId()).thenReturn("1");
    when(noteService.getPageAvailableTranslationLanguages(3L, identity, true)).thenThrow(new ObjectNotFoundException("note not found"));

    Response response = notesRestService.getPageAvailableTranslationLanguages(3L, true);

    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response.getStatus());
    assertNull(response.getEntity());
    assertTrue(((CacheControl) response.getMetadata().getFirst("Cache-Control")).isNoStore());
  }

  @Test
  public void testGetPageAvailableTranslationLanguagesPassesDraftsFlag() throws Exception {
    when(identity.getUserId()).thenReturn("1");
    when(noteService.getPageAvailableTranslationLanguages(5L, identity, true)).thenReturn(List.of("en", "fr"));
    when(noteService.getPageAvailableTranslationLanguages(5L, identity, false)).thenReturn(List.of("en"));

    assertEquals(List.of("en", "fr"), notesRestService.getPageAvailableTranslationLanguages(5L, true).getEntity());
    assertEquals(List.of("en"), notesRestService.getPageAvailableTranslationLanguages(5L, false).getEntity());
    assertEquals(List.of("en"), notesRestService.getPageAvailableTranslationLanguages(5L, null).getEntity());
  }

  @Test
  public void testSearchData() throws Exception {
    UriInfo uriInfo = mock(UriInfo.class);
    when(uriInfo.getPath()).thenReturn("uriPath");
    REST_UTILS.when(() -> RestUtils.getLimit(uriInfo)).thenReturn(10);
    when(identity.getUserId()).thenReturn("1");
    SearchResult searchResult = new SearchResult();
    List<SearchResult> results = new ArrayList<>();
    searchResult.setTitle("title");
    searchResult.setCreatedDate(Calendar.getInstance());
    searchResult.setUpdatedDate(Calendar.getInstance());
    searchResult.setWikiType("wikiType");
    searchResult.setWikiOwner("wikiOwner");
    searchResult.setPageName("test");
    searchResult.setLang("en");
    org.exoplatform.social.core.identity.model.Identity socialIdentity =
                                                                       mock(org.exoplatform.social.core.identity.model.Identity.class);
    searchResult.setPoster(socialIdentity);
    results.add(searchResult);
    PageList<SearchResult> pageList = mock(PageList.class);
    when(pageList.getAll()).thenReturn(results);
    when(noteService.search(any())).thenReturn(pageList);
    Page page = new Page();
    page.setId("100");
    page.setActivityId("12");
    page.setLang("en");
    page.setUrl("/space/note/100");
    when(noteService.getNoteOfNoteBookByName(searchResult.getWikiType(),
                                             searchResult.getWikiOwner(),
                                             searchResult.getPageName(),
                                             "en",
                                             identity)).thenReturn(page);
    IdentityEntity identityEntity = mock(IdentityEntity.class);
    ENTITY_BUILDER.when(() -> EntityBuilder.buildEntityIdentity(any(org.exoplatform.social.core.identity.model.Identity.class),
                                                                anyString(),
                                                                anyString()))
                  .thenReturn(identityEntity);

    Response response = notesRestService.searchData(uriInfo, "test", 10, "wikiType", "wikiOwner", true, new ArrayList<>(), null, false, null, null, false);
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
  }

  /**
   * A search asking for field matches passes the session's identity as the
   * viewer, copies the returned line onto its note, and answers
   * {@code no-store, private}; without it, no viewer is passed, no line is
   * copied and the response keeps its {@code no-cache, no-store} control.
   */
  @Test
  public void testSearchDataWithFieldMatches() throws Exception {
    UriInfo uriInfo = mock(UriInfo.class);
    when(uriInfo.getPath()).thenReturn("uriPath");
    when(identity.getUserId()).thenReturn("1");
    SearchFieldMatches line = new SearchFieldMatches("fas fa-list", "Form values",
                                                     List.of(new SearchFieldMatch("Client", "<mark>acme</mark>")), 0, null);
    SearchResult searchResult = new SearchResult();
    searchResult.setTitle("title");
    searchResult.setCreatedDate(Calendar.getInstance());
    searchResult.setUpdatedDate(Calendar.getInstance());
    searchResult.setWikiType("group");
    searchResult.setWikiOwner("spaces/space1");
    searchResult.setPageName("note");
    searchResult.setFieldMatches(line);
    PageList<SearchResult> pageList = mock(PageList.class);
    when(pageList.getAll()).thenReturn(List.of(searchResult));
    ArgumentCaptor<WikiSearchData> searchData = ArgumentCaptor.forClass(WikiSearchData.class);
    when(noteService.search(searchData.capture())).thenReturn(pageList);
    Page page = new Page();
    page.setId("100");
    page.setUrl("/space/note/100");
    when(noteService.getNoteOfNoteBookByName("group", "spaces/space1", "note", null, identity)).thenReturn(page);

    Response response = notesRestService.searchData(uriInfo, "acme", 10, null, null, false, null, null, false, null, null, true);
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    assertTrue(searchData.getValue().isFieldMatches());
    assertSame(identity, searchData.getValue().getViewer());
    BeanToJsons<NoteSearchResult> entity = (BeanToJsons<NoteSearchResult>) response.getEntity();
    assertSame(line, entity.getJsonList().get(0).getFieldMatches());
    CacheControl cacheControl = (CacheControl) response.getMetadata().getFirst(HttpHeaders.CACHE_CONTROL);
    assertTrue(cacheControl.isNoStore());
    assertTrue(cacheControl.isPrivate());

    response = notesRestService.searchData(uriInfo, "acme", 10, null, null, false, null, null, false, null, null, false);
    assertFalse(searchData.getValue().isFieldMatches());
    assertNull(searchData.getValue().getViewer());
    entity = (BeanToJsons<NoteSearchResult>) response.getEntity();
    assertNull(entity.getJsonList().get(0).getFieldMatches());
    cacheControl = (CacheControl) response.getMetadata().getFirst(HttpHeaders.CACHE_CONTROL);
    assertTrue(cacheControl.isNoStore());
    assertFalse(cacheControl.isPrivate());
  }

  @Test
  public void testSearchRenamedNoteBookHomePage() throws Exception {
    UriInfo uriInfo = mock(UriInfo.class);
    when(uriInfo.getPath()).thenReturn("uriPath");
    REST_UTILS.when(() -> RestUtils.getLimit(uriInfo)).thenReturn(10);
    when(identity.getUserId()).thenReturn("1");
    // The note book home page has no owner, thus the search result has no
    // poster, and once renamed its name is no more the default home page name
    SearchResult searchResult = new SearchResult();
    searchResult.setTitle("renamed home");
    searchResult.setCreatedDate(Calendar.getInstance());
    searchResult.setUpdatedDate(Calendar.getInstance());
    searchResult.setWikiType("group");
    searchResult.setWikiOwner("spaces/space1");
    searchResult.setPageName("renamed_home_20260819112324547");
    // A home page kept with its default name has no poster either
    SearchResult defaultNameSearchResult = new SearchResult();
    defaultNameSearchResult.setTitle("Home");
    defaultNameSearchResult.setCreatedDate(Calendar.getInstance());
    defaultNameSearchResult.setUpdatedDate(Calendar.getInstance());
    defaultNameSearchResult.setWikiType("group");
    defaultNameSearchResult.setWikiOwner("spaces/space2");
    defaultNameSearchResult.setPageName(NoteConstants.NOTE_HOME_NAME);
    List<SearchResult> results = new ArrayList<>();
    results.add(searchResult);
    results.add(defaultNameSearchResult);
    PageList<SearchResult> pageList = mock(PageList.class);
    when(pageList.getAll()).thenReturn(results);
    when(noteService.search(any())).thenReturn(pageList);
    Page homePage = new Page();
    homePage.setId("100");
    homePage.setName("renamed_home_20260819112324547");
    homePage.setTitle("renamed home");
    homePage.setUrl("/space/note/100");
    homePage.setWikiType("group");
    homePage.setWikiOwner("/spaces/space1");
    when(noteService.getNoteOfNoteBookByName(searchResult.getWikiType(),
                                             searchResult.getWikiOwner(),
                                             searchResult.getPageName(),
                                             null,
                                             identity)).thenReturn(homePage);
    Page defaultNameHomePage = new Page();
    defaultNameHomePage.setId("200");
    defaultNameHomePage.setName(NoteConstants.NOTE_HOME_NAME);
    defaultNameHomePage.setTitle("Home");
    defaultNameHomePage.setUrl("/space/note/200");
    defaultNameHomePage.setWikiType("user");
    defaultNameHomePage.setWikiOwner("john");
    when(noteService.getNoteOfNoteBookByName(defaultNameSearchResult.getWikiType(),
                                             defaultNameSearchResult.getWikiOwner(),
                                             defaultNameSearchResult.getPageName(),
                                             null,
                                             identity)).thenReturn(defaultNameHomePage);

    Response response = notesRestService.searchData(uriInfo,
                                                    "renamed",
                                                    10,
                                                    "group",
                                                    "spaces/space1",
                                                    false,
                                                    new ArrayList<>(),
                                                    null,
                                                    true,
                                                    null,
                                                    null,
                                                    false);
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    BeanToJsons<NoteSearchResult> entity = (BeanToJsons<NoteSearchResult>) response.getEntity();
    assertEquals(2, entity.getJsonList().size());
    // the null poster branch is the one exercised here, it must not discard the result
    assertNull(entity.getJsonList().get(0).getPoster());
    assertNull(entity.getJsonList().get(1).getPoster());
    assertEquals("100", entity.getJsonList().get(0).getId());
    assertEquals("renamed_home_20260819112324547", entity.getJsonList().get(0).getPageName());
    assertEquals("200", entity.getJsonList().get(1).getId());
    assertEquals(NoteConstants.NOTE_HOME_NAME, entity.getJsonList().get(1).getPageName());
    // the note book coordinates let the search card build a tree path without reading the note
    assertEquals("group", entity.getJsonList().get(0).getNoteBookType());
    assertEquals("/spaces/space1", entity.getJsonList().get(0).getNoteBookOwner());
    assertEquals("user", entity.getJsonList().get(1).getNoteBookType());
    assertEquals("john", entity.getJsonList().get(1).getNoteBookOwner());
  }

  @Test
  public void getFeaturedImageIllustration() throws Exception {
    Request request = mock(Request.class);
    Response response = notesRestService.getFeaturedImageIllustration(request, null, false, null, null,0L, null);
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    REST_UTILS.when(RestUtils::getCurrentUserIdentityId).thenReturn(1L);

    NoteFeaturedImage noteFeaturedImage = new NoteFeaturedImage();
    noteFeaturedImage.setId(123L);
    noteFeaturedImage.setLastUpdated(new Date().getTime());
    noteFeaturedImage.setMimeType("image/png");
    when(noteService.getNoteFeaturedImageInfo(1L, null, false, "150x150", 1L, null)).thenReturn(noteFeaturedImage);
    response = notesRestService.getFeaturedImageIllustration(request, 1L, false, null, "150x150", 12359547L, null);
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());

    when(noteService.getNoteFeaturedImageInfo(1L, null, false, "150x150", 1L, null)).thenThrow(new ObjectNotFoundException("note not found"));
    response = notesRestService.getFeaturedImageIllustration(request, 1L, false, null, "150x150", 12359547L, null);
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response.getStatus());

    reset(noteService);
    when(noteService.getNoteFeaturedImageInfo(1L, null, false, "150x150", 1L, null)).thenThrow(new RuntimeException());
    response = notesRestService.getFeaturedImageIllustration(request, 1L, false, null, "150x150", 12359547L, null);
    assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response.getStatus());
  }

  /**
   * A move the note service refuses because the destination is the note itself
   * or one of its sub-notes answers 400, not a server error; a destination the
   * user can't edit answers 403, as any refused move. Mutant: the refusal left to
   * the generic catch.
   *
   * @throws Exception never
   */
  @Test
  public void testMoveNoteUnderItselfIsABadRequest() throws Exception {
    Page note = new Page("note", "note");
    note.setId("1");
    Page destination = new Page("destination", "destination");
    destination.setId("2");
    when(noteService.getNoteById("1", identity)).thenReturn(note);
    when(noteService.getNoteById("2")).thenReturn(destination);

    when(noteService.moveNote(any(WikiPageParams.class), any(WikiPageParams.class), eq(identity)))
                                                                                                .thenThrow(new IllegalArgumentException("A note can't move under itself or one of its own sub-notes."));
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.moveNote("1", "2").getStatus());

    reset(noteService);
    when(noteService.getNoteById("1", identity)).thenReturn(note);
    when(noteService.getNoteById("2")).thenReturn(destination);
    when(noteService.moveNote(any(WikiPageParams.class), any(WikiPageParams.class), eq(identity)))
                                                                                                .thenThrow(new IllegalAccessException("User does not have edit the destination note."));
    assertEquals(Response.Status.FORBIDDEN.getStatusCode(), notesRestService.moveNote("1", "2").getStatus());
  }

  @Test
  public void testDeleteTranslationMapsTheServiceRefusals() throws Exception {
    doThrow(new ObjectNotFoundException("note not found")).when(noteService).deleteTranslation(1L, "fr", identity);
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notesRestService.deleteTranslations(1L, "fr").getStatus());

    doThrow(new IllegalAccessException("User does not have edit permissions on the note.")).when(noteService)
                                                                                         .deleteTranslation(2L, "fr", identity);
    assertEquals(Response.Status.FORBIDDEN.getStatusCode(), notesRestService.deleteTranslations(2L, "fr").getStatus());

    assertEquals(Response.Status.OK.getStatusCode(), notesRestService.deleteTranslations(3L, "fr").getStatus());
    verify(noteService).deleteTranslation(3L, "fr", identity);
    verify(noteService, never()).deleteVersionsByNoteIdAndLang(any(Long.class), any(String.class), any(Boolean.class));
  }

  /**
   * A deleted note's versions are answered as a missing note's. Mutation: drop
   * the deleted check, and this test fails.
   */
  @Test
  public void testGetNoteVersionsOfADeletedNote() throws Exception {
    Page note = new Page("note");
    note.setId("12");
    note.setDeleted(true);
    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteById("12", identity)).thenReturn(note);

    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notesRestService.getNoteVersions("12", null).getStatus());
    verify(noteService, never()).getVersionsHistoryOfNoteByLang(any(Page.class), anyString(), any());
  }

  @Test
  public void testUpdateADeletedNoteAnswersAsAMissingNote() throws Exception {
    // an editable note, updated with its own title
    Page note = new Page("note", "note");
    note.setId("12");
    note.setWikiType("group");
    note.setWikiOwner("/spaces/team");
    note.setContent("<p>content</p>");
    note.setCanManage(true);
    note.setDeleted(true);
    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteById("12", identity)).thenReturn(note);
    when(noteService.updateNote(any(Page.class), any(PageUpdateType.class), any(org.exoplatform.services.security.Identity.class)))
             .thenReturn(note);
    PageEntity updateRequest = new PageEntity();
    updateRequest.setId("12");
    updateRequest.setName("note");
    updateRequest.setTitle("note");
    // a new content: without the deletion, the request would be written
    updateRequest.setContent("<p>new content</p>");
    updateRequest.setWikiType("group");
    updateRequest.setWikiOwner("/spaces/team");

    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.updateNoteById("12", updateRequest).getStatus());
    verify(noteService, never()).updateNote(any(Page.class), any(PageUpdateType.class), any(org.exoplatform.services.security.Identity.class));
  }

  /**
   * A deleted note answers 404 without the includeDeleted option; with it, the
   * note's id and title only. Mutation: drop the deleted branch, and the option
   * returns the content again.
   */
  @Test
  public void testGetNoteByIdOfADeletedNoteReturnsItsTitleOnly() throws Exception {
    Page note = newReadableNote();
    note.setTitle("deleted title");
    note.setDeleted(true);
    when(noteService.getNoteByIdAndLang(1L, identity, "source", "en")).thenReturn(note);

    assertEquals(Response.Status.NOT_FOUND.getStatusCode(),
                 notesRestService.getNoteById("1", "note", "user", false, "source", "en", false).getStatus());

    Response response = notesRestService.getNoteById("1", "note", "user", false, "source", "en", true);
    assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    Page returned = (Page) response.getEntity();
    assertEquals("1", returned.getId());
    assertEquals("deleted title", returned.getTitle());
    assertTrue(returned.isDeleted());
    assertNull(returned.getContent());
    assertNull(returned.getWikiOwner());
  }

  @Test
  public void testSaveDraftOfADeletedNoteAnswersAsAMissingNote() throws Exception {
    Page parent = new Page("parent");
    parent.setId("5");
    parent.setWikiType("group");
    parent.setWikiOwner("/spaces/team");
    Page note = new Page("note");
    note.setId("12");
    note.setDeleted(true);
    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteById("5", identity)).thenReturn(parent);
    when(noteService.getNoteById("12")).thenReturn(note);
    when(noteService.getNoteById("12", identity)).thenReturn(note);
    when(noteBookService.getWikiByTypeAndOwner("group", "/spaces/team")).thenReturn(new Wiki("group", "/spaces/team"));
    DraftPageEntity draft = new DraftPageEntity();
    draft.setParentPageId("5");
    draft.setTargetPageId("12");
    draft.setWikiType("group");
    draft.setWikiOwner("/spaces/team");

    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.saveDraft(draft).getStatus());
    verify(noteService, never()).createDraftForExistPage(any(), any(), any(), anyLong(), any());
    verify(noteService, never()).updateDraftForExistPage(any(), any(), any(), anyLong(), any());
  }

  @Test
  public void testADraftOfADeletedNoteIsAnsweredAsMissingAndCanStillBeDropped() throws Exception {
    Page parent = new Page("parent");
    parent.setId("5");
    Page deleted = new Page("deleted");
    deleted.setId("12");
    deleted.setDeleted(true);
    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteById("5", identity)).thenReturn(parent);
    when(noteService.getNoteById("12", identity)).thenReturn(deleted);
    when(noteService.getNoteById("12")).thenReturn(deleted);
    // a draft that edits the deleted note, under a live parent
    DraftPage draftOfTheNote = new DraftPage();
    draftOfTheNote.setId("30");
    draftOfTheNote.setParentPageId("5");
    draftOfTheNote.setTargetPageId("12");
    when(noteService.getDraftNoteById("30", "userId")).thenReturn(draftOfTheNote);
    // a draft of a new note under the deleted note
    DraftPage draftUnderTheNote = new DraftPage();
    draftUnderTheNote.setId("31");
    draftUnderTheNote.setParentPageId("12");
    when(noteService.getDraftNoteById("31", "userId")).thenReturn(draftUnderTheNote);

    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notesRestService.getDraftNoteById(30L, null).getStatus());
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notesRestService.getDraftNoteById(31L, null).getStatus());
    verify(noteService, never()).getBreadCrumb(anyString(), anyString(), anyString(), anyString(), any(), anyBoolean());

    // its author can still drop it
    assertEquals(Response.Status.OK.getStatusCode(), notesRestService.deleteDraftNote("30").getStatus());
    verify(noteService).removeDraftById("30");
  }

  @Test
  public void testANoteDeleteRefusedForLackOfRightsRemovesNoDraft() throws Exception {
    Page note = new Page("note");
    note.setId("12");
    note.setName("note");
    note.setWikiType("group");
    note.setWikiOwner("/spaces/team");
    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteById("12", identity)).thenReturn(note);
    when(noteService.deleteNote("group", "/spaces/team", "note", identity)).thenThrow(new IllegalAccessException("no edit right"));

    assertEquals(Response.Status.UNAUTHORIZED.getStatusCode(), notesRestService.deleteNoteById("12").getStatus());
    verify(noteService, never()).removeDraftOfNote(any(WikiPageParams.class));
    verify(noteService, never()).removeDraftOfNote(any(WikiPageParams.class), any());
  }

  @Test
  public void testRestoreAVersionOfADeletedNoteAnswersAsAMissingNote() throws Exception {
    Page note = new Page("note");
    note.setId("12");
    note.setCanManage(true);
    note.setDeleted(true);
    when(noteService.getNoteById("12", identity)).thenReturn(note);
    when(identity.getUserId()).thenReturn("userId");
    Page restoreRequest = new Page("note");
    restoreRequest.setId("12");

    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.RestoreNoteVersion("1", restoreRequest).getStatus());
    verify(noteService, never()).restoreVersionOfNote(anyString(), any(Page.class), anyString());
  }

  /**
   * Every path that reads or writes a note by its id answers a deleted note as
   * a missing one, and reaches no service write. Mutation: drop one of the
   * deleted checks, and the assertion of its path fails.
   */
  @Test
  public void testADeletedNoteIsAnsweredAsAMissingOneByEveryPath() throws Exception {
    Page deleted = new Page("deleted", "deleted");
    deleted.setId("12");
    deleted.setWikiType("group");
    deleted.setWikiOwner("/spaces/team");
    deleted.setCanView(true);
    deleted.setCanManage(true);
    deleted.setCanImport(true);
    deleted.setDeleted(true);
    Page live = new Page("live", "live");
    live.setId("13");
    live.setWikiType("group");
    live.setWikiOwner("/spaces/team");
    live.setCanView(true);
    live.setCanManage(true);
    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteById("12", identity)).thenReturn(deleted);
    when(noteService.getNoteById("12")).thenReturn(deleted);
    when(noteService.getNoteById("13", identity)).thenReturn(live);
    when(noteService.getNoteById("13")).thenReturn(live);
    when(noteService.getNoteByIdAndLang(12L, identity, null, null)).thenReturn(deleted);

    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notesRestService.getLatestDraftOfPage("12", null).getStatus());
    verify(noteService, never()).getLatestDraftPageByTargetPageAndLang(anyLong(), any());

    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notesRestService.markNoteAsViewed("12", null).getStatus());
    verify(noteService, never()).markNoteAsViewed(any(Page.class), any(org.exoplatform.services.security.Identity.class));

    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.deleteNoteById("12").getStatus());
    verify(noteService, never()).deleteNote(anyString(), anyString(), anyString(), any(org.exoplatform.services.security.Identity.class));

    // the moved note deleted, then the destination deleted
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.moveNote("12", "13").getStatus());
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.moveNote("13", "12").getStatus());
    verify(noteService, never()).moveNote(any(WikiPageParams.class),
                                          any(WikiPageParams.class),
                                          any(org.exoplatform.services.security.Identity.class));

    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.importNote("12", "upload", "overwrite").getStatus());
    verify(uploadService, never()).getUploadResource(anyString());

    // a deleted parent, for a new note and for a draft
    PageEntity child = new PageEntity();
    child.setTitle("child");
    child.setParentPageId("12");
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.createNote(child).getStatus());
    verify(noteService, never()).isExisting(anyString(), anyString(), anyString());
    DraftPageEntity draft = new DraftPageEntity();
    draft.setTitle("child");
    draft.setParentPageId("12");
    assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), notesRestService.saveDraft(draft).getStatus());
    verify(noteBookService, never()).getWikiByTypeAndOwner(anyString(), anyString());

    // a reorder of a missing or deleted note
    NoteReorder reorder = new NoteReorder();
    reorder.setPageId("12");
    doThrow(new EntityNotFoundException("Note to update not found")).when(noteService).updateNotesPosition(eq(reorder), any());
    assertEquals(Response.Status.NOT_FOUND.getStatusCode(), notesRestService.reorderNotes(reorder).getStatus());
  }


  /**
   * A new note keeps Markdown, and only Markdown, from the client; any other
   * syntax falls back to the default (EXO-96501).
   *
   * @throws Exception when the endpoint fails
   */
  @Test
  public void testCreateNoteWhitelistsMarkdownSyntax() throws Exception {
    when(identity.getUserId()).thenReturn("userId");
    when(noteBookService.getWikiByTypeAndOwner("portal", "classic")).thenReturn(new Wiki("portal", "classic"));
    when(noteBookService.getDefaultWikiSyntaxId()).thenReturn("xhtml/1.0");
    ArgumentCaptor<Page> created = ArgumentCaptor.forClass(Page.class);
    when(noteService.createNote(any(Wiki.class), any(), created.capture(), any(org.exoplatform.services.security.Identity.class)))
                                                                                                                                .thenReturn(markdownNote("source"));
    for (String syntax : new String[] { NoteConstants.MARKDOWN_SYNTAX, "evil/1.0", null }) {
      PageEntity request = new PageEntity();
      request.setTitle("md" + syntax);
      request.setWikiType("portal");
      request.setWikiOwner("classic");
      request.setSyntax(syntax);
      request.setMarkdownContent("# T\n");
      assertEquals(Response.Status.OK.getStatusCode(), notesRestService.createNote(request).getStatus());
    }
    assertEquals(List.of(NoteConstants.MARKDOWN_SYNTAX, "xhtml/1.0", "xhtml/1.0"),
                 created.getAllValues().stream().map(Page::getSyntax).toList());
    assertEquals("# T\n", created.getAllValues().get(0).getMarkdownContent());
  }

  /**
   * A draft keeps Markdown from the client only when it is the draft of a new
   * note; a draft of an existing note gets the default, and the service gives
   * it its note's format (EXO-96501).
   *
   * @throws Exception when the endpoint fails
   */
  @Test
  public void testSaveDraftKeepsMarkdownOnlyForANewNote() throws Exception {
    when(identity.getUserId()).thenReturn("userId");
    when(noteBookService.getWikiByTypeAndOwner("portal", "classic")).thenReturn(new Wiki("portal", "classic"));
    when(noteBookService.getDefaultWikiSyntaxId()).thenReturn("xhtml/1.0");
    Page target = markdownNote("source");
    target.setCanView(true);
    when(noteService.getNoteById("1")).thenReturn(target);
    // a draft of an existing note is saved only for a user who may edit it
    when(noteService.getNoteById("1", identity)).thenReturn(target);
    DraftPage savedDraft = new DraftPage();
    savedDraft.setContent("");
    ArgumentCaptor<DraftPage> newNoteDraft = ArgumentCaptor.forClass(DraftPage.class);
    when(noteService.createDraftForNewPage(newNoteDraft.capture(), anyLong(), anyLong())).thenReturn(savedDraft);
    ArgumentCaptor<DraftPage> existingNoteDraft = ArgumentCaptor.forClass(DraftPage.class);
    when(noteService.createDraftForExistPage(existingNoteDraft.capture(), eq(target), any(), anyLong(), any())).thenReturn(savedDraft);

    notesRestService.saveDraft(markdownDraftRequest(null));
    notesRestService.saveDraft(markdownDraftRequest("1"));

    assertEquals(NoteConstants.MARKDOWN_SYNTAX, newNoteDraft.getValue().getSyntax());
    assertEquals("# draft\n", newNoteDraft.getValue().getMarkdownContent());
    assertEquals("xhtml/1.0", existingNoteDraft.getValue().getSyntax());
    assertEquals("# draft\n", existingNoteDraft.getValue().getMarkdownContent());
  }

  /**
   * An edit of a Markdown note through the PUT by id stores the edited
   * source; the rendered body the client sends back is not what is compared
   * (EXO-96501).
   *
   * @throws Exception when the endpoint fails
   */
  @Test
  public void testUpdateNoteByIdStoresTheEditedSource() throws Exception {
    Page stored = markdownNote("# v1\n");
    List<String> updates = stubMarkdownUpdates(stored);
    PageEntity request = markdownUpdateRequest(null, "# v2\n");
    request.setContent("<p>rendered and sanitized</p>");

    assertEquals(Response.Status.OK.getStatusCode(), notesRestService.updateNoteById("1", request).getStatus());

    assertEquals(List.of("update EDIT_PAGE_CONTENT null # v2\n", "version null # v2\n"), updates);
  }

  /**
   * A PUT on a Markdown note whose source is unchanged, or absent, creates no
   * version, whatever HTML it carries (R15, EXO-96501).
   *
   * @throws Exception when the endpoint fails
   */
  @Test
  public void testUpdateNoteByIdWithUnchangedOrNoSourceCreatesNoVersion() throws Exception {
    Page stored = markdownNote("# v1\n");
    List<String> updates = stubMarkdownUpdates(stored);
    for (String source : new String[] { "# v1\n", null }) {
      PageEntity request = markdownUpdateRequest(null, source);
      request.setContent("<p>the rendered body sent back</p>");
      assertEquals(Response.Status.OK.getStatusCode(), notesRestService.updateNoteById("1", request).getStatus());
    }
    assertEquals(List.of(), updates);
    assertEquals("# v1\n", stored.getMarkdownContent());
  }

  /**
   * A title-only and a properties-only PUT on a Markdown translation version
   * that translation's own source, never the default one; a content PUT on it
   * saves the default note with its own source and versions the translation
   * with the edited one, whether or not its title changes too (EXO-96501).
   *
   * @throws Exception when the endpoint fails
   */
  @Test
  public void testUpdateNoteByIdOnATranslationVersionsItsOwnSource() throws Exception {
    Page stored = markdownNote("# default\n");
    PageVersion french = new PageVersion();
    french.setMarkdownContent("# fr\n");
    when(noteService.getPublishedVersionByPageIdAndLang(1L, "fr")).thenReturn(french);
    List<String> updates = stubMarkdownUpdates(stored);

    PageEntity titleOnly = markdownUpdateRequest("fr", null);
    titleOnly.setTitle("Titre");
    notesRestService.updateNoteById("1", titleOnly);
    assertEquals("version fr # fr\n", updates.get(updates.size() - 1));

    stored.setLang(null);
    stored.setTitle("Note");
    stored.setMarkdownContent("# default\n");
    PageEntity propertiesOnly = markdownUpdateRequest("fr", null);
    PagePropertiesEntity properties = new PagePropertiesEntity();
    properties.setNoteId(1L);
    properties.setSummary("un résumé");
    properties.setFeaturedImage(new FeaturedImageEntity(null, null, null, null, null, false));
    propertiesOnly.setProperties(properties);
    notesRestService.updateNoteById("1", propertiesOnly);
    assertEquals("version fr # fr\n", updates.get(updates.size() - 1));

    stored.setLang(null);
    stored.setMarkdownContent("# default\n");
    updates.clear();
    notesRestService.updateNoteById("1", markdownUpdateRequest("fr", "# fr v2\n"));
    assertEquals(List.of("update EDIT_PAGE_CONTENT null # default\n", "version fr # fr v2\n"), updates);

    stored.setLang(null);
    stored.setTitle("Note");
    stored.setMarkdownContent("# default\n");
    updates.clear();
    PageEntity titleAndContent = markdownUpdateRequest("fr", "# fr v3\n");
    titleAndContent.setTitle("Titre 3");
    notesRestService.updateNoteById("1", titleAndContent);
    assertEquals(List.of("update EDIT_PAGE_CONTENT_AND_TITLE null # default\n", "version fr # fr v3\n"), updates);
  }

  /**
   * The note reads never rewrite and save a Markdown note, even when its HTML
   * holds the strings the read-time migrations look for; its source is
   * returned raw, with its raw-HTML flag (EXO-96501).
   *
   * @throws Exception when the endpoint fails
   */
  @Test
  public void testReadsNeverSaveAMarkdownNote() throws Exception {
    when(noteService.isMarkdown(any())).thenCallRealMethod();
    when(identity.getUserId()).thenReturn("userId");
    String source = "<div class=\"wiki-children-pages ck-widget\">x</div>\n\n<script>alert(1)</script>\n";
    Page note = markdownNote(source);
    note.setWikiType("group");
    note.setWikiOwner("/spaces/test");
    note.setContent("<p>&lt;div class=&quot;wiki-children-pages ck-widget&quot;&gt; " + Utils.NOTE_LINK + "x-////-y-////-z-//\"</p>");
    when(noteService.getNoteByIdAndLang(1L, identity, "source", "en")).thenReturn(note);
    when(noteBookService.getWikiByTypeAndOwner("group", "/spaces/test")).thenReturn(new Wiki("group", "/spaces/test"));
    when(noteService.getNoteOfNoteBookByName("group", "/spaces/test", "1", identity, "source")).thenReturn(note);

    // a linked note the link migration would resolve, so that it would rewrite and save the note
    Page linked = new Page("z");
    linked.setId("9");
    when(noteService.getNoteOfNoteBookByName("group", "/spaces/test", "z")).thenReturn(linked);

    // by name first: each read sanitizes the content of the note it returns
    Response byName = notesRestService.getNote("group", "/spaces/test", "1", "source", "en");
    Response byId = notesRestService.getNoteById("1", null, null, false, "source", "en", false);

    assertEquals(Response.Status.OK.getStatusCode(), byId.getStatus());
    assertEquals(Response.Status.OK.getStatusCode(), byName.getStatus());
    verify(noteService, never()).updateNote(any(Page.class));
    Page read = (Page) byId.getEntity();
    assertEquals(source, read.getMarkdownContent());
    assertTrue(read.isMarkdownHasRawHtml());
  }

  /**
   * Builds a stored Markdown note the current user can manage.
   *
   * @param source its stored source
   * @return the note
   */
  private Page markdownNote(String source) {
    Page note = new Page("Note", "Note");
    note.setId("1");
    note.setWikiType("group");
    note.setWikiOwner("/spaces/team");
    note.setSyntax(NoteConstants.MARKDOWN_SYNTAX);
    note.setMarkdownContent(source);
    note.setContent("<p>stored html</p>");
    note.setCanManage(true);
    return note;
  }

  /**
   * Builds a PUT request on the stored Markdown note, title and properties
   * unchanged.
   *
   * @param lang the request's language
   * @param source the request's source
   * @return the request
   */
  private PageEntity markdownUpdateRequest(String lang, String source) {
    PageEntity request = new PageEntity();
    request.setId("1");
    request.setName("Note");
    request.setTitle("Note");
    request.setContent("<p>stored html</p>");
    request.setWikiType("group");
    request.setWikiOwner("/spaces/team");
    request.setLang(lang);
    request.setMarkdownContent(source);
    return request;
  }

  /**
   * Builds a Markdown draft request in the portal notebook.
   *
   * @param targetPageId the target note id, null for a new note
   * @return the request
   */
  private DraftPageEntity markdownDraftRequest(String targetPageId) {
    DraftPageEntity request = new DraftPageEntity();
    request.setTitle("draft");
    request.setWikiType("portal");
    request.setWikiOwner("classic");
    request.setTargetPageId(targetPageId);
    request.setSyntax(NoteConstants.MARKDOWN_SYNTAX);
    request.setMarkdownContent("# draft\n");
    return request;
  }

  /**
   * Stubs the service for PUTs on a stored Markdown note and records, at
   * each call, what the update and the version would store.
   *
   * @param stored the stored note
   * @return the records, "update TYPE lang source" and "version lang source"
   * @throws Exception when stubbing fails
   */
  private List<String> stubMarkdownUpdates(Page stored) throws Exception {
    List<String> records = new ArrayList<>();
    when(noteService.isMarkdown(any())).thenCallRealMethod();
    when(identity.getUserId()).thenReturn("userId");
    when(noteService.getNoteById("1", identity)).thenReturn(stored);
    doAnswer(invocation -> {
      Page page = invocation.getArgument(0);
      records.add("update " + invocation.getArgument(1) + " " + page.getLang() + " " + page.getMarkdownContent());
      return page;
    }).when(noteService).updateNote(any(Page.class), any(PageUpdateType.class), any(org.exoplatform.services.security.Identity.class));
    doAnswer(invocation -> {
      Page page = invocation.getArgument(0);
      records.add("version " + page.getLang() + " " + page.getMarkdownContent());
      return null;
    }).when(noteService).createVersionOfNote(any(Page.class), anyString(), anyBoolean());
    doAnswer(invocation -> {
      Page page = invocation.getArgument(0);
      records.add("version " + page.getLang() + " " + page.getMarkdownContent());
      return null;
    }).when(noteService).createVersionOfNote(any(Page.class), anyString());
    return records;
  }

}
