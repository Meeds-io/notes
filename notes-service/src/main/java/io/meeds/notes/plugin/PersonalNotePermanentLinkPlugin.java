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

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.config.UserPortalConfigService;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.notes.util.PersonalNotesPath;
import io.meeds.portal.permlink.model.PermanentLinkObject;
import io.meeds.portal.permlink.plugin.PermanentLinkPlugin;
import io.meeds.portal.permlink.service.PermanentLinkService;

import jakarta.annotation.PostConstruct;

/**
 * The link of a note of a personal notebook named as a
 * {@value PersonalNoteAclPlugin#OBJECT_TYPE} (EXO-94916). The platform's
 * content links compute every link's address through a permanent link plugin
 * of the link's type, so without this one a personal note selected as a
 * source resolves to no link at all, its owner included. The address is the
 * owner's personal notes page followed by the note id; only who
 * {@link PersonalNoteAclPlugin} lets view the note may follow it.
 */
@Component
public class PersonalNotePermanentLinkPlugin implements PermanentLinkPlugin {

  @Autowired
  private NoteService             noteService;

  @Autowired
  private UserACL                 userAcl;

  @Autowired
  private LayoutService           layoutService;

  @Autowired
  private UserPortalConfigService portalConfigService;

  @Autowired
  private PermanentLinkService    permanentLinkService;

  /**
   * Registers the plugin with the platform's permanent links.
   */
  @PostConstruct
  public void init() {
    permanentLinkService.addPlugin(this);
  }

  /**
   * @return {@value PersonalNoteAclPlugin#OBJECT_TYPE}
   */
  @Override
  public String getObjectType() {
    return PersonalNoteAclPlugin.OBJECT_TYPE;
  }

  /**
   * @param object the personal note
   * @param identity the user following the link
   * @return whether {@link PersonalNoteAclPlugin} lets that user view the
   *         note: its owner only
   */
  @Override
  public boolean canAccess(PermanentLinkObject object, Identity identity) {
    return userAcl.hasAccessPermission(PersonalNoteAclPlugin.OBJECT_TYPE, object.getObjectId(), identity);
  }

  /**
   * @param object the personal note
   * @return the owner's personal notes page followed by the note id, e.g.
   *         {@code /portal/myworkspace/dashboard/notes/42}
   * @throws ObjectNotFoundException when the id names no published note of a
   *           personal notebook, or no site of its owner hosts a notes page
   */
  @Override
  public String getDirectAccessUrl(PermanentLinkObject object) throws ObjectNotFoundException {
    String noteId = object.getObjectId();
    Page note = PersonalNoteAclPlugin.isNoteId(noteId) ? PersonalNoteAclPlugin.getPersonalNote(noteService, noteId) : null;
    if (note == null) {
      throw new ObjectNotFoundException(String.format("Personal note with id %s not found", noteId));
    }
    String notesPath = PersonalNotesPath.find(layoutService, portalConfigService, note.getWikiOwner());
    if (notesPath == null) {
      throw new ObjectNotFoundException(String.format("No notes page links the personal note with id %s", noteId));
    }
    return notesPath + "/" + note.getId();
  }

}
