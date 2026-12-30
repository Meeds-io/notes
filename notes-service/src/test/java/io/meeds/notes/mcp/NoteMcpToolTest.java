/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2026 Meeds Association contact@meeds.io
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
package io.meeds.notes.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.beans.factory.ObjectProvider;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.commons.utils.HTMLEntityEncoder;
import org.exoplatform.commons.utils.HTMLSanitizer;
import org.exoplatform.commons.utils.ObjectPageList;
import org.exoplatform.container.component.RequestLifeCycle;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.config.UserPortalConfigService;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.portal.mop.user.UserNode;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.core.manager.ActivityManager;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.service.LinkProvider;
import org.exoplatform.social.core.processor.I18NActivityProcessor;
import org.exoplatform.social.core.profileproperty.ProfilePropertyService;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.upload.UploadService;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageHistory;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.PageUpdateType;
import org.exoplatform.wiki.service.WikiPageParams;
import org.exoplatform.wiki.service.WikiService;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.service.search.WikiSearchData;
import org.springframework.ai.util.JsonHelper;
import org.springframework.core.ParameterizedTypeReference;

import io.meeds.mcp.server.model.AcceptedItems;
import io.meeds.mcp.server.model.ActingIdentity;
import io.meeds.mcp.server.model.ToolRefusalException;
import io.meeds.mcp.server.tool.model.ActivityModel;
import io.meeds.mcp.server.tool.model.UserModel;
import io.meeds.mcp.server.tool.util.ActivityToolUtils;
import io.meeds.mcp.server.tool.util.UploadToolUtils;
import io.meeds.mcp.server.tool.util.UserToolUtils;
import io.meeds.mcp.server.util.McpToolUtils;
import io.meeds.notes.mcp.model.NoteChangeModel;
import io.meeds.notes.mcp.model.NoteChangeNotMadeModel;
import io.meeds.notes.mcp.model.NoteChangesResultModel;
import io.meeds.notes.mcp.model.NoteModel;
import io.meeds.notes.mcp.model.NoteRecentCollectionModel;
import io.meeds.notes.mcp.model.NoteRecentModel;
import io.meeds.notes.mcp.model.NoteRootTreeModel;
import io.meeds.notes.mcp.model.NoteTreeModel;
import io.meeds.notes.mcp.model.NoteSearchCollectionModel;
import io.meeds.notes.mcp.model.NoteSearchHitModel;
import io.meeds.notes.mcp.model.NoteVersionCollectionModel;
import io.meeds.notes.mcp.model.NoteVersionModel;
import io.meeds.notes.model.NoteFeaturedImage;
import io.meeds.notes.model.NotePageProperties;
import io.meeds.notes.plugin.NotePublicationPlugin;
import io.meeds.notes.util.NoteHtmlText;
import io.meeds.portal.permlink.service.PermanentLinkService;
import io.meeds.social.translation.service.TranslationService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RunWith(MockitoJUnitRunner.class)
public class NoteMcpToolTest {

  private static final String     OTHER_TITLE    = "Updated";

  private static final String     CONTENT        = "Content";

  private static final String     SUMMARY        = "Summary";

  private static final String     TITLE          = "Title";

  // 1x1 transparent PNG
  private static final String     PNG_1PX        =
                                           "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";

  private static final String     WIKI_TYPE      = "group";

  private static final String     GROUP_ID       = "/spaces/test";

  private static final String     USER           = "root";

  private static final String     OTHER_USER     = "alice";

  private static final String     USER_WIKI_TYPE = "user";

  private static final long       NOTE_ID        = 12L;

  private static final long       PARENT_NOTE_ID = 13L;

  private static final long       SPACE_ID       = 33L;

  private static final String     PLUGIN_ACTIVITY_ID = "55";

  // Written as the sanitizer returns it, so the content a part is cut from is
  // this text as is
  private static final String     LONG_HTML      =
                                            "<p>Hello <b>world</b></p><p>a&amp;b <a href=\"https://meeds.test/x?a&#61;1&amp;b&#61;2\" rel=\"nofollow\">link</a></p>";

  /** A content whose user mention came back as its profile link, its quotes escaped twice. */
  private static final String     LINKED_MENTION = "Ask <a class=\\\"user-suggester\\\" href=\\\"/portal/dw/profile/john\\\">John</a>";

  private static final JsonMapper JSON           = JsonMapper.builder().build();

  @Mock
  private WikiService             wikiService;

  @Mock
  private NoteService             noteService;

  @Mock
  private ActivityManager         activityManager;

  @Mock
  private IdentityManager         identityManager;

  @Mock
  private I18NActivityProcessor   i18NActivityProcessor;

  @Mock
  private SpaceService            spaceService;

  @Mock
  private TranslationService      translationService;

  @Mock
  private ProfilePropertyService  profilePropertyService;

  @Mock
  private UserACL                 userAcl;

  @Mock
  private UserPortalConfigService portalConfigService;

  @Mock
  private LayoutService           layoutService;

  @Mock
  private PermanentLinkService    permanentLinkService;

  @Mock
  private UploadService           uploadService;

  @Mock
  private AttachmentService       attachmentService;

  @Mock
  private FileService             fileService;

  @Mock
  private Identity                currentIdentity;

  @Mock
  private ConversationState       conversationState;

  @Mock
  private ObjectProvider<NotePublicationPlugin> publicationPlugins;

  private List<NotePublicationPlugin> publicationPluginList = new ArrayList<>();

  private Long                    currentScopeSpaceId;

  private boolean                 scopeUnreadable;

  private NoteMcpTool             tool;

  @Before
  public void setUp() throws Exception { // NOSONAR
    lenient().when(currentIdentity.getUserId()).thenReturn(USER);
    lenient().when(permanentLinkService.getLink(any())).thenReturn("/note-link");
    lenient().when(publicationPlugins.orderedStream()).thenAnswer(invocation -> publicationPluginList.stream());

    tool = new TestableNoteMcpTool();
    // A note's content is sanitized for the current user, whom an MCP request always has
    ConversationState.setCurrent(new ConversationState(currentIdentity));
  }

  @After
  public void tearDown() {
    ConversationState.setCurrent(null);
  }

  /**
   * A space that does not exist and a space the user cannot view are refused
   * by {@code get_space_note_tree} and {@code create_space_note} in the same
   * words and with the same exception, so the answer tells nothing of whether
   * a space the user cannot see exists (EXO-98020). Mutants: either case given
   * its own message or exception; the view check removed; the missing-space
   * branch dropped.
   */
  @Test
  public void spaceNoteToolsShouldRefuseAMissingAndAnUnreadableSpaceAlike() throws Exception { // NOSONAR
    String expected = "Space with id '33' is not a space the current user can read (they cannot access it, or no such "
        + "space exists).";
    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(null);
    assertEquals(expected, assertThrows(IllegalAccessException.class, () -> tool.getSpaceNoteTree(SPACE_ID, null, null)).getMessage());
    assertEquals(expected,
                 assertThrows(IllegalAccessException.class,
                              () -> tool.createSpaceNote(SPACE_ID, TITLE, SUMMARY, CONTENT)).getMessage());
    verify(spaceService, never()).canViewSpace((Space) isNull(), anyString());

    Space space = mockSpace();
    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(space);
    when(spaceService.canViewSpace(space, USER)).thenReturn(false);
    assertEquals(expected, assertThrows(IllegalAccessException.class, () -> tool.getSpaceNoteTree(SPACE_ID, null, null)).getMessage());
    assertEquals(expected,
                 assertThrows(IllegalAccessException.class,
                              () -> tool.createSpaceNote(SPACE_ID, TITLE, SUMMARY, CONTENT)).getMessage());

    verify(wikiService, never()).getWikiByTypeAndOwner(any(), any());
  }

  @Test
  public void getSpaceNoteTreeShouldReturnRootTreeWithChildren() throws Exception { // NOSONAR
    Space space = mockSpace();
    Wiki wiki = mockWiki();
    Page root = mockPage("1", "Root");
    Page child = mockPage("2", "Child");

    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(space);
    when(spaceService.canViewSpace(space, USER)).thenReturn(true);
    when(wikiService.getWikiByTypeAndOwner(WIKI_TYPE, GROUP_ID)).thenReturn(wiki);
    when(wiki.getWikiHome()).thenReturn(root);
    when(noteService.getNoteById("1")).thenReturn(root);
    when(noteService.getChildrenNoteOf(root, false, false)).thenReturn(Collections.singletonList(child));
    when(noteService.getChildrenNoteOf(child, false, false)).thenReturn(Collections.emptyList());

    NoteRootTreeModel result = (NoteRootTreeModel) runWithStaticMocks(() -> tool.getSpaceNoteTree(SPACE_ID, null, null));

    assertEquals(1L, result.getNoteId());
    assertEquals(Long.valueOf(SPACE_ID), result.getSpaceId());
    assertEquals(1, result.getChildNotes().size());
  }

  /**
   * Every note of the tree carries its creation and update dates, read from
   * the notebook (EXO-97238): a note published to the stream becomes an
   * article that the notes search no longer finds, and a note saved a moment
   * ago waits for the search index, so listing a space's notes by date reads
   * the tree. Mutants: a date left out of the root or of a child; the created
   * and updated dates swapped.
   */
  @Test
  public void getSpaceNoteTreeGivesEachNoteItsCreatedAndUpdatedDates() throws Exception { // NOSONAR
    Space space = mockSpace();
    Wiki wiki = mockWiki();
    Page root = mockPage("1", "Root");
    Page child = mockPage("2", "Child");
    Date rootCreated = new Date(1_796_800_000_000L);
    Date rootUpdated = new Date(1_796_850_000_000L);
    Date childCreated = new Date(1_796_893_930_485L);
    Date childUpdated = new Date(1_796_893_956_416L);
    when(root.getCreatedDate()).thenReturn(rootCreated);
    when(root.getUpdatedDate()).thenReturn(rootUpdated);
    when(child.getCreatedDate()).thenReturn(childCreated);
    when(child.getUpdatedDate()).thenReturn(childUpdated);

    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(space);
    when(spaceService.canViewSpace(space, USER)).thenReturn(true);
    when(wikiService.getWikiByTypeAndOwner(WIKI_TYPE, GROUP_ID)).thenReturn(wiki);
    when(wiki.getWikiHome()).thenReturn(root);
    when(noteService.getNoteById("1")).thenReturn(root);
    when(noteService.getChildrenNoteOf(root, false, false)).thenReturn(Collections.singletonList(child));
    when(noteService.getChildrenNoteOf(child, false, false)).thenReturn(Collections.emptyList());

    NoteRootTreeModel result;
    // each date formats to its own text, so a date left out or swapped shows
    try (MockedStatic<McpToolUtils> mcp = mockStatic(McpToolUtils.class);
        MockedStatic<CommonsUtils> commons = mockStatic(CommonsUtils.class)) {
      mcp.when(() -> McpToolUtils.formatDate(any(Date.class)))
         .thenAnswer(invocation -> "date-" + invocation.<Date> getArgument(0).getTime());
      commons.when(CommonsUtils::getCurrentDomain).thenReturn("https://meeds.test");
      result = (NoteRootTreeModel) tool.getSpaceNoteTree(SPACE_ID, null, null);
    }

    assertEquals("date-" + rootCreated.getTime(), result.getCreatedDate());
    assertEquals("date-" + rootUpdated.getTime(), result.getUpdatedDate());
    NoteTreeModel childModel = result.getChildNotes().get(0);
    assertEquals("date-" + childCreated.getTime(), childModel.getCreatedDate());
    assertEquals("date-" + childUpdated.getTime(), childModel.getUpdatedDate());
  }

  /**
   * With {@code since}, the tool lists flat, from one query of the notebook
   * and without walking the tree, the notes that query returned, the most
   * recently updated first as it returned them, each with its dates and
   * parent id; one note more than the limit is read to tell {@code has_more}.
   * The start is the given date read in the user's time zone. Mutants: the
   * tree walked as well, the extra note listed, {@code has_more} always false
   * or true, the parent id left out, the period's start read in another zone.
   */
  @Test
  public void getSpaceNoteTreeWithSinceListsTheRecentNotesFlat() throws Exception { // NOSONAR
    Space space = mockSpace();
    Wiki wiki = mockWiki();
    Page root = mockPage("1", "Root");
    Page newest = mockPage("30", "Newest");
    Page older = mockPage("20", "Older");
    Page oldest = mockPage("10", "Oldest");
    when(newest.getParentPageId()).thenReturn("20");
    when(older.getParentPageId()).thenReturn("1");
    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(space);
    when(spaceService.canViewSpace(space, USER)).thenReturn(true);
    when(wikiService.getWikiByTypeAndOwner(WIKI_TYPE, GROUP_ID)).thenReturn(wiki);
    when(wiki.getWikiHome()).thenReturn(root);
    when(noteService.getNoteById("1")).thenReturn(root);
    when(noteService.getRecentNotesOfWiki(eq(WIKI_TYPE), eq(GROUP_ID), eq(1L), any(Date.class), eq(3))).thenReturn(List.of(newest,
                                                                                                                  older,
                                                                                                                  oldest));

    userTimeZone = "Europe/Paris";
    NoteRecentCollectionModel result = (NoteRecentCollectionModel) runWithStaticMocks(() -> tool.getSpaceNoteTree(SPACE_ID,
                                                                                                                  "2026-12-10",
                                                                                                                  2));

    assertEquals(SPACE_ID, result.spaceId());
    assertEquals(2, result.usedLimit());
    assertTrue(result.hasMore());
    assertEquals(List.of(30L, 20L), result.notes().stream().map(NoteRecentModel::noteId).toList());
    assertEquals(Long.valueOf(20L), result.notes().get(0).parentNoteId());
    assertEquals(Long.valueOf(1L), result.notes().get(1).parentNoteId());
    assertEquals("Newest", result.notes().get(0).title());
    assertEquals("2024-01-01T00:00:00Z", result.notes().get(0).createdDate());
    assertEquals("2024-01-01T00:00:00Z", result.notes().get(0).updatedDate());
    ArgumentCaptor<Date> since = ArgumentCaptor.forClass(Date.class);
    verify(noteService).getRecentNotesOfWiki(eq(WIKI_TYPE), eq(GROUP_ID), eq(1L), since.capture(), eq(3));
    // 2026-12-10 is the start of the day in the user's zone, Europe/Paris, not UTC
    assertEquals(java.time.Instant.parse("2026-12-09T23:00:00Z").toEpochMilli(), since.getValue().getTime());
    verify(noteService, never()).getChildrenNoteOf(any(Page.class), anyBoolean(), anyBoolean());
  }

  /**
   * With {@code since}, a list that fits the limit has no more, and the limit
   * is 20 by default and at most 50: the query reads one more note than the
   * limit. Mutants: the default or the maximum changed, a limit of 0 or
   * above 50 not clamped, {@code has_more} true on a list that fits.
   */
  @Test
  public void getSpaceNoteTreeWithSinceBoundsTheLimit() throws Exception { // NOSONAR
    Space space = mockSpace();
    Wiki wiki = mockWiki();
    Page root = mockPage("1", "Root");
    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(space);
    when(spaceService.canViewSpace(space, USER)).thenReturn(true);
    when(wikiService.getWikiByTypeAndOwner(WIKI_TYPE, GROUP_ID)).thenReturn(wiki);
    when(wiki.getWikiHome()).thenReturn(root);
    when(noteService.getNoteById("1")).thenReturn(root);
    when(noteService.getRecentNotesOfWiki(eq(WIKI_TYPE), eq(GROUP_ID), eq(1L), any(Date.class), anyInt())).thenReturn(List.of(root));

    NoteRecentCollectionModel byDefault = (NoteRecentCollectionModel) runWithStaticMocks(() -> tool.getSpaceNoteTree(SPACE_ID,
                                                                                                                     "2026-12-10",
                                                                                                                     null));
    NoteRecentCollectionModel zero = (NoteRecentCollectionModel) runWithStaticMocks(() -> tool.getSpaceNoteTree(SPACE_ID,
                                                                                                                "2026-12-10",
                                                                                                                0));
    NoteRecentCollectionModel tooMany = (NoteRecentCollectionModel) runWithStaticMocks(() -> tool.getSpaceNoteTree(SPACE_ID,
                                                                                                                   "2026-12-10",
                                                                                                                   500));
    NoteRecentCollectionModel negative = (NoteRecentCollectionModel) runWithStaticMocks(() -> tool.getSpaceNoteTree(SPACE_ID,
                                                                                                                    "2026-12-10",
                                                                                                                    -4));

    assertEquals(20, byDefault.usedLimit());
    assertEquals(20, zero.usedLimit());
    assertEquals(50, tooMany.usedLimit());
    assertEquals(1, negative.usedLimit());
    assertFalse(byDefault.hasMore());
    verify(noteService, times(2)).getRecentNotesOfWiki(eq(WIKI_TYPE), eq(GROUP_ID), eq(1L), any(Date.class), eq(21));
    verify(noteService).getRecentNotesOfWiki(eq(WIKI_TYPE), eq(GROUP_ID), eq(1L), any(Date.class), eq(51));
    verify(noteService).getRecentNotesOfWiki(eq(WIKI_TYPE), eq(GROUP_ID), eq(1L), any(Date.class), eq(2));
  }

  /**
   * A user who can't view the space reads nothing with {@code since} either:
   * the access check comes before the query. A blank {@code since} reads the
   * whole tree as without it. Mutants: the query run before the view check;
   * a blank {@code since} read as a date.
   */
  @Test
  public void getSpaceNoteTreeWithSinceChecksTheSpaceFirstAndBlankIsTheTree() throws Exception { // NOSONAR
    Space space = mockSpace();
    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(space);
    when(spaceService.canViewSpace(space, USER)).thenReturn(false);

    assertThrows(IllegalAccessException.class, () -> tool.getSpaceNoteTree(SPACE_ID, "2026-12-10", 5));
    verify(noteService, never()).getRecentNotesOfWiki(any(), any(), anyLong(), any(), anyInt());

    when(spaceService.canViewSpace(space, USER)).thenReturn(true);
    Wiki wiki = mockWiki();
    Page root = mockPage("1", "Root");
    when(wikiService.getWikiByTypeAndOwner(WIKI_TYPE, GROUP_ID)).thenReturn(wiki);
    when(wiki.getWikiHome()).thenReturn(root);
    when(noteService.getNoteById("1")).thenReturn(root);
    when(noteService.getChildrenNoteOf(root, false, false)).thenReturn(Collections.emptyList());

    Object blank = runWithStaticMocks(() -> tool.getSpaceNoteTree(SPACE_ID, "  ", null));

    assertTrue(blank instanceof NoteRootTreeModel);
    verify(noteService, never()).getRecentNotesOfWiki(any(), any(), anyLong(), any(), anyInt());
  }

  @Test(expected = ObjectNotFoundException.class)
  public void getNoteWhenNoteDoesNotExistShouldThrowException() throws Exception { // NOSONAR
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(null);

    tool.getNote(NOTE_ID, null, null, null, null);
  }

  /**
   * A deleted note is answered as a missing one. Mutation: drop the deleted
   * check, and this test fails.
   */
  @Test(expected = ObjectNotFoundException.class)
  public void getNoteWhenNoteIsDeletedShouldThrowException() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(note.isDeleted()).thenReturn(true);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    lenient().when(noteService.canViewNote(note, USER)).thenReturn(true);

