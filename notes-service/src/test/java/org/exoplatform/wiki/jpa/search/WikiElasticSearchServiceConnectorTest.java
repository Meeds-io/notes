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
package org.exoplatform.wiki.jpa.search;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.exoplatform.wiki.service.search.WikiSearchData;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.commons.search.es.client.ElasticSearchingClient;
import org.exoplatform.component.test.AbstractKernelTest;
import org.exoplatform.container.configuration.ConfigurationManager;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.container.xml.PropertiesParam;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.services.security.IdentityConstants;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.jpa.storage.SpaceStorage;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.SpaceListAccess;
import org.exoplatform.social.core.space.SpaceListAccessType;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.utils.Utils;

import io.meeds.social.search.SpaceSearchConnector;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RunWith(MockitoJUnitRunner.Silent.class)
public class WikiElasticSearchServiceConnectorTest extends AbstractKernelTest {

  private WikiElasticSearchServiceConnector searchServiceConnector;

  @Mock
  private ElasticSearchingClient elasticSearchingClient;

  @Mock
  private IdentityManager                   identityManager;

  @Mock
  private SpaceService                      spaceService;
  
  @Mock
  private SpaceStorage                      spaceStorage;

  @Mock
  private SpaceSearchConnector              spaceSearchConnector;

  @Mock
  private ConfigurationManager              configurationManager;

  private MockedStatic<Utils>               utils;

  @Override
  @Before
  public void setUp() throws Exception {
    super.setUp();
    utils = mockStatic(Utils.class);
    InitParams initParams = new InitParams();
    PropertiesParam properties = new PropertiesParam();
    properties.setProperty("searchType", "wiki-es");
    properties.setProperty("displayName", "wiki-es");
    properties.setProperty("index", "wiki");
    properties.setProperty("type", "wiki,wiki-page");
    properties.setProperty("titleField", "title");
    properties.setProperty("searchFields", "name,title,content,comment,file");
    initParams.put("constructor.params", properties);
    this.searchServiceConnector = new WikiElasticSearchServiceConnector(configurationManager,
                                                                        initParams,
                                                                        elasticSearchingClient,
                                                                        identityManager,
                                                                        spaceService) {
      @Override
      protected String getPermissionFilter() {
        return "";
      }
    };
  }

  @Override
  @After
  public void tearDown() throws Exception {
    utils.close();
    super.tearDown();
  }

