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
package io.meeds.notes.plugin;

import io.meeds.layout.model.EmailRenderContext;
import io.meeds.layout.model.EmailBlock;
import org.exoplatform.wiki.model.Page;
import java.util.Locale;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.exoplatform.commons.ObjectAlreadyExistsException;
import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.services.security.Identity;

import io.meeds.layout.model.EmailRendererSettingContext;
import io.meeds.notes.model.NotePageData;
import io.meeds.notes.service.NotePageViewService;
import io.meeds.social.cms.model.CMSSetting;
import io.meeds.social.cms.service.CMSService;
import io.meeds.social.hidden.service.HiddenApplicationService;

@ExtendWith(MockitoExtension.class)
public class NotePageViewEmailRendererPluginTest {

  private static final String             TYPE      = NotePageViewService.CMS_CONTENT_TYPE;

  private static final String             PAGE      = "portal::newsletters::nl3_abc";

  private static final String             NAME      = "Untitled-12-5f0c";

  private static final Identity           MANAGER   = new Identity("manager");

  @Mock
  private CMSService                      cmsService;

  /** The deletion is the owning Service's, its refusals included */
  @Test
  public void testADeletionIsTransferredToTheServiceWithItsRefusals() throws Exception {
    plugin.deleteSetting(NAME, MANAGER);

    verify(notePageViewService).deleteNotePage(NAME, MANAGER);

    doThrow(new IllegalAccessException("refused")).when(notePageViewService).deleteNotePage(NAME, MANAGER);

    assertThrows(IllegalAccessException.class, () -> plugin.deleteSetting(NAME, MANAGER));
  }

  @Mock
  private NotePageViewService             notePageViewService;

  @Mock
  private HiddenApplicationService        hiddenApplicationService;

  @InjectMocks
  private NotePageViewEmailRendererPlugin plugin;

  @Test
  public void shouldAnswerItsKeysAndASettingsPage() {
    assertEquals("notes/NotePageView", plugin.getApplicationKey());
    assertEquals("notePage", plugin.getSettingType());
    when(cmsService.getSetting(TYPE, "known")).thenReturn(new CMSSetting(TYPE, "known", PAGE, 0));

    assertEquals(PAGE, plugin.getSettingPageReference("known"));
    assertNull(plugin.getSettingPageReference("unknown"));
  }

  @Test
  public void shouldListTheBlockSettingsRecordedUnderAPage() {
    when(cmsService.getSettingsByTypeAndPageReference(TYPE, PAGE)).thenReturn(List.of(new CMSSetting(TYPE, "first", PAGE, 0),
                                                                                      new CMSSetting(TYPE, "second", PAGE, 0)));

    assertEquals(List.of("first", "second"), plugin.getSettingNames(PAGE));
  }

  @Test
  public void shouldCreateTheSettingWithoutContentWhenTheWindowHasNoImport() throws Exception {
    String name = plugin.createSetting(context(Map.of()));

    assertEquals(NAME, name);
    verify(cmsService).saveSettingName(TYPE, NAME, PAGE, 5L, 7L);
    verify(notePageViewService, never()).savePageData(anyString(), any());
  }

  @Test
  public void shouldImportTheWindowsDataInitIntoTheCreatedSetting() throws Exception {
    String name = plugin.createSetting(context(Map.of("data.init", "{\"pages\":{\"\":\"<p>Hello</p>\",\"fr\":\"<p>Bonjour</p>\"}}")));

    ArgumentCaptor<NotePageData> data = ArgumentCaptor.forClass(NotePageData.class);
    InOrder order = inOrder(cmsService, notePageViewService);
    order.verify(cmsService).saveSettingName(TYPE, name, PAGE, 5L, 7L);
    order.verify(notePageViewService).savePageData(eq(name), data.capture());
    assertEquals(Map.of("", "<p>Hello</p>", "fr", "<p>Bonjour</p>"), data.getValue().getPages());
  }

  @Test
  public void shouldRefuseANameASettingAlreadyHolds() throws Exception {
    doThrow(new ObjectAlreadyExistsException(NAME)).when(cmsService).saveSettingName(TYPE, NAME, PAGE, 5L, 7L);

    assertThrows(IllegalStateException.class, () -> plugin.createSetting(context(Map.of("data.init", "{\"pages\":{}}"))));
    verify(notePageViewService, never()).savePageData(anyString(), any());
  }

