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

import java.io.InputStream;
import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.exoplatform.social.core.space.SpaceUtils;
import org.exoplatform.wiki.service.search.WikiSearchData;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

import org.exoplatform.commons.search.es.ElasticSearchException;
import org.exoplatform.commons.search.es.client.ElasticSearchingClient;
import org.exoplatform.commons.utils.IOUtil;
import org.exoplatform.commons.utils.ListAccess;
import org.exoplatform.commons.utils.PropertyManager;
import org.exoplatform.container.configuration.ConfigurationManager;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.container.xml.PropertiesParam;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.identity.provider.SpaceIdentityProvider;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.social.core.storage.impl.StorageUtils;
import org.exoplatform.social.metadata.favorite.FavoriteService;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.service.search.SearchResultType;
import org.exoplatform.wiki.utils.Utils;

import io.meeds.notes.legacy.search.es.ElasticSearchServiceConnector;

public class WikiElasticSearchServiceConnector extends ElasticSearchServiceConnector {

  /** The property of {@code constructor.params} holding the contributed ids' boost. */
  public static final String         CONTRIBUTED_BOOST_PROPERTY              = "contributedBoost";

  /** The contributed ids' boost when none is configured or the value is invalid. */
  public static final double         DEFAULT_CONTRIBUTED_BOOST               = 1.0d;

  /** The smallest boost accepted for contributed ids. */
  public static final double         MIN_CONTRIBUTED_BOOST                   = 0.1d;

  /** The largest boost accepted for contributed ids. */
  public static final double         MAX_CONTRIBUTED_BOOST                   = 10d;

  /** The sort direction used when none, or one other than asc or desc, is given. */
  public static final String         DEFAULT_SORT_DIRECTION                  = "desc";

  /**
   * The term clause when a search contributor found notes by their form
   * values: the searched text or the contributed note ids, at least one of
   * them. It sits under {@code must}, in the {@code bool} whose {@code filter}
   * holds the permissions and the favorites, and never in the outer
   * {@code should} of the tags: a contributed note is returned only when the
   * viewer may read it and it carries a selected tag.
   */
  public static final String         SEARCH_QUERY_TERM_WITH_CONTRIBUTED_IDS  = """
      ,"must":{
        "bool":{
          "should": [
            {
              "query_string":{
                "fields": ["name","title","content","comment"],
                "default_operator": "AND",
                "query": "@term@"
              }
            },
            {
              "ids":{
                "values": [@contributed_ids@],
                "boost": @contributed_boost@
              }
            }
          ],
          "minimum_should_match": 1
        }
      }
      """;

  private static final Log           LOG                                     =
                                         ExoLogger.getLogger(WikiElasticSearchServiceConnector.class);

  private static final String        SEARCH_QUERY_FILE_PATH_PARAM            = "query.file.path";

  /** A hyphen as {@code SearchData} escapes it for query_string. */
  private static final String        ESCAPED_HYPHEN                          = "\\-";

  /** An escaped hyphen quoted, which query_string reads as a word separator. */
  private static final String        QUOTED_ESCAPED_HYPHEN                   = "\"\\-\"";

  private final IdentityManager      identityManager;

  private final ConfigurationManager configurationManager;

  private final SpaceService         spaceService;

  private String                     searchQuery;

  private String                     searchQueryFilePath;

  private double                     contributedBoost                        = DEFAULT_CONTRIBUTED_BOOST;

  public static final String         SEARCH_QUERY_TERM                       = """
      ,"must":{
        "query_string":{
          "fields": ["name","title","content","comment"],
          "default_operator": "AND",
          "query": "@term@"
        }
      }
      """;

  public static final String         SEARCH_QUERY_TERM_FOR_NOTES_APPLICATION = """
      ,"must": [
        @wildcard_query@
      ]
      """;

  public static final String         WILDCARD_QUERY                          = """
      {
        "wildcard": {
          "title": "*@term@*"
        }
      }
      """;

  public static final String         DEFAULT_SORTING_QUERY                   = """
          {
            "_score": {
              "order": "desc"
            }
          }
      """;

  public static final String         SORTING_QUERY                           = """
          {
            "@sortField@": {
              "order": "@sortOrder@"
            }
          },
          "_score"
      """;

