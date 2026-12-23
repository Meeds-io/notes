/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2026 Meeds Association contact@meeds.io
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.social.cms.model.ContentLinkReaders;

@ExtendWith(MockitoExtension.class)
public class NoteContentLinkPluginReadersTest {

  @Mock
  private NoteService           noteService;

  @Mock
  private SpaceService          spaceService;

  @InjectMocks
  private NoteContentLinkPlugin plugin;

  private Page                  note;

  @BeforeEach
  void setUp() throws Exception {
    note = new Page();
    note.setWikiType("group");
    note.setWikiOwner("/spaces/sales");
    note.setTitle("Plan");
    lenient().when(noteService.getNoteById("5")).thenReturn(note);
    lenient().when(spaceService.getSpaceByGroupId("/spaces/sales")).thenReturn(new Space());
  }

  @Test
  public void testASpacesNoteIsItsMembersInTheAskedLanguage() throws Exception {
    Page french = new Page();
    french.setTitle("Le plan");
    when(noteService.getNoteByIdAndLang(5L, "fr")).thenReturn(french);

    assertEquals(new ContentLinkReaders(false, List.of("/spaces/sales"), "Le plan", null), plugin.getReaders("5", Locale.FRENCH));
  }

  @Test
  public void testASitesOrAUsersNoteAMissingOrDeletedOneAndOneOfNoSpaceAreUnknown() {
    for (String type : new String[] { "portal", "user" }) {
      note.setWikiType(type);
      assertEquals(ContentLinkReaders.UNKNOWN, plugin.getReaders("5", Locale.FRENCH));
    }
    note.setWikiType("group");
    note.setDeleted(true);
    assertEquals(ContentLinkReaders.UNKNOWN, plugin.getReaders("5", Locale.FRENCH));
    note.setDeleted(false);
    note.setWikiOwner("/platform/users");
    assertEquals(ContentLinkReaders.UNKNOWN, plugin.getReaders("5", Locale.FRENCH));
    assertEquals(ContentLinkReaders.UNKNOWN, plugin.getReaders("6", Locale.FRENCH));
  }

}
