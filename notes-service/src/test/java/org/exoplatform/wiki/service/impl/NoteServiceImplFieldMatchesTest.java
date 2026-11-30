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
package org.exoplatform.wiki.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.commons.utils.ObjectPageList;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.resources.LocaleConfigService;
import org.exoplatform.services.security.Identity;
import org.exoplatform.services.thumbnail.ImageThumbnailService;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.social.metadata.MetadataService;
import org.exoplatform.upload.UploadService;
import org.exoplatform.wiki.service.WikiService;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.service.search.WikiSearchData;
import org.exoplatform.wiki.storage.NoteDataStorage;

import io.meeds.social.cms.service.CMSService;
import io.meeds.social.search.model.SearchFieldMatch;
import io.meeds.social.search.model.SearchFieldMatches;
import io.meeds.social.search.model.SearchMatchRequest;
import io.meeds.social.search.model.SearchMatches;
import io.meeds.social.search.service.SearchMatchService;

/**
 * The notes host's side of the search contributors: when it asks them, what
 * it asks, and on which returned notes it attaches what matched.
 */
class NoteServiceImplFieldMatchesTest {

  private static final SearchFieldMatches LINE = new SearchFieldMatches("fas fa-list",
                                                                        "Form values",
                                                                        List.of(new SearchFieldMatch("Client",
                                                                                                     "<mark>acme</mark>")),
                                                                        0,
                                                                        null);

  /**
   * The contributors are asked once for the keyword as typed, the viewer, the
   * selected spaces' ids as the REST layer received them, the number of
   * results wanted and the viewer's locale; the ids they found are added to
   * the search data.
   */
  @Test
  void shouldAskTheContributorsAndAddTheirIds() {
    SearchMatchService searchMatchService = mock(SearchMatchService.class);
    SearchMatches answer = new SearchMatches(List.of("12", "13"), Map.of("12", LINE));
    when(searchMatchService.collect(eq("notes"), any(), anyList())).thenReturn(answer);
    WikiSearchData data = searchData("acme");
    data.setSpaceIds(List.of("3", "4"));
    data.setOffset(10);
    data.setLimit(20);

    assertSame(answer, NoteServiceImpl.collectFieldMatches(data, searchMatchService));

    ArgumentCaptor<SearchMatchRequest> request = ArgumentCaptor.forClass(SearchMatchRequest.class);
    verify(searchMatchService).collect(eq("notes"), request.capture(), eq(List.of()));
    assertSame(data.getViewer(), request.getValue().viewer());
    assertEquals("acme", request.getValue().term());
    assertEquals(List.of(3L, 4L), request.getValue().spaceIds());
    assertEquals(30, request.getValue().limit());
    assertEquals(Locale.FRENCH, request.getValue().locale());
    assertEquals(List.of("12", "13"), data.getContributedIds());
  }

  /**
   * A large offset, or the unbounded default limit, never sizes the
   * contributors' search: they are asked for at most the most ids the service
   * keeps.
   */
  @Test
  void aLargeOffsetOrTheDefaultLimitNeverSizesTheContributorsSearch() {
    SearchMatchService searchMatchService = mock(SearchMatchService.class);
    WikiSearchData data = searchData("acme");
    data.setOffset(2000000000L);
    data.setLimit(10);
    NoteServiceImpl.collectFieldMatches(data, searchMatchService);

    WikiSearchData unbounded = searchData("acme");
    NoteServiceImpl.collectFieldMatches(unbounded, searchMatchService);

    ArgumentCaptor<SearchMatchRequest> request = ArgumentCaptor.forClass(SearchMatchRequest.class);
    verify(searchMatchService, times(2)).collect(eq("notes"), request.capture(), eq(List.of()));
    assertEquals(List.of(SearchMatchService.MAX_CONTRIBUTED, SearchMatchService.MAX_CONTRIBUTED),
                 request.getAllValues().stream().map(SearchMatchRequest::limit).toList());
  }

  /**
   * An empty page (offset and limit 0) still asks the contributors for one id,
   * never for none.
   */
  @Test
  void anEmptyPageAsksTheContributorsForOneId() {
    SearchMatchService searchMatchService = mock(SearchMatchService.class);
    WikiSearchData data = searchData("acme");
    data.setOffset(0);
    data.setLimit(0);

    NoteServiceImpl.collectFieldMatches(data, searchMatchService);

    ArgumentCaptor<SearchMatchRequest> request = ArgumentCaptor.forClass(SearchMatchRequest.class);
    verify(searchMatchService).collect(eq("notes"), request.capture(), eq(List.of()));
    assertEquals(1, request.getValue().limit());
  }