  /**
   * Reads the search query template path and the contributed ids' boost from
   * the connector's init params.
   *
   * @param configurationManager reads the query template
   * @param initParams {@code query.file.path} and {@code constructor.params}
   *          ({@code index}, {@code type}, {@code searchFields},
   *          {@value #CONTRIBUTED_BOOST_PROPERTY})
   * @param client the search index client
   * @param identityManager resolves the viewer's and the spaces' identities
   * @param spaceService lists the viewer's spaces
   */
  public WikiElasticSearchServiceConnector(ConfigurationManager configurationManager,
                                           InitParams initParams,
                                           ElasticSearchingClient client,
                                           IdentityManager identityManager,
                                           SpaceService spaceService) {
    super(initParams, client);
    this.configurationManager = configurationManager;
    this.identityManager = identityManager;
    this.spaceService = spaceService;
    PropertiesParam param = initParams.getPropertiesParam("constructor.params");
    if (param != null) {
      this.contributedBoost = parseContributedBoost(param.getProperty(CONTRIBUTED_BOOST_PROPERTY));
    }
    if (initParams.containsKey(SEARCH_QUERY_FILE_PATH_PARAM)) {
      searchQueryFilePath = initParams.getValueParam(SEARCH_QUERY_FILE_PATH_PARAM).getValue();
      try {
        retrieveSearchQuery();
      } catch (Exception e) {
        LOG.error("Can't read elasticsearch search query from path {}", searchQueryFilePath, e);
      }
    }
  }

  /**
   * The source fields a search hit returns.
   *
   * @return the fields, as a JSON list's content
   */
  @Override
  protected String getSourceFields() {

    List<String> fields = new ArrayList<>();
    fields.add("title");
    fields.add("url");
    fields.add("wikiType");
    fields.add("owner");
    fields.add("wikiOwner");
    fields.add("createdDate");
    fields.add("updatedDate");
    fields.add("name");
    fields.add("pageName");
    fields.add("content");

    List<String> sourceFields = new ArrayList<>();
    for (String sourceField : fields) {
      sourceFields.add("\"" + sourceField + "\"");
    }

    return StringUtils.join(sourceFields, ",");
  }

  /**
   * Searches the notes the user may read.
   *
   * @param searchedText the searched text
   * @param wikiSearchData the search filters, and the contributed note ids
   * @return the matching notes
   */
  public List<SearchResult> searchWiki(String searchedText, WikiSearchData wikiSearchData) {
      return filteredWikiSearch(searchedText, wikiSearchData);
  }

  /**
   * Reads the contributed notes' boost: a number from
   * {@link #MIN_CONTRIBUTED_BOOST} to {@link #MAX_CONTRIBUTED_BOOST}; an unset
   * value gives the default, and an invalid one the default and a warning.
   *
   * @param value the property's value
   * @return the boost
   */
  static double parseContributedBoost(String value) {
    if (StringUtils.isBlank(value)) {
      return DEFAULT_CONTRIBUTED_BOOST;
    }
    try {
      double boost = Double.parseDouble(value.trim());
      if (boost >= MIN_CONTRIBUTED_BOOST && boost <= MAX_CONTRIBUTED_BOOST) {
        return boost;
      }
    } catch (NumberFormatException e) {
      // falls through to the warning
    }
    LOG.warn("Property exo.search.notes.contributed.boost '{}' is not a number from {} to {}, the default {} is used",
             value,
             MIN_CONTRIBUTED_BOOST,
             MAX_CONTRIBUTED_BOOST,
             DEFAULT_CONTRIBUTED_BOOST);
    return DEFAULT_CONTRIBUTED_BOOST;
  }

  /**
   * The contributed notes' boost.
   *
   * @return the boost
   */
  public double getContributedBoost() {
    return contributedBoost;
  }