    tool.getNote(NOTE_ID, null, null, null, null);
  }

  @Test(expected = IllegalAccessException.class)
  public void getNoteWhenUserCannotViewShouldThrowException() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(false);

    tool.getNote(NOTE_ID, null, null, null, null);
  }

  @Test
  public void getNoteShouldReturnNoteModel() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);

    NoteModel result = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, null));

    assertEquals(NOTE_ID, result.noteId());
    assertEquals("Note", result.title());
    assertEquals(true, result.canEdit());
    assertEquals(1, result.breadcrumb().size());
  }

  @Test
  public void getNoteShouldReturnSanitizedContent() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);

    NoteModel result = runWithConversationAndStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, null));

    assertEquals("<p>Content</p>", result.htmlContent());
  }

  @Test
  public void getNoteShouldLeaveAUserMentionAsItIsStoredAndLinkARoleMention() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(note.getContent()).thenReturn("<p>@john and @member:9 , when?</p><p>@paul</p>");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(identityManager.getIdentity(9L)).thenReturn(new org.exoplatform.social.core.identity.model.Identity("space", "x"));
    // both users are active: a read that linked them would find their profile
    lenient().when(identityManager.getOrCreateUserIdentity(anyString()))
             .thenAnswer(invocation -> new org.exoplatform.social.core.identity.model.Identity("organization",
                                                                                               invocation.getArgument(0)));

    try (MockedStatic<LinkProvider> links = mockStatic(LinkProvider.class, CALLS_REAL_METHODS)) {
      links.when(() -> LinkProvider.getGroupRoleLink(eq("member"), eq("9"), any())).thenReturn("<a data-role=\"member\">Members</a>");
      links.when(() -> LinkProvider.getProfileLink(anyString(), any())).thenReturn("<a class=\"user-suggester\">A user</a>");

      NoteModel result = runWithConversationAndStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, null));

      assertEquals("<p>@john and <a data-role=\"member\">Members</a> , when?</p><p>@paul</p>", result.htmlContent());
    }
  }

  /**
   * How often a passage quoted from the note get_note returns is found in the
   * note as stored (EXO-98465), on invented notes the notes editor's CKEditor
   * wrote: it stores accents, apostrophes and quotes as character references,
   * which the sanitizer returns otherwise. Searched by its visible words, only
   * the passage naming a role, returned as a link, is missing. The totals are
   * those a model of the sanitizer gave; the failure message lists what the
   * sanitizer itself gives.
   */
  @Test
  public void passagesQuotedFromAReadNoteAreFoundInItsStoredTextByTheirVisibleWords() throws Exception { // NOSONAR
    JsonNode notes;
    try (InputStream json = getClass().getResourceAsStream("/quoted-passages/stored-notes.json")) {
      notes = JSON.readTree(json);
    }
    when(identityManager.getIdentity(9L)).thenReturn(new org.exoplatform.social.core.identity.model.Identity("space", "x"));
    int passages = 0;
    int wordForWord = 0;
    int decoded = 0;
    List<String> missing = new ArrayList<>();
    List<String> repeated = new ArrayList<>();
    int found = 0;
    StringBuilder report = new StringBuilder();
    for (JsonNode stored : notes) {
      String text = stored.get("stored").asString();
      for (String passage : QuotedPassages.of(readStoredNote(text))) {
        int exact = QuotedPassages.countWordForWord(text, passage);
        int unescaped = QuotedPassages.countDecoded(text, passage);
        int visible = QuotedPassages.countVisibleWords(text, passage);
        passages++;
        wordForWord += exact == 1 ? 1 : 0;
        decoded += unescaped == 1 ? 1 : 0;
        if (visible == 0) {
          missing.add(passage);
        }
        // the reader the write uses, which leaves out a part of a word
        int places = new NoteHtmlText(text).find(new NoteHtmlText(passage).getWords()).size();
        found += places == 1 ? 1 : 0;
        if (places > 1) {
          repeated.add(passage);
        }
        report.append("%n%s: %d/%d/%d %s".formatted(stored.get("name").asString(), exact, unescaped, visible, passage));
      }
    }
    assertEquals(report.toString(), List.of("Owner: <a data-role=\"member\">Members</a> of the space."), missing);
    assertEquals(report.toString(), "41 and 66 of 72", "%d and %d of %d".formatted(wordForWord, decoded, passages));
    assertEquals(report.toString(), List.of("10 January"), repeated);
    assertEquals(report.toString(), 70, found);
  }

  /**
   * @param stored a note's stored content
   * @return the content get_note returns for it
   */
  private String readStoredNote(String stored) throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(note.getContent()).thenReturn(stored);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    try (MockedStatic<LinkProvider> links = mockStatic(LinkProvider.class, CALLS_REAL_METHODS)) {
      links.when(() -> LinkProvider.getGroupRoleLink(eq("member"), eq("9"), any())).thenReturn("<a data-role=\"member\">Members</a>");
      return runWithConversationAndStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, null)).htmlContent();
    }
  }

  @Test
  public void getNoteShouldReturnEscapedContentWhenSanitizingFails() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);

    try (MockedStatic<HTMLSanitizer> sanitizer = mockStatic(HTMLSanitizer.class)) {
      sanitizer.when(() -> HTMLSanitizer.sanitize(anyString())).thenThrow(new IllegalStateException("sanitizer failure"));

      NoteModel result = runWithConversationAndStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, null));

      assertEquals(HTMLEntityEncoder.getInstance().encodeHTML("<p>Content</p>"), result.htmlContent());
    }
  }

  @Test
  public void getNoteShouldFailWithoutCurrentUser() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    ConversationState.setCurrent(null);

    assertThrows(IllegalStateException.class, () -> runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, null)));
  }

  @Test(expected = IllegalArgumentException.class)
  public void createSpaceNoteWhenSpaceIdNullShouldThrowException() throws Exception { // NOSONAR
    tool.createSpaceNote(null, TITLE, SUMMARY, CONTENT);
  }

  @Test
  public void createSpaceNoteShouldCreateNoteUnderSpaceRoot() throws Exception { // NOSONAR
    Space space = mockSpace();
    Wiki wiki = mockWiki();
    Page root = mockPage("1", "Root");
    Page created = mockPage(String.valueOf(NOTE_ID), TITLE);

    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(space);
    when(spaceService.canViewSpace(space, USER)).thenReturn(true);
    when(wikiService.getWikiByTypeAndOwner(WIKI_TYPE, GROUP_ID)).thenReturn(wiki);
    when(wiki.getWikiHome()).thenReturn(root);
    when(noteService.getNoteById("1")).thenReturn(root);

    when(wikiService.getDefaultWikiSyntaxId()).thenReturn("xhtml/1.0");
    String name = root.getName();
    when(noteService.createNote(eq(wiki),
                                eq(name),
                                any(Page.class),
                                eq(currentIdentity),
                                eq(false),
                                eq(true)))
                                          .thenReturn(created);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(created);
    when(noteService.canViewNote(created, USER)).thenReturn(true);
    when(noteService.canEditNote(created, USER)).thenReturn(true);

    NoteModel result = runWithStaticMocks(() -> tool.createSpaceNote(SPACE_ID, TITLE, SUMMARY, LINKED_MENTION));

    assertEquals(NOTE_ID, result.noteId());
    verify(noteService).createNote(eq(wiki),
                                   eq(name),
                                   argThat(note -> "<p>Ask @john</p>".equals(note.getContent())),
                                   eq(currentIdentity),
                                   eq(false),
                                   eq(true));
  }

  @Test(expected = IllegalArgumentException.class)
  public void createPersonalNoteWhenTitleBlankShouldThrowException() throws Exception { // NOSONAR
    tool.createPersonalNote(" ", SUMMARY, CONTENT);
  }

  @Test(expected = IllegalAccessException.class)
  public void createPersonalNoteWhenNoAuthenticatedUserShouldThrowException() throws Exception { // NOSONAR
    NoteMcpTool anonymousTool = new TestableNoteMcpTool() {
      @Override
      public String getCurrentUserName() {
        return null;
      }
    };

    anonymousTool.createPersonalNote(TITLE, SUMMARY, CONTENT);
  }

  @Test
  public void createPersonalNoteShouldCreateNoteAtRootOfOwnNotebook() throws Exception { // NOSONAR
    Wiki wiki = mockPersonalWiki(USER);
    mockPersonalNotesSite();
    Page root = mockPersonalPage("1", "Root", USER);
    Page created = mockPersonalPage(String.valueOf(NOTE_ID), TITLE, USER);

    when(wikiService.getWikiByTypeAndOwner(USER_WIKI_TYPE, USER)).thenReturn(wiki);
    when(wiki.getWikiHome()).thenReturn(root);
    when(noteService.getNoteById("1")).thenReturn(root);
    when(wikiService.getDefaultWikiSyntaxId()).thenReturn("xhtml/1.0");
    String rootName = root.getName();
    when(noteService.createNote(eq(wiki), eq(rootName), any(Page.class), eq(currentIdentity), eq(false), eq(true)))
                                                                                                                   .thenReturn(created);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(created);
    when(noteService.canViewNote(created, USER)).thenReturn(true);
    when(noteService.canEditNote(created, USER)).thenReturn(true);

    NoteModel result = runWithStaticMocks(() -> tool.createPersonalNote(TITLE, SUMMARY, LINKED_MENTION));

    assertEquals(NOTE_ID, result.noteId());
    assertEquals(TITLE, result.title());
    // A personal note has no permanent link: it is linked under the node
    // hosting the Notes application in the user's personal workspace
    assertEquals("https://meeds.test/portal/myworkspace/dashboard/notes/" + NOTE_ID, result.url());
    ArgumentCaptor<Page> noteCaptor = ArgumentCaptor.forClass(Page.class);
    verify(noteService).createNote(eq(wiki), eq(rootName), noteCaptor.capture(), eq(currentIdentity), eq(false), eq(true));
    Page note = noteCaptor.getValue();
    assertEquals(TITLE, note.getTitle());
    assertEquals("<p>Ask @john</p>", note.getContent());
    assertEquals(SUMMARY, note.getProperties().getSummary());
    assertEquals(USER, note.getAuthor());
    assertEquals(USER, note.getOwner());
    assertEquals(USER_WIKI_TYPE, note.getWikiType());
    assertEquals(USER, note.getWikiOwner());
    verify(wikiService, never()).createWiki(anyString(), anyString());
  }

  /**
   * A personal note is linked only when a portal site of the user hosts a
   * notes node: without one the url is left out instead of failing the call.
   */
  @Test
  public void getNoteWhenPersonalAndNoSiteHostsNotesShouldReturnNoUrl() throws Exception { // NOSONAR
    Page note = mockPersonalPage(String.valueOf(NOTE_ID), TITLE, USER);
    PortalConfig site = new PortalConfig(PortalConfig.PORTAL_TYPE, "dw");
    UserNode rootNode = mockUserNode("default", null, List.of(mockUserNode("tasks", "tasks", List.of())));

    when(layoutService.getSites(any())).thenReturn(List.of(site));
    when(portalConfigService.getSiteRootNode(PortalConfig.PORTAL_TYPE, "dw", USER, false)).thenReturn(rootNode);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);

    NoteModel result = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, null));

    assertEquals(NOTE_ID, result.noteId());
    assertNull(result.url());
  }

  /**
   * A site whose navigation can't be read, or that the user can't access, is
   * skipped and the next site still links the personal note.
   */
  @Test
  public void getNoteWhenFirstSitesHaveNoNavigationShouldLinkThroughTheNextSite() throws Exception { // NOSONAR
    Page note = mockPersonalPage(String.valueOf(NOTE_ID), TITLE, USER);
    PortalConfig unreadableSite = new PortalConfig(PortalConfig.PORTAL_TYPE, "dw");
    PortalConfig inaccessibleSite = new PortalConfig(PortalConfig.PORTAL_TYPE, "global");
    PortalConfig personalSite = new PortalConfig(PortalConfig.PORTAL_TYPE, "myworkspace");
    UserNode notesNode = mockUserNode("notes", "dashboard/notes", List.of());
    UserNode dashboardNode = mockUserNode("dashboard", "dashboard", List.of(notesNode));
    UserNode personalRoot = mockUserNode("default", null, List.of(dashboardNode));

    when(layoutService.getSites(any())).thenReturn(List.of(unreadableSite, inaccessibleSite, personalSite));
    when(portalConfigService.getSiteRootNode(PortalConfig.PORTAL_TYPE, "dw", USER, false))
                                                                                          .thenThrow(new IllegalStateException("navigation unavailable"));
    when(portalConfigService.getSiteRootNode(PortalConfig.PORTAL_TYPE, "global", USER, false)).thenReturn(null);
    when(portalConfigService.getSiteRootNode(PortalConfig.PORTAL_TYPE, "myworkspace", USER, false)).thenReturn(personalRoot);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);

    NoteModel result = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, null));

    assertEquals("https://meeds.test/portal/myworkspace/dashboard/notes/" + NOTE_ID, result.url());
  }

  /**
   * The page hosting the Notes application depends on the caller, not on the
   * note: a search over personal notes looks it up once, however many notes
   * and breadcrumb levels it links.
   */
  @Test
  public void searchNotesWhenPersonalShouldResolveNotesPathOnce() throws Exception { // NOSONAR
    SearchResult parentResult = mock(SearchResult.class);
    SearchResult childResult = mock(SearchResult.class);
    ObjectPageList wikiSearchResult = mock(ObjectPageList.class);
    Page parent = mockPersonalPage(String.valueOf(NOTE_ID), "Parent", USER);
    Page child = mockPersonalPage(String.valueOf(NOTE_ID + 1), "Child", USER);
    lenient().when(child.getParentPageId()).thenReturn(String.valueOf(NOTE_ID));
    mockPersonalNotesSite();

    when(parentResult.getId()).thenReturn(NOTE_ID);
    when(childResult.getId()).thenReturn(NOTE_ID + 1);
    when(wikiSearchResult.getAll()).thenReturn(List.of(parentResult, childResult));
    when(noteService.search(any(WikiSearchData.class))).thenReturn(wikiSearchResult);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(parent);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID + 1), eq(currentIdentity), eq(null), eq(null))).thenReturn(child);
    when(noteService.canViewNote(parent, USER)).thenReturn(true);
    when(noteService.canViewNote(child, USER)).thenReturn(true);

    List<NoteSearchHitModel> result = runWithConversationAndStaticMocks(() -> tool.searchNotes("note",
                                                                                                null,
                                                                                                null,
                                                                                                null,
                                                                                                false)).notes();

    String notesUrl = "https://meeds.test/portal/myworkspace/dashboard/notes/";
    assertEquals(2, result.size());
    assertEquals(notesUrl + NOTE_ID, result.get(0).url());
    assertEquals(notesUrl + (NOTE_ID + 1), result.get(1).url());
    assertNull(result.get(0).space());
    // Two notes linked, one navigation lookup
    verify(layoutService, times(1)).getSites(any());
    verify(portalConfigService, times(1)).getSiteRootNode(PortalConfig.PORTAL_TYPE, "dw", USER, false);
    verify(portalConfigService, times(1)).getSiteRootNode(PortalConfig.PORTAL_TYPE, "myworkspace", USER, false);
  }

  @Test
  public void createPersonalNoteShouldCreateNotebookOnFirstUse() throws Exception { // NOSONAR
    Wiki wiki = mockPersonalWiki(USER);
    Page root = mockPersonalPage("1", "Root", USER);
    Page created = mockPersonalPage(String.valueOf(NOTE_ID), TITLE, USER);

    // Not found on the first lookup, found once created (the second lookup
    // happens when the note is written into the notebook)
    when(wikiService.getWikiByTypeAndOwner(USER_WIKI_TYPE, USER)).thenReturn(null, wiki);
    when(wikiService.createWiki(USER_WIKI_TYPE, USER)).thenReturn(wiki);
    when(wiki.getWikiHome()).thenReturn(root);
    when(noteService.getNoteById("1")).thenReturn(root);
    when(wikiService.getDefaultWikiSyntaxId()).thenReturn("xhtml/1.0");
    String rootName = root.getName();
    when(noteService.createNote(eq(wiki), eq(rootName), any(Page.class), eq(currentIdentity), eq(false), eq(true)))
                                                                                                                   .thenReturn(created);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(created);
    when(noteService.canViewNote(created, USER)).thenReturn(true);
    when(noteService.canEditNote(created, USER)).thenReturn(true);

    NoteModel result;
    try (MockedStatic<RequestLifeCycle> lifeCycle = mockStatic(RequestLifeCycle.class)) {
      result = runWithStaticMocks(() -> tool.createPersonalNote(TITLE, SUMMARY, CONTENT));
      lifeCycle.verify(RequestLifeCycle::restartTransaction);
    }

    assertEquals(NOTE_ID, result.noteId());
    verify(wikiService).createWiki(USER_WIKI_TYPE, USER);
    verify(wikiService, never()).createWiki(eq(USER_WIKI_TYPE), eq(OTHER_USER));
  }

  /**
   * ACL pin: the target notebook is the authenticated user's, whatever the
   * caller passes. Every free-text argument carries another user's name, and
   * that user's notebook exists: none of the arguments may become the notebook
   * owner, so that user's notebook is never looked up nor written to.
   */
  @Test
  public void createPersonalNoteShouldNeverTargetAnotherUsersNotebook() throws Exception { // NOSONAR
    Wiki ownWiki = mockPersonalWiki(USER);
    Wiki otherWiki = mockPersonalWiki(OTHER_USER);
    Page ownRoot = mockPersonalPage("1", "Root", USER);
    Page otherRoot = mockPersonalPage("2", "Root", OTHER_USER);
    Page created = mockPersonalPage(String.valueOf(NOTE_ID), OTHER_USER, USER);

    when(wikiService.getWikiByTypeAndOwner(USER_WIKI_TYPE, USER)).thenReturn(ownWiki);
    lenient().when(wikiService.getWikiByTypeAndOwner(USER_WIKI_TYPE, OTHER_USER)).thenReturn(otherWiki);
    when(ownWiki.getWikiHome()).thenReturn(ownRoot);
    lenient().when(otherWiki.getWikiHome()).thenReturn(otherRoot);
    when(noteService.getNoteById("1")).thenReturn(ownRoot);
    lenient().when(noteService.getNoteById("2")).thenReturn(otherRoot);
    when(wikiService.getDefaultWikiSyntaxId()).thenReturn("xhtml/1.0");
    when(noteService.createNote(any(Wiki.class), anyString(), any(Page.class), eq(currentIdentity), eq(false), eq(true)))
                                                                                                                       .thenReturn(created);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(created);
    when(noteService.canViewNote(created, USER)).thenReturn(true);
    when(noteService.canEditNote(created, USER)).thenReturn(true);

    runWithStaticMocks(() -> tool.createPersonalNote(OTHER_USER, OTHER_USER, OTHER_USER));

    verify(wikiService, never()).getWikiByTypeAndOwner(USER_WIKI_TYPE, OTHER_USER);
    verify(wikiService, never()).createWiki(anyString(), anyString());
    verify(noteService, never()).createNote(eq(otherWiki), anyString(), any(Page.class), any(), anyBoolean(), anyBoolean());
    String ownRootName = ownRoot.getName();
    ArgumentCaptor<Page> noteCaptor = ArgumentCaptor.forClass(Page.class);
    verify(noteService).createNote(eq(ownWiki), eq(ownRootName), noteCaptor.capture(), eq(currentIdentity), eq(false), eq(true));
    assertEquals(USER, noteCaptor.getValue().getWikiOwner());
    assertEquals(USER, noteCaptor.getValue().getOwner());
    assertEquals(USER, noteCaptor.getValue().getAuthor());
  }

  @Test(expected = IllegalArgumentException.class)
  public void createChildNoteWhenParentNoteIdNullShouldThrowException() throws Exception { // NOSONAR
    tool.createChildNote(null, TITLE, SUMMARY, CONTENT);
  }

  @Test
  public void createChildNoteShouldCreateNoteUnderParentNote() throws Exception { // NOSONAR
    Page parent = mockPage(String.valueOf(PARENT_NOTE_ID), "Parent");
    Page created = mockPage(String.valueOf(NOTE_ID), TITLE);
    Wiki wiki = mockWiki();

    when(noteService.getNoteByIdAndLang(eq(PARENT_NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(parent);
    when(noteService.canViewNote(parent, USER)).thenReturn(true);
    when(wikiService.getWikiByTypeAndOwner(parent.getWikiType(), parent.getWikiOwner())).thenReturn(wiki);
    when(wikiService.getDefaultWikiSyntaxId()).thenReturn("xhtml/1.0");
    String parentName = parent.getName();
    when(noteService.createNote(eq(wiki), eq(parentName), any(Page.class), eq(currentIdentity), eq(false), eq(true)))
                                                                                                                     .thenReturn(created);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(created);
    when(noteService.canViewNote(created, USER)).thenReturn(true);
    when(noteService.canEditNote(created, USER)).thenReturn(true);

    NoteModel result = runWithStaticMocks(() -> tool.createChildNote(PARENT_NOTE_ID, TITLE, SUMMARY, LINKED_MENTION));

    assertEquals(NOTE_ID, result.noteId());
    verify(noteService).createNote(eq(wiki),
                                   eq(parentName),
                                   argThat(note -> "<p>Ask @john</p>".equals(note.getContent())),
                                   eq(currentIdentity),
                                   eq(false),
                                   eq(true));
  }

  @Test
  public void updateNoteWhenNoteIsDeletedShouldThrowException() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(note.isDeleted()).thenReturn(true);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    lenient().when(noteService.canViewNote(note, USER)).thenReturn(true);
    lenient().when(noteService.canEditNote(note, USER)).thenReturn(true);

    assertThrows(ObjectNotFoundException.class, () -> tool.updateNote(NOTE_ID, OTHER_TITLE, CONTENT, null));
    verify(noteService, never()).updateNote(any(Page.class), any(PageUpdateType.class), any());
  }

  @Test(expected = IllegalAccessException.class)
  public void updateNoteWhenUserCannotEditShouldThrowException() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(false);

    tool.updateNote(NOTE_ID, OTHER_TITLE, CONTENT, null);
  }

  @Test
  public void updateNoteShouldUpdateTitleAndContent() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.updateNote(eq(note), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity)))
                                                                                                               .thenReturn(note);

    NoteModel result = runWithStaticMocks(() -> tool.updateNote(NOTE_ID, OTHER_TITLE, CONTENT, null));

    assertEquals(NOTE_ID, result.noteId());
    verify(note).setTitle(OTHER_TITLE);
    verify(note, atLeastOnce()).setContent("<p>Content</p>");
    verify(noteService).createVersionOfNote(note, USER, true);
    verify(noteService).removeDraftOfNote(any(WikiPageParams.class), eq(null));
  }

  @Test
  public void noteChangesShouldWriteTheAcceptedOnesInOneVersion() throws Exception { // NOSONAR
    Page note = mockEditableNote("<p>Date: 10 January.</p><p>Budget: 40 euros.</p><p>Place: Paris.</p>");
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("Date: 10 January.", "Date: 17 January.", null, null),
                                            new NoteChangeModel("Budget: 40 euros.", "Budget: 50 euros.", false, null),
                                            new NoteChangeModel("Place: Rome.", "Place: Nice.", false, null),
                                            new NoteChangeModel("Place: Paris.", "<b>Bring</b> your laptop.", true, null));

    NoteChangesResultModel result = runWithStaticMocks(() -> tool.writeNoteChanges(NOTE_ID, changes, null, Set.of(4, 1, 3)));

    verify(note).setContent("<p>Date: 17 January.</p><p>Budget: 40 euros.</p><p>Place: Paris.</p>\n<p><b>Bring</b> your laptop.</p>");
    verify(note, never()).setTitle(any());
    verify(noteService).createVersionOfNote(note, USER, true);
    verify(noteService).removeDraftOfNote(any(WikiPageParams.class), eq(null));
    assertEquals(2, result.written());
    assertEquals(1, result.rejected());
    assertEquals(List.of(3), result.notMade().stream().map(NoteChangeNotMadeModel::number).toList());
  }

  @Test
  public void noteChangesShouldWriteNothingWithoutAChoice() throws Exception { // NOSONAR
    mockEditableNote("<p>One.</p>");
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("One.", "Two.", false, null));
    for (Set<Integer> accepted : Arrays.asList(null, Set.<Integer> of(), Set.of(0), Set.of(1, 2))) {
      assertThrows(IllegalArgumentException.class, () -> tool.writeNoteChanges(NOTE_ID, changes, null, accepted));
    }
    assertThrows(IllegalArgumentException.class,
                 () -> tool.writeNoteChanges(NOTE_ID, Collections.nCopies(11, changes.get(0)), null, Set.of(1)));
    verify(noteService, never()).createVersionOfNote(any(), any(), anyBoolean());
  }

  /**
   * A passage moved under another heading while the card waited is left as it
   * is, and the others are written.
   *
   * @throws Exception when a stub fails
   */
  @Test
  public void aPassageNowUnderAnotherHeadingIsLeft() throws Exception { // NOSONAR
    mockEditableNote("<h2>Cost</h2><p>One.</p><h2>Place</h2><p>Two.</p>");
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("One.", "1.", false, "Cost"),
                                            new NoteChangeModel("Two.", "2.", false, "Cost"));

    NoteChangesResultModel result = runWithStaticMocks(() -> tool.writeNoteChanges(NOTE_ID, changes, null, Set.of(1, 2)));

    assertEquals(1, result.written());
    assertEquals(2, result.notMade().getFirst().number());
    assertTrue(result.notMade().getFirst().reason().contains("under the heading 'Place'"));
  }

  @Test
  public void noteChangesShouldWriteNoVersionWhenNoneCanBeMade() throws Exception { // NOSONAR
    mockEditableNote("<p>One.</p>");
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("Two.", "Three.", false, null));
    assertThrows(ToolRefusalException.class,
                 () -> runWithStaticMocks(() -> tool.writeNoteChanges(NOTE_ID, changes, null, Set.of(1))));
    verify(noteService, never()).updateNote(any(Page.class), any(PageUpdateType.class), any());
    verify(noteService, never()).createVersionOfNote(any(), any(), anyBoolean());
  }

  @Test
  public void noteChangesShouldBeRefusedToAUserWhoCannotEdit() throws Exception { // NOSONAR
    Page note = mockEditableNote("<p>One.</p>");
    when(noteService.canEditNote(note, USER)).thenReturn(false);
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("One.", "Two.", false, null));
    assertThrows(IllegalAccessException.class, () -> tool.writeNoteChanges(NOTE_ID, changes, null, Set.of(1)));
    verify(noteService, never()).createVersionOfNote(any(), any(), anyBoolean());
  }

  @Test
  public void noteChangesShouldSanitizeTheNewTextAndKeepItsMentions() throws Exception { // NOSONAR
    Page note = mockEditableNote("<p>Owner: @member:9 today.</p><p>Read it.</p>");
    String role = "<a class=\"user-suggester group-role-mention\" data-identity-id=\"9\" data-role=\"member\">Members</a>";
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("Owner: " + role + " today.", "Owner: " + role + " and @john today.", false, null),
                                            new NoteChangeModel("Read it.",
                                                                "Read <a href=\"javascript:alert(1)\" onclick=\"x()\">this</a>.",
                                                                false,
                                                                null));

    runWithStaticMocks(() -> tool.writeNoteChanges(NOTE_ID, changes, null, Set.of(1, 2)));

    ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
    verify(note).setContent(content.capture());
    assertTrue(content.getValue(), content.getValue().startsWith("<p>Owner: @member:9 and @john today.</p><p>Read "));
    assertFalse(content.getValue(), content.getValue().contains("javascript") || content.getValue().contains("onclick"));
  }

  @Test
  public void noteChangesShouldBeWrittenInTheTranslationTheyQuote() throws Exception { // NOSONAR
    Page note = mockEditableNote("<p>One.</p>");
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    when(frNote.getLang()).thenReturn("fr");
    when(frNote.getContent()).thenReturn("<p>Un.</p>");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("Un.", "Deux.", false, null));

    NoteChangesResultModel result = runWithStaticMocks(() -> tool.writeNoteChanges(NOTE_ID, changes, "fr", Set.of(1)));

    assertEquals(1, result.written());
    // the default text is saved as it is, before the translation is written
    InOrder order = inOrder(note, noteService);
    order.verify(noteService).updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE, currentIdentity);
    order.verify(note).setTitle("Note FR");
    order.verify(note).setContent("<p>Un.</p>");
    order.verify(note).setLang("fr");
    order.verify(note).setContent("<p>Deux.</p>");
    order.verify(noteService).createVersionOfNote(note, USER, true);
    order.verify(noteService).removeDraftOfNote(any(WikiPageParams.class), eq("fr"));
    verify(note, times(2)).setContent(any());
  }

  @Test
  public void noteChangesShouldNotBeWrittenInATranslationTheNoteDoesNotHave() throws Exception { // NOSONAR
    Page note = mockEditableNote("<p>One.</p>");
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("One.", "Two.", false, null));
    // the note service may answer with the default text, or nothing
    for (Page answer : Arrays.asList(note, null)) {
      when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("de"))).thenReturn(answer);
      assertThrows(ObjectNotFoundException.class,
                   () -> runWithStaticMocks(() -> tool.writeNoteChanges(NOTE_ID, changes, "de", Set.of(1))));
    }
    verify(noteService, never()).updateNote(any(Page.class), any(PageUpdateType.class), any());
    verify(noteService, never()).createVersionOfNote(any(), any(), anyBoolean());
  }

  /**
   * The accepted changes are the ones the server tells beside the call, and
   * none is when it tells nothing.
   */
  @Test
  public void suggestNoteChangesShouldWriteWhatTheServerSaysIsAccepted() throws Exception { // NOSONAR
    String stored = "<p>One.</p><p>Two.</p>";
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("One.", "1.", false, null), new NoteChangeModel("Two.", "2.", false, null));
    Page note = mockEditableNote(stored);

    assertThrows(IllegalArgumentException.class, () -> tool.suggestNoteChanges(NOTE_ID, changes, null));
    suggest(new AcceptedItems(false, List.of(3)), changes, IllegalArgumentException.class);
    suggest(AcceptedItems.ALL, null, IllegalArgumentException.class);
    verify(note, never()).setContent(any());

    suggest(new AcceptedItems(false, List.of(2)), changes, null);
    verify(note).setContent("<p>One.</p><p>2.</p>");
    suggest(AcceptedItems.ALL, changes, null);
    verify(note).setContent("<p>1.</p><p>2.</p>");
  }

  /**
   * Bold typed with stars is written in bold, unless the passage shows such
   * marks itself.
   */
  @Test
  public void suggestNoteChangesShouldWriteStarsAsBold() throws Exception { // NOSONAR
    Page note = mockEditableNote("<p>Due Monday.</p><p>Note: 5 * 3 boxes.</p>");
    suggest(AcceptedItems.ALL,
            List.of(new NoteChangeModel("Due Monday.", "Due **Friday**.", false, null),
                    new NoteChangeModel("Note: 5 * 3 boxes.", "Note: 5 * 4 *big* boxes.", false, null)),
            null);
    ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
    verify(note).setContent(content.capture());
    assertEquals("<p>Due <strong>Friday</strong>.</p><p>Note: 5 * 4 *big* boxes.</p>", content.getValue());
  }

  /**
   * The changes are read by the converter the server calls tools with, what a
   * model leaves out included. Mutant: a field's name in JSON lost.
   */
  @Test
  public void theChangesShouldBeReadAsTheServerReadsThem() {
    Object read = new JsonHelper().fromJson("""
        [{"passage": "One.", "new_text": "Two.", "new_paragraph": true, "heading": "Plan"}, {"passage": "Three.", "new_text": "Four."}]
        """, new ParameterizedTypeReference<List<NoteChangeModel>>() { }.getType());
    assertEquals(List.of(new NoteChangeModel("One.", "Two.", true, "Plan"), new NoteChangeModel("Three.", "Four.", null, null)), read);
  }

  @Test
  public void suggestNoteChangesShouldNotTellTheMessageOfAFailedSave() throws Exception { // NOSONAR
    Page note = mockEditableNote("<p>One.</p>");
    when(noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE, currentIdentity)).thenThrow(new IllegalStateException("SQL"));
    List<NoteChangeModel> changes = List.of(new NoteChangeModel("One.", "Two.", false, null));
    IllegalStateException e = assertThrows(IllegalStateException.class,
                                           () -> tool.writeNoteChanges(NOTE_ID, changes, null, Set.of(1)));
    assertFalse(e.getMessage(), e.getMessage().contains("SQL"));
    assertFalse(e instanceof ToolRefusalException);
  }

  /**
   * Once the text is stored, a later step that fails never tells that nothing
   * was saved. Mutant: only the unchecked exceptions caught.
   */
  @Test
  public void suggestNoteChangesShouldTellThatASaveWithoutItsDraftRemovedMayBePartial() throws Exception { // NOSONAR
    Page note = mockEditableNote("<p>One.</p>");
    when(noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE, currentIdentity)).thenReturn(note);
    // social throws this checked exception when the draft is already gone
    doThrow(new ObjectNotFoundException("SQL")).when(noteService).removeDraftOfNote(any(WikiPageParams.class), any());
    assertSaveMayBePartial(List.of(new NoteChangeModel("One.", "Two.", false, null)));
    verify(noteService).createVersionOfNote(note, USER, true);
  }

  @Test
  public void suggestNoteChangesShouldTellThatASaveWithoutItsVersionMayBePartial() throws Exception { // NOSONAR
    Page note = mockEditableNote("<p>One.</p>");
    when(noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE, currentIdentity)).thenReturn(note);
    doThrow(new IllegalStateException("SQL")).when(noteService).createVersionOfNote(note, USER, true);
    assertSaveMayBePartial(List.of(new NoteChangeModel("One.", "Two.", false, null)));
    verify(noteService, never()).removeDraftOfNote(any(WikiPageParams.class), any());
  }

  private void assertSaveMayBePartial(List<NoteChangeModel> changes) {
    IllegalStateException e = assertThrows(IllegalStateException.class,
                                           () -> tool.writeNoteChanges(NOTE_ID, changes, null, Set.of(1)));
    assertTrue(e.getMessage(), e.getMessage().contains("may be saved"));
    assertTrue(e.getMessage(), e.getMessage().contains("Read the note again"));
    assertFalse(e.getMessage(), e.getMessage().contains("SQL"));
  }

  /**
   * Calls the tool as the server does, with the accepted changes beside.
   *
   * @param acceptedItems the accepted changes
   * @param changes the changes proposed
   * @param refusal the exception expected, null for none
   */
  private void suggest(AcceptedItems acceptedItems, List<NoteChangeModel> changes, Class<? extends Exception> refusal) {
    McpToolUtils.callWithAcceptedItems(acceptedItems, () -> {
      if (refusal == null) {
        try {
          return String.valueOf(tool.suggestNoteChanges(NOTE_ID, changes, null).written());
        } catch (IllegalAccessException | ObjectNotFoundException e) {
          throw new IllegalStateException(e);
        }
      }
      return assertThrows(refusal, () -> tool.suggestNoteChanges(NOTE_ID, changes, null)).getMessage();
    });
  }

  /**
   * @param content the note's stored content
   * @return a note the current user can edit
   */
  private Page mockEditableNote(String content) throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    lenient().when(note.getContent()).thenReturn(content);
    lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    lenient().when(noteService.canViewNote(note, USER)).thenReturn(true);
    lenient().when(noteService.canEditNote(note, USER)).thenReturn(true);
    lenient().when(noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE, currentIdentity)).thenReturn(note);
    return note;
  }

  @Test
  public void updateNoteShouldWriteTheMentionLinksItReadBackAsMentions() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.updateNote(eq(note), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity))).thenReturn(note);
    String read = "<p><a class=\"user-suggester\" href=\"http://localhost/portal/dw/profile/john\" target=\"_parent\""
        + " v-identity-popover=\"{username: 'john',fullName: 'John'}\">John</a> and"
        + " <a href=\"/portal/dw/profile/paul\" class=\"user-suggester\">Paul</a>, see"
        + " <a class=\"user-suggester group-role-mention\" href=\"/portal/g/x\" data-identity-id=\"9\" data-role=\"member\">"
        + "<i class=\"fa\"></i><span>Members</span></a></p><p><a href=\"/portal/dw/profile/mary\">Mary's page</a></p>";

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, null, read, null));

    verify(note, atLeastOnce()).setContent("<p><p>@john and @paul , see @member:9</p>"
        + "<p><a href=\"/portal/dw/profile/mary\">Mary's page</a></p></p>");
  }

  @Test
  public void updateNoteShouldWriteAMentionLinkWithEscapedQuotesBackAsAMention() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE, currentIdentity)).thenReturn(note);
    // as a model wrote it: the quotes of the link escaped twice in its arguments
    String written = "<p><a class=\\\"user-suggester\\\" href=\\\"http://localhost:8080/portal/dw/profile/john\\\""
        + " target=\\\"_parent\\\" v-identity-popover=\\\"{id: '47',username: 'john',fullName: 'John'}\\\">John</a> when?"
        + " <a class=\\\"user-suggester group-role-mention\\\" data-identity-id=\\\"9\\\" data-role=\\\"member\\\">Members</a></p>";
    String sample = """
        <pre><code>&lt;a class=\\"user-suggester\\" href=\\"/portal/dw/profile/paul\\"&gt; say \\"hi\\"</code></pre>
        ```java
        String s = "<a class=\\"user-suggester\\" href=\\"/portal/dw/profile/paul\\">Paul</a>";
        ```""";

    // backticks typed as text in a paragraph open no code block
    String backticks = "\n<p>```</p><p><a class=\"user-suggester\" href=\"/portal/dw/profile/mary\">Mary</a></p><p>```</p>";

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, null, written + sample + backticks, null));

    verify(note, atLeastOnce()).setContent("<p><p>@john when? @member:9</p>" + sample
        + "\n<p>```</p><p>@mary</p><p>```</p></p>");
  }

  @Test
  public void updateNoteWithLanguageShouldWriteTheMentionLinksBackAsMentions() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    lenient().when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.updateNote(eq(note), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity))).thenReturn(note);
    String read = "<p><a class=\"user-suggester\" href=\"/portal/dw/profile/john?tab=1#top\">John</a></p>";

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, null, read, "fr"));

    verify(note, atLeastOnce()).setContent("<p><p>@john</p></p>");
  }

  @Test
  public void updateNoteShouldLeaveAMentionLinkThatNamesNobodyAsItIs() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.updateNote(eq(note), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity))).thenReturn(note);
    String read = "<p><a class=\"user-suggester\" href=\"https://example.org/john\">John</a>"
        + " <a class=\"user-suggester\">Paul</a>"
        + " <a class=\"user-suggester\" href=\"/portal/dw/search?q=/profile/mary\">Mary</a>"
        + " <a class=\"user-suggester group-role-mention\" data-role=\"member\" href=\"/portal/g/x\">Members</a></p>";

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, null, read, null));

    verify(note, atLeastOnce()).setContent("<p>" + read + "</p>");
  }

  @Test
  public void updateNoteWithLanguageShouldSetLanguage() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    lenient().when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.updateNote(eq(note), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity)))
                                                                                                               .thenReturn(note);

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, "FR title", "FR content", "fr"));

    verify(note).setLang("fr");
    verify(noteService).removeDraftOfNote(any(WikiPageParams.class), eq("fr"));
  }

  // Regression for EXO-88373: editing a translation must not clobber that
  // translation's OWN cover with the default's. The "fr" version already has its
  // own distinct featured image (600); updating it in "fr" must keep 600, never
  // copy the default's (500).
  @Test
  public void updateNoteWithLanguageShouldPreserveExistingTranslationCover() throws Exception { // NOSONAR
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    NotePageProperties frProperties = new NotePageProperties();
    NoteFeaturedImage frCover = new NoteFeaturedImage();
    frCover.setId(600L);
    frProperties.setFeaturedImage(frCover);
    lenient().when(frNote.getProperties()).thenReturn(frProperties);

    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePageProperties defaultProperties = new NotePageProperties();
    NoteFeaturedImage defaultCover = new NoteFeaturedImage();
    defaultCover.setId(500L);
    defaultProperties.setFeaturedImage(defaultCover);
    lenient().when(defaultNote.getProperties()).thenReturn(defaultProperties);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.canViewNote(defaultNote, USER)).thenReturn(true);
    when(noteService.canEditNote(defaultNote, USER)).thenReturn(true);
    lenient().when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.updateNote(eq(defaultNote), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity)))
                                                                                                                     .thenReturn(defaultNote);

    ArgumentCaptor<NotePageProperties> captor = ArgumentCaptor.forClass(NotePageProperties.class);

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, null, null, "fr"));

    verify(defaultNote).setProperties(captor.capture());
    assertEquals(Long.valueOf(600L), captor.getValue().getFeaturedImage().getId());
  }

  // A brand-new translation (no per-language properties yet) still inherits the
  // default's cover (500).
  @Test
  public void updateNoteWithLanguageNewTranslationShouldInheritDefaultCover() throws Exception { // NOSONAR
    // no "fr" version yet: getNoteByIdAndLang falls back to the default page and
    // leaves its lang unset, which is how a brand-new translation is recognised
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note");
    lenient().when(frNote.getProperties()).thenReturn(null);

    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePageProperties defaultProperties = new NotePageProperties();
    NoteFeaturedImage defaultCover = new NoteFeaturedImage();
    defaultCover.setId(500L);
    defaultProperties.setFeaturedImage(defaultCover);
    lenient().when(defaultNote.getProperties()).thenReturn(defaultProperties);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.canViewNote(defaultNote, USER)).thenReturn(true);
    when(noteService.canEditNote(defaultNote, USER)).thenReturn(true);
    lenient().when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.updateNote(eq(defaultNote), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity)))
                                                                                                                     .thenReturn(defaultNote);

    ArgumentCaptor<NotePageProperties> captor = ArgumentCaptor.forClass(NotePageProperties.class);

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, null, null, "fr"));

    verify(defaultNote).setProperties(captor.capture());
    assertEquals(Long.valueOf(500L), captor.getValue().getFeaturedImage().getId());
  }

  // EXO-90294: a blank language is the note's OWN default version. The read
  // used to fall back to the caller's profile locale, so an update with no
  // language wrote that translation's text onto the main note.
  @Test
  public void updateNoteWithoutLanguageShouldUpdateTheDefaultNoteNotTheCallerLocaleTranslation() throws Exception { // NOSONAR
    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");
    // the caller's profile locale is "en" and the note has an "en" translation
    Page localeNote = mockPage(String.valueOf(NOTE_ID), "Note EN");
    lenient().when(localeNote.getLang()).thenReturn("en");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("en"))).thenReturn(localeNote);
    when(noteService.canViewNote(defaultNote, USER)).thenReturn(true);
    when(noteService.canEditNote(defaultNote, USER)).thenReturn(true);
    lenient().when(noteService.canViewNote(localeNote, USER)).thenReturn(true);
    lenient().when(noteService.canEditNote(localeNote, USER)).thenReturn(true);
    when(noteService.updateNote(eq(defaultNote), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity)))
                                                                                                                     .thenReturn(defaultNote);
    lenient().when(noteService.updateNote(eq(localeNote), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity)))
                                                                                                                              .thenReturn(localeNote);

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, OTHER_TITLE, null, null));

    verify(defaultNote).setTitle(OTHER_TITLE);
    verify(noteService).updateNote(eq(defaultNote), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity));
    verify(noteService).createVersionOfNote(defaultNote, USER, true);
    verify(localeNote, never()).setTitle(anyString());
    verify(noteService, never()).updateNote(eq(localeNote), any(PageUpdateType.class), eq(currentIdentity));
  }

  // EXO-90294: building a translation can take two calls; the second must start
  // from the translation the first wrote, not from the default note.
  @Test
  public void updateNoteWithLanguageShouldKeepTheTranslationsOwnTitleWhenOnlyTheContentChanges() throws Exception { // NOSONAR
    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Titre FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    lenient().when(frNote.getContent()).thenReturn("<p>contenu</p>");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.canViewNote(defaultNote, USER)).thenReturn(true);
    when(noteService.canEditNote(defaultNote, USER)).thenReturn(true);
    lenient().when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.updateNote(eq(defaultNote), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity)))
                                                                                                                     .thenReturn(defaultNote);

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, null, "nouveau contenu", "fr"));

    // the version write carries the translation's own title, and the new content
    verify(defaultNote).setTitle("Titre FR");
    verify(defaultNote).setContent("<p>nouveau contenu</p>");
    verify(defaultNote).setLang("fr");
    verify(noteService).createVersionOfNote(defaultNote, USER, true);
  }

  @Test
  public void publishNoteShouldPublishAndReturnActivity() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    ActivityModel activityModel = mock(ActivityModel.class);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.updateNote(eq(note), eq(PageUpdateType.PUBLISH), eq(currentIdentity))).thenReturn(note);

    ActivityModel result = runWithStaticMocksWithActivity(activityModel, () -> tool.publishNote(NOTE_ID));

    assertNotNull(result);
    verify(note).setToBePublished(true);
    verify(noteService).updateNote(note, PageUpdateType.PUBLISH, currentIdentity);
  }

  @Test
  public void publishNoteShouldDelegateToThePublicationPluginHandlingTheNote() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePublicationPlugin notHandlingPlugin = mock(NotePublicationPlugin.class);
    NotePublicationPlugin handlingPlugin = mock(NotePublicationPlugin.class);
    publicationPluginList.add(notHandlingPlugin);
    publicationPluginList.add(handlingPlugin);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(handlingPlugin.publishNote(note, currentIdentity)).thenReturn(PLUGIN_ACTIVITY_ID);

    ActivityModel activityModel = mock(ActivityModel.class);
    ActivityModel result;
    try (MockedStatic<ActivityToolUtils> activities = mockStatic(ActivityToolUtils.class)) {
      activities.when(() -> ActivityToolUtils.toActivityModel(any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              eq(PLUGIN_ACTIVITY_ID),
                                                              any(),
                                                              any()))
                .thenReturn(activityModel);
      result = runWithStaticMocks(() -> tool.publishNote(NOTE_ID));
    }

    assertEquals(activityModel, result);
    verify(notHandlingPlugin).publishNote(note, currentIdentity);
    verify(note, never()).setToBePublished(true);
    verify(noteService, never()).updateNote(any(Page.class), eq(PageUpdateType.PUBLISH), any(Identity.class));
  }

  @Test
  public void publishNoteShouldUseLegacyPublicationWhenNoPluginHandlesTheNote() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePublicationPlugin notHandlingPlugin = mock(NotePublicationPlugin.class);
    publicationPluginList.add(notHandlingPlugin);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);

    runWithStaticMocksWithActivity(mock(ActivityModel.class), () -> tool.publishNote(NOTE_ID));

    verify(notHandlingPlugin).publishNote(note, currentIdentity);
    verify(note).setToBePublished(true);
    verify(noteService).updateNote(note, PageUpdateType.PUBLISH, currentIdentity);
  }

  @Test(expected = IllegalAccessException.class)
  public void publishNoteShouldNotFallBackToLegacyPublicationWhenAPluginRefusesIt() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePublicationPlugin refusingPlugin = mock(NotePublicationPlugin.class);
    publicationPluginList.add(refusingPlugin);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(refusingPlugin.publishNote(note, currentIdentity)).thenThrow(new IllegalAccessException("refused"));

    try {
      runWithStaticMocks(() -> tool.publishNote(NOTE_ID));
    } finally {
      verify(note, never()).setToBePublished(true);
      verify(noteService, never()).updateNote(any(Page.class), eq(PageUpdateType.PUBLISH), any(Identity.class));
    }
  }

  @Test(expected = IllegalAccessException.class)
  public void publishNoteShouldNotCallPublicationPluginsWhenUserCannotEditTheNote() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePublicationPlugin handlingPlugin = mock(NotePublicationPlugin.class);
    publicationPluginList.add(handlingPlugin);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(false);

    try {
      runWithStaticMocks(() -> tool.publishNote(NOTE_ID));
    } finally {
      verify(handlingPlugin, never()).publishNote(any(), any());
    }
  }

  @Test
  public void deleteNoteShouldDeleteNote() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);

    when(noteService.deleteNote(WIKI_TYPE, GROUP_ID, "note-" + NOTE_ID, currentIdentity)).thenReturn(true);

    tool.deleteNote(NOTE_ID);

    verify(noteService).deleteNote(WIKI_TYPE, GROUP_ID, "note-" + NOTE_ID, currentIdentity);
    verify(noteService, never()).deleteNote(anyString());
  }

  /**
   * The Home of a notebook is refused with the tool's own sentence: the
   * listening deletion answers false for it and deletes nothing.
   * Mutant: the answer ignored (the call returns as if the note were
   * deleted).
   *
   * @throws Exception never
   */
  @Test
  public void deleteNoteShouldRefuseTheHome() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Home");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.deleteNote(WIKI_TYPE, GROUP_ID, "note-" + NOTE_ID, currentIdentity)).thenReturn(false);

    IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class, () -> tool.deleteNote(NOTE_ID));

    assertEquals("The home note of a notebook can't be deleted", refusal.getMessage());
    verify(noteService, never()).deleteNote(anyString());
  }

  /**
   * The space a call is limited to is the one its acting identity carries,
   * none for an identity without a scope or no identity, and an identity that
   * can't be read fails the read rather than passing for an unlimited call.
   * Runs the real {@code getScopeSpaceId}, which the other tests stub.
   * Mutants: the scope not read, or the read failure swallowed.
   */
  @Test
  public void theScopeSpaceIsTheOneTheActingIdentityCarries() { // NOSONAR
    NoteMcpTool realTool = new NoteMcpTool(wikiService,
                                           noteService,
                                           activityManager,
                                           identityManager,
                                           i18NActivityProcessor,
                                           spaceService,
                                           translationService,
                                           profilePropertyService,
                                           userAcl,
                                           portalConfigService,
                                           permanentLinkService,
                                           uploadService,
                                           attachmentService,
                                           fileService,
                                           layoutService,
                                           publicationPlugins);
    ActingIdentity limited = mock(ActingIdentity.class);
    when(limited.spaceScope()).thenReturn(7L);
    ActingIdentity unlimited = mock(ActingIdentity.class);
    when(unlimited.spaceScope()).thenReturn(null);
    try (MockedStatic<McpToolUtils> mocked = mockStatic(McpToolUtils.class)) {
      mocked.when(McpToolUtils::getCurrentActingIdentity).thenReturn(limited);
      assertEquals(Long.valueOf(7L), realTool.getScopeSpaceId());
      mocked.when(McpToolUtils::getCurrentActingIdentity).thenReturn(unlimited);
      assertNull(realTool.getScopeSpaceId());
      mocked.when(McpToolUtils::getCurrentActingIdentity).thenReturn(null);
      assertNull(realTool.getScopeSpaceId());
      mocked.when(McpToolUtils::getCurrentActingIdentity).thenThrow(new IllegalStateException("refused"));
      assertThrows(IllegalStateException.class, realTool::getScopeSpaceId);
    }
  }

  /**
   * In a call limited to a space, a note moves only under a new parent of
   * that space: a parent in another space's notebook or in a personal one is
   * refused, and so is any move when the call's identity can't be read. A
   * call that isn't limited moves the note wherever the user can edit.
   * Mutants: the check removed, the comparison inverted, an unreadable
   * identity taken as unlimited, or an unlimited call checked.
   *
   * @throws Exception never
   */
  @Test
  public void aMoveLimitedToASpaceKeepsTheNoteInIt() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    Page inSpace = mockPage(String.valueOf(PARENT_NOTE_ID), "Target");
    Page otherSpace = mockPage("14", "Elsewhere");
    lenient().when(otherSpace.getWikiOwner()).thenReturn("/spaces/other");
    Page personal = mockPage("15", "Mine");
    lenient().when(personal.getWikiType()).thenReturn(USER_WIKI_TYPE);
    lenient().when(personal.getWikiOwner()).thenReturn(USER);
    Space space = mock(Space.class);
    when(space.getId()).thenReturn(String.valueOf(SPACE_ID));
    Space other = mock(Space.class);
    when(other.getId()).thenReturn("34");
    when(spaceService.getSpaceByGroupId(GROUP_ID)).thenReturn(space);
    when(spaceService.getSpaceByGroupId("/spaces/other")).thenReturn(other);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.getNoteByIdAndLang(eq(PARENT_NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(inSpace);
    when(noteService.getNoteByIdAndLang(eq(14L), eq(currentIdentity), eq(null), eq(null))).thenReturn(otherSpace);
    when(noteService.getNoteByIdAndLang(eq(15L), eq(currentIdentity), eq(null), eq(null))).thenReturn(personal);
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    when(noteService.canEditNote(any(Page.class), eq(USER))).thenReturn(true);

    currentScopeSpaceId = SPACE_ID;
    assertThrows(IllegalAccessException.class, () -> tool.moveNote(NOTE_ID, 14L));
    assertThrows(IllegalAccessException.class, () -> tool.moveNote(NOTE_ID, 15L));
    scopeUnreadable = true;
    assertThrows(IllegalAccessException.class, () -> tool.moveNote(NOTE_ID, PARENT_NOTE_ID));
    verify(noteService, never()).moveNote(any(WikiPageParams.class), any(WikiPageParams.class), any());

    scopeUnreadable = false;
    tool.moveNote(NOTE_ID, PARENT_NOTE_ID);
    verify(noteService, times(1)).moveNote(any(WikiPageParams.class), any(WikiPageParams.class), eq(currentIdentity));

    currentScopeSpaceId = null;
    tool.moveNote(NOTE_ID, 14L);
    verify(noteService, times(2)).moveNote(any(WikiPageParams.class), any(WikiPageParams.class), eq(currentIdentity));
  }

  @Test
  public void moveNoteShouldMoveNote() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    Page target = mockPage(String.valueOf(PARENT_NOTE_ID), "Target");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.getNoteByIdAndLang(eq(PARENT_NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(target);
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    when(noteService.canEditNote(any(Page.class), eq(USER))).thenReturn(true);

    tool.moveNote(NOTE_ID, PARENT_NOTE_ID);

    verify(noteService).moveNote(any(WikiPageParams.class), any(WikiPageParams.class), eq(currentIdentity));
  }

  @Test
  @SuppressWarnings({ "deprecation", "rawtypes", "unchecked" })
  public void searchNotesShouldReturnMappedNotes() throws Exception { // NOSONAR
    SearchResult searchResult = mock(SearchResult.class);
    ObjectPageList wikiSearchResult = mock(ObjectPageList.class);
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(searchResult.getId()).thenReturn(NOTE_ID);
    when(wikiSearchResult.getAll()).thenReturn(Collections.singletonList(searchResult));
    when(noteService.search(any(WikiSearchData.class))).thenReturn(wikiSearchResult);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    Space space = mockSpace();
    when(spaceService.getSpaceByGroupId(GROUP_ID)).thenReturn(space);
    mockSpaceMember(space, true);

    List<NoteSearchHitModel> result = runWithConversationAndStaticMocks(() -> tool.searchNotes("note",
                                                                                                SPACE_ID,
                                                                                                null,
                                                                                                null,
                                                                                                true)).notes();

    assertEquals(1, result.size());
    assertEquals(NOTE_ID, result.get(0).noteId());
    verify(noteService).search(any(WikiSearchData.class));
  }

  @Test
  @SuppressWarnings({ "deprecation", "rawtypes", "unchecked" })
  public void searchNotesShouldLeaveOutADeletedNoteStillIndexed() throws Exception { // NOSONAR
    SearchResult deletedHit = mock(SearchResult.class);
    SearchResult liveHit = mock(SearchResult.class);
    ObjectPageList wikiSearchResult = mock(ObjectPageList.class);
    long deletedNoteId = NOTE_ID + 1;
    Page deletedNote = mockPage(String.valueOf(deletedNoteId), "Deleted");
    when(deletedNote.isDeleted()).thenReturn(true);
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(deletedHit.getId()).thenReturn(deletedNoteId);
    when(liveHit.getId()).thenReturn(NOTE_ID);
    when(wikiSearchResult.getAll()).thenReturn(List.of(deletedHit, liveHit));
    when(noteService.search(any(WikiSearchData.class))).thenReturn(wikiSearchResult);
    when(noteService.getNoteByIdAndLang(eq(deletedNoteId), eq(currentIdentity), eq(null), eq(null))).thenReturn(deletedNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    lenient().when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    lenient().when(noteService.canEditNote(any(Page.class), eq(USER))).thenReturn(true);

    List<NoteSearchHitModel> result = runWithConversationAndStaticMocks(() -> tool.searchNotes("note", null, null, null, false)).notes();

    assertEquals(1, result.size());
    assertEquals(NOTE_ID, result.get(0).noteId());
  }

  /**
   * A hit the user can no longer view, its right removed before its index
   * entry follows, is left out like a deleted one, and the other hits are
   * still listed (EXO-96629). Mutant: only a missing note left out.
   *
   * @throws Exception never
   */
  @Test
  @SuppressWarnings({ "deprecation", "rawtypes", "unchecked" })
  public void searchNotesShouldLeaveOutANoteTheUserCanNoLongerView() throws Exception { // NOSONAR
    SearchResult hiddenHit = mock(SearchResult.class);
    SearchResult liveHit = mock(SearchResult.class);
    ObjectPageList wikiSearchResult = mock(ObjectPageList.class);
    long hiddenNoteId = NOTE_ID + 2;
    Page hiddenNote = mockPage(String.valueOf(hiddenNoteId), "Hidden");
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(hiddenHit.getId()).thenReturn(hiddenNoteId);
    when(liveHit.getId()).thenReturn(NOTE_ID);
    when(wikiSearchResult.getAll()).thenReturn(List.of(hiddenHit, liveHit));
    when(noteService.search(any(WikiSearchData.class))).thenReturn(wikiSearchResult);
    when(noteService.getNoteByIdAndLang(eq(hiddenNoteId), eq(currentIdentity), eq(null), eq(null))).thenReturn(hiddenNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(hiddenNote, USER)).thenReturn(false);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    lenient().when(noteService.canEditNote(any(Page.class), eq(USER))).thenReturn(true);

    List<NoteSearchHitModel> result = runWithConversationAndStaticMocks(() -> tool.searchNotes("note", null, null, null, false)).notes();

    assertEquals(1, result.size());
    assertEquals(NOTE_ID, result.get(0).noteId());
  }

  /**
   * Runs {@code searchNotes} with the given query and returns the
   * {@link WikiSearchData} handed to the note service.
   */
  @SuppressWarnings({ "deprecation", "rawtypes", "unchecked" })
  private WikiSearchData searchAndCaptureData(String query) throws Exception { // NOSONAR
    ObjectPageList wikiSearchResult = mock(ObjectPageList.class);
    when(wikiSearchResult.getAll()).thenReturn(Collections.emptyList());
    when(noteService.search(any(WikiSearchData.class))).thenReturn(wikiSearchResult);
    runWithConversationAndStaticMocks(() -> tool.searchNotes(query, null, null, null, null));
    ArgumentCaptor<WikiSearchData> captor = ArgumentCaptor.forClass(WikiSearchData.class);
    verify(noteService).search(captor.capture());
    return captor.getValue();
  }

  /**
   * A blank query has no relevance score to rank on: the most recently
   * updated notes must come first.
   */
  @Test
  public void searchNotesWithBlankQueryShouldSortByDateDescending() throws Exception { // NOSONAR
    for (String blank : new String[] { "", "   ", null }) {
      clearInvocations(noteService);
      WikiSearchData data = searchAndCaptureData(blank);
      assertEquals("date", data.getSortField());
      assertEquals("desc", data.getSortDirection());
    }
  }

  /**
   * A non-blank query keeps the relevance order and is passed as typed. The
   * connector makes each word a wildcard term, which Elasticsearch normalises
   * to lower case (Pricing*, pricing* and PRICING* match the same notes on
   * Elasticsearch 9.4.5); an OR becomes the required word OR*, so the tool
   * description asks for keywords without boolean syntax.
   */
  @Test
  public void searchNotesWithQueryShouldKeepRelevanceOrderAndCase() throws Exception { // NOSONAR
    WikiSearchData data = searchAndCaptureData("Pricing OR Pricing decisions");
    assertNull(data.getSortField());
    assertNull(data.getSortDirection());
    assertEquals("Pricing OR Pricing decisions", data.getContent());
    assertEquals("Pricing OR Pricing decisions", data.getTitle());
  }

  @Test
  public void getNoteVersionsShouldReturnVersionList() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    PageHistory version = mock(PageHistory.class);
    lenient().when(version.getVersionNumber()).thenReturn(1L);
    lenient().when(version.getId()).thenReturn("12-v1");
    lenient().when(version.getTitle()).thenReturn(TITLE);
    lenient().when(version.getContent()).thenReturn("<p>old</p>");
    lenient().when(version.getUpdatedDate()).thenReturn(new Date());
    lenient().when(version.getAuthor()).thenReturn(USER);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(List.of(version));

    List<NoteVersionModel> result = runWithStaticMocks(() -> tool.getNoteVersions(NOTE_ID, null, null, null)).versions();

    assertEquals(1, result.size());
    assertEquals(Long.valueOf(1L), result.get(0).versionNumber());
    assertEquals("12-v1", result.get(0).versionId());
  }

  @Test
  public void restoreNoteVersionShouldPassTheVersionNumberNotThePageName() throws Exception { // NOSONAR
    Page note = restorablePage();
    PageHistory version = pageHistory(note, 2L, "Old title", "<p>old</p>");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(List.of(version));

    runWithStaticMocks(() -> tool.restoreNoteVersion(NOTE_ID, 2L, null));

    verify(noteService).restoreVersionOfNote("2", note, USER);
  }

  @Test
  public void restoreNoteVersionShouldPublishTheRestoredTitleAndContent() throws Exception { // NOSONAR
    Page note = restorablePage();
    PageHistory version = pageHistory(note, 2L, "Old title", "<p>old</p>");

    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(List.of(version));

    ArgumentCaptor<Page> captor = ArgumentCaptor.forClass(Page.class);

    runWithConversationAndStaticMocks(() -> tool.restoreNoteVersion(NOTE_ID, 2L, null));

    verify(noteService).restoreVersionOfNote(eq("2"), captor.capture(), eq(USER));
    assertEquals("Old title", captor.getValue().getTitle());
    assertEquals("<p>old</p>", captor.getValue().getContent());
  }

  @Test
  public void restoreNoteVersionWithoutLanguageShouldUseTheDefaultVersion() throws Exception { // NOSONAR
    Page note = restorablePage();
    // a lang carried by the loaded page must not redirect the restore to that
    // translation: a blank language means the note's own default version
    note.setLang("fr");
    PageHistory version = pageHistory(note, 2L, "Old title", "<p>old</p>");

    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(List.of(version));
    lenient().when(noteService.getVersionsHistoryOfNoteByLang(note, USER, "fr")).thenReturn(Collections.emptyList());

    runWithStaticMocks(() -> tool.restoreNoteVersion(NOTE_ID, 2L, null));

    verify(noteService).getVersionsHistoryOfNoteByLang(note, USER, null);
    verify(noteService).restoreVersionOfNote("2", note, USER);
  }

  @Test
  public void getNoteVersionsWithoutLanguageShouldListTheDefaultVersion() throws Exception { // NOSONAR
    Page note = restorablePage();
    // a lang carried by the loaded page must not redirect the listing to that
    // translation: a blank language means the note's own default version
    note.setLang("fr");
    PageHistory version = pageHistory(note, 2L, "Old title", "<p>old</p>");

    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(List.of(version));
    lenient().when(noteService.getVersionsHistoryOfNoteByLang(note, USER, "fr")).thenReturn(Collections.emptyList());

    List<NoteVersionModel> result = runWithStaticMocks(() -> tool.getNoteVersions(NOTE_ID, null, null, null)).versions();

    assertEquals(1, result.size());
    assertEquals(Long.valueOf(2L), result.get(0).versionNumber());
  }

  @Test(expected = ObjectNotFoundException.class)
  public void restoreNoteVersionWhenVersionMissingShouldThrow() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(Collections.emptyList());

    tool.restoreNoteVersion(NOTE_ID, 99L, null);
  }

  @Test
  public void setNoteCoverFromBase64ShouldSaveMetadata() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID, null, PNG_1PX, null, null, "cover", null, null));

    verify(noteService).saveNoteMetadata(any(NotePageProperties.class), any(), eq(42L));
  }

  /**
   * A cover sent through an upload link is read through mcp-server's shared
   * resolver, owner-checked for the current user, and consumed through the
   * owner-checked remove; the image it holds becomes the note's cover, staged
   * for the metadata and released once written. An upload the accessor
   * doesn't answer for the current user (unknown, or another user's) is
   * refused before anything is written, and left to its owner; a user who
   * can't edit the note is refused before the upload is read.
   * Mutants: the upload id not forwarded, the resolver called without the
   * upload service, the staged cover not released, the image resolved before
   * the edit right is checked.
   *
   * @throws Exception never
   */
  @Test
  public void setNoteCoverFromAnUploadConsumesItAndSavesTheImage() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);
    java.nio.file.Path staged = java.nio.file.Files.createTempFile("upload", ".png");
    try {
      java.nio.file.Files.write(staged, java.util.Base64.getDecoder().decode(PNG_1PX));
      org.exoplatform.upload.UploadResource upload = new org.exoplatform.upload.UploadResource("up-1");
      upload.setFileName("chart.png");
      upload.setMimeType("image/png");
      upload.setStoreLocation(staged.toString());
      upload.setStatus(org.exoplatform.upload.UploadResource.UPLOADED_STATUS);
      when(uploadService.getUploadResource("up-1", USER)).thenReturn(upload);
      org.mockito.ArgumentCaptor<org.exoplatform.upload.UploadResource> stagedCover =
                                                                                  org.mockito.ArgumentCaptor.forClass(org.exoplatform.upload.UploadResource.class);

      runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID, null, null, null, null, "cover", null, "up-1"));

      org.mockito.ArgumentCaptor<NotePageProperties> written = org.mockito.ArgumentCaptor.forClass(NotePageProperties.class);
      verify(noteService).saveNoteMetadata(written.capture(), any(), eq(42L));
      assertEquals("image/png", written.getValue().getFeaturedImage().getMimeType());
      verify(uploadService).removeUploadResource("up-1", USER);
      verify(uploadService).createUploadResource(stagedCover.capture());
      String coverUploadId = stagedCover.getValue().getUploadId();
      assertEquals(coverUploadId, written.getValue().getFeaturedImage().getUploadId());
      verify(uploadService).removeUploadResource(coverUploadId);
      verify(uploadService, never()).getUploadResource("up-1");

      clearInvocations(noteService);
      // another user's upload: the unchecked accessor would answer it, the owner-checked one doesn't
      lenient().when(uploadService.getUploadResource("theirs")).thenReturn(upload);
      ObjectNotFoundException refusal =
                                      assertThrows(ObjectNotFoundException.class,
                                                   () -> runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID,
                                                                                                    null,
                                                                                                    null,
                                                                                                    null,
                                                                                                    null,
                                                                                                    "cover",
                                                                                                    null,
                                                                                                    "theirs")));
      assertEquals(UploadToolUtils.UNKNOWN_UPLOAD_MESSAGE, refusal.getMessage());
      verify(noteService, never()).saveNoteMetadata(any(NotePageProperties.class), any(), anyLong());
      verify(uploadService, never()).removeUploadResource("theirs", USER);

      // a user who can't edit the note is refused before the upload is read, which leaves it in place
      clearInvocations(uploadService);
      when(noteService.canEditNote(note, USER)).thenReturn(false);
      assertThrows(IllegalAccessException.class,
                   () -> runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID, null, null, null, null, "cover", null, "up-1")));
      verify(uploadService, never()).getUploadResource(anyString(), anyString());
      verify(uploadService, never()).removeUploadResource(anyString(), anyString());
    } finally {
      java.nio.file.Files.deleteIfExists(staged);
    }
  }

  // Regression for EXO-88373: setting a cover on the "fr" translation must base
  // the write on the "fr" metadata, so the translation's OWN summary is
  // preserved rather than overwritten with the default/en one.
  @Test
  public void setNoteCoverInLanguageShouldPreserveTranslationSummary() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePageProperties enProperties = new NotePageProperties();
    enProperties.setSummary("en summary");
    lenient().when(note.getProperties()).thenReturn(enProperties);

    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    NotePageProperties frProperties = new NotePageProperties();
    frProperties.setSummary("fr summary");
    lenient().when(frNote.getProperties()).thenReturn(frProperties);

    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    // the note is loaded, written and read back in the target language ("fr"):
    // the default version is never read on this path
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    ArgumentCaptor<NotePageProperties> captor = ArgumentCaptor.forClass(NotePageProperties.class);

    runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID, null, PNG_1PX, null, null, "cover", "fr", null));

    verify(noteService).saveNoteMetadata(captor.capture(), eq("fr"), eq(42L));
    assertEquals("fr summary", captor.getValue().getSummary());
  }

  @Test
  public void setNoteSummaryShouldSaveMetadata() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    runWithStaticMocks(() -> tool.setNoteSummary(NOTE_ID, "new summary", null));

    verify(noteService).saveNoteMetadata(any(NotePageProperties.class), any(), eq(42L));
  }

  // EXO-90294: createVersionOfNote re-saves the note's own properties under its
  // own language, so it must carry the ones just saved -- it used to revert them.
  @Test
  public void setNoteSummaryInLanguageShouldNotRevertTheSavedMetadata() throws Exception { // NOSONAR
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    NotePageProperties frProperties = new NotePageProperties();
    frProperties.setSummary("ancien resume");
    lenient().when(frNote.getProperties()).thenReturn(frProperties);
    // the second read returns a distinct Page in production; that aliasing is why
    // the version write used to revert the summary, so the stub models it
    Page frReread = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frReread.getLang()).thenReturn("fr");
    NotePageProperties frRereadProperties = new NotePageProperties();
    frRereadProperties.setSummary("ancien resume");
    lenient().when(frReread.getProperties()).thenReturn(frRereadProperties);
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote, frReread);
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    lenient().when(noteService.canViewNote(frReread, USER)).thenReturn(true);
    lenient().when(noteService.canEditNote(frReread, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    ArgumentCaptor<NotePageProperties> captor = ArgumentCaptor.forClass(NotePageProperties.class);

    runWithStaticMocks(() -> tool.setNoteSummary(NOTE_ID, "nouveau resume", "fr"));

    verify(noteService).saveNoteMetadata(any(NotePageProperties.class), eq("fr"), eq(42L));
    verify(frNote).setProperties(captor.capture());
    assertEquals("nouveau resume", captor.getValue().getSummary());
    verify(noteService).createVersionOfNote(frNote, USER, true);
  }

  // EXO-90294: a cover set on a language with no version yet was written as a
  // DEFAULT version, overwriting the main note's metadata.
  @Test
  public void setNoteCoverOnANewTranslationShouldTagTheVersionWithThatLanguage() throws Exception { // NOSONAR
    // no "de" version yet: getNoteByIdAndLang returns the default page, lang unset
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("de"))).thenReturn(note);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID, null, PNG_1PX, null, null, "cover", "de", null));

    verify(noteService).saveNoteMetadata(any(NotePageProperties.class), eq("de"), eq(42L));
    verify(note).setLang("de");
    verify(noteService).createVersionOfNote(note, USER, true);
  }

  // EXO-90294: a language with no version of its own inherits the default's
  // cover id; reusing it replaces the default note's binary in place.
  @Test
  public void setNoteCoverOnAnInheritedCoverShouldNotReuseTheDefaultsFileId() throws Exception { // NOSONAR
    // the note has no "de" version, so getNoteByIdAndLang returns the default
    // page (lang unset) carrying the DEFAULT's cover
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    lenient().when(note.getProperties()).thenReturn(coverProperties(500L));
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("de"))).thenReturn(note);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    ArgumentCaptor<NotePageProperties> captor = ArgumentCaptor.forClass(NotePageProperties.class);

    runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID, null, PNG_1PX, null, null, "cover", "de", null));

    verify(noteService).saveNoteMetadata(captor.capture(), eq("de"), eq(42L));
    // no id: saveNoteFeaturedImage writes a NEW file for this translation
    assertNull(captor.getValue().getFeaturedImage().getId());
  }

  // EXO-90294: a translation may have a version of its OWN and still name the
  // default's file, so "does a version exist" is the wrong question; the id is.
  @Test
  public void setNoteCoverOnATranslationSharingTheDefaultsFileShouldNotReuseTheFileId() throws Exception { // NOSONAR
    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePageProperties defaultProperties = coverProperties(500L);
    lenient().when(defaultNote.getProperties()).thenReturn(defaultProperties);
    // the "fr" version exists, but its metadata still points at the default's file
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    lenient().when(frNote.getProperties()).thenReturn(coverProperties(500L));
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    ArgumentCaptor<NotePageProperties> captor = ArgumentCaptor.forClass(NotePageProperties.class);

    runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID, null, PNG_1PX, null, null, "cover", "fr", null));

    verify(noteService).saveNoteMetadata(captor.capture(), eq("fr"), eq(42L));
    assertNull(captor.getValue().getFeaturedImage().getId());
  }

  // Same sequence on the removal side: the fr version exists but shares the
  // default's file, so deleting it would destroy the default note's image.
  @Test
  public void removeNoteCoverOnATranslationSharingTheDefaultsFileShouldRefuse() throws Exception { // NOSONAR
    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");
    lenient().when(defaultNote.getProperties()).thenReturn(coverProperties(500L));
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    lenient().when(frNote.getProperties()).thenReturn(coverProperties(500L));
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    lenient().when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    try {
      runWithStaticMocks(() -> tool.removeNoteCover(NOTE_ID, "fr"));
      fail("removing a cover shared with the default note must not be accepted");
    } catch (IllegalArgumentException e) {
      assertTrue(e.getMessage().contains("fr"));
    }
    verify(noteService, never()).removeNoteFeaturedImage(anyLong(), anyLong(), anyString(), anyBoolean(), anyLong());
  }

  /**
   * EXO-90294: the code is normalized once at the tool boundary, so the
   * metadata, the ownership verdict and the write cannot resolve to different
   * languages. Normalizing trims the code and keeps its case: a translation is
   * stored as {@code Locale.toString()} ("es_ES"), which a lower-cased
   * "es_es" misses on PostgreSQL and HSQLDB.
   */
  @Test
  public void setNoteCoverWithAPaddedLanguageShouldTargetTheTrimmedCode() throws Exception { // NOSONAR
    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");
    lenient().when(defaultNote.getProperties()).thenReturn(coverProperties(500L));
    Page esNote = mockPage(String.valueOf(NOTE_ID), "Note ES");
    lenient().when(esNote.getLang()).thenReturn("es_ES");
    lenient().when(esNote.getProperties()).thenReturn(coverProperties(600L));
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    // decoys answering the RAW and the lower-cased codes, so dropping the trim or
    // folding the case fails on the assertion below rather than on an
    // unresolvable note
    for (String decoyCode : List.of("  es_ES  ", "es_es")) {
      Page decoy = mockPage(String.valueOf(NOTE_ID), "Note ES");
      lenient().when(decoy.getLang()).thenReturn(decoyCode);
      lenient().when(decoy.getProperties()).thenReturn(coverProperties(700L));
      lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(decoyCode)))
               .thenReturn(decoy);
      lenient().when(noteService.canViewNote(decoy, USER)).thenReturn(true);
      lenient().when(noteService.canEditNote(decoy, USER)).thenReturn(true);
    }

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("es_ES"))).thenReturn(esNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    when(noteService.canViewNote(esNote, USER)).thenReturn(true);
    when(noteService.canEditNote(esNote, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    ArgumentCaptor<NotePageProperties> captor = ArgumentCaptor.forClass(NotePageProperties.class);

    runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID, null, PNG_1PX, null, null, "cover", "  es_ES  ", null));

    verify(noteService).saveNoteMetadata(captor.capture(), eq("es_ES"), eq(42L));
    // an upload names no existing file: the service writes a new one
    assertNull(captor.getValue().getFeaturedImage().getId());
    verify(esNote).setLang("es_ES");
  }

  // EXO-90294: without the default's metadata, ownership is unknowable and this
  // guard's callers delete or replace the file, so a failed read must refuse.
  @Test
  public void removeNoteCoverShouldRefuseWhenTheDefaultVersionCannotBeRead() throws Exception { // NOSONAR
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    lenient().when(frNote.getProperties()).thenReturn(coverProperties(500L));
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null)))
                                                                                              .thenThrow(new WikiException("storage down"));
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    // the destructive path is stubbed so the mutant fails on the deletion
    lenient().when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    try {
      runWithStaticMocks(() -> tool.removeNoteCover(NOTE_ID, "fr"));
      fail("a cover whose ownership could not be established must not be deleted");
    } catch (IllegalStateException e) {
      assertTrue(e.getMessage().contains("fr"));
      // the message must say what actually happened: the tool could not tell
      // whose file it is, NOT that the cover belongs to the default note --
      // and it must not suggest remedies that would fail for the same reason
      assertTrue(e.getMessage().contains("could not be read"));
      assertFalse(e.getMessage().contains("set_note_cover"));
    }
    verify(noteService, never()).removeNoteFeaturedImage(anyLong(), anyLong(), anyString(), anyBoolean(), anyLong());
  }

  // EXO-90294: getNoteByIdAndLang returns null for a missing page rather than
  // throwing, so a null read is as blind as a throw and must refuse too.
  @Test
  public void removeNoteCoverShouldRefuseWhenTheDefaultVersionReadsNull() throws Exception { // NOSONAR
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    lenient().when(frNote.getProperties()).thenReturn(coverProperties(500L));
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(null);
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    // the destructive path is stubbed so the mutant fails on the deletion
    lenient().when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    try {
      runWithStaticMocks(() -> tool.removeNoteCover(NOTE_ID, "fr"));
      fail("a cover whose ownership could not be established must not be deleted");
    } catch (IllegalStateException e) {
      assertTrue(e.getMessage().contains("could not be read"));
    }
    verify(noteService, never()).removeNoteFeaturedImage(anyLong(), anyLong(), anyString(), anyBoolean(), anyLong());
  }

  // A translation that owns a DISTINCT cover file may of course remove it.
  @Test
  public void removeNoteCoverOnATranslationWithItsOwnFileShouldRemoveIt() throws Exception { // NOSONAR
    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");
    lenient().when(defaultNote.getProperties()).thenReturn(coverProperties(500L));
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    lenient().when(frNote.getProperties()).thenReturn(coverProperties(600L));
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    runWithStaticMocks(() -> tool.removeNoteCover(NOTE_ID, "fr"));

    verify(noteService).removeNoteFeaturedImage(eq(NOTE_ID), eq(600L), eq("fr"), eq(false), eq(42L));
  }

  // EXO-90294: on the removal side the same inheritance destroys data --
  // removeNoteFeaturedImage(isDraft=false) deletes the file unconditionally.
  @Test
  public void removeNoteCoverOnAnInheritedCoverShouldRefuseInsteadOfDeletingTheDefaultsFile() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    lenient().when(note.getProperties()).thenReturn(coverProperties(500L));

    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("de"))).thenReturn(note);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    // the unguarded path is stubbed so the mutant fails on the deletion
    lenient().when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    try {
      runWithStaticMocks(() -> tool.removeNoteCover(NOTE_ID, "de"));
      fail("removing an inherited cover must not be accepted");
    } catch (IllegalArgumentException e) {
      assertTrue(e.getMessage().contains("de"));
    }
    verify(noteService, never()).removeNoteFeaturedImage(anyLong(), anyLong(), anyString(), anyBoolean(), anyLong());
  }

  @Test(expected = ObjectNotFoundException.class)
  public void removeNoteCoverWhenNoCoverShouldThrow() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);

    tool.removeNoteCover(NOTE_ID, null);
  }

  @Test
  public void removeNoteCoverShouldRemoveExistingCover() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePageProperties properties = new NotePageProperties();
    NoteFeaturedImage featuredImage = new NoteFeaturedImage();
    featuredImage.setId(77L);
    properties.setFeaturedImage(featuredImage);
    lenient().when(note.getProperties()).thenReturn(properties);
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    runWithStaticMocks(() -> tool.removeNoteCover(NOTE_ID, null));

    verify(noteService).removeNoteFeaturedImage(eq(NOTE_ID), eq(77L), any(), eq(false), eq(42L));
  }

  // Regression for EXO-88373 (critical): removing a cover must not resurrect it.
  // The in-memory featured image on the note must be cleared BEFORE the version
  // resave, otherwise createVersionOfNote re-runs saveNoteMetadata with the stale
  // id-only image and re-adds the just-deleted cover file.
  @Test
  public void removeNoteCoverShouldNotResurrectRemovedCover() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    NotePageProperties properties = new NotePageProperties();
    NoteFeaturedImage featuredImage = new NoteFeaturedImage();
    featuredImage.setId(77L);
    properties.setFeaturedImage(featuredImage);
    lenient().when(note.getProperties()).thenReturn(properties);
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    ArgumentCaptor<Page> captor = ArgumentCaptor.forClass(Page.class);

    runWithStaticMocks(() -> tool.removeNoteCover(NOTE_ID, null));

    verify(noteService).createVersionOfNote(captor.capture(), eq(USER), eq(true));
    assertNotNull(captor.getValue().getProperties());
    assertNull(captor.getValue().getProperties().getFeaturedImage());
  }

  // Regression for EXO-88373 (high): the language param must drive the version
  // write, not just the property save. setNoteCover("fr") must tag the new
  // version under "fr", where get_note_versions(..., "fr") can find it.
  @Test
  public void setNoteCoverShouldTagVersionWithRequestedLanguage() throws Exception { // NOSONAR
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    NotePageProperties frProperties = new NotePageProperties();
    frProperties.setSummary("fr summary");
    lenient().when(frNote.getProperties()).thenReturn(frProperties);
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    ArgumentCaptor<Page> captor = ArgumentCaptor.forClass(Page.class);

    runWithStaticMocks(() -> tool.setNoteCover(NOTE_ID, null, PNG_1PX, null, null, "cover", "fr", null));

    verify(noteService).saveNoteMetadata(any(NotePageProperties.class), eq("fr"), eq(42L));
    verify(noteService).createVersionOfNote(captor.capture(), eq(USER), eq(true));
    assertEquals("fr", captor.getValue().getLang());
  }

  // Regression for EXO-88373 (high): restore_note_version must restore the note
  // in the REQUESTED language, so the restored version lands under "fr" and not
  // the caller's current "en" locale.
  @Test
  public void restoreNoteVersionShouldUseRequestedLanguageNote() throws Exception { // NOSONAR
    // "en" is the caller's current locale; the note must be loaded in the requested "fr"
    Page enNote = mockPage(String.valueOf(NOTE_ID), "Note EN");
    lenient().when(enNote.getLang()).thenReturn("en");
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    PageHistory version = mock(PageHistory.class);
    lenient().when(version.getVersionNumber()).thenReturn(2L);

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(enNote);
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    lenient().when(noteService.canViewNote(enNote, USER)).thenReturn(true);
    lenient().when(noteService.canEditNote(enNote, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(frNote, USER, "fr")).thenReturn(List.of(version));
    lenient().when(noteService.getVersionsHistoryOfNoteByLang(enNote, USER, "fr")).thenReturn(List.of(version));

    ArgumentCaptor<Page> captor = ArgumentCaptor.forClass(Page.class);

    NoteModel result = runWithStaticMocks(() -> tool.restoreNoteVersion(NOTE_ID, 2L, "fr"));

    verify(noteService).restoreVersionOfNote(eq("2"), captor.capture(), eq(USER));
    assertEquals("fr", captor.getValue().getLang());
    assertEquals("Note FR", result.title());
  }

  @Test
  public void getNoteTranslationsShouldReturnLanguages() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("en", "fr"));

    List<String> languages = tool.getNoteTranslations(NOTE_ID);

    assertEquals(List.of("en", "fr"), languages);
  }

  @Test
  public void removeNoteTranslationShouldRemoveExistingTranslation() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("en", "fr"));

    NoteModel result = runWithStaticMocks(() -> tool.removeNoteTranslation(NOTE_ID, "fr"));

    assertNotNull(result);
    assertEquals(NOTE_ID, result.noteId());
    verify(noteService).deleteVersionsByNoteIdAndLang(NOTE_ID, "fr");
  }

  @Test(expected = IllegalArgumentException.class)
  public void removeNoteTranslationWhenLanguageBlankShouldThrow() throws Exception { // NOSONAR
    tool.removeNoteTranslation(NOTE_ID, " ");
  }

  @Test(expected = IllegalAccessException.class)
  public void removeNoteTranslationWhenUserCannotEditShouldThrow() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(false);

    tool.removeNoteTranslation(NOTE_ID, "fr");
  }

  // The default's own code can never appear in the translation list --
  // getPageAvailableTranslationLanguages filters `AND p.lang IS NOT NULL`
  // (PageVersionEntity) -- so it is the membership check that rejects it, and
  // that is all this pin exercises: there is no default-language branch left.
  @Test(expected = ObjectNotFoundException.class)
  public void removeNoteTranslationOfALanguageNotInTheListShouldThrow() throws Exception { // NOSONAR
    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    when(noteService.canViewNote(defaultNote, USER)).thenReturn(true);
    when(noteService.canEditNote(defaultNote, USER)).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("fr"));

    tool.removeNoteTranslation(NOTE_ID, "en");
  }

  @Test(expected = ObjectNotFoundException.class)
  public void removeNoteTranslationWhenTranslationMissingShouldThrow() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("fr"));

    tool.removeNoteTranslation(NOTE_ID, "de");
  }

  @Test
  public void getNoteInLanguageShouldReadRequestedLanguage() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);

    NoteModel result = runWithStaticMocks(() -> tool.getNote(NOTE_ID, "fr", null, null, null));

    assertNotNull(result);
    assertEquals(NOTE_ID, result.noteId());
    verify(noteService).getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"));
  }

  /**
   * A search hit is compact: the note's id, title, summary, URL, update date
   * and space, never its content, its users or its breadcrumb, and building
   * it reads neither the edit permission nor the note's ancestors.
   */
  @Test
  @SuppressWarnings({ "deprecation", "rawtypes", "unchecked" })
  public void searchNotesShouldReturnCompactHitsWithoutContent() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    lenient().when(note.getParentPageId()).thenReturn(String.valueOf(PARENT_NOTE_ID));
    NotePageProperties properties = new NotePageProperties();
    properties.setSummary(SUMMARY);
    when(note.getProperties()).thenReturn(properties);
    mockSearchResults(List.of(NOTE_ID));
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    Space space = mockSpace();
    when(spaceService.getSpaceByGroupId(GROUP_ID)).thenReturn(space);

    NoteSearchCollectionModel result = runWithConversationAndStaticMocks(() -> tool.searchNotes("note", null, null, null, null));

    JsonNode hit = JSON.valueToTree(result).get("notes").get(0);
    assertEquals(Set.of("note_id", "title", "summary", "url", "updated_date", "space"), fieldNames(hit));
    assertEquals(NOTE_ID, hit.get("note_id").asLong());
    assertEquals("Note", hit.get("title").asString());
    assertEquals(SUMMARY, hit.get("summary").asString());
    assertEquals("https://meeds.test/note-link", hit.get("url").asString());
    assertEquals(SPACE_ID, hit.get("space").get("space_id").asLong());
    assertEquals("Space", hit.get("space").get("name").asString());
    verify(noteService, never()).canEditNote(any(Page.class), anyString());
    verify(noteService, never()).getNoteById(anyString());
    assertFalse("a search that found a note gives no hint", JSON.valueToTree(result).has("hint"));
  }

  /**
   * A search by words with no hit says what to do next, so that the assistant
   * says no such note was found rather than searching again (EXO-97909): three
   * words or more may be searched once more with fewer words in their shortest
   * form, one or two words once more with a corrected spelling or a shorter
   * form, and either in English for words that are not (EXO-98001). Both say
   * first that the notes another search of the turn found are read when their
   * title may be about the subject, since their hits hold a title only, and
   * that the bounded retry follows only when none of them is. A blank query,
   * which lists the latest notes, and a later page give no hint. Mutants: the
   * word threshold moved by one; the offset or the blank-query guard removed;
   * the hit guard removed (the compact-hits test).
   */
  @Test
  public void searchNotesShouldSayWhatToDoWhenWordsFindNoNote() throws Exception { // NOSONAR
    mockSearchResults(List.of());

    NoteSearchCollectionModel threeWords = runWithConversationAndStaticMocks(() -> tool.searchNotes(" Zebra migration plan ",
                                                                                                    null,
                                                                                                    null,
                                                                                                    null,
                                                                                                    null));
    String allWords = "No note holds all of these words. Each word already finds the longer words that start with it. If "
        + "another search of this turn found notes, first read with get_note those whose title may be about the "
        + "subject; if one is, answer from it and search no more. Otherwise, unless you already searched again, "
        + "search once more with only the one or two most distinctive words, each correctly spelt and in its "
        + "shortest form (a singular rather than a plural), in English for words that are not, since a note may "
        + "be written in English; if that finds nothing either, say that no such note was found, and search no "
        + "more.";
    assertEquals(allWords, threeWords.hint());
    assertEquals(allWords, JSON.valueToTree(threeWords).get("hint").asString());
    String theseWords = "No note holds these words. Each word already finds the longer words that start with it, so a longer "
        + "form finds nothing more. If another search of this turn found notes, first read with get_note those "
        + "whose title may be about the subject; if one is, answer from it and search no more. Otherwise, "
        + "unless you already searched again, search once more with a corrected spelling of a word that may be "
        + "misspelt, with a shorter form of a word (a singular for a plural), or, for words not in English, "
        + "with the subject's English name, since a note may be written in English; if that finds nothing "
        + "either, say that no such note was found, and search no more.";
    assertEquals(theseWords, runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra  migration", null, null, null, null)).hint());
    assertEquals(theseWords, runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebras", null, null, null, null)).hint());
    assertNull("a blank query lists the latest notes",
               runWithConversationAndStaticMocks(() -> tool.searchNotes(" ", null, null, null, null)).hint());
    assertNull("a later page says nothing about the search",
               runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra migration plan", null, 4, 2, null)).hint());
  }

  /**
   * A search restricted to a space of the user, to the favorites or to both
   * names that scope in its hint and asks not to search without the
   * restriction: the note may exist outside it, and the user asked within it.
   * The space was searched, so the hint asks nothing about space_id. A space
   * id of 0 restricts nothing and checks no space.
   * Mutants: either restriction ignored; the two swapped; the restriction
   * sentence added to an unrestricted search; a space id of 0 checked as a
   * space.
   */
  @Test
  public void searchNotesShouldNameTheScopeWhenWordsFindNoNote() throws Exception { // NOSONAR
    mockSearchResults(List.of());
    mockSpaceMember(mockSpace(), true);

    assertEquals("No note in this space holds these words. Each word already finds the longer words that start with "
        + "it, so a longer form finds nothing more. If another search of this turn found notes in this space, "
        + "first read with get_note those whose title may be about the subject; if one is, answer from it and "
        + "search no more. Otherwise, unless you already searched again, search once more in this space with a "
        + "corrected spelling of a word that may be misspelt, with a shorter form of a word (a singular for a "
        + "plural), or, for words not in English, with the subject's English name, since a note may be written "
        + "in English; if that finds nothing either, say that no such note was found in this space, and search "
        + "no more. Do not search again without space_id.",
                 runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra", SPACE_ID, null, null, null)).hint());
    assertEquals("No note among the user's favorite notes holds all of these words. Each word already finds the longer "
        + "words that start with it. If another search of this turn found notes among the user's favorite "
        + "notes, first read with get_note those whose title may be about the subject; if one is, answer from "
        + "it and search no more. Otherwise, unless you already searched again, search once more among the "
        + "user's favorite notes with only the one or two most distinctive words, each correctly spelt and in "
        + "its shortest form (a singular rather than a plural), in English for words that are not, since a note "
        + "may be written in English; if that finds nothing either, say that no such note was found among the "
        + "user's favorite notes, and search no more. Do not search again without is_favorites.",
                 runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra migration plan", null, null, null, true)).hint());
    String bothScopes = runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra", SPACE_ID, null, null, true)).hint();
    assertTrue(bothScopes, bothScopes.startsWith("No note among the user's favorite notes of this space holds these words."));
    assertTrue(bothScopes, bothScopes.contains("say that no such note was found among the user's favorite notes of this space,"));
    assertTrue(bothScopes, bothScopes.endsWith(", and search no more. Do not search again without space_id or is_favorites."));
    String noScope = runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra", 0L, null, null, false)).hint();
    assertTrue(noScope, noScope.startsWith("No note holds these words."));
    assertFalse(noScope, noScope.contains("Do not search again without"));
    verify(spaceService, never()).getSpaceById(0L);
  }

  /**
   * A space_id naming a space the user is not a member of, or no space,
   * searches nothing, since the search engine looks only in the user's spaces,
   * and says so in words that are the same for both, so they tell nothing of
   * whether the space exists, and that invite no search elsewhere (EXO-98020).
   * Mutants: the membership check removed or negated; the missing-space
   * branch dropped; the search run anyway; the no-match hint given instead.
   */
  @Test
  public void searchNotesShouldSearchNothingInASpaceTheUserIsNotAMemberOf() throws Exception { // NOSONAR
    String expected = "Nothing was searched: space_id is not a space whose notes the user can search (they are not a "
        + "member of it, or no such space exists). Tell the user so. Unless they ask, do not call search_notes "
        + "again, with this space_id or without it, and do not search any other space.";
    mockSpaceMember(mockSpace(), false);
    ObjectPageList noHit = mock(ObjectPageList.class);
    lenient().when(noHit.getAll()).thenReturn(List.of());
    lenient().when(noteService.search(any(WikiSearchData.class))).thenReturn(noHit);

    NoteSearchCollectionModel notMember = runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra",
                                                                                                   SPACE_ID,
                                                                                                   null,
                                                                                                   null,
                                                                                                   null));

    assertTrue(notMember.notes().isEmpty());
    assertFalse(notMember.hasMore());
    assertNull(notMember.nextOffset());
    assertEquals(expected, notMember.hint());
    assertEquals(expected, JSON.valueToTree(notMember).get("hint").asString());
    assertEquals(expected,
                 runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra migration plan", SPACE_ID, null, null, true)).hint());
    assertEquals("a blank query in a space the user is not a member of lists nothing either",
                 expected,
                 runWithConversationAndStaticMocks(() -> tool.searchNotes(" ", SPACE_ID, null, null, null)).hint());

    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(null);
    assertEquals("a missing space reads as a space the user is not a member of",
                 expected,
                 runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra", SPACE_ID, null, null, null)).hint());
    verify(spaceService, never()).isMember((Space) isNull(), anyString());

    verify(noteService, never()).search(any(WikiSearchData.class));
  }

  /**
   * The answer of a search that did not run carries searched: false, for a
   * space the user is not a member of and for a missing one alike; a search
   * that ran leaves the field out, whether it found a note or not. Mutants: the
   * field left null on the refusal; true or false given on a search that ran.
   */
  @Test
  public void searchNotesShouldMarkOnlyTheSearchThatDidNotRun() throws Exception { // NOSONAR
    mockSpaceMember(mockSpace(), false);
    JsonNode notMember = JSON.valueToTree(runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra", SPACE_ID, null, null, null)));
    assertTrue(notMember.get("searched").isBoolean());
    assertFalse(notMember.get("searched").asBoolean());

    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(null);
    JsonNode missing = JSON.valueToTree(runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra", SPACE_ID, null, null, null)));
    assertEquals(notMember, missing);

    mockSearchResults(List.of(NOTE_ID));
    assertFalse(JSON.valueToTree(runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra", null, null, null, null)))
                    .has("searched"));

    mockSearchResults(List.of());
    JsonNode noHit = JSON.valueToTree(runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra", null, null, null, null)));
    assertTrue(noHit.has("hint"));
    assertFalse(noHit.has("searched"));
  }

  /**
   * The hint is decided on the search engine's hits, before the ones the user
   * cannot read are dropped: a first page whose hits were all dropped gives no
   * hint, since the words did match, and keeps its next page. Mutant: the hint
   * decided on the readable hits.
   */
  @Test
  public void searchNotesShouldGiveNoHintWhenHitsAreOnlyUnreadable() throws Exception { // NOSONAR
    mockSearchResults(List.of(NOTE_ID, NOTE_ID + 1, NOTE_ID + 2));

    NoteSearchCollectionModel result = runWithConversationAndStaticMocks(() -> tool.searchNotes("Zebra", null, null, 2, null));

    assertTrue(result.notes().isEmpty());
    assertTrue(result.hasMore());
    assertNull("hits the user cannot read say nothing about the words", result.hint());
    assertFalse(JSON.valueToTree(result).has("hint"));
  }

  /**
   * A limit above the maximum is clamped to 100, and the search asks for one
   * more hit than the limit, to tell whether another page follows.
   */
  @Test
  public void searchNotesShouldClampTheLimitTo100() throws Exception { // NOSONAR
    mockSearchResults(List.of());

    NoteSearchCollectionModel result = runWithConversationAndStaticMocks(() -> tool.searchNotes("note", null, null, 101, null));

    ArgumentCaptor<WikiSearchData> captor = ArgumentCaptor.forClass(WikiSearchData.class);
    verify(noteService).search(captor.capture());
    assertEquals(100, result.usedLimit());
    assertEquals(101, captor.getValue().getLimit());
    assertEquals(0, captor.getValue().getOffset());
  }

  /**
   * When the search finds one hit more than the limit, the page holds the
   * limit's hits, has_more is true and next_offset is the next page's offset.
   */
  @Test
  public void searchNotesWithMoreHitsThanTheLimitShouldSayMoreFollow() throws Exception { // NOSONAR
    mockSearchablePages(3);

    NoteSearchCollectionModel result = runWithConversationAndStaticMocks(() -> tool.searchNotes("note", null, 4, 2, null));

    assertEquals(List.of(NOTE_ID, NOTE_ID + 1), result.notes().stream().map(NoteSearchHitModel::noteId).toList());
    assertTrue(result.hasMore());
    assertEquals(Integer.valueOf(6), result.nextOffset());
    assertEquals(6, JSON.valueToTree(result).get("next_offset").asInt());
  }

  /**
   * When the search finds no more hits than the limit, has_more is false and
   * next_offset is left out of the answer.
   */
  @Test
  public void searchNotesWithoutMoreHitsShouldLeaveOutTheNextOffset() throws Exception { // NOSONAR
    mockSearchablePages(2);

    NoteSearchCollectionModel result = runWithConversationAndStaticMocks(() -> tool.searchNotes("note", null, 4, 2, null));

    assertEquals(2, result.notes().size());
    assertFalse(result.hasMore());
    assertNull(result.nextOffset());
    JsonNode json = JSON.valueToTree(result);
    assertFalse(json.has("next_offset"));
    assertFalse(json.get("has_more").asBoolean());
  }

  /**
   * Without offset nor max_chars, get_note returns the whole content and none
   * of the part's fields.
   */
  @Test
  public void getNoteWithoutPartParametersShouldReturnTheWholeContent() throws Exception { // NOSONAR
    stubNoteContent(LONG_HTML);

    NoteModel result = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, null));

    assertEquals(LONG_HTML, result.htmlContent());
    assertNull(result.offset());
    assertNull(result.endOffset());
    assertNull(result.totalChars());
    assertNull(result.nextOffset());
    assertNull(result.versionNumber());
    JsonNode json = JSON.valueToTree(result);
    for (String field : List.of("offset", "end_offset", "total_chars", "next_offset", "version_number")) {
      assertFalse(field, json.has(field));
    }
  }

  /**
   * A long note is read part by part: each part ends where it splits no tag,
   * says its bounds, the whole length and the next part's offset, and the
   * parts read from next_offset join into the whole content.
   */
  @Test
  public void getNoteShouldReadALongNotePartByPart() throws Exception { // NOSONAR
    stubNoteContent(LONG_HTML);

    NoteModel first = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, 0L, 10, null));

    // "<p>Hello <b>world</b></p>": 10 characters end inside "<b>", cut before it
    assertEquals("<p>Hello ", first.htmlContent());
    assertEquals(Integer.valueOf(0), first.offset());
    assertEquals(Integer.valueOf(9), first.endOffset());
    assertEquals(Integer.valueOf(LONG_HTML.length()), first.totalChars());
    assertEquals(Integer.valueOf(9), first.nextOffset());
    JsonNode json = JSON.valueToTree(first);
    assertEquals(0, json.get("offset").asInt());
    assertEquals(LONG_HTML.length(), json.get("total_chars").asInt());

    StringBuilder whole = new StringBuilder(first.htmlContent());
    Integer next = first.nextOffset();
    int parts = 1;
    while (next != null) {
      long from = next;
      NoteModel part = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, from, 10, null));
      assertEquals(next, part.offset());
      // longer only when a single tag is, which is returned whole
      assertTrue(part.htmlContent(), part.htmlContent().length() <= 10 || part.htmlContent().matches("<[^>]*>"));
      assertFalse(part.htmlContent(), part.htmlContent().lastIndexOf('<') > part.htmlContent().lastIndexOf('>'));
      whole.append(part.htmlContent());
      next = part.nextOffset();
      parts++;
    }
    assertEquals(LONG_HTML, whole.toString());
    assertTrue(parts > 2);
  }

  /**
   * An offset that falls inside a tag starts at that tag, and an offset past
   * the end returns an empty last part.
   */
  @Test
  public void getNoteWithAnOffsetInsideATagShouldStartAtTheTag() throws Exception { // NOSONAR
    stubNoteContent(LONG_HTML);

    NoteModel inside = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, 11L, 3, null));
    NoteModel past = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, 10_000L, null, null));

    assertEquals(Integer.valueOf(9), inside.offset());
    assertEquals("<b>", inside.htmlContent());
    assertEquals(Integer.valueOf(LONG_HTML.length()), past.offset());
    assertNull(past.nextOffset());
  }

  /**
   * max_chars is clamped to 200000 above it and to 1 below 1, and offset
   * alone reads 40000 characters.
   */
  @Test
  public void getNoteShouldClampMaxChars() throws Exception { // NOSONAR
    String html = "<p>" + "a".repeat(250_000) + "</p>";
    stubNoteContent(html);

    NoteModel capped = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, 0L, 500_000, null));
    NoteModel single = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, 3L, -5, null));
    NoteModel defaulted = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, 3L, null, null));

    assertEquals(NoteMcpTool.MAX_PART_CHARS, capped.htmlContent().length());
    assertEquals(Integer.valueOf(NoteMcpTool.MAX_PART_CHARS), capped.nextOffset());
    assertEquals("a", single.htmlContent());
    assertEquals(NoteMcpTool.DEFAULT_PART_CHARS, defaulted.htmlContent().length());
  }

  /**
   * A tag longer than max_chars is returned whole rather than an empty part
   * that would never move on.
   */
  @Test
  public void getNoteWithATagLongerThanMaxCharsShouldReturnTheTag() throws Exception { // NOSONAR
    String html = "<img src=\"https://meeds.test/a-long-image-path.png\" /><p>after</p>";
    stubNoteContent(html);

    NoteModel result = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, 0L, 5, null));

    assertEquals("<img src=\"https://meeds.test/a-long-image-path.png\" />", result.htmlContent());
    assertEquals(Integer.valueOf(html.indexOf("<p>")), result.nextOffset());
  }

  /**
   * A cut never splits a tag, a quoted attribute holding a {@code >}, a
   * comment, a character reference or a surrogate pair.
   */
  @Test
  public void safeBoundaryShouldNeverSplitATagAReferenceOrAPair() {
    String quoted = "<a title=\"a>b\" href=\"x\">link</a>";
    assertEquals(0, NoteMcpTool.safeBoundary(quoted, 12));
    assertEquals(24, NoteMcpTool.safeBoundary(quoted, 24));
    String comment = "ab<!-- x > y -->cd";
    assertEquals(2, NoteMcpTool.safeBoundary(comment, 10));
    assertEquals(16, NoteMcpTool.safeBoundary(comment, 16));
    String entity = "<p>a&nbsp;b</p>";
    assertEquals(4, NoteMcpTool.safeBoundary(entity, 7));
    assertEquals(10, NoteMcpTool.safeBoundary(entity, 10));
    String pair = "a\uD83D\uDE00b";
    assertEquals(1, NoteMcpTool.safeBoundary(pair, 2));
    assertEquals(3, NoteMcpTool.safeBoundary(pair, 3));
    assertEquals(0, NoteMcpTool.safeBoundary(pair, -1));
    assertEquals(pair.length(), NoteMcpTool.safeBoundary(pair, 99));
    assertEquals(10, NoteMcpTool.boundaryAfter(entity, 4));
    assertEquals(3, NoteMcpTool.boundaryAfter(pair, 1));
  }

  /**
   * get_note reads one version of the history by its number: its title and
   * content, with the version's number.
   */
  @Test
  public void getNoteWithAVersionNumberShouldReadThatVersion() throws Exception { // NOSONAR
    Page note = restorablePage();
    PageHistory version = pageHistory(note, 2L, "Old title", "<p>old</p>");
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(List.of(pageHistory(note,
                                                                                                      3L,
                                                                                                      "Current title",
                                                                                                      "<p>current</p>"),
                                                                                          version));

    NoteModel result = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, 2L));

    assertEquals("Old title", result.title());
    assertTrue(result.htmlContent(), result.htmlContent().contains("old"));
    assertFalse(result.htmlContent(), result.htmlContent().contains("current"));
    assertEquals(Long.valueOf(2L), result.versionNumber());
    assertEquals(2, JSON.valueToTree(result).get("version_number").asInt());
  }

  /**
   * get_note refuses a version number the history doesn't hold.
   */
  @Test
  public void getNoteWithAnUnknownVersionNumberShouldThrow() throws Exception { // NOSONAR
    Page note = restorablePage();
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(List.of(pageHistory(note, 1L, TITLE, CONTENT)));

    assertThrows(ObjectNotFoundException.class, () -> runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, 7L)));
  }

  /**
   * The version history is read a page at a time, without the versions'
   * content: a first page says more follow and where, the last page says none
   * do and leaves out next_offset.
   */
  @Test
  public void getNoteVersionsShouldBePaginatedWithoutContent() throws Exception { // NOSONAR
    Page note = restorablePage();
    List<PageHistory> history = new java.util.ArrayList<>();
    for (long number = 25; number > 0; number--) {
      history.add(pageHistory(note, number, TITLE + number, "<p>content " + number + "</p>"));
    }
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(history);

    NoteVersionCollectionModel first = runWithStaticMocks(() -> tool.getNoteVersions(NOTE_ID, null, null, null));
    NoteVersionCollectionModel last = runWithStaticMocks(() -> tool.getNoteVersions(NOTE_ID, null, 20, 10));

    assertEquals(10, first.versions().size());
    assertEquals(10, first.usedLimit());
    assertEquals(Long.valueOf(25L), first.versions().get(0).versionNumber());
    assertTrue(first.hasMore());
    assertEquals(Integer.valueOf(10), first.nextOffset());
    JsonNode version = JSON.valueToTree(first).get("versions").get(0);
    assertEquals(Set.of("version_number", "version_id", "title", "updated_date", "author"), fieldNames(version));

    assertEquals(5, last.versions().size());
    assertEquals(Long.valueOf(5L), last.versions().get(0).versionNumber());
    assertFalse(last.hasMore());
    assertNull(last.nextOffset());
    assertFalse(JSON.valueToTree(last).has("next_offset"));
  }

  /**
   * A version history limit above the maximum is clamped to 100.
   */
  @Test
  public void getNoteVersionsShouldClampTheLimitTo100() throws Exception { // NOSONAR
    Page note = restorablePage();
    List<PageHistory> history = new java.util.ArrayList<>();
    for (long number = 150; number > 0; number--) {
      history.add(pageHistory(note, number, TITLE, CONTENT));
    }
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(history);

    NoteVersionCollectionModel result = runWithStaticMocks(() -> tool.getNoteVersions(NOTE_ID, null, null, 101));

    assertEquals(100, result.usedLimit());
    assertEquals(100, result.versions().size());
    assertEquals(Integer.valueOf(100), result.nextOffset());
  }

  /**
   * The service returns the version history in no stated order, so the tool
   * sorts it by number before paging: read page after page, an unordered
   * history comes back newest first, every version once.
   */
  @Test
  public void getNoteVersionsShouldPageAnUnorderedHistoryNewestFirst() throws Exception { // NOSONAR
    Page note = restorablePage();
    List<PageHistory> history = new java.util.ArrayList<>();
    for (long number : new long[] { 7, 23, 1, 15, 25, 2, 11, 19, 4, 13, 24, 9, 17, 3, 21, 6, 12, 20, 8, 16, 5, 22, 10, 18, 14 }) {
      history.add(pageHistory(note, number, TITLE + number, CONTENT));
    }
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(note, USER, null)).thenReturn(history);

    List<Long> read = new java.util.ArrayList<>();
    Integer next = 0;
    int pages = 0;
    while (next != null) {
      int from = next;
      NoteVersionCollectionModel page = runWithStaticMocks(() -> tool.getNoteVersions(NOTE_ID, null, from, 10));
      page.versions().forEach(version -> read.add(version.versionNumber()));
      next = page.nextOffset();
      pages++;
    }

    List<Long> expected = new java.util.ArrayList<>();
    for (long number = 25; number > 0; number--) {
      expected.add(number);
    }
    assertEquals(expected, read);
    assertEquals(3, pages);
  }

  /**
   * A part of the current note names the published version it was cut from,
   * when that version is the one the read returned; passed back as
   * version_number, it pins the next parts to that version although the note
   * was edited in between.
   */
  @Test
  public void getNotePartsShouldNameThePublishedVersionAndReadOnFromIt() throws Exception { // NOSONAR
    String[] current = { LONG_HTML };
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenAnswer(invocation -> {
      Page page = restorablePage();
      page.setContent(current[0]);
      page.setLatestVersionId("12-7");
      return page;
    });
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    lenient().when(noteService.canEditNote(any(Page.class), eq(USER))).thenReturn(true);
    PageVersion published = new PageVersion();
    published.setId("12-7");
    published.setName("7");
    when(noteService.getPublishedVersionByPageIdAndLang(NOTE_ID, null)).thenReturn(published);
    Page note = restorablePage();
    when(noteService.getVersionsHistoryOfNoteByLang(any(Page.class), eq(USER), eq(null))).thenReturn(List.of(pageHistory(note,
                                                                                                                         8L,
                                                                                                                         TITLE,
                                                                                                                         "<p>edited</p>"),
                                                                                                             pageHistory(note,
                                                                                                                         7L,
                                                                                                                         TITLE,
                                                                                                                         LONG_HTML)));

    NoteModel first = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, 0L, 10, null));
    // the note is edited between two calls
    current[0] = "<p>edited</p>";
    long from = first.nextOffset();
    NoteModel second = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, from, 10, first.versionNumber()));

    assertEquals(Long.valueOf(7L), first.versionNumber());
    assertEquals(7, JSON.valueToTree(first).get("version_number").asInt());
    assertEquals(LONG_HTML.substring(second.offset(), second.endOffset()), second.htmlContent());
    assertEquals(Long.valueOf(7L), second.versionNumber());
  }

  /**
   * A part of the current note names no version when the latest published
   * version isn't the one the read returned: a translation read with no
   * version of its own holds the default content, and a version published
   * after the read is another one.
   */
  @Test
  public void getNotePartShouldNameNoVersionWhenThePublishedOneIsNotTheOneRead() throws Exception { // NOSONAR
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenAnswer(invocation -> {
      Page page = restorablePage();
      page.setContent(LONG_HTML);
      page.setLatestVersionId("12-7");
      return page;
    });
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    lenient().when(noteService.canEditNote(any(Page.class), eq(USER))).thenReturn(true);
    PageVersion newer = new PageVersion();
    newer.setId("12-8");
    newer.setName("8");
    when(noteService.getPublishedVersionByPageIdAndLang(NOTE_ID, null)).thenReturn(newer);

    NoteModel part = runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, 0L, 10, null));

    assertNull(part.versionNumber());
    assertFalse(JSON.valueToTree(part).has("version_number"));
  }

  /**
   * A region-qualified translation is stored as {@code Locale.toString()},
   * "es_ES", and read by that code, trimmed but not case-folded, whether its
   * current content or one of its versions is read.
   */
  @Test
  public void getNoteWithARegionQualifiedLanguageShouldReadThatTranslation() throws Exception { // NOSONAR
    Page esNote = restorablePage();
    esNote.setTitle("Título");
    esNote.setLang("es_ES");
    Page defaultNote = restorablePage();
    lenient().when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(defaultNote);
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, "es_ES")).thenReturn(esNote);
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    when(noteService.getVersionsHistoryOfNoteByLang(esNote, USER, "es_ES")).thenReturn(List.of(pageHistory(esNote,
                                                                                                           3L,
                                                                                                           "Título antiguo",
                                                                                                           "<p>antiguo</p>")));

    NoteModel current = runWithStaticMocks(() -> tool.getNote(NOTE_ID, "es_ES", null, null, null));
    NoteModel version = runWithStaticMocks(() -> tool.getNote(NOTE_ID, " es_ES ", null, null, 3L));

    assertEquals("Título", current.title());
    assertEquals("Título antiguo", version.title());
    assertEquals(Long.valueOf(3L), version.versionNumber());
  }

  /**
   * A version read is refused, before any version is looked up, to a user who
   * can't view the note.
   */
  @Test
  public void getNoteWithAVersionNumberShouldBeRefusedWhenTheUserCantViewTheNote() throws Exception { // NOSONAR
    Page note = restorablePage();
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(false);

    assertThrows(IllegalAccessException.class, () -> runWithStaticMocks(() -> tool.getNote(NOTE_ID, null, null, null, 2L)));
    verify(noteService, never()).getVersionsHistoryOfNoteByLang(any(Page.class), anyString(), any());
  }

  /**
   * A translation is removed under its code as stored, so a case variant of
   * the code, which matches it in the list, deletes that translation and not
   * a code no version holds.
   */
  @Test
  public void removeNoteTranslationWithACaseVariantShouldDeleteTheStoredCode() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("fr", "es_ES"));

    runWithStaticMocks(() -> tool.removeNoteTranslation(NOTE_ID, "ES_es"));

    verify(noteService).deleteVersionsByNoteIdAndLang(NOTE_ID, "es_ES");
    verify(noteService, never()).deleteVersionsByNoteIdAndLang(NOTE_ID, "ES_es");
  }

  /**
   * A language given in the wrong case is resolved to the code the
   * translation is stored under, so "FR" reads the "fr" translation and its
   * history, not the default content and an empty history: the version
   * queries compare the code exactly.
   */
  @Test
  public void getNoteWithAWrongCaseLanguageShouldReadTheStoredTranslation() throws Exception { // NOSONAR
    Page frNote = restorablePage();
    frNote.setTitle("Titre");
    frNote.setLang("fr");
    Page defaultNote = restorablePage();
    lenient().when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(defaultNote);
    lenient().when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, "FR")).thenReturn(defaultNote);
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, "fr")).thenReturn(frNote);
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("fr"));
    when(noteService.getVersionsHistoryOfNoteByLang(frNote, USER, "fr")).thenReturn(List.of(pageHistory(frNote,
                                                                                                        2L,
                                                                                                        "Ancien titre",
                                                                                                        "<p>ancien</p>")));

    NoteModel current = runWithStaticMocks(() -> tool.getNote(NOTE_ID, "FR", null, null, null));
    NoteModel version = runWithStaticMocks(() -> tool.getNote(NOTE_ID, " FR ", null, null, 2L));
    NoteVersionCollectionModel versions = runWithStaticMocks(() -> tool.getNoteVersions(NOTE_ID, "FR", null, null));

    assertEquals("Titre", current.title());
    assertEquals("Ancien titre", version.title());
    assertEquals(1, versions.versions().size());
  }

  /**
   * A language no translation of the note holds yet is written in the
   * platform's locale form, so a new translation asked for as "FR" or "pt-br"
   * is stored as "fr" or "pt_BR", the codes the editor's language list uses.
   * Mutant: the code kept as the caller typed it.
   */
  @Test
  public void aNewTranslationLanguageIsWrittenInThePlatformLocaleForm() {
    assertEquals("fr", NoteMcpTool.toLocaleForm("FR"));
    assertEquals("pt_BR", NoteMcpTool.toLocaleForm("pt-br"));
    assertEquals("zh_TW", NoteMcpTool.toLocaleForm("ZH_tw"));
    assertEquals("de", NoteMcpTool.toLocaleForm("de"));
  }

  /**
   * An update in a wrong-case language writes the existing translation, from
   * its own state and under its stored code, never a second translation next
   * to it.
   */
  @Test
  public void updateNoteWithAWrongCaseLanguageShouldWriteTheStoredTranslation() throws Exception { // NOSONAR
    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Titre FR");
    lenient().when(frNote.getLang()).thenReturn("fr");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("FR"))).thenReturn(defaultNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    when(noteService.canEditNote(defaultNote, USER)).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("fr"));
    when(noteService.updateNote(eq(defaultNote), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity)))
                                                                                                                     .thenReturn(defaultNote);

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, null, "nouveau contenu", "FR"));

    verify(defaultNote).setTitle("Titre FR");
    verify(defaultNote).setLang("fr");
    verify(defaultNote, never()).setLang("FR");
    verify(noteService).removeDraftOfNote(any(WikiPageParams.class), eq("fr"));
  }

  /**
   * An update in a language the note holds no translation of writes the new
   * translation in the platform's locale form: "FR" on a note translated in
   * German only is stored as "fr". Mutant: the code kept as the caller typed
   * it when no stored translation matches.
   */
  @Test
  public void updateNoteInANewWrongCaseLanguageShouldWriteItInTheLocaleForm() throws Exception { // NOSONAR
    Page defaultNote = mockPage(String.valueOf(NOTE_ID), "Note");

    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(defaultNote);
    lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(defaultNote);
    lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("FR"))).thenReturn(defaultNote);
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    when(noteService.canEditNote(defaultNote, USER)).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("de"));
    when(noteService.updateNote(eq(defaultNote), eq(PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE), eq(currentIdentity)))
                                                                                                                     .thenReturn(defaultNote);

    runWithStaticMocks(() -> tool.updateNote(NOTE_ID, "Titre", "contenu", "FR"));

    verify(defaultNote).setLang("fr");
    verify(defaultNote, never()).setLang("FR");
    verify(noteService).removeDraftOfNote(any(WikiPageParams.class), eq("fr"));
  }

  /**
   * A summary set in a wrong-case language goes into the stored translation's
   * metadata, keyed {@code <id>-fr}, not into a new {@code <id>-FR} no version
   * reads.
   */
  @Test
  public void setNoteSummaryWithAWrongCaseLanguageShouldWriteTheStoredTranslationsMetadata() throws Exception { // NOSONAR
    Page frNote = mockPage(String.valueOf(NOTE_ID), "Note FR");
    lenient().when(frNote.getLang()).thenReturn("fr");
    lenient().when(frNote.getProperties()).thenReturn(new NotePageProperties());
    org.exoplatform.social.core.identity.model.Identity userIdentity =
                                                                     mock(org.exoplatform.social.core.identity.model.Identity.class);
    lenient().when(userIdentity.getId()).thenReturn("42");

    lenient().when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("FR"))).thenReturn(frNote);
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq("fr"))).thenReturn(frNote);
    when(noteService.canViewNote(frNote, USER)).thenReturn(true);
    when(noteService.canEditNote(frNote, USER)).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("fr"));
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(userIdentity);

    runWithStaticMocks(() -> tool.setNoteSummary(NOTE_ID, "nouveau resume", "FR"));

    verify(noteService).saveNoteMetadata(any(NotePageProperties.class), eq("fr"), eq(42L));
    verify(noteService, never()).saveNoteMetadata(any(NotePageProperties.class), eq("FR"), anyLong());
    verify(frNote).setLang("fr");
  }

  /**
   * A code stored exactly as given is used over a stored case variant of it,
   * and a code no translation is stored under is used as given, a new
   * translation.
   */
  @Test
  public void aLanguageShouldMatchItsExactStoredCodeFirstAndANewCodeAsGiven() throws Exception { // NOSONAR
    Page esNote = restorablePage();
    esNote.setTitle("Título");
    esNote.setLang("es_ES");
    Page decoy = restorablePage();
    decoy.setTitle("Decoy");
    Page defaultNote = restorablePage();
    lenient().when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenReturn(defaultNote);
    lenient().when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, "ES_es")).thenReturn(decoy);
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, "es_ES")).thenReturn(esNote);
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    // "ES_es" sorts first, so only an exact match first reads "es_ES"
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("ES_es", "es_ES"));

    NoteModel es = runWithStaticMocks(() -> tool.getNote(NOTE_ID, "es_ES", null, null, null));
    assertEquals("Título", es.title());

    Page deNote = restorablePage();
    deNote.setTitle("Titel");
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, "de")).thenReturn(deNote);
    NoteModel de = runWithStaticMocks(() -> tool.getNote(NOTE_ID, "de", null, null, null));
    assertEquals("Titel", de.title());
  }

  /**
   * With both "fr" and "FR" stored, "fr" removes "fr": the exact code first,
   * not the first case-insensitive match of a list in no order.
   */
  @Test
  public void removeNoteTranslationShouldPreferTheExactStoredCode() throws Exception { // NOSONAR
    Page note = mockPage(String.valueOf(NOTE_ID), "Note");
    when(noteService.getNoteByIdAndLang(eq(NOTE_ID), eq(currentIdentity), eq(null), eq(null))).thenReturn(note);
    when(noteService.canViewNote(note, USER)).thenReturn(true);
    when(noteService.canEditNote(note, USER)).thenReturn(true);
    when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("FR", "fr"));

    runWithStaticMocks(() -> tool.removeNoteTranslation(NOTE_ID, "fr"));

    verify(noteService).deleteVersionsByNoteIdAndLang(NOTE_ID, "fr");
    verify(noteService, never()).deleteVersionsByNoteIdAndLang(NOTE_ID, "FR");
  }

  /**
   * The search pages through the first 10,000 hits at most, the search
   * engine's result window: an offset past it is clamped so that the page,
   * and the one extra hit asked for, end within it, and no next page is
   * offered past it, so next_offset never overflows nor repeats a page.
   */
  @Test
  public void searchNotesShouldPageWithinTheSearchWindow() throws Exception { // NOSONAR
    mockSearchablePages(11);

    NoteSearchCollectionModel huge = runWithConversationAndStaticMocks(() -> tool.searchNotes("note",
                                                                                               null,
                                                                                               Integer.MAX_VALUE,
                                                                                               10,
                                                                                               null));
    NoteSearchCollectionModel nearEnd = runWithConversationAndStaticMocks(() -> tool.searchNotes("note", null, 9_979, 10, null));

    ArgumentCaptor<WikiSearchData> captor = ArgumentCaptor.forClass(WikiSearchData.class);
    verify(noteService, times(2)).search(captor.capture());
    assertEquals(9_989, captor.getAllValues().get(0).getOffset());
    assertEquals(11, captor.getAllValues().get(0).getLimit());
    assertTrue(captor.getAllValues().get(0).getOffset() + captor.getAllValues().get(0).getLimit() <= 10_000);
    assertFalse(huge.hasMore());
    assertNull(huge.nextOffset());

    assertEquals(9_979, captor.getAllValues().get(1).getOffset());
    assertTrue(nearEnd.hasMore());
    assertEquals(Integer.valueOf(9_989), nearEnd.nextOffset());
  }

  /**
   * Stubs the note search to find the given note ids.
   *
   * @param noteIds the ids of the notes found
   */
  @SuppressWarnings({ "deprecation", "rawtypes", "unchecked" })
  private void mockSearchResults(List<Long> noteIds) throws Exception { // NOSONAR
    List<SearchResult> results = noteIds.stream().map(id -> {
      SearchResult result = mock(SearchResult.class);
      lenient().when(result.getId()).thenReturn(id);
      return result;
    }).toList();
    ObjectPageList wikiSearchResult = mock(ObjectPageList.class);
    when(wikiSearchResult.getAll()).thenReturn(results);
    when(noteService.search(any(WikiSearchData.class))).thenReturn(wikiSearchResult);
  }

  /**
   * Stubs the note search to find the given number of readable notes, from
   * {@link #NOTE_ID} on.
   *
   * @param count the number of notes found
   */
  private void mockSearchablePages(int count) throws Exception { // NOSONAR
    List<Long> ids = new java.util.ArrayList<>();
    for (long id = NOTE_ID; id < NOTE_ID + count; id++) {
      Page page = mockPage(String.valueOf(id), "Note " + id);
      lenient().when(noteService.getNoteByIdAndLang(id, currentIdentity, null, null)).thenReturn(page);
      lenient().when(noteService.canViewNote(page, USER)).thenReturn(true);
      ids.add(id);
    }
    Space space = mockSpace();
    lenient().when(spaceService.getSpaceByGroupId(GROUP_ID)).thenReturn(space);
    mockSearchResults(ids);
  }

  /**
   * Makes the note readable with the given HTML content, as a fresh page on
   * each read, so that one read's sanitizing doesn't leak into the next.
   *
   * @param html the note's content
   */
  private void stubNoteContent(String html) throws Exception { // NOSONAR
    when(noteService.getNoteByIdAndLang(NOTE_ID, currentIdentity, null, null)).thenAnswer(invocation -> {
      Page page = restorablePage();
      page.setContent(html);
      return page;
    });
    when(noteService.canViewNote(any(Page.class), eq(USER))).thenReturn(true);
    lenient().when(noteService.canEditNote(any(Page.class), eq(USER))).thenReturn(true);
  }

  /**
   * Lists the field names of a JSON object.
   *
   * @param node the JSON object
   * @return its field names
   */
  private Set<String> fieldNames(JsonNode node) {
    return new java.util.HashSet<>(node.propertyNames());
  }

  private Page restorablePage() {
    Page note = new Page();
    note.setId(String.valueOf(NOTE_ID));
    note.setName("3f2504e0-4f89-11d3-9a0c-0305e82c3301");
    note.setTitle("Current title");
    note.setContent("<p>current</p>");
    note.setWikiType(WIKI_TYPE);
    note.setWikiOwner(GROUP_ID);
    note.setAuthor(USER);
    note.setLastUpdater(USER);
    note.setCreatedDate(new Date());
    note.setUpdatedDate(new Date());
    return note;
  }

  // as EntityConverter#convertPageVersionEntityToPageHistory builds one: the name is the PAGE's name
  private PageHistory pageHistory(Page note, long versionNumber, String title, String content) {
    PageHistory version = new PageHistory();
    version.setId(note.getId() + "-" + versionNumber);
    version.setVersionNumber(versionNumber);
    version.setName(note.getName());
    version.setTitle(title);
    version.setContent(content);
    version.setAuthor(USER);
    version.setCreatedDate(new Date());
    version.setUpdatedDate(new Date());
    return version;
  }

  private NotePageProperties coverProperties(long featuredImageId) {
    NotePageProperties properties = new NotePageProperties();
    NoteFeaturedImage cover = new NoteFeaturedImage();
    cover.setId(featuredImageId);
    properties.setFeaturedImage(cover);
    return properties;
  }

  private Page mockPage(String id, String title) {
    Page page = mock(Page.class);

    lenient().when(page.getId()).thenReturn(id);
    lenient().when(page.getTitle()).thenReturn(title);
    lenient().when(page.getContent()).thenReturn("<p>Content</p>");
    lenient().when(page.getCreatedDate()).thenReturn(new Date());
    lenient().when(page.getUpdatedDate()).thenReturn(new Date());
    lenient().when(page.getAuthor()).thenReturn(USER);
    lenient().when(page.getLastUpdater()).thenReturn(USER);
    lenient().when(page.getActivityId()).thenReturn("99");
    lenient().when(page.getName()).thenReturn("note-" + id);
    lenient().when(page.getWikiType()).thenReturn(WIKI_TYPE);
    lenient().when(page.getWikiOwner()).thenReturn(GROUP_ID);
    lenient().when(page.isHasChild()).thenReturn(false);
    lenient().when(page.getParentPageId()).thenReturn(null);

    return page;
  }

  /**
   * Makes the personal workspace the only site hosting a notes node, under its
   * dashboard node, after a site with no notes node, as on an eXo platform.
   */
  private void mockPersonalNotesSite() {
    PortalConfig metaSite = new PortalConfig(PortalConfig.PORTAL_TYPE, "dw");
    PortalConfig personalSite = new PortalConfig(PortalConfig.PORTAL_TYPE, "myworkspace");
    UserNode metaRoot = mockUserNode("default", null, List.of(mockUserNode("tasks", "tasks", List.of())));
    UserNode notesNode = mockUserNode("notes", "dashboard/notes", List.of());
    UserNode dashboardNode = mockUserNode("dashboard", "dashboard", List.of(notesNode));
    UserNode personalRoot = mockUserNode("default", null, List.of(dashboardNode));
    when(layoutService.getSites(any())).thenReturn(List.of(metaSite, personalSite));
    when(portalConfigService.getSiteRootNode(PortalConfig.PORTAL_TYPE, "dw", USER, false)).thenReturn(metaRoot);
    when(portalConfigService.getSiteRootNode(PortalConfig.PORTAL_TYPE, "myworkspace", USER, false)).thenReturn(personalRoot);
  }

  /**
   * Mocks a navigation node.
   *
   * @param name the node name
   * @param uri the node URI in its site
   * @param children the node children
   * @return the mocked node
   */
  private UserNode mockUserNode(String name, String uri, List<UserNode> children) {
    UserNode node = mock(UserNode.class);
    lenient().when(node.getName()).thenReturn(name);
    lenient().when(node.getURI()).thenReturn(uri);
    lenient().when(node.getChildren()).thenReturn(children);
    return node;
  }

  private Page mockPersonalPage(String id, String title, String owner) {
    Page page = mockPage(id, title);
    lenient().when(page.getWikiType()).thenReturn(USER_WIKI_TYPE);
    lenient().when(page.getWikiOwner()).thenReturn(owner);
    return page;
  }

  private Wiki mockPersonalWiki(String owner) {
    Wiki wiki = mock(Wiki.class);
    lenient().when(wiki.getId()).thenReturn("wiki-" + owner);
    lenient().when(wiki.getOwner()).thenReturn(owner);
    lenient().when(wiki.getType()).thenReturn(USER_WIKI_TYPE);
    return wiki;
  }

  private Wiki mockWiki() {
    Wiki wiki = mock(Wiki.class);
    lenient().when(wiki.getId()).thenReturn("wiki-id");
    lenient().when(wiki.getOwner()).thenReturn(GROUP_ID);
    lenient().when(wiki.getType()).thenReturn(WIKI_TYPE);
    return wiki;
  }

  /**
   * Stubs the space of {@link #SPACE_ID} and whether the current user is a
   * member of it.
   *
   * @param space the space of {@link #SPACE_ID}
   * @param member whether {@link #USER} is a member of it
   */
  private void mockSpaceMember(Space space, boolean member) {
    when(spaceService.getSpaceById(SPACE_ID)).thenReturn(space);
    when(spaceService.isMember(space, USER)).thenReturn(member);
  }

  private Space mockSpace() {
    Space space = mock(Space.class);
    lenient().when(space.getSpaceId()).thenReturn(SPACE_ID);
    lenient().when(space.getGroupId()).thenReturn(GROUP_ID);
    lenient().when(space.getDisplayName()).thenReturn("Space");
    return space;
  }

  /** The time zone of the current user in {@link #runWithStaticMocks}, UTC unless a test sets another. */
  private String userTimeZone = "UTC";

  private <T> T runWithStaticMocks(CheckedSupplier<T> supplier) throws Exception { // NOSONAR
    try (MockedStatic<McpToolUtils> mcp = mockStatic(McpToolUtils.class);
        MockedStatic<CommonsUtils> commons = mockStatic(CommonsUtils.class);
        MockedStatic<UserToolUtils> users = mockStatic(UserToolUtils.class)) {

      mcp.when(McpToolUtils::getUserTimeZone).thenReturn(TimeZone.getTimeZone(userTimeZone));
      mcp.when(() -> McpToolUtils.formatDate(any(Date.class))).thenReturn("2024-01-01T00:00:00Z");
      mcp.when(() -> McpToolUtils.markdownToHtml(anyString()))
         .thenAnswer(invocation -> "<p>" + invocation.getArgument(0) + "</p>");
      mcp.when(() -> McpToolUtils.inlineMarkdownToHtml(anyString())).thenAnswer(invocation -> invocation.getArgument(0));

      commons.when(CommonsUtils::getCurrentDomain).thenReturn("https://meeds.test");

      UserModel user = new UserModel();
      user.setUsername(USER);
      user.setDisplayName("Root User");

      users.when(() -> UserToolUtils.toUserModel(any(),
                                                 any(),
                                                 any(),
                                                 any(),
                                                 any(),
                                                 anyString(),
                                                 anyString(),
                                                 any(),
                                                 anyBoolean()))
           .thenReturn(user);

      return supplier.get();
    }
  }

  private <T> T runWithConversationAndStaticMocks(CheckedSupplier<T> supplier) throws Exception { // NOSONAR
    try (MockedStatic<ConversationState> conversation = mockStatic(ConversationState.class)) {
      conversation.when(ConversationState::getCurrent).thenReturn(conversationState);
      when(conversationState.getIdentity()).thenReturn(currentIdentity);
      return runWithStaticMocks(supplier);
    }
  }

  private <T> T runWithStaticMocksWithActivity(ActivityModel activityModel, CheckedSupplier<T> supplier) throws Exception { // NOSONAR
    try (MockedStatic<ActivityToolUtils> activities = mockStatic(ActivityToolUtils.class)) {
      activities.when(() -> ActivityToolUtils.toActivityModel(any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              any(),
                                                              anyString(),
                                                              any(),
                                                              any()))
                .thenReturn(activityModel);
      return runWithStaticMocks(supplier);
    }
  }

  private class TestableNoteMcpTool extends NoteMcpTool {

    TestableNoteMcpTool() {
      super(wikiService,
            noteService,
            activityManager,
            identityManager,
            i18NActivityProcessor,
            spaceService,
            translationService,
            profilePropertyService,
            userAcl,
            portalConfigService,
            permanentLinkService,
            uploadService,
            attachmentService,
            fileService,
            layoutService,
            publicationPlugins);
    }

    @Override
    public Identity getCurrentUserAclIdentity() {
      return currentIdentity;
    }

    @Override
    protected Long getScopeSpaceId() {
      if (scopeUnreadable) {
        throw new IllegalStateException("No acting identity");
      }
      return currentScopeSpaceId;
    }

    @Override
    public String getCurrentUserName() {
      return USER;
    }

    @Override
    public Locale getCurrentUserLocale() {
      return Locale.ENGLISH;
    }

    @Override
    public Locale getCurrentUserLocale(String username) {
      return Locale.ENGLISH;
    }
  }

  @FunctionalInterface
  private interface CheckedSupplier<T> {
    T get() throws Exception; // NOSONAR
  }
}
