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
package io.meeds.notes.service;

import io.meeds.notes.listener.TermsAndConditionsCacheListener;
import io.meeds.notes.model.TermsAndConditionPage;
import io.meeds.notes.storage.TermsAndConditionsStorage;
import jakarta.annotation.PostConstruct;
import org.exoplatform.commons.api.settings.SettingService;
import org.exoplatform.commons.api.settings.SettingValue;
import org.exoplatform.commons.api.settings.data.Context;
import org.exoplatform.commons.api.settings.data.Scope;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.services.listener.Event;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.security.Identity;
import org.exoplatform.services.security.IdentityConstants;
import org.exoplatform.social.metadata.MetadataService;
import org.exoplatform.social.metadata.model.MetadataItem;
import org.exoplatform.social.metadata.model.MetadataObject;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.WikiService;
import org.exoplatform.wiki.storage.NoteDataStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.Serializable;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static io.meeds.notes.service.TermsAndConditionsService.LATEST_VERSION_ID;
import static io.meeds.notes.service.TermsAndConditionsService.PUBLISHED;
import static io.meeds.notes.service.TermsAndConditionsService.SETTINGS_APP_SCOPE;
import static io.meeds.notes.service.TermsAndConditionsService.SETTINGS_KEY;
import static io.meeds.notes.service.TermsAndConditionsService.TC_METADATA_KEY;
import static io.meeds.notes.service.TermsAndConditionsService.TC_METADATA_OBJECT_TYPE;
import static io.meeds.notes.service.TermsAndConditionsService.TC_NOTE_NAME;
import static io.meeds.notes.service.TermsAndConditionsService.TC_NOTE_TYPE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(classes = { TermsAndConditionsService.class, TermsAndConditionsStorage.class,
    TermsAndConditionsCacheListener.class, TermsAndConditionsServiceTest.CacheTestConfiguration.class })
class TermsAndConditionsServiceTest {

  private static final String       USER_ID = "user";

  @MockitoBean
  private NoteService               noteService;

  @MockitoBean
  private NoteDataStorage           noteDataStorage;

  @MockitoBean
  private WikiService               wikiService;

  @MockitoBean
  private SettingService            settingService;

  @MockitoBean
  private ListenerService           listenerService;

  @MockitoBean
  private MetadataService           metadataService;

  @MockitoBean
  private UserACL                   userACL;

  @Autowired
  private TermsAndConditionsService termsAndConditionsService;

  @Autowired
  private TermsAndConditionsStorage termsAndConditionsStorage;

  @Autowired
  private TermsAndConditionsCacheListener cacheListener;

  @Autowired
  private CacheManager              cacheManager;

  @Configuration
  @EnableCaching
  static class CacheTestConfiguration {
    @Bean
    ConcurrentMapCacheManager cacheManager() {
      return new ConcurrentMapCacheManager(TermsAndConditionsStorage.CACHE_NAME);
    }
  }

  @BeforeEach
  void clearCache() {
    cacheManager.getCache(TermsAndConditionsStorage.CACHE_NAME).clear();
  }

  @Test
  void testSaveTermsAndConditionsAdminUser() throws Exception {
    Identity adminIdentity = mock(Identity.class);

    // When
    when(adminIdentity.getUserId()).thenReturn("admin");
    when(userACL.isAdministrator(adminIdentity)).thenReturn(true);

    Page page = new Page("termsAndConditions", "content");
    page.setId("1");
    when(noteService.createNote(any(), any(), any())).thenReturn(new Page("termsAndConditions", "content"));
    when(noteService.getNoteOfNoteBookByName(any(), any(), any())).thenReturn(page);
    when(wikiService.getWikiByTypeAndOwner(any(), any())).thenReturn(new Wiki("termsAndConditions", "__system"));

    // Then
    TermsAndConditionPage result = termsAndConditionsService.saveTermsAndConditions("content", "en", adminIdentity);

    assertNotNull(result);
  }