  /**
   * Searches the notes of the viewer's spaces and their own, restricted to the
   * selected spaces when some are.
   *
   * @param query the searched text
   * @param wikiSearchData the search filters, and the contributed note ids
   * @return the matching notes, empty when no selected space is the viewer's
   */
  protected List<SearchResult> filteredWikiSearch(String query, WikiSearchData wikiSearchData) {
    Set<String> ids = getUserSpaceIds(wikiSearchData.getUserId(), wikiSearchData.getWikiOwner());
    if (!CollectionUtils.isEmpty(wikiSearchData.getSpaceIds())) {
      List<String> spaceIdentityIds = SpaceUtils.getSpaceIdentityIds(wikiSearchData.getUserId(),wikiSearchData.getSpaceIds());
      ids.retainAll(spaceIdentityIds);
      if (ids.isEmpty()) {
        return Collections.emptyList();
      }
    }
    String esQuery = buildQueryStatement(ids, query, wikiSearchData);
    String jsonResponse = getClient().sendRequest(esQuery, getIndex());
    return buildWikiResult(jsonResponse);
  }

  /**
   * The tags clause: an outer {@code should} of which at least one selected tag
   * must match, each tag name written as a JSON string value.
   *
   * @param values the selected tag names
   * @return the clause, with its leading comma, or empty when none is selected
   */
  private String buildTagsQueryStatement(List<String> values) {
    if (CollectionUtils.isEmpty(values)) {
      return "";
    }
    List<String> tagsQueryParts = values.stream()
            .map(value -> new StringBuilder().append("{\"term\": {\n")
                    .append("            \"metadatas.tags.metadataName.keyword\": {\n")
                    .append("              \"value\": \"")
                    .append(StorageUtils.escapeJsonValue(value))
                    .append("\",\n")
                    .append("              \"case_insensitive\":true\n")
                    .append("            }\n")
                    .append("          }}")
                    .toString())
            .collect(Collectors.toList());
    return new StringBuilder().append(",\"should\": [\n")
            .append(StringUtils.join(tagsQueryParts, ","))
            .append("      ],\n")
            .append("      \"minimum_should_match\": 1")
            .toString();
  }

  /**
   * The term clause. With the notes tree filter, each word is a wildcard on the
   * title, and the contributed ids are never added; otherwise the words, each
   * with a trailing wildcard, are a {@code query_string}, or, when a search
   * contributor found notes, that query or the contributed ids. Every value is
   * written as a JSON string value.
   *
   * @param termQuery the searched text, its special characters removed
   * @param isNotesTreeFilter whether the search filters the notes tree
   * @param contributedIds the contributed note ids, empty for none
   * @return the clause, with its leading comma, or empty when the text is blank
   */
  private String buildTermQuery(String termQuery, boolean isNotesTreeFilter, List<String> contributedIds) {
    if (StringUtils.isBlank(termQuery)) {
      return "";
    }
    if (isNotesTreeFilter) {
      List<String> wildcardQueries = Arrays.stream(termQuery.trim().split("\\s+"))
                                           .filter(StringUtils::isNotBlank)
                                           .map(word -> StorageUtils.fillQueryTemplate(WILDCARD_QUERY,
                                                                                       Map.of("term",
                                                                                              StorageUtils.escapeJsonValue(word))))
                                           .toList();
      if (wildcardQueries.isEmpty()) {
        return "";
      }
      return StorageUtils.fillQueryTemplate(SEARCH_QUERY_TERM_FOR_NOTES_APPLICATION,
                                            Map.of("wildcard_query", StringUtils.join(wildcardQueries, ",")));
    }
    List<String> termsQuery = Arrays.stream(termQuery.split(" "))
                                    .filter(StringUtils::isNotBlank)
                                    .map(word -> word.trim() + "*")
                                    .toList();
    String term = StorageUtils.escapeJsonValue(StringUtils.join(termsQuery, " "));
    String contributedIdsValues = buildContributedIdsValues(contributedIds);
    if (contributedIdsValues.isEmpty()) {
      return StorageUtils.fillQueryTemplate(SEARCH_QUERY_TERM, Map.of("term", term));
    }
    return StorageUtils.fillQueryTemplate(SEARCH_QUERY_TERM_WITH_CONTRIBUTED_IDS,
                                          Map.of("term",
                                                 term,
                                                 "contributed_ids",
                                                 contributedIdsValues,
                                                 "contributed_boost",
                                                 String.valueOf(contributedBoost)));
  }

