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
package io.meeds.notes.storage;

import static io.meeds.notes.service.TermsAndConditionsService.LATEST_VERSION_ID;
import static io.meeds.notes.service.TermsAndConditionsService.PUBLISHED;
import static io.meeds.notes.service.TermsAndConditionsService.TC_METADATA_KEY;
import static io.meeds.notes.service.TermsAndConditionsService.TC_METADATA_OBJECT_TYPE;
import static io.meeds.notes.service.TermsAndConditionsService.TC_NOTE_NAME;
import static io.meeds.notes.service.TermsAndConditionsService.TC_NOTE_TYPE;

import java.util.Collections;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import org.exoplatform.services.security.IdentityConstants;
import org.exoplatform.social.metadata.MetadataService;
import org.exoplatform.social.metadata.model.MetadataItem;
import org.exoplatform.social.metadata.model.MetadataObject;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.storage.NoteDataStorage;

import io.meeds.notes.model.TermsAndConditionsState;

import lombok.SneakyThrows;

@Component
public class TermsAndConditionsStorage {

  public static final String CACHE_NAME = "notes.termsAndConditions";

  @Autowired
  private NoteDataStorage    noteDataStorage;

  @Autowired
  private MetadataService    metadataService;

  /**
   * @return the state kept in the cache, or null when none is kept: nothing is
   *         read from the database here
   */
  @Cacheable(cacheNames = CACHE_NAME, unless = "#result == null")
  public TermsAndConditionsState getKeptTermsAndConditionsState() {
    // Reached only when the cache holds nothing, and null is never put in it
    return null;
  }

  /**
   * The state is kept until {@link #clearTermsAndConditionsState()} or the
   * cache's life time drops it
   *
   * @return the state of the terms and conditions, never null
   */
  @Cacheable(cacheNames = CACHE_NAME, sync = true)
  public TermsAndConditionsState getTermsAndConditionsState() {
    return readTermsAndConditionsState();
  }

  /**
   * @return the state of the terms and conditions as the database holds it,
   *         never null, neither read from the cache nor kept in it
   */
  @SneakyThrows
  public TermsAndConditionsState readTermsAndConditionsState() {
    Page page = noteDataStorage.getPageOfWikiByName(TC_NOTE_TYPE, IdentityConstants.SYSTEM, TC_NOTE_NAME);
    if (page == null) {
      return TermsAndConditionsState.NO_NOTE;
    }
    Map<String, String> properties =
                                   metadataService.getMetadataItemsByMetadataAndObject(TC_METADATA_KEY,
                                                                                       new MetadataObject(TC_METADATA_OBJECT_TYPE,
                                                                                                          page.getId()))
                                                  .stream()
                                                  .findFirst()
                                                  .map(MetadataItem::getProperties)
                                                  .orElseGet(Collections::emptyMap);
    return new TermsAndConditionsState(true,
                                       page.getLang(),
                                       Boolean.parseBoolean(properties.get(PUBLISHED)),
                                       properties.get(LATEST_VERSION_ID));
  }

  @CacheEvict(cacheNames = CACHE_NAME, allEntries = true)
  public void clearTermsAndConditionsState() {
    // The eviction is all this method does
  }

}