  @Test
  void testSaveTermsAndConditionsSimpleUser() throws WikiException {
    Identity identity = mock(Identity.class);

    // When
    when(identity.getUserId()).thenReturn("user");
    when(userACL.isAdministrator(identity)).thenReturn(false);

    // Then
    assertThrows(IllegalAccessException.class, () -> {
      termsAndConditionsService.saveTermsAndConditions("content", "en", identity);
    });

    verify(noteService, never()).createNote(any(), any(), any());
  }

  @Test
  void testIsTermsAcceptedForUserWhenAccepted() throws WikiException {
    // Given
    Page page = new Page("termsAndConditions", "content");
    /*
     * page.setSettings(new HashMap<>() { { put("published", "true"); } });
     */
    page.setId("1");
    page.setLatestVersionId("123");

    // When
    when(noteDataStorage.getPageOfWikiByName(any(), any(), any())).thenReturn(page);
    Map<String, String> settingValues = new HashMap<>();
    settingValues.put("userTERMS_AND_CONDITIONS", "123");

    when(settingService.get(any(Context.class), any(Scope.class), anyString())).thenAnswer(invocation -> {
      String key = invocation.getArgument(2, String.class);
      if ("TERMS_AND_CONDITIONS_ACCEPTED_VERSION".equals(key)) {
        return SettingValue.create("123");
      }
      return null;
    });

    // Then
    assertTrue(termsAndConditionsService.isTermsAcceptedForUser("user", "en"));
  }

  @Test
  void testIsTermsAcceptedForUserWhenNotAccepted() throws WikiException {
    // Given
    Page page = new Page("termsAndConditions", "content");
    MetadataItem metadataItem = mock(MetadataItem.class);
    when(metadataItem.getProperties()).thenReturn(new HashMap<>() {
      {
        put("published", "true");
      }
    });
    MetadataObject metadataObject = new MetadataObject(TC_METADATA_OBJECT_TYPE, "1");
    when(metadataService.getMetadataItemsByMetadataAndObject(TC_METADATA_KEY,
                                                             metadataObject)).thenReturn(Collections.singletonList(metadataItem));

    page.setId("1");
    page.setLatestVersionId("123");

    // When
    when(noteDataStorage.getPageOfWikiByName(any(), any(), any())).thenReturn(page);

    when(settingService.get(any(Context.class), any(Scope.class), anyString())).thenAnswer(invocation -> {
      String key = invocation.getArgument(2, String.class);
      if ("TERMS_AND_CONDITIONS_ACCEPTED_VERSION".equals(key)) {
        return SettingValue.create("456");
      }
      return null;
    });

    // Then
    assertFalse(termsAndConditionsService.isTermsAcceptedForUser("user", "en"));
  }

  @Test
  void testMarkTermsAsAcceptedForUser() throws WikiException {
    // Given
    Page page = new Page("termsAndConditions", "content");
    page.setId("1");
    page.setLatestVersionId("123");

    MetadataItem metadataItem = mock(MetadataItem.class);
    when(metadataItem.getProperties()).thenReturn(new HashMap<>() {
      {
        put("published", "true");
        put("latestVersionId", "123");
        put("publishedDate", "112322341");
      }
    });
    MetadataObject metadataObject = new MetadataObject(TC_METADATA_OBJECT_TYPE, "1");
    when(metadataService.getMetadataItemsByMetadataAndObject(TC_METADATA_KEY,
                                                             metadataObject)).thenReturn(Collections.singletonList(metadataItem));

    // When
    when(noteService.getNoteOfNoteBookByName(any(), any(), any())).thenReturn(page);

    termsAndConditionsService.markTermsAsAcceptedForUser("user", "en");

    // Then
    ArgumentCaptor<SettingValue> captor = ArgumentCaptor.forClass(SettingValue.class);
    verify(settingService).set(any(), any(), any(), captor.capture());

    assertEquals("123", captor.getValue().getValue());
  }

