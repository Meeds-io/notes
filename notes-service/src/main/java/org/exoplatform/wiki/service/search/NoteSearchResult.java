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
import lombok.NoArgsConstructor;
import org.exoplatform.social.metadata.model.MetadataItem;
import org.exoplatform.social.rest.entity.IdentityEntity;

import io.meeds.social.search.model.SearchFieldMatches;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
public class NoteSearchResult {
  private String                          title;

  private String                          id;

  private String                          activityId;

  private IdentityEntity                  poster;

  private IdentityEntity                  wikiOwner;

  private String                          excerpt;

  private long                            updateDate;

  private SearchResultType                type;

  private String                          url;

  private Map<String, List<MetadataItem>> metadatas;

  private String                          lang;

  private String                          pageName;

  private String                          noteBookType;

  private String                          noteBookOwner;

  private String                          summary;

  private String                          content;

  /** What matched in a search contributor's data, null when nothing did. */
  private SearchFieldMatches              fieldMatches;

}
