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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.when;

import java.util.Locale;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.social.cms.model.ContentLinkExtension;

@RunWith(MockitoJUnitRunner.class)
public class PersonalNoteContentLinkPluginTest {

  private static final String           NOTE_ID = "12";

  @Mock
  private NoteService                   noteService;

  @InjectMocks
  private PersonalNoteContentLinkPlugin plugin;

  /**
   * The type is hidden from the editor's insert menu and finds nothing, so a
   * personal note is never offered as a link in other content; and a link its
   * reader may not view takes one private label, whether the note is someone
   * else's or does not exist. Mutants: the hidden flag dropped, a search wired
   * to the notes search, the private label dropped.
   */
  @Test
  public void testTheTypeIsHiddenAndFindsNothing() {
    ContentLinkExtension extension = plugin.getExtension();
    assertEquals(PersonalNoteAclPlugin.OBJECT_TYPE, extension.getObjectType());
    assertEquals(PersonalNoteAclPlugin.OBJECT_TYPE, plugin.getObjectType());
    assertTrue(extension.isHidden());
    assertEquals("contentLink.personalNote.private", extension.getPrivateTitleKey());
    assertTrue(plugin.search("note", new Identity("alice"), Locale.ENGLISH, 0, 10).isEmpty());
  }

  /**
   * The title of a published personal note, in the reader's language when
   * the note has a translation in it.
   */
  @Test
  public void testTheTitleOfAPersonalNote() throws Exception {
    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("user", "My note"));
    assertEquals("My note", plugin.getContentTitle(NOTE_ID, null));

    when(noteService.getNoteByIdAndLang(12L, "fr")).thenReturn(note("user", "Ma note"));
    assertEquals("Ma note", plugin.getContentTitle(NOTE_ID, Locale.FRENCH));
  }

  /**
   * A note of another notebook, a missing one or an id of another shape
   * gives no title. Mutant: the personal-notebook check removed from the
   * title read.
   */
  @Test
  public void testNoTitleForAnythingButAPersonalNote() throws Exception {
    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("group", "Space note"));
    assertNull(plugin.getContentTitle(NOTE_ID, null));

    when(noteService.getNoteById(NOTE_ID)).thenReturn(null);
    assertNull(plugin.getContentTitle(NOTE_ID, null));

    assertNull(plugin.getContentTitle("x12", null));
    assertNull(plugin.getContentTitle("99999999999999999999", Locale.FRENCH));
  }

  private Page note(String wikiType, String title) {
    Page note = new Page();
    note.setId(NOTE_ID);
    note.setWikiType(wikiType);
    note.setWikiOwner("alice");
    note.setTitle(title);
    return note;
  }

}