  @Test
  void everyUserHasAcceptedWithoutANote() {
    assertTrue(isAccepted("en"));
    assertTrue(isAccepted(""));
    assertTrue(isAccepted(null));
  }

  @Test
  void termsNeverPublishedAskNoAcceptance() throws WikiException {
    givenNote();

    assertTrue(isAccepted("en"));
  }

  @Test
  void unpublishedTermsAskNoAcceptance() throws WikiException {
    givenNote();
    givenPublication(false, "123");

    assertTrue(isAccepted("en"));
    assertTrue(isAccepted("fr"));
    verify(noteDataStorage, times(1)).getPageOfWikiByName(any(), any(), any());
  }

  @Test
  void publishedTermsAreAcceptedInTheirPublishedVersionOnly() throws WikiException {
    givenNote();
    givenPublication(true, "123");

    assertFalse(isAccepted("en"));
    givenAcceptedVersion("122");
    assertFalse(isAccepted("en"));
    givenAcceptedVersion("123");
    assertTrue(isAccepted("en"));
  }

  /**
   * The storage reads the note without a language today, so this case is reached
   * through the mock only: it keeps the answer getTermsAndConditions gives for
   * the note's own language
   */
  @Test
  void theOwnLanguageOfTheNoteAsksNoAcceptance() throws WikiException {
    givenNote().setLang("fr");
    givenPublication(true, "123");

    assertTrue(isAccepted("fr"));
    assertFalse(isAccepted("en"));
    assertFalse(isAccepted(null));
  }

  @Test
  void noLanguageAsksNoAcceptanceForANoteWithoutLanguage() throws WikiException {
    givenNote();
    givenPublication(true, "123");

    assertTrue(isAccepted(null));
    assertFalse(isAccepted("en"));
    assertFalse(isAccepted(""));
  }

  @Test
  void theTermsAreReadOnceForEveryUserAndLanguage() throws Exception {
    givenNote();
    givenPublication(true, "123");

    doReturn(SettingValue.create("123")).when(settingService).get(any(Context.class), any(Scope.class), anyString());

    assertTrue(termsAndConditionsService.isTermsAcceptedForUser(USER_ID, "en"));
    assertTrue(termsAndConditionsService.isTermsAcceptedForUser("other", "fr"));
    // The own language of a note without language
    assertTrue(termsAndConditionsService.isTermsAcceptedForUser("third", null));

    verify(noteDataStorage, times(1)).getPageOfWikiByName(any(), any(), any());
    verify(noteService, never()).getPublishedVersionByPageIdAndLang(anyLong(), any());
    verify(metadataService, times(1)).getMetadataItemsByMetadataAndObject(any(), any());
    // The accepted version of each user is read from the settings at each check
    verify(settingService, times(2)).get(any(Context.class), any(Scope.class), anyString());
    assertInstanceOf(Serializable.class,
                     cacheManager.getCache(TermsAndConditionsStorage.CACHE_NAME).get(SimpleKey.EMPTY).get());
    assertTrue(TermsAndConditionsStorage.class.getMethod("getTermsAndConditionsState")
                                              .getAnnotation(Cacheable.class)
                                              .sync());
  }

  @Test
  void theAbsenceOfTheNoteIsReadOnce() throws WikiException {
    assertTrue(isAccepted("en"));
    assertTrue(isAccepted("fr"));

    verify(noteDataStorage, times(1)).getPageOfWikiByName(any(), any(), any());
  }

  @Test
  void aUserWhoHasToAcceptHasTheTermsReadOnceAtEachCheck() throws WikiException {
    givenNote();
    givenPublication(true, "123");

    // Nothing is kept yet: the first read is the one the answer rests on
    assertFalse(isAccepted("en"));
    verify(noteDataStorage, times(1)).getPageOfWikiByName(any(), any(), any());
    Object kept = keptState();

    assertFalse(isAccepted("en"));
    assertFalse(isAccepted("fr"));
    verify(noteDataStorage, times(3)).getPageOfWikiByName(any(), any(), any());
    verify(metadataService, times(3)).getMetadataItemsByMetadataAndObject(any(), any());
    // Read as kept: nothing was cleared, so no other server drops its entry
    assertSame(kept, keptState());

    // The kept state answers for a user who has accepted
    givenAcceptedVersion("123");
    assertTrue(isAccepted("en"));
    verify(noteDataStorage, times(3)).getPageOfWikiByName(any(), any(), any());
  }