  /**
   * The contributed ids as the values of an {@code ids} query, each written as
   * a JSON string through {@link StorageUtils#escapeJsonValue(String)}, a
   * second gate after the search-match service's id grammar.
   *
   * @param contributedIds the contributed note ids
   * @return the values, comma separated, or empty when there is none
   */
  private String buildContributedIdsValues(List<String> contributedIds) {
    if (CollectionUtils.isEmpty(contributedIds)) {
      return "";
    }
    return contributedIds.stream()
                         .filter(StringUtils::isNotBlank)
                         .map(id -> "\"" + StorageUtils.escapeJsonValue(id) + "\"")
                         .collect(Collectors.joining(","));
  }

  /**
   * Fills the search query template in one pass: a value is never scanned
   * again, so a placeholder's name typed in the term or a tag stays text.
   *
   * @param calendarOwnersOfUser the identity ids whose notes the viewer may read
   * @param term the searched text
   * @param wikiSearchData the search filters, and the contributed note ids
   * @return the query
   */
  String buildQueryStatement(Set<String> calendarOwnersOfUser,
                             String term,
                             WikiSearchData wikiSearchData) {
    term = term == null ? null : removeSpecialCharacters(term);
    Map<String, List<String>> metadataFilters = buildMetadataFilter(wikiSearchData.isFavorites(), wikiSearchData.getUserId());
    String metadataQuery = buildMetadataQueryStatement(metadataFilters);
    String tagsQuery = buildTagsQueryStatement(wikiSearchData.getTagNames());
    String termsQuery = buildTermQuery(term, wikiSearchData.isNotesTreeFilter(), wikiSearchData.getContributedIds());
    String sortQuery = buildSortQueryStatement(wikiSearchData);
    Map<String, String> values = new HashMap<>();
    values.put("term_query", termsQuery);
    values.put("metadatas_query", metadataQuery);
    values.put("tags_query", tagsQuery);
    values.put("permissions", StringUtils.join(calendarOwnersOfUser, ","));
    values.put("sortQuery", sortQuery);
    values.put("offset", String.valueOf(wikiSearchData.getOffset()));
    values.put("limit", String.valueOf(wikiSearchData.getLimit()));
    return StorageUtils.fillQueryTemplate(retrieveSearchQuery(), values);
  }

  /**
   * The search query template, read once, or at each call in development mode.
   *
   * @return the template
   */
  private String retrieveSearchQuery() {
    if (StringUtils.isBlank(this.searchQuery) || PropertyManager.isDevelopping()) {
      try {
        InputStream queryFileIS = this.configurationManager.getInputStream(searchQueryFilePath);
        this.searchQuery = IOUtil.getStreamContentAsString(queryFileIS);
      } catch (Exception e) {
        throw new IllegalStateException("Error retrieving search query from file: " + searchQueryFilePath, e);
      }
    }
    return this.searchQuery;
  }

  /**
   * Removes the accents of the searched text and its doubled single quotes,
   * and quotes each escaped hyphen ({@code \-}, as {@code SearchData}
   * escapes a typed {@code -}) so that query_string splits the word around it:
   * {@code wi\-fi} becomes {@code wi"\-"fi}, found as {@code wi} and
   * {@code fi}, as the standard analyzer indexed it. The text is escaped for
   * JSON once, where it is written into the query.
   *
   * @param string the searched text
   * @return the text to turn into query_string words
   */
  private String removeSpecialCharacters(String string) {
    string = Normalizer.normalize(string, Normalizer.Form.NFD);
    string = string.replaceAll("[\\p{InCombiningDiacriticalMarks}]", "");
    string = string.replace("''", "'");
    return string.replace(ESCAPED_HYPHEN, QUOTED_ESCAPED_HYPHEN);
  }

