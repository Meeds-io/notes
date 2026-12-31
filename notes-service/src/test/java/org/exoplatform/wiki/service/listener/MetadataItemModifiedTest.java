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
package org.exoplatform.wiki.service.listener;

import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.commons.search.index.IndexingService;
import org.exoplatform.services.listener.Event;
import org.exoplatform.social.core.storage.cache.CachedActivityStorage;
import org.exoplatform.social.metadata.model.Metadata;
import org.exoplatform.social.metadata.model.MetadataItem;
import org.exoplatform.social.metadata.model.MetadataObject;
import org.exoplatform.social.metadata.model.MetadataType;
import org.exoplatform.wiki.jpa.search.NoteVersionLanguageIndexingServiceConnector;
import org.exoplatform.wiki.jpa.search.WikiPageIndexingServiceConnector;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.utils.Utils;

@RunWith(MockitoJUnitRunner.class)
@SuppressWarnings("unchecked")
public class MetadataItemModifiedTest {

  @Mock
  private IndexingService       indexingService;

  @Mock
  private NoteService           noteService;

  @Mock
  private CachedActivityStorage activityStorage;

  @Test
  public void testNoInteractionWhenMetadataNotForNews() throws Exception {
    MetadataItemModified metadataItemModified = new MetadataItemModified(noteService, indexingService, activityStorage);
    MetadataItem metadataItem = mock(MetadataItem.class);
    Event<Long, MetadataItem> event = mock(Event.class);
    when(event.getData()).thenReturn(metadataItem);
    when(event.getData().getObjectType()).thenReturn("activity");
    when(metadataItem.getObjectId()).thenReturn("1");

    metadataItemModified.onEvent(event);

    verifyNoInteractions(noteService);
  }

  @Test
  public void testReindexNoteWhenNoteSetAsFavorite() throws Exception {
    MetadataItemModified metadataItemModified = new MetadataItemModified(noteService, indexingService, activityStorage);
    String pageId = "100";

    MetadataItem metadataItem = mock(MetadataItem.class);
    when(metadataItem.getObjectType()).thenReturn(Utils.NOTES_METADATA_OBJECT_TYPE);
    when(metadataItem.getObjectId()).thenReturn(pageId);

    Event<Long, MetadataItem> event = mock(Event.class);
    when(event.getData()).thenReturn(metadataItem);

    Page page = new Page();
    page.setId(pageId);
    when(noteService.getNoteById(pageId)).thenReturn(page);

    metadataItemModified.onEvent(event);
    verify(noteService, times(1)).getNoteById(pageId);
    verify(indexingService, times(1)).reindex(WikiPageIndexingServiceConnector.TYPE, pageId);
  }

  @Test
  public void testReindexNoteVersionLangWhenSetAsFavorite() throws Exception {
    MetadataItemModified metadataItemModified = new MetadataItemModified(noteService, indexingService, activityStorage);
    String pageId = "100-en";

    MetadataItem metadataItem = mock(MetadataItem.class);
    when(metadataItem.getObjectType()).thenReturn(Utils.NOTES_METADATA_OBJECT_TYPE);
    when(metadataItem.getObjectId()).thenReturn(pageId);

    Event<Long, MetadataItem> event = mock(Event.class);
    when(event.getData()).thenReturn(metadataItem);


    metadataItemModified.onEvent(event);
    verify(noteService, times(0)).getNoteById(pageId);
    verify(indexingService, times(1)).reindex(NoteVersionLanguageIndexingServiceConnector.TYPE, pageId);
  }

  @Test
  public void testCleanPageActivityCacheWhenMarkAsFavorite() throws Exception {
    MetadataItemModified metadataItemModified = new MetadataItemModified(noteService, indexingService, activityStorage);
    String pageId = "200";

    MetadataItem metadataItem = mock(MetadataItem.class);
    when(metadataItem.getObjectType()).thenReturn(Utils.NOTES_METADATA_OBJECT_TYPE);
    when(metadataItem.getObjectId()).thenReturn(pageId);

    Event<Long, MetadataItem> event = mock(Event.class);
    when(event.getData()).thenReturn(metadataItem);

    String activityId = "activityId";
    Page page = new Page();
    page.setId(pageId);
    page.setActivityId(activityId);
    when(noteService.getNoteById(pageId)).thenReturn(page);

    metadataItemModified.onEvent(event);
    verify(noteService, times(1)).getNoteById(pageId);
    verify(indexingService, times(1)).reindex(WikiPageIndexingServiceConnector.TYPE, pageId);
    verify(activityStorage, times(1)).clearActivityCached(activityId);
  }

  @Test
  public void testUnreadMarkerNeitherReadsNorRefreshesTheNote() throws Exception {
    MetadataItemModified metadataItemModified = new MetadataItemModified(noteService, indexingService, activityStorage);
    Page page = new Page();
    page.setId("300");
    page.setActivityId("activityId");
    lenient().when(noteService.getNoteById("300")).thenReturn(page);
    MetadataItem unreadMarker = noteMetadataItem("unread", "300");

    for (String eventName : new String[] { "social.metadataItem.created",
                                           "social.metadataItem.updated",
                                           "social.metadataItem.deleted" }) {
      metadataItemModified.onEvent(new Event<>(eventName, 0L, unreadMarker));
    }

    verifyNoInteractions(noteService, indexingService, activityStorage);
  }

  @Test
  public void testOtherMetadataStillRefreshTheNote() throws Exception {
    MetadataItemModified metadataItemModified = new MetadataItemModified(noteService, indexingService, activityStorage);
    Page page = new Page();
    page.setId("400");
    page.setActivityId("activityId");
    when(noteService.getNoteById("400")).thenReturn(page);

    // a tag, a favorite and an item without metadata type
    for (String metadataType : new String[] { "tags", "favorites", null }) {
      clearInvocations(indexingService, activityStorage);

      metadataItemModified.onEvent(new Event<>("social.metadataItem.created", 0L, noteMetadataItem(metadataType, "400")));

      verify(activityStorage).clearActivityCached("activityId");
      verify(indexingService).reindex(WikiPageIndexingServiceConnector.TYPE, "400");
    }
  }

  private MetadataItem noteMetadataItem(String metadataTypeName, String pageId) {
    Metadata metadata = null;
    if (metadataTypeName != null) {
      metadata = new Metadata();
      metadata.setType(new MetadataType(1L, metadataTypeName));
    }
    return new MetadataItem(1L,
                            metadata,
                            new MetadataObject(Utils.NOTES_METADATA_OBJECT_TYPE, pageId),
                            1L,
                            System.currentTimeMillis(),
                            null);
  }

}