  @Test
  void aKeptStateThatDiffersFromTheStoredOneIsForgottenBeforeARefusal() throws WikiException {
    givenNote();
    givenPublication(true, "123");
    assertFalse(isAccepted("en"));

    // As after a change that no event announces
    givenPublication(true, "124");

    assertFalse(isAccepted("en"));
    assertNull(cacheManager.getCache(TermsAndConditionsStorage.CACHE_NAME).get(SimpleKey.EMPTY));
  }

  @Test
  void aNoteDeletedWithoutAnEventAsksNoAcceptance() throws WikiException {
    givenNote();
    givenPublication(true, "123");
    assertFalse(isAccepted("en"));

    // As after NoteService#deleteNote(noteId), which announces nothing
    when(noteDataStorage.getPageOfWikiByName(TC_NOTE_TYPE, IdentityConstants.SYSTEM, TC_NOTE_NAME)).thenReturn(null);

    assertTrue(isAccepted("en"));
  }

  @Test
  void theTermsAreReadAgainOnceTheirPublicationIsStored() throws Exception {
    givenNote().setLatestVersionId("123");
    Map<String, String> stored = new HashMap<>();
    when(metadataService.getMetadataItemsByMetadataAndObject(TC_METADATA_KEY,
                                                             new MetadataObject(TC_METADATA_OBJECT_TYPE, "1")))
      .thenAnswer(invocation -> stored.isEmpty() ? Collections.emptyList() : List.of(metadataItem(new HashMap<>(stored))));
    when(metadataService.createMetadataItem(any(), eq(TC_METADATA_KEY), anyMap(), anyLong())).thenAnswer(invocation -> {
      // A check made while the publication is being stored reads the former terms
      assertTrue(isAccepted("en"));
      stored.putAll(invocation.getArgument(2));
      return null;
    });
    when(metadataService.updateMetadataItem(any(), anyLong(), eq(false))).thenAnswer(invocation -> {
      assertFalse(isAccepted("en"));
      MetadataItem updated = invocation.getArgument(0);
      stored.putAll(updated.getProperties());
      return updated;
    });
    Identity admin = adminIdentity();
    assertTrue(isAccepted("en"));

    termsAndConditionsService.updateTermsAndConditionsSettings(true, "en", admin);
    assertFalse(isAccepted("en"));

    termsAndConditionsService.updateTermsAndConditionsSettings(false, "en", admin);
    assertTrue(isAccepted("en"));
  }

  @Test
  void aNewVersionIsAskedToAUserWhoHadAcceptedTheFormerOne() throws Exception {
    Page note = givenNote();
    note.setLatestVersionId("123");
    givenPublication(true, "123");
    givenAcceptedVersion("123");
    assertTrue(isAccepted("en"));

    note.setLatestVersionId("124");
    termsAndConditionsService.updateTermsAndConditionsSettings(true, "en", adminIdentity());

    assertFalse(isAccepted("en"));
  }