  /**
   * Maps the search response's hits to search results, each with its index
   * document id. A document id that is a number is a note's id, and is the
   * result's id whatever the document's {@code id} field: an index may hold
   * default-language documents whose field is a version's id (EXO-98467). A
   * translation's document id, {@code <note id>-<language>}, is no number: its
   * result takes the field.
   *
   * @param jsonResponse the search response
   * @return the results, in the hits' order
   */
  protected List<SearchResult> buildWikiResult(String jsonResponse) {

    List<SearchResult> wikiResults = new ArrayList<>();
    JSONParser parser = new JSONParser();
    Map json;
    try {
      json = (Map) parser.parse(jsonResponse);
    } catch (ParseException e) {
      throw new ElasticSearchException("Unable to parse JSON response", e);
    }

    JSONObject jsonResult = (JSONObject) json.get("hits");
    JSONArray jsonHits = (JSONArray) jsonResult.get("hits");

    for (Object jsonHit : jsonHits) {

      long score = ((Double) ((JSONObject) jsonHit).get("_score")).longValue();

      JSONObject hitSource = (JSONObject) ((JSONObject) jsonHit).get("_source");

      String title = (String) hitSource.get("title");
      String url = (String) hitSource.get("url");

      String lang = (String) hitSource.get("lang");

      String wikiType = (String) hitSource.get("wikiType");
      String wikiOwner = (String) hitSource.get("wikiOwner");
      String owner = (String) hitSource.get("owner");
      Object documentId = ((JSONObject) jsonHit).get("_id");
      String documentKey = documentId == null ? null : String.valueOf(documentId);
      String id = StringUtils.isNumeric(documentKey) ? documentKey : (String) hitSource.get("id");

      Calendar createdDate = Calendar.getInstance();
      createdDate.setTimeInMillis(Long.parseLong((String) hitSource.get("createdDate")));
      Calendar updatedDate = Calendar.getInstance();
      updatedDate.setTimeInMillis(Long.parseLong((String) hitSource.get("updatedDate")));

      SearchResultType type = SearchResultType.PAGE;
      String pageName = (String) hitSource.get("name");

      // Get the excerpt
      JSONObject hitHighlight = (JSONObject) ((JSONObject) jsonHit).get("highlight");
      StringBuilder excerpt = new StringBuilder();
      if (hitHighlight != null) {
        Iterator<?> keys = hitHighlight.keySet().iterator();
        List<String> allHighlights = new ArrayList<>();

        while (keys.hasNext()) {
          String key = (String) keys.next();
          JSONArray highlights = (JSONArray) hitHighlight.get(key);
          for (Object highlight : highlights) {
            allHighlights.add(highlight.toString());
          }
        }

        for (int i = 0; i < allHighlights.size(); i++) {
          excerpt.append(allHighlights.get(i));
          if (i < allHighlights.size() - 1) {
            excerpt.append(" ... ");
          }
        }
      }

      // Create the wiki search result
      SearchResult wikiSearchResult = new SearchResult();
      if (StringUtils.isNumeric(id)) {
        wikiSearchResult.setId(Long.parseLong(id));
      }
      wikiSearchResult.setLang(lang);
      wikiSearchResult.setDocumentId(documentKey);
      wikiSearchResult.setWikiType(wikiType);
      wikiSearchResult.setWikiOwner(wikiOwner);
      wikiSearchResult.setPageName(pageName);

      // replace HTML tag for indexing page
      String content = Utils.html2text(excerpt.toString());
      wikiSearchResult.setExcerpt(content);
      wikiSearchResult.setTitle(title);
      wikiSearchResult.setType(type);
      wikiSearchResult.setCreatedDate(createdDate);
      wikiSearchResult.setUpdatedDate(updatedDate);
      wikiSearchResult.setUrl(url);
      wikiSearchResult.setScore(score);

      if (wikiOwner != null && wikiOwner.startsWith("spaces/")) {
        Space space = spaceService.getSpaceByGroupId(wikiOwner.startsWith("/") ? wikiOwner : "/".concat(wikiOwner));
        if (space != null) {
          Identity wikiOwnerIdentity = identityManager.getOrCreateSpaceIdentity(space.getPrettyName());
          wikiSearchResult.setWikiOwnerIdentity(wikiOwnerIdentity);
        }
      }

      if (owner != null) {
        Identity posterIdentity = identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, owner);
        wikiSearchResult.setPoster(posterIdentity);
      }

      // Add the wiki search result to the list of search results
      wikiResults.add(wikiSearchResult);

    }

