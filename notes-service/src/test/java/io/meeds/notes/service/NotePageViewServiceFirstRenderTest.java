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
package io.meeds.notes.service;

import static io.meeds.notes.service.NotePageViewService.CMS_CONTENT_TYPE;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.mop.page.PageKey;
import org.exoplatform.services.resources.LocaleConfig;
import org.exoplatform.services.resources.LocaleConfigService;
import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.PageUpdateType;
import org.exoplatform.wiki.service.WikiService;

import io.meeds.notes.model.NotePageData;
import io.meeds.social.cms.model.CMSSetting;
import io.meeds.social.cms.service.CMSService;

/**
 * The first-render import of a window's data only creates the note of a
 * setting: with a note found at the lookup, no note is created or updated, and
 * on the creation path (the lookup that follows the creation finds the created
 * note) exactly one note is created and none is updated.
 */
@ExtendWith(MockitoExtension.class)
class NotePageViewServiceFirstRenderTest {

  private static final String NAME = "Untitled-5-abc";

  @Mock
  private NoteService         noteService;

  @Mock
  private WikiService         noteBookService;

  @Mock
  private CMSService          cmsService;

  @Mock
  private CMSSetting          setting;

  @Mock
  private Wiki                noteBook;

  @Mock
  private LocaleConfigService localeConfigService;

  @Mock
  private LocaleConfig        localeConfig;

  @Mock
  private UserACL             userACL;

  private NotePageViewService notePageViewService;

  @BeforeEach
  void setUp() throws Exception {
    notePageViewService = new NotePageViewService(noteService, noteBookService, cmsService, null, null, userACL, localeConfigService);
    lenient().when(localeConfigService.getDefaultLocaleConfig()).thenReturn(localeConfig);
    lenient().when(localeConfig.getLocale()).thenReturn(Locale.ENGLISH);
    lenient().when(userACL.getSuperUser()).thenReturn("root");
    lenient().when(userACL.getUserIdentity("root")).thenReturn(new Identity("root"));
    when(cmsService.getSetting(CMS_CONTENT_TYPE, NAME)).thenReturn(setting);
    lenient().when(setting.getName()).thenReturn(NAME);
    when(setting.getPageReference()).thenReturn(new PageKey("group", "/platform/users", "page").format());
    lenient().when(noteBookService.getWikiByTypeAndOwner(anyString(), anyString())).thenReturn(noteBook);
  }

  @Test
  void savePageDataUpdatesNoNoteWhenTheNoteExistsAtTheLookup() throws Exception {
    Page existingNote = new Page(NAME, NAME);
    when(noteService.getNoteOfNoteBookByName(anyString(), anyString(), anyString())).thenReturn(existingNote);

    Page savedPage = notePageViewService.savePageData(NAME, new NotePageData(Map.of("", "content")));

    assertSame(existingNote, savedPage);
    verify(noteService, never()).updateNote(any(Page.class), any(PageUpdateType.class), nullable(Identity.class));
    verify(noteService, never()).updateNote(any(Page.class), any(PageUpdateType.class));
    verify(noteService, never()).createNote(any(Wiki.class), any(), any(Page.class));
  }

  @Test
  void savePageDataCreatesTheNoteOnceAndUpdatesNoneOnTheCreationPath() throws Exception {
    Page createdNote = new Page(NAME, NAME);
    when(noteService.getNoteOfNoteBookByName(anyString(), anyString(), anyString())).thenReturn(null, createdNote);
    lenient().when(noteService.updateNote(any(Page.class), any(PageUpdateType.class), nullable(Identity.class))).thenReturn(createdNote);

    Page savedPage = notePageViewService.savePageData(NAME, new NotePageData(Map.of("", "content")));

    assertSame(createdNote, savedPage);
    verify(noteService, never()).updateNote(any(Page.class), any(PageUpdateType.class), nullable(Identity.class));
    verify(noteService, never()).updateNote(any(Page.class), any(PageUpdateType.class));
    verify(noteService, times(1)).createNote(any(Wiki.class), any(), any(Page.class));
  }

}