  @Test
  void theTermsAreReadAgainOnceTheirNoteIsSaved() throws Exception {
    AtomicReference<Page> stored = new AtomicReference<>();
    when(noteService.getNoteOfNoteBookByName(TC_NOTE_TYPE, IdentityConstants.SYSTEM, TC_NOTE_NAME))
      .thenAnswer(invocation -> stored.get());
    when(noteDataStorage.getPageOfWikiByName(TC_NOTE_TYPE, IdentityConstants.SYSTEM, TC_NOTE_NAME))
      .thenAnswer(invocation -> stored.get());
    when(wikiService.getWikiByTypeAndOwner(TC_NOTE_TYPE, IdentityConstants.SYSTEM))
      .thenReturn(new Wiki(TC_NOTE_TYPE, IdentityConstants.SYSTEM));
    when(noteService.createNote(any(), any(), any())).thenAnswer(invocation -> {
      // A check made while the note is being stored finds none
      assertFalse(termsAndConditionsStorage.getTermsAndConditionsState().noteExists());
      Page page = invocation.getArgument(2);
      page.setId("1");
      stored.set(page);
      return page;
    });
    assertFalse(termsAndConditionsStorage.getTermsAndConditionsState().noteExists());

    termsAndConditionsService.saveTermsAndConditions("content", "en", adminIdentity());

    assertTrue(termsAndConditionsStorage.getTermsAndConditionsState().noteExists());
  }

  @Test
  void theTermsAreReadAgainAfterAChangeOfTheirNote() throws Exception {
    Page note = givenNote();
    givenPublication(true, "123");
    clearInvocations(listenerService);
    cacheListener.init();
    for (String eventName : List.of("note.posted", "note.updated", "note.deleted")) {
      verify(listenerService).addListener(eventName, cacheListener);
    }
    assertTrue(TermsAndConditionsCacheListener.class.getMethod("init").isAnnotationPresent(PostConstruct.class));
    Page otherNote = new Page("other", "content");
    otherNote.setWikiType("group");

    for (String eventName : List.of("note.posted", "note.updated", "note.deleted")) {
      givenPublication(false, "123");
      cacheListener.onEvent(new Event<>(eventName, "admin", note));
      assertTrue(isAccepted("en"));
      givenPublication(true, "123");
      // A note of another notebook, or no note, leaves the terms as they were read
      cacheListener.onEvent(new Event<>(eventName, "admin", otherNote));
      cacheListener.onEvent(new Event<>(eventName, "admin", null));
      assertTrue(isAccepted("en"));

      cacheListener.onEvent(new Event<>(eventName, "admin", note));
      assertFalse(isAccepted("en"));
    }
  }

  private boolean isAccepted(String lang) {
    return termsAndConditionsService.isTermsAcceptedForUser(USER_ID, lang);
  }

  private Page givenNote() throws WikiException {
    Page page = new Page(TC_NOTE_NAME, "content");
    page.setId("1");
    page.setWikiType(TC_NOTE_TYPE);
    when(noteService.getNoteOfNoteBookByName(TC_NOTE_TYPE, IdentityConstants.SYSTEM, TC_NOTE_NAME)).thenReturn(page);
    when(noteDataStorage.getPageOfWikiByName(TC_NOTE_TYPE, IdentityConstants.SYSTEM, TC_NOTE_NAME)).thenReturn(page);
    return page;
  }

  private Object keptState() {
    return cacheManager.getCache(TermsAndConditionsStorage.CACHE_NAME).get(SimpleKey.EMPTY).get();
  }

  private void givenPublication(boolean published, String versionId) {
    MetadataItem item = metadataItem(Map.of(PUBLISHED, String.valueOf(published), LATEST_VERSION_ID, versionId));
    when(metadataService.getMetadataItemsByMetadataAndObject(TC_METADATA_KEY,
                                                             new MetadataObject(TC_METADATA_OBJECT_TYPE, "1")))
      .thenReturn(List.of(item));
  }

  private void givenAcceptedVersion(String versionId) {
    doReturn(SettingValue.create(versionId)).when(settingService)
                                            .get(Context.USER.id(USER_ID), SETTINGS_APP_SCOPE, SETTINGS_KEY);
  }

  private MetadataItem metadataItem(Map<String, String> properties) {
    MetadataItem item = new MetadataItem();
    item.setProperties(properties);
    return item;
  }

  private Identity adminIdentity() {
    Identity identity = mock(Identity.class);
    when(identity.getUserId()).thenReturn("admin");
    when(userACL.isAdministrator(identity)).thenReturn(true);
    return identity;
  }

}
