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
package org.exoplatform.wiki.service.search;

import lombok.Data;

import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.utils.Utils;

import java.util.List;
import java.util.Locale;

@Data
public class SearchData {
  public String        title;

  public String        content;

  public String        wikiType;

  public String        wikiOwner;

  public String        userId;

  public String        pageId;

  private long         offset = 0;

  private boolean      isFavorites;

  public int           limit  = Integer.MAX_VALUE;

  private List<String> tagNames;

  private List<String> spaceIds;

  private String       sortField;

  private String       sortDirection;

  private boolean      isNotesTreeFilter;

  /**
   * The keyword as the user typed it, before the query escaping applied to
   * {@link #title} and {@link #content}: what the search contributors are
   * asked to match.
   */
  private String       keyword;

  /**
   * Whether the search also returns the notes a search contributor found by
   * their form values, each with what matched.
   */
  private boolean      fieldMatches;

  /**
   * The user who searches, with their memberships, passed to the search
   * contributors; read from the server session by the caller.
   */
  private Identity     viewer;

  /** The viewer's language, for the labels of what matched. */
  private Locale       locale;

  /**
   * The note ids the search contributors found, added to the query beside the
   * searched text; empty for none.
   */
  private List<String> contributedIds;

  /**
   * Builds the search data, escaping the title and the content for the query.
   *
   * @param title the searched title
   * @param content the searched content
   * @param wikiType the notebook type
   * @param wikiOwner the notebook owner
   * @param pageId the page id
   * @param userId the user who searches
   */
  public SearchData(String title, String content, String wikiType, String wikiOwner, String pageId, String userId) {
    this.title = org.exoplatform.wiki.utils.Utils.escapeIllegalCharacterInQuery(title);
    this.content = org.exoplatform.wiki.utils.Utils.escapeIllegalCharacterInQuery(content);
    this.wikiType = wikiType;
    this.wikiOwner = Utils.validateWikiOwner(wikiType, wikiOwner);
    this.pageId = pageId;
    this.userId = userId;
  }
}