  @Test
  public void shouldReturnResultsWithoutExcerptWhenNoHighlight() {

    Identity systemIdentity = new Identity(IdentityConstants.SYSTEM);
    ConversationState.setCurrent(new ConversationState(systemIdentity));
    utils.when(() -> Utils.html2text(anyString())).thenReturn("");
    // Given
    when(elasticSearchingClient.sendRequest(anyString(),anyString()))
           .thenReturn("{\n" + "  \"took\": 939,\n" + "  \"timed_out\": false,\n" + "  \"_shards\": {\n" + "    \"total\": 5,\n"
               + "    \"successful\": 5,\n" + "    \"failed\": 0\n" + "  },\n" + "  \"hits\": {\n" + "    \"total\": 4,\n"
               + "    \"max_score\": 1.0,\n" + "    \"hits\": [{\n" + "      \"_index\": \"wiki\",\n"
               + "      \"_type\": \"wiki-page\",\n" + "      \"_id\": \"2\",\n" + "      \"_score\": 1.0,\n"
               + "      \"_source\": {\n" + "        \"wikiOwner\": \"intranet\",\n"
               + "        \"createdDate\": \"1494833363955\",\n" + "        \"name\": \"Page_1\",\n"
               + "        \"wikiType\": \"portal\",\n" + "        \"updatedDate\": \"1494833363955\",\n"
               + "        \"title\": \"Page 1\",\n" + "        \"url\": \"/portal/intranet/wiki/Page_1\"\n" + "      }\n"
               + "    }, {\n" + "      \"_index\": \"wiki\",\n" + "      \"_type\": \"wiki-page\",\n" + "      \"_id\": \"3\",\n"
               + "      \"_score\": 1.0,\n" + "      \"_source\": {\n" + "        \"wikiOwner\": \"intranet\",\n"
               + "        \"createdDate\": \"1494833380251\",\n" + "        \"name\": \"Page_2\",\n"
               + "        \"wikiType\": \"portal\",\n" + "        \"updatedDate\": \"1494833380251\",\n"
               + "        \"title\": \"Page 2\",\n" + "        \"url\": \"/portal/intranet/wiki/Page_2\"\n" + "      }\n"
               + "    }]\n" + "  }\n" + "}");
    
    this.searchServiceConnector.setSearchQuery("{\n" + "  \"from\": \"@offset@\",\n" + "  \"size\": \"@limit@\",\n"
        + "  \"query\":{\n" + "    \"bool\":{\n" + "      \"filter\":{\n" + "        \"terms\":{\n"
        + "          \"permissions\": [@permissions@]\n" + "        }\n" + "      },\n" + "      \"should\": {\n"
        + "        \"match_phrase\": {\n" + "          \"summary\": {\n" + "            \"query\": \"@term@\",\n"
        + "            \"boost\": 3\n" + "          }\n" + "        }\n" + "      }\n" + " @term_query@,\n" + "      \"must_not\": {\n"
        + "        \"exists\" : { \"field\" : \"sites\" }\n" + "      }\n" + "    }\n" + " @tags_query@  },\n " + "  \"highlight\" : {\n"
        + "    \"number_of_fragments\" : 2,\n" + "    \"fragment_size\" : 150,\n" + "    \"no_match_size\" : 0,\n"
        + "    \"order\": \"score\",\n" + "    \"fields\" : {\n" + "      \"description\" : {\n"
        + "        \"pre_tags\" : [\"<span class='searchMatchExcerpt'>\"],\n" + "        \"post_tags\" : [\"</span>\"]\n"
        + "      },\n" + "      \"summary\" : {\n" + "        \"pre_tags\" : [\"<span class='searchMatchExcerpt'>\"],\n"
        + "        \"post_tags\" : [\"</span>\"]\n" + "      },\n" + "      \"location\" : {\n"
        + "        \"pre_tags\" : [\"<span class='searchMatchExcerpt'>\"],\n" + "        \"post_tags\" : [\"</span>\"]\n"
        + "      }\n" + "    }\n" + "  }\n" + "}");
    when(spaceService.getMemberSpaces("__system")).thenReturn(new SpaceListAccess(spaceStorage,
                                                                                  spaceSearchConnector,
                                                                                  "__system",
                                                                                  SpaceListAccessType.MEMBER));
    when(spaceStorage.getMemberSpacesCount("__system")).thenReturn(0);
    when(identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME,"__system")).thenReturn(new org.exoplatform.social.core.identity.model.Identity("1"));

    // when
    List<String> tagNames = new ArrayList<>();
    tagNames.add("testNoteTag");
    WikiSearchData wikiSearchData = new WikiSearchData(null,"__system");
    wikiSearchData.setTagNames(tagNames);
    wikiSearchData.setWikiOwner(null);
    wikiSearchData.setFavorites(false);
    wikiSearchData.setNotesTreeFilter(false);
    wikiSearchData.setOffset(0);
    wikiSearchData.setLimit(20);

    List<SearchResult> searchResults = searchServiceConnector.searchWiki("*", wikiSearchData);

