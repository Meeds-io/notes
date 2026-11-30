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
package org.exoplatform.wiki.jpa.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.exoplatform.commons.search.es.client.ElasticSearchingClient;
import org.exoplatform.container.configuration.ConfigurationManager;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.container.xml.PropertiesParam;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.service.search.WikiSearchData;
import org.exoplatform.commons.utils.ListAccess;
import org.exoplatform.social.metadata.MetadataService;

import io.meeds.notes.elasticsearch.AbstractElasticsearchIT;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Executes the query {@link WikiElasticSearchServiceConnector} builds with
 * contributed note ids, through the real {@code notes-search-query.json},
 * against an index carrying the platform's analyzers
 * ({@code es-default-index-settings.json}, commons) and the notes mapping
 * ({@link WikiPageIndexingServiceConnector#getMapping()}). Only the engine
 * tells whether the ids clause sits inside the permission filter and the tag
 * condition: these are the security pins of the notes value search.
 */
public class WikiElasticSearchServiceConnectorIT extends AbstractElasticsearchIT {

  private static final String     INDEX             = "it_notes_" + UUID.randomUUID().toString().replace("-", "");

  private static final String     VIEWER            = "john";

  private static final String     VIEWER_IDENTITY   = "100";

  private static final String     OTHER_IDENTITY    = "999";

  /** A note of the viewer holding the searched word. */
  private static final String     TEXT_NOTE         = "1";

  /** A note of the viewer without the searched word nor a tag. */
  private static final String     VISIBLE_NOTE      = "2";

  /** A note the viewer may not read. */
  private static final String     HIDDEN_NOTE       = "3";

  /** A note of the viewer carrying the tag, without the searched word. */
  private static final String     TAGGED_NOTE       = "4";

  /** A note of the viewer holding a hyphenated word. */
  private static final String     HYPHEN_NOTE       = "6";

  private static final String     TAG               = "blue";

  private static final HttpClient HTTP_CLIENT       = HttpClient.newHttpClient();

  private static final JsonMapper JSON              = JsonMapper.builder().build();

  private WikiElasticSearchServiceConnector connector;

  private String                    lastResponse;

  private int                       lastStatus;

  @BeforeAll
  static void createIndex() throws Exception {
    String settings = resource("es-default-index-settings.json").replace("shard.number", "1")
                                                                .replace("replica.number", "0")
                                                                .replace("max_regex.length", "65536");
    send("PUT", "/" + INDEX, "{\"settings\":" + settings + ",\"mappings\":" + notesMapping() + "}");
    indexNote(TEXT_NOTE, TEXT_NOTE, "Roadmap", "the acme roadmap", VIEWER_IDENTITY, null);
    indexNote(VISIBLE_NOTE, VISIBLE_NOTE, "Pricing", "nothing here", VIEWER_IDENTITY, null);
    indexNote(HIDDEN_NOTE, HIDDEN_NOTE, "Secret", "nothing here", OTHER_IDENTITY, null);
    indexNote(TAGGED_NOTE, TAGGED_NOTE, "Colors", "nothing here", VIEWER_IDENTITY, TAG);
    indexNote(HYPHEN_NOTE, HYPHEN_NOTE, "Network", "the wi-fi setup", VIEWER_IDENTITY, null);
    // A translation of the visible note: its own document, whose id field is
    // its version id
    indexNote(VISIBLE_NOTE + "-fr", "70", "Tarifs", "rien ici", VIEWER_IDENTITY, null);
    // A translation of another note whose version id equals the visible
    // note's id: an ids query matches the document id, never this field
    indexNote("5-de", VISIBLE_NOTE, "Preise", "nichts hier", VIEWER_IDENTITY, null);
    send("POST", "/" + INDEX + "/_refresh", "");
  }

  @AfterAll
  static void deleteIndex() throws Exception {
    send("DELETE", "/" + INDEX, null);
  }

  @BeforeEach
  void setUp() throws Exception {
    ConfigurationManager configurationManager = mock(ConfigurationManager.class);
    when(configurationManager.getInputStream(anyString())).thenAnswer(invocation -> resourceStream("notes-search-query.json"));
    ElasticSearchingClient client = mock(ElasticSearchingClient.class);
    when(client.sendRequest(anyString(), eq(INDEX))).thenAnswer(invocation -> {
      HttpResponse<String> response = HTTP_CLIENT.send(request("POST", "/" + INDEX + "/_search", invocation.getArgument(0)),
                                                       BodyHandlers.ofString());
      lastStatus = response.statusCode();
      lastResponse = response.body();
      return response.body();
    });
    IdentityManager identityManager = mock(IdentityManager.class);
    when(identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, VIEWER)).thenReturn(new Identity(VIEWER_IDENTITY));
    SpaceService spaceService = mock(SpaceService.class);
    @SuppressWarnings("unchecked")
    ListAccess<Space> noSpace = mock(ListAccess.class);
    when(noSpace.getSize()).thenReturn(0);
    when(noSpace.load(0, 0)).thenReturn(new Space[0]);
    when(spaceService.getMemberSpaces(VIEWER)).thenReturn(noSpace);

    InitParams initParams = new InitParams();
    PropertiesParam properties = new PropertiesParam();
    properties.setName("constructor.params");
    properties.setProperty("index", INDEX);
    properties.setProperty("type", "note-page");
    properties.setProperty("searchFields", "name,title,content");
    initParams.put("constructor.params", properties);
    connector = new WikiElasticSearchServiceConnector(configurationManager, initParams, client, identityManager, spaceService);
    connector.setSearchQuery(resource("notes-search-query.json"));
  }

  /**
   * A contributed note the viewer may not read is neither returned nor
   * counted. Its mutant is the ids clause moved out of the {@code bool} whose
   * {@code filter} holds the permissions.
   */
  @Test
  void shouldNotReturnAContributedNoteTheViewerMayNotRead() throws Exception {
    assertEquals(List.of(), search("zzz", List.of(HIDDEN_NOTE), null));
    assertEquals(0, total());
  }

  /**
   * A contributed note the viewer may read is returned although its text does
   * not match, through its original language's document only.
   */
  @Test
  void shouldReturnAContributedNoteByItsOriginalDocument() throws Exception {
    assertEquals(List.of(VISIBLE_NOTE), search("zzz", List.of(VISIBLE_NOTE), null));
    assertEquals(1, total());
  }

  /**
   * A text hit and a contributed note are both returned.
   */
  @Test
  void shouldReturnTheTextHitsAndTheContributedNotes() throws Exception {
    List<String> documentIds = search("acme", List.of(VISIBLE_NOTE), null);
    assertEquals(2, documentIds.size());
    assertTrue(documentIds.containsAll(List.of(TEXT_NOTE, VISIBLE_NOTE)));
  }

  /**
   * With a tag selected, a contributed note without that tag is not returned,
   * even when its text matches too, and one carrying it is. Its mutant is the
   * ids clause put into the outer {@code should} of the tags, where the
   * contributed id of the untagged note matching the text would satisfy the
   * tag condition.
   */
  @Test
  void shouldApplyTheTagConditionToContributedNotes() throws Exception {
    assertEquals(List.of(), search("acme", List.of(TEXT_NOTE), TAG));
    assertEquals(0, total());
    assertEquals(List.of(), search("zzz", List.of(VISIBLE_NOTE), TAG));
    assertEquals(List.of(TAGGED_NOTE), search("zzz", List.of(VISIBLE_NOTE, TAGGED_NOTE), TAG));
  }

  /**
   * Without contributed ids, the search returns its text hits only.
   */
  @Test
  void shouldReturnTheTextHitsOnlyWithoutContributedIds() throws Exception {
    assertEquals(List.of(TEXT_NOTE), search("acme", null, null));
    assertEquals(List.of(), search("zzz", null, null));
  }

  /**
   * A hyphenated word is found as typed: the standard analyzer indexed its
   * parts, and the query_string text quotes the escaped hyphen between them.
   * Its mutant is the hyphen rewrite removed, which makes the word one
   * unanalyzed prefix that matches no token.
   */
  @Test
  void shouldFindAHyphenatedWord() throws Exception {
    assertEquals(List.of(HYPHEN_NOTE), search("wi-fi", null, null));
    assertEquals(List.of(HYPHEN_NOTE), search("wi-fi setup", null, null));
  }

  /**
   * A hyphen at the end of the text, as the live search sends it while the
   * word is typed, or at its start, still finds the word's note and only it:
   * the quoted escaped hyphen then stands beside a bare wildcard or before a
   * prefix, shapes the engine must parse without matching every note.
   */
  @Test
  void shouldFindAWordTypedWithATrailingOrLeadingHyphen() throws Exception {
    assertEquals(List.of(HYPHEN_NOTE), search("wi-", null, null));
    assertEquals(List.of(HYPHEN_NOTE), search("-fi", null, null));
  }

  /**
   * Runs a search as the viewer and returns the hits' index document ids.
   *
   * @param term the searched text
   * @param contributedIds the contributed note ids, or null
   * @param tag the selected tag, or null
   * @return the document ids, in the hits' order
   */
  private List<String> search(String term, List<String> contributedIds, String tag) {
    WikiSearchData data = new WikiSearchData(term, VIEWER);
    data.setLimit(10);
    data.setContributedIds(contributedIds);
    if (tag != null) {
      data.setTagNames(List.of(tag));
    }
    // The storage passes the searched text as SearchData escaped it
    List<SearchResult> results = connector.searchWiki(data.getTitle(), data);
    assertEquals(200, lastStatus, () -> "The engine refused the query: " + lastResponse);
    return results.stream().map(SearchResult::getDocumentId).toList();
  }

  /**
   * The number of hits the engine counted for the last search.
   *
   * @return the total
   */
  private int total() {
    JsonNode total = JSON.readTree(lastResponse).path("hits").path("total");
    return total.isObject() ? total.path("value").asInt() : total.asInt();
  }

  private static String notesMapping() {
    InitParams initParams = new InitParams();
    PropertiesParam properties = new PropertiesParam();
    properties.setName("constructor.params");
    properties.setProperty("index_alias", INDEX);
    properties.setProperty("index_current", INDEX);
    initParams.put("constructor.params", properties);
    return new WikiPageIndexingServiceConnector(initParams,
                                                mock(NoteService.class),
                                                mock(MetadataService.class)).getMapping();
  }

  private static void indexNote(String documentId,
                                String id,
                                String title,
                                String content,
                                String permission,
                                String tag) throws Exception {
    String metadatas = tag == null ? "" : ", \"metadatas\": {\"tags\": [{\"metadataName\": \"%s\"}]}".formatted(tag);
    send("PUT",
         "/" + INDEX + "/_doc/" + documentId,
         """
             {"id": "%s", "name": "%s", "title": "%s", "content": "%s", "owner": "%s", "wikiType": "group",
              "permissions": ["%s"], "createdDate": "1", "updatedDate": "1", "lastUpdatedDate": 1%s}
             """.formatted(id, title.toLowerCase(), title, content, VIEWER, permission, metadatas));
  }

  private static void send(String method, String path, String body) throws Exception {
    HttpResponse<String> response = HTTP_CLIENT.send(request(method, path, body), BodyHandlers.ofString());
    assertTrue(response.statusCode() < 300, () -> method + " " + path + " answered " + response.body());
  }

  private static HttpRequest request(String method, String path, String body) {
    return HttpRequest.newBuilder(URI.create(elasticsearchUrl() + path))
                      .header("Content-Type", "application/json")
                      .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body))
                      .build();
  }

  private static String resource(String name) throws Exception {
    try (InputStream inputStream = resourceStream(name)) {
      return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static InputStream resourceStream(String name) {
    return WikiElasticSearchServiceConnectorIT.class.getClassLoader().getResourceAsStream(name);
  }

}