  /**
   * Nothing is asked when the search does not ask for field matches, has a
   * blank keyword, filters the notes tree, or has no viewer; and the search
   * data then carries no contributed id.
   */
  @Test
  void shouldNotAskTheContributorsOutsideAFieldMatchSearch() {
    SearchMatchService searchMatchService = mock(SearchMatchService.class);

    WikiSearchData noFieldMatches = searchData("acme");
    noFieldMatches.setFieldMatches(false);
    WikiSearchData blankKeyword = searchData("  ");
    WikiSearchData treeFilter = searchData("acme");
    treeFilter.setNotesTreeFilter(true);
    WikiSearchData noViewer = searchData("acme");
    noViewer.setViewer(null);

    for (WikiSearchData data : List.of(noFieldMatches, blankKeyword, treeFilter, noViewer)) {
      assertSame(SearchMatches.EMPTY, NoteServiceImpl.collectFieldMatches(data, searchMatchService));
      assertNull(data.getContributedIds());
    }
    assertSame(SearchMatches.EMPTY, NoteServiceImpl.collectFieldMatches(searchData("acme"), null));
    verify(searchMatchService, never()).collect(anyString(), any(), anyList());
  }

  /**
   * A contributors' answer with no id adds no id to the search data.
   */
  @Test
  void shouldAddNoIdWhenTheContributorsFoundNothing() {
    SearchMatchService searchMatchService = mock(SearchMatchService.class);
    when(searchMatchService.collect(eq("notes"), any(), anyList())).thenReturn(SearchMatches.EMPTY);
    WikiSearchData data = searchData("acme");

    assertSame(SearchMatches.EMPTY, NoteServiceImpl.collectFieldMatches(data, searchMatchService));
    assertNull(data.getContributedIds());
  }

  /**
   * A line is attached to the returned note whose index document is the one
   * the contributed id names: the original language's, never a translation's
   * document, even when the translation's version id equals the contributed
   * id; a note without a line gets none.
   */
  @Test
  void shouldAttachTheLineByIndexDocumentId() {
    SearchResult original = result("12", 12L);
    SearchResult translation = result("12-fr", 12L);
    SearchResult otherNoteWithSameVersionId = result("40-de", 12L);
    SearchResult unmatched = result("13", 13L);

    NoteServiceImpl.attachFieldMatches(List.of(original, translation, otherNoteWithSameVersionId, unmatched),
                                       new SearchMatches(List.of("12", "13"), Map.of("12", LINE)));

    assertSame(LINE, original.getFieldMatches());
    assertNull(translation.getFieldMatches());
    assertNull(otherNoteWithSameVersionId.getFieldMatches());
    assertNull(unmatched.getFieldMatches());
  }

  /**
   * The notes search asks the contributors before it queries the index, so
   * that the query carries their ids, and attaches their line to the returned
   * note the contributed id names. Its mutants are either call removed, or the
   * index queried first.
   */
  @Test
  void shouldAskTheContributorsBeforeQueryingTheIndexAndAttachTheirLine() throws Exception {
    SearchMatchService searchMatchService = mock(SearchMatchService.class);
    when(searchMatchService.collect(eq("notes"), any(), anyList())).thenReturn(new SearchMatches(List.of("12"),
                                                                                                  Map.of("12", LINE)));
    NoteDataStorage dataStorage = mock(NoteDataStorage.class);
    SearchResult hit = result("12", 12L);
    List<List<String>> idsAtQuery = new ArrayList<>();
    when(dataStorage.search(any())).thenAnswer(invocation -> {
      idsAtQuery.add(((WikiSearchData) invocation.getArgument(0)).getContributedIds());
      return new ObjectPageList<>(new ArrayList<>(List.of(hit)), 1);
    });
    NoteServiceImpl noteService = new NoteServiceImpl(dataStorage,
                                                      mock(WikiService.class),
                                                      mock(IdentityManager.class),
                                                      mock(SpaceService.class),
                                                      mock(CMSService.class),
                                                      mock(ListenerService.class),
                                                      mock(LocaleConfigService.class),
                                                      mock(FileService.class),
                                                      mock(UploadService.class),
                                                      mock(MetadataService.class),
                                                      mock(ImageThumbnailService.class),
                                                      mock(AttachmentService.class),
                                                      mock(LayoutService.class),
                                                      mock(UserACL.class));
    try (MockedStatic<ExoContainerContext> container = mockStatic(ExoContainerContext.class)) {
      container.when(() -> ExoContainerContext.getService(SearchMatchService.class)).thenReturn(searchMatchService);

      List<SearchResult> results = noteService.search(searchData("acme")).getAll();

      assertEquals(List.of(List.of("12")), idsAtQuery);
      assertSame(LINE, results.get(0).getFieldMatches());
    }
  }

  /**
   * Builds the search data of a field-match keyword search by a viewer.
   *
   * @param keyword the keyword
   * @return the search data
   */
  private WikiSearchData searchData(String keyword) {
    WikiSearchData data = new WikiSearchData(keyword, "john");
    data.setFieldMatches(true);
    data.setViewer(new Identity("john"));
    data.setLocale(Locale.FRENCH);
    return data;
  }

  /**
   * Builds a returned note.
   *
   * @param documentId its index document id
   * @param id the id its index document holds
   * @return the note
   */
  private SearchResult result(String documentId, Long id) {
    SearchResult result = new SearchResult();
    result.setDocumentId(documentId);
    result.setId(id);
    return result;
  }

}