    // Then
    assertNotNull(searchResults);
    assertEquals(2, searchResults.size());
    assertEquals("", searchResults.get(0).getExcerpt());
    assertEquals("", searchResults.get(1).getExcerpt());
  }

  /**
   * The first document has the key, {@code id}, {@code lang} and dates of one
   * read from an Elasticsearch 9.4.5 index: a note's default language, its
   * {@code id} field being a version's id. The second, a translation, is
   * written from what {@link NoteVersionLanguageIndexingServiceConnector}
   * indexes.
   */
  @Test
  public void shouldTakeTheNoteIdFromANumericKeyOnly() {
    utils.when(() -> Utils.html2text(anyString())).thenReturn("");

    List<SearchResult> results = searchServiceConnector.buildWikiResult("""
        {"hits": {"hits": [
          {"_id": "274", "_score": 1.0, "_source": {"id": "295", "lang": null, "name": "note", "title": "Note",
            "wikiType": "group", "createdDate": "1798364850314", "updatedDate": "1798364850314"}},
          {"_id": "274-fr", "_score": 1.0, "_source": {"id": "296", "lang": "fr", "name": "note", "title": "Note",
            "wikiType": "group", "createdDate": "1798364850314", "updatedDate": "1798364850314"}}
        ]}}
        """);

    assertEquals(List.of(274L, 296L), results.stream().map(SearchResult::getId).toList());
    assertEquals(List.of("274", "274-fr"), results.stream().map(SearchResult::getDocumentId).toList());
  }

  /**
   * Runs {@code searchWiki} against the query template the connector ships,
   * {@code notes-search-query.json}, and returns the Elasticsearch statement
   * sent to the client.
   */
  private String sentStatement(String term, WikiSearchData wikiSearchData) throws Exception {
    when(elasticSearchingClient.sendRequest(anyString(), anyString()))
        .thenReturn("{\"hits\":{\"total\":0,\"hits\":[]}}");
    try (InputStream template = getClass().getResourceAsStream("/notes-search-query.json")) {
      assertNotNull("The shipped query template is not on the test classpath", template);
      this.searchServiceConnector.setSearchQuery(new String(template.readAllBytes(), StandardCharsets.UTF_8));
    }
    when(spaceService.getMemberSpaces("__system")).thenReturn(new SpaceListAccess(spaceStorage,
                                                                                  spaceSearchConnector,
                                                                                  "__system",
                                                                                  SpaceListAccessType.MEMBER));
    when(spaceStorage.getMemberSpacesCount("__system")).thenReturn(0);
    when(identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, "__system"))
        .thenReturn(new org.exoplatform.social.core.identity.model.Identity("1"));
    ConversationState.setCurrent(new ConversationState(new Identity(IdentityConstants.SYSTEM)));
    searchServiceConnector.searchWiki(term, wikiSearchData);
    ArgumentCaptor<String> query = ArgumentCaptor.forClass(String.class);
    verify(elasticSearchingClient).sendRequest(query.capture(), anyString());
    return query.getValue();
  }

  /**
   * A blank term with the date sort set by the MCP tool produces no term
   * clause and a {@code lastUpdatedDate desc} sort. The statement is parsed
   * by a strict JSON parser, which refuses a trailing comma as Elasticsearch
   * does; the unit suite runs no Elasticsearch, so the statement's execution
   * by the engine is checked on a live index, not here.
   */
  @Test
  public void shouldSortByLastUpdatedDateWhenBlankQueryAndDateSort() throws Exception {
    WikiSearchData data = new WikiSearchData("", "__system");
    data.setSortField("date");
    data.setSortDirection("desc");
    data.setNotesTreeFilter(false);
    data.setLimit(5);
    String statement = sentStatement("", data);
    assertFalse(statement.contains("query_string"));
    JsonNode json = JsonMapper.builder().build().readTree(statement);
    assertEquals("desc", json.path("sort").path(0).path("lastUpdatedDate").path("order").asString());
  }

  /**
   * Without a sort field the statement keeps the relevance ({@code _score})
   * sort.
   */
  @Test
  public void shouldSortByScoreWhenNoSortField() throws Exception {
    WikiSearchData data = new WikiSearchData("pricing", "__system");
    data.setNotesTreeFilter(false);
    String statement = sentStatement("pricing", data);
    JsonNode json = JsonMapper.builder().build().readTree(statement);
    assertTrue(json.path("sort").path(0).has("_score"));
  }

  /**
   * The request is filled in one pass and every client value is written as a
   * JSON string value: a term holding a quote, another placeholder's name and
   * a trailing backslash, a tag holding a quote and a placeholder's name, and
   * a sort direction holding a quote. A strict parser, refusing duplicate keys
   * and trailing tokens, reads every value back verbatim and the page size
   * unchanged. Its mutant is the chained {@code String#replace} fill, which
   * rewrites the typed {@code @limit@}.
   */
  @Test
  public void shouldWriteEveryClientValueAsJsonInOnePass() throws Exception {
    String term = "acme \"x @limit@ y\\";
    WikiSearchData data = new WikiSearchData(term, "__system");
    data.setLimit(5);
    data.setTagNames(List.of("t\"ag @offset@"));
    data.setSortField("date");
    data.setSortDirection("desc\"},\"x\":{\"");
    JsonNode json = strictJson(sentStatement(term, data));
    assertEquals("5", json.path("size").asString());
    assertEquals("0", json.path("from").asString());
    assertEquals("acme* \"x* @limit@* y\\*",
                 json.path("query").path("bool").path("must").path("query_string").path("query").asString());
    assertEquals("t\"ag @offset@",
                 json.path("query")
                     .path("bool")
                     .path("should")
                     .path(0)
                     .path("term")
                     .path("metadatas.tags.metadataName.keyword")
                     .path("value")
                     .asString());
    assertEquals("desc", json.path("sort").path(0).path("lastUpdatedDate").path("order").asString());
  }

  /**
   * The searched text as {@code SearchData} escapes it for query_string
   * ({@code acme-corp "x (y \} becomes {@code acme\-corp \"x \(y \\}) is
   * escaped for JSON once: each escaped hyphen is quoted so that query_string
   * splits the word, the other escapes are kept, and a strict parser reads the
   * query_string text back. A typed {@code "} just before a hyphen does not
   * turn the hyphen rewrite off.
   */
  @Test
  public void shouldEscapeTheQueryStringTextForJsonOnce() throws Exception {
    String escapedTerm = "acme\\-corp \\\"x \\(y \\\\";
    WikiSearchData data = new WikiSearchData(escapedTerm, "__system");
    data.setLimit(5);
    JsonNode json = strictJson(sentStatement(escapedTerm, data));
    assertEquals("acme\"\\-\"corp* \\\"x* \\(y* \\\\*",
                 json.path("query").path("bool").path("must").path("query_string").path("query").asString());

    reset(elasticSearchingClient);
    String quoteBeforeHyphen = "a\\\"\\-b";
    json = strictJson(sentStatement(quoteBeforeHyphen, new WikiSearchData(quoteBeforeHyphen, "__system")));
    assertEquals("a\\\"\"\\-\"b*",
                 json.path("query").path("bool").path("must").path("query_string").path("query").asString());
  }

  /**
   * With the notes tree filter, each word of the term is a title wildcard
   * written as a JSON string value, in the same one-pass fill, and the
   * contributed ids are never added.
   */
  @Test
  public void shouldWriteTheTreeFilterTermAsJsonWithoutContributedIds() throws Exception {
    String term = "acme \"x @limit@ y\\";
    WikiSearchData data = new WikiSearchData(term, "__system");
    data.setLimit(5);
    data.setNotesTreeFilter(true);
    data.setTagNames(List.of("t\"ag"));
    data.setSortField("date");
    data.setSortDirection("asc");
    data.setContributedIds(List.of("12"));
    String statement = sentStatement(term, data);
    JsonNode json = strictJson(statement);
    assertEquals("5", json.path("size").asString());
    JsonNode must = json.path("query").path("bool").path("must");
    assertEquals(4, must.size());
    assertEquals("*acme*", must.path(0).path("wildcard").path("title").asString());
    assertEquals("*\"x*", must.path(1).path("wildcard").path("title").asString());
    assertEquals("*@limit@*", must.path(2).path("wildcard").path("title").asString());
    assertEquals("*y\\*", must.path(3).path("wildcard").path("title").asString());
    assertEquals("asc", json.path("sort").path(0).path("lastUpdatedDate").path("order").asString());
    assertFalse(statement.contains("\"ids\""));
  }

  /**
   * The contributed ids join the searched text inside the term clause, under
   * {@code must}, at least one of the two matching, each id written as a JSON
   * string; the outer {@code should} keeps the tags only, so a contributed
   * note must still carry a selected tag.
   */
  @Test
  public void shouldNestTheContributedIdsInTheTermClause() throws Exception {
    WikiSearchData data = new WikiSearchData("acme", "__system");
    data.setLimit(5);
    data.setTagNames(List.of("tag"));
    data.setContributedIds(List.of("12", "1\"3"));
    JsonNode json = strictJson(sentStatement("acme", data));
    JsonNode bool = json.path("query").path("bool");
    JsonNode termClause = bool.path("must").path("bool");
    assertEquals(1, termClause.path("minimum_should_match").asInt());
    assertEquals("acme*", termClause.path("should").path(0).path("query_string").path("query").asString());
    JsonNode ids = termClause.path("should").path(1).path("ids");
    assertEquals(2, ids.path("values").size());
    assertEquals("12", ids.path("values").path(0).asString());
    assertEquals("1\"3", ids.path("values").path(1).asString());
    assertEquals(1.0d, ids.path("boost").asDouble(), 0d);
    assertEquals(1, bool.path("should").size());
    assertTrue(bool.path("should").path(0).has("term"));
    assertEquals(1, bool.path("minimum_should_match").asInt());
    assertTrue(bool.path("filter").isArray());
  }

  /**
   * With no contributed id the term clause is the searched text's alone, as
   * before.
   */
  @Test
  public void shouldKeepTheTermClauseWithoutContributedIds() throws Exception {
    WikiSearchData data = new WikiSearchData("acme", "__system");
    data.setContributedIds(List.of());
    String statement = sentStatement("acme", data);
    JsonNode json = strictJson(statement);
    assertEquals("acme*", json.path("query").path("bool").path("must").path("query_string").path("query").asString());
    assertFalse(statement.contains("\"ids\""));
  }

  /**
   * The sort direction is read against its whitelist, whatever its case, and
   * any other value, a missing one included, sorts by the latest first.
   */
  @Test
  public void shouldReadTheSortDirectionAgainstItsWhitelist() {
    assertEquals("asc", WikiElasticSearchServiceConnector.toSortDirection("asc"));
    assertEquals("asc", WikiElasticSearchServiceConnector.toSortDirection("ASC"));
    assertEquals("desc", WikiElasticSearchServiceConnector.toSortDirection("desc"));
    assertEquals("desc", WikiElasticSearchServiceConnector.toSortDirection(null));
    assertEquals("desc", WikiElasticSearchServiceConnector.toSortDirection("asc\"}"));
  }

  /**
   * The contributed notes' boost is a number from 0.1 to 10; an unset,
   * non-numeric or out-of-range value gives the default.
   */
  @Test
  public void shouldReadTheContributedBoost() {
    assertEquals(1.0d, WikiElasticSearchServiceConnector.parseContributedBoost(null), 0d);
    assertEquals(2.5d, WikiElasticSearchServiceConnector.parseContributedBoost(" 2.5 "), 0d);
    assertEquals(0.1d, WikiElasticSearchServiceConnector.parseContributedBoost("0.1"), 0d);
    assertEquals(10d, WikiElasticSearchServiceConnector.parseContributedBoost("10"), 0d);
    assertEquals(1.0d, WikiElasticSearchServiceConnector.parseContributedBoost("0.05"), 0d);
    assertEquals(1.0d, WikiElasticSearchServiceConnector.parseContributedBoost("11"), 0d);
    assertEquals(1.0d, WikiElasticSearchServiceConnector.parseContributedBoost("high"), 0d);
  }

  /**
   * Parses a request as strictly as the engine: a duplicate key or a trailing
   * token is refused.
   *
   * @param statement the request
   * @return its tree
   */
  private JsonNode strictJson(String statement) {
    return JsonMapper.builder()
                     .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                     .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                     .build()
                     .readTree(statement);
  }

}
