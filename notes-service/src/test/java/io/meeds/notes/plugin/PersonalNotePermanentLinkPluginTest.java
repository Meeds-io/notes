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
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.config.UserPortalConfigService;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.portal.mop.user.UserNode;
import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.portal.permlink.model.PermanentLinkObject;
import io.meeds.portal.permlink.service.PermanentLinkService;

import jakarta.annotation.PostConstruct;

@RunWith(MockitoJUnitRunner.class)
public class PersonalNotePermanentLinkPluginTest {

  private static final String             NOTE_ID = "12";

  private static final String             OWNER   = "alice";

  @Mock
  private NoteService                     noteService;

  @Mock
  private UserACL                         userAcl;

  @Mock
  private LayoutService                   layoutService;

  @Mock
  private UserPortalConfigService         portalConfigService;

  @Mock
  private PermanentLinkService            permanentLinkService;

  @InjectMocks
  private PersonalNotePermanentLinkPlugin plugin;

  /**
   * The plugin registers for the personal-note type, the one its content link
   * computes an address with: social's content links answer « not found » for
   * a type with no permanent link plugin. Mutants: the registration dropped,
   * or the {@code @PostConstruct} that runs it removed.
   */
  @Test
  public void testRegistersForThePersonalNoteType() throws Exception {
    assertTrue(PersonalNotePermanentLinkPlugin.class.getMethod("init").isAnnotationPresent(PostConstruct.class));
    plugin.init();
    verify(permanentLinkService).addPlugin(plugin);
    assertEquals(PersonalNoteAclPlugin.OBJECT_TYPE, plugin.getObjectType());
  }

  /**
   * Following the link is decided by the personal-note ACL plugin, never by
   * the space-note one. Mutant: access granted whatever the ACL answers.
   */
  @Test
  public void testAccessIsTheOwnerOnlyAclAnswer() {
    Identity owner = new Identity(OWNER);
    Identity other = new Identity("bob");
    PermanentLinkObject object = new PermanentLinkObject(PersonalNoteAclPlugin.OBJECT_TYPE, NOTE_ID);
    when(userAcl.hasAccessPermission(PersonalNoteAclPlugin.OBJECT_TYPE, NOTE_ID, owner)).thenReturn(true);
    when(userAcl.hasAccessPermission(PersonalNoteAclPlugin.OBJECT_TYPE, NOTE_ID, other)).thenReturn(false);
    assertTrue(plugin.canAccess(object, owner));
    assertFalse(plugin.canAccess(object, other));
  }

  /**
   * The address is the owner's personal notes page followed by the note id,
   * the navigation being read as the owner sees it. Mutant: the navigation
   * read for another user.
   */
  @Test
  public void testTheAddressIsTheOwnersNotesPage() throws Exception {
    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("user"));
    when(layoutService.getSites(any())).thenReturn(List.of(new PortalConfig(PortalConfig.PORTAL_TYPE, "dw")));
    UserNode notesNode = userNode("notes", "dashboard/notes", List.of());
    UserNode rootNode = userNode("default", null, List.of(notesNode));
    when(portalConfigService.getSiteRootNode(PortalConfig.PORTAL_TYPE, "dw", OWNER, false)).thenReturn(rootNode);
    assertEquals("/portal/dw/dashboard/notes/12",
                 plugin.getDirectAccessUrl(new PermanentLinkObject(PersonalNoteAclPlugin.OBJECT_TYPE, NOTE_ID)));
  }

  /**
   * A space note, a missing note, an id of another shape and an owner with no
   * notes page give no address, the owner having one for each refused note,
   * so that only the note check refuses it. Mutants: the personal-notebook,
   * draft or deleted check removed, which links that note through this type.
   */
  @Test
  public void testNoAddressForAnythingButALinkablePersonalNote() throws Exception {
    PermanentLinkObject object = new PermanentLinkObject(PersonalNoteAclPlugin.OBJECT_TYPE, NOTE_ID);
    givenAliceHasANotesPage();
    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("group"));
    assertThrows(ObjectNotFoundException.class, () -> plugin.getDirectAccessUrl(object));

    Page draft = new DraftPage();
    draft.setId(NOTE_ID);
    draft.setWikiType("user");
    draft.setWikiOwner(OWNER);
    when(noteService.getNoteById(NOTE_ID)).thenReturn(draft);
    assertThrows(ObjectNotFoundException.class, () -> plugin.getDirectAccessUrl(object));

    Page deleted = note("user");
    deleted.setDeleted(true);
    when(noteService.getNoteById(NOTE_ID)).thenReturn(deleted);
    assertThrows(ObjectNotFoundException.class, () -> plugin.getDirectAccessUrl(object));

    when(noteService.getNoteById(NOTE_ID)).thenReturn(null);
    assertThrows(ObjectNotFoundException.class, () -> plugin.getDirectAccessUrl(object));

    when(noteService.getNoteById(NOTE_ID)).thenReturn(note("user"));
    assertEquals("/portal/dw/dashboard/notes/12", plugin.getDirectAccessUrl(object));
    when(layoutService.getSites(any())).thenReturn(List.of());
    assertThrows(ObjectNotFoundException.class, () -> plugin.getDirectAccessUrl(object));

    assertThrows(ObjectNotFoundException.class,
                 () -> plugin.getDirectAccessUrl(new PermanentLinkObject(PersonalNoteAclPlugin.OBJECT_TYPE,
                                                                         "99999999999999999999")));
    verify(noteService, never()).getNoteById("99999999999999999999");
  }

  private void givenAliceHasANotesPage() {
    when(layoutService.getSites(any())).thenReturn(List.of(new PortalConfig(PortalConfig.PORTAL_TYPE, "dw")));
    UserNode notesNode = userNode("notes", "dashboard/notes", List.of());
    UserNode rootNode = userNode("default", null, List.of(notesNode));
    when(portalConfigService.getSiteRootNode(PortalConfig.PORTAL_TYPE, "dw", OWNER, false)).thenReturn(rootNode);
  }

  private Page note(String wikiType) {
    Page note = new Page();
    note.setId(NOTE_ID);
    note.setWikiType(wikiType);
    note.setWikiOwner(OWNER);
    note.setTitle("My note");
    return note;
  }

  private UserNode userNode(String name, String uri, List<UserNode> children) {
    UserNode node = mock(UserNode.class);
    lenient().when(node.getName()).thenReturn(name);
    lenient().when(node.getURI()).thenReturn(uri);
    lenient().when(node.getChildren()).thenReturn(children);
    return node;
  }

}