  @Test
  public void shouldCopyTheNoteTheHideOptionAndTheHiddenChoices() throws Exception {
    when(cmsService.isSettingNameExists(TYPE, "source")).thenReturn(true);
    when(cmsService.hasAccessPermission(MANAGER, TYPE, "source")).thenReturn(true);
    when(hiddenApplicationService.isHideAllowed(TYPE, "source")).thenReturn(true);

    String name = plugin.copySetting("source", context(Map.of("name", "source")));

    InOrder order = inOrder(cmsService, notePageViewService, hiddenApplicationService);
    order.verify(cmsService).saveSettingName(TYPE, name, PAGE, 5L, 7L);
    order.verify(notePageViewService).copyNotePage("source", name, MANAGER);
    verify(hiddenApplicationService).setHideAllowed(TYPE, name, true);
    verify(hiddenApplicationService).copyHiddenChoices(TYPE, "source", name);
  }

  @Test
  public void shouldRefuseToCopyAMissingSettingBeforeWriting() throws Exception {
    assertThrows(ObjectNotFoundException.class, () -> plugin.copySetting("gone", context(Map.of())));
    verify(cmsService, never()).saveSettingName(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong());
  }

  @Test
  public void shouldRefuseToCopyASettingTheUserCannotReadBeforeWriting() throws Exception {
    when(cmsService.isSettingNameExists(TYPE, "source")).thenReturn(true);

    assertThrows(IllegalAccessException.class, () -> plugin.copySetting("source", context(Map.of())));
    verify(cmsService, never()).saveSettingName(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong());
    verify(notePageViewService, never()).copyNotePage(anyString(), anyString(), any());
  }

  @Test
  public void shouldPropagateTheNoteCopysRefusal() throws Exception {
    when(cmsService.isSettingNameExists(TYPE, "source")).thenReturn(true);
    when(cmsService.hasAccessPermission(MANAGER, TYPE, "source")).thenReturn(true);
    when(notePageViewService.copyNotePage(eq("source"), anyString(), eq(MANAGER))).thenThrow(new IllegalAccessException());

    assertThrows(IllegalAccessException.class, () -> plugin.copySetting("source", context(Map.of())));
    verify(hiddenApplicationService, never()).copyHiddenChoices(anyString(), anyString(), anyString());
  }

  private EmailRendererSettingContext context(Map<String, String> preferences) {
    return new EmailRendererSettingContext(NAME, preferences, PAGE, 5, MANAGER, 7);
  }

  @Test
  void testTheNoteIsRenderedAsStoredInTheEmailsLanguage() throws Exception {
    Identity reader = new Identity("reader");
    Page note = new Page();
    note.setContent("<p>Hello <content-link>/notes:5</content-link></p>");
    when(notePageViewService.getNotePage("block", "fr", reader)).thenReturn(note);

    EmailBlock block = plugin.render(renderContext(Map.of("name", "block"), reader));

    assertEquals("<p>Hello <content-link>/notes:5</content-link></p>", block.html());
    assertNull(block.text());
  }

  /** What the reader may not open leaves no trace in the email, never a failure of the whole email */
  @Test
  void testANoteTheReaderMayNotOpenOrAnEmptyOneRendersNoBlock() throws Exception {
    Identity reader = new Identity("reader");
    when(notePageViewService.getNotePage("refused", "fr", reader)).thenThrow(new IllegalAccessException("refused"));
    when(notePageViewService.getNotePage("empty", "fr", reader)).thenReturn(new Page());

    assertNull(plugin.render(renderContext(Map.of("name", "refused"), reader)));
    assertNull(plugin.render(renderContext(Map.of("name", "empty"), reader)));
    assertNull(plugin.render(renderContext(Map.of("name", "gone"), reader)));
    assertNull(plugin.render(renderContext(Map.of(), reader)));
  }

  private EmailRenderContext renderContext(Map<String, String> preferences, Identity reader) {
    return new EmailRenderContext(preferences, Locale.FRENCH, "https://platform.example", null, reader);
  }

}