    return wikiResults;

  }

  /**
   * The identity ids whose notes the viewer may read: their member spaces', or
   * the given notebook's space only, and their own.
   *
   * @param userId the viewer's user name
   * @param wikiOwner the notebook owner group id, null for every space
   * @return the identity ids
   */
  protected Set<String> getUserSpaceIds(String userId, String wikiOwner) {
    if (StringUtils.isEmpty(userId)) {
      throw new IllegalStateException("No Identity found: userId is empty");
    }  else {
      Set<String> permissions = new HashSet<>();
      ListAccess<Space> userSpaces = spaceService.getMemberSpaces(userId);
      List<Space> spaceList = new ArrayList<>();
      try {
        spaceList = Arrays.asList(userSpaces.load(0, userSpaces.getSize()));
      } catch (Exception e) {
        LOG.warn("Can't get user space Ids");
      }
      for (Space space : spaceList) {
        if (space != null) {
          if (wikiOwner == null || space.getGroupId().equals(wikiOwner)) {
            permissions.add(identityManager.getOrCreateIdentity(SpaceIdentityProvider.NAME, space.getPrettyName()).getId());
            if (wikiOwner != null) {
              break;  
            }
          }
        }
      }
      Identity userIdentity = identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME,
              userId);
      if (userId != null) {
        permissions.add(userIdentity.getId());
      }
      return permissions;
    }

  }

  /**
   * Replaces the search query template.
   *
   * @param searchQuery the template
   */
  public void setSearchQuery(String searchQuery){
    this.searchQuery=searchQuery;
  }

  /**
   * The metadata filters, one {@code terms} clause per metadata type.
   *
   * @param metadataFilters the metadata names, by metadata type
   * @return the clauses, each followed by a comma
   */
  private String buildMetadataQueryStatement(Map<String, List<String>> metadataFilters) {
    StringBuilder metadataQuerySB = new StringBuilder();
    Set<Map.Entry<String, List<String>>> metadataFilterEntries = metadataFilters.entrySet();
    for (Map.Entry<String, List<String>> metadataFilterEntry : metadataFilterEntries) {
      metadataQuerySB.append("{\"terms\":{\"metadatas.")
                     .append(metadataFilterEntry.getKey())
                     .append(".metadataName.keyword")
                     .append("\": [\"")
                     .append(StringUtils.join(metadataFilterEntry.getValue(), "\",\""))
                     .append("\"]}},");
    }
    return metadataQuerySB.toString();
  }

  /**
   * The metadata filters of the search: the viewer's favorites when asked.
   *
   * @param isFavorites whether only the viewer's favorites are searched
   * @param userId the viewer's user name
   * @return the metadata names, by metadata type
   */
  private Map<String, List<String>> buildMetadataFilter(boolean isFavorites, String userId) {
    Identity viewerIdentity = identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, userId);
    Map<String, List<String>> metadataFilters = new HashMap<>();
    if (isFavorites) {
      metadataFilters.put(FavoriteService.METADATA_TYPE.getName(), Collections.singletonList(viewerIdentity.getId()));
    }
    return metadataFilters;
  }

  /**
   * The sort: by relevance, or by last update for the {@code date} field, in
   * the given direction when it is {@code asc} or {@code desc}, else
   * {@value #DEFAULT_SORT_DIRECTION}. The direction is never written as given.
   *
   * @param wikiSearchData the search filters
   * @return the sort clauses
   */
  private String buildSortQueryStatement(WikiSearchData wikiSearchData) {
    String sortFiled = wikiSearchData.getSortField();
    if (StringUtils.isBlank(sortFiled)) {
      return DEFAULT_SORTING_QUERY;
    }
    return switch (sortFiled) {
      case "date" -> StorageUtils.fillQueryTemplate(SORTING_QUERY,
                                                    Map.of("sortField",
                                                           "lastUpdatedDate",
                                                           "sortOrder",
                                                           toSortDirection(wikiSearchData.getSortDirection())));
      default -> DEFAULT_SORTING_QUERY;
    };
  }

  /**
   * The sort direction, read against its whitelist.
   *
   * @param sortDirection the requested direction
   * @return {@code asc} or {@code desc}
   */
  static String toSortDirection(String sortDirection) {
    if (StringUtils.equalsIgnoreCase(sortDirection, "asc")) {
      return "asc";
    }
    return DEFAULT_SORT_DIRECTION;
  }

}
