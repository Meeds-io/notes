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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.services.security.Identity;
import org.exoplatform.services.security.MembershipEntry;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.portal.plugin.AclPlugin;

@RunWith(MockitoJUnitRunner.class)
public class PersonalNoteAclPluginTest {

  private static final String   NOTE_ID       = "12";

  private static final String   OWNER         = "alice";

  private static final Identity OWNER_IDENTITY = new Identity(OWNER);

  private static final Identity ADMINISTRATOR = new Identity("root",
                                                             List.of(new MembershipEntry("/platform/administrators", "*")));

  @Mock
  private NoteService           noteService;

  @InjectMocks
  private PersonalNoteAclPlugin plugin;

  /**
   * The type the assistant's selected sources and its content-types
   * declaration name.
   */
  @Test
  public void testObjectType() {
    assertEquals("personalNote", plugin.getObjectType());
    assertEquals(PersonalNoteAclPlugin.OBJECT_TYPE, plugin.getObjectType());
  }

  /**
   * The owner views their published personal note; another user and an
   * administrator do not. Mutant: the owner comparison removed, or widened
   * to a membership.
   */
  @Test
  public void testOnlyTheOwnerViewsAPersonalNote() throws Exception {
    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("user", OWNER));

    assertTrue(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, new Identity("bob")));
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, ADMINISTRATOR));
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, null));
  }

  /**
   * Nothing but a view is ever granted through this type, not even to the
   * owner. Mutant: the permission type check removed.
   */
  @Test
  public void testNoOtherPermissionIsGranted() throws Exception {
    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("user", OWNER));

    assertTrue(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.EDIT_PERMISSION_TYPE, OWNER_IDENTITY));
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.DELETE_PERMISSION_TYPE, OWNER_IDENTITY));
  }

  /**
   * A note of any other notebook is refused, even when its notebook owner
   * reads as the caller's name. Mutant: the notebook-type check removed.
   */
  @Test
  public void testANoteOfAnotherNotebookIsRefused() throws Exception {
    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("user", OWNER));
    assertTrue(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));

    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("group", OWNER));
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));

    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("portal", OWNER));
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));
  }

  /**
   * A draft, a deleted note and a missing one are refused. Mutants: each
   * check removed.
   */
  @Test
  public void testADraftADeletedOrAMissingNoteIsRefused() throws Exception {
    Page draft = new DraftPage();
    draft.setWikiType("user");
    draft.setWikiOwner(OWNER);
    when(noteService.getNoteById(NOTE_ID)).thenReturn(draft);
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));

    Page deleted = note("user", OWNER);
    deleted.setDeleted(true);
    when(noteService.getNoteById(NOTE_ID)).thenReturn(deleted);
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));

    when(noteService.getNoteById(NOTE_ID)).thenReturn(null);
    assertFalse(plugin.hasPermission(NOTE_ID, AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));
  }

  /**
   * An id that is not a number, or one beyond a {@code long}, names no note
   * and reads nothing. Mutant: the range check removed (the read then fails
   * on the id instead of answering as for an absent note).
   */
  @Test
  public void testAnIdOfAnotherShapeIsRefusedUnread() throws Exception {
    assertFalse(plugin.hasPermission("12 OR 1=1", AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));
    assertFalse(plugin.hasPermission("99999999999999999999", AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));
    assertFalse(plugin.hasPermission(null, AclPlugin.VIEW_PERMISSION_TYPE, OWNER_IDENTITY));
    verify(noteService, never()).getNoteById(anyString());
  }

  private Page note(String wikiType, String wikiOwner) {
    Page note = new Page();
    note.setId(NOTE_ID);
    note.setWikiType(wikiType);
    note.setWikiOwner(wikiOwner);
    note.setTitle("My note");
    return note;
  }

}
