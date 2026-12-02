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

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import org.exoplatform.container.PortalContainer;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.WikiType;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.portal.plugin.AclPlugin;

import jakarta.annotation.PostConstruct;
import lombok.SneakyThrows;

/**
 * The rights on a note of a personal notebook named as a
 * {@value #OBJECT_TYPE} (EXO-94916): the content type the assistant reads a
 * personal note as, when its author selects it as the source of a question.
 * Only the owner of the notebook may view it; nobody may edit or delete it
 * through this type, and no membership, platform administrators' included,
 * grants anything. A note of any other notebook is refused, whatever the
 * caller may do with it as a {@code notes} object, so that a space note can
 * never be read through this type.
 */
@Component
public class PersonalNoteAclPlugin implements AclPlugin {

  /** The object type of a personal note read as a source. */
  public static final String OBJECT_TYPE = "personalNote";

  @Autowired
  private PortalContainer    container;

  @Autowired
  private NoteService        noteService;

  /**
   * Registers the plugin with the platform's ACL service.
   */
  @PostConstruct
  public void init() {
    container.getComponentInstanceOfType(UserACL.class).addAclPlugin(this);
  }

  /**
   * @return {@value #OBJECT_TYPE}
   */
  @Override
  public String getObjectType() {
    return OBJECT_TYPE;
  }

  /**
   * @param objectId the note's id
   * @param permissionType the permission asked
   * @param identity the caller, null when anonymous
   * @return true only for {@link AclPlugin#VIEW_PERMISSION_TYPE}, asked by
   *         the owner of the personal notebook holding that published note;
   *         false for any other permission, caller or note
   */
  @Override
  public boolean hasPermission(String objectId, String permissionType, Identity identity) {
    if (!VIEW_PERMISSION_TYPE.equals(permissionType)
        || identity == null
        || StringUtils.isBlank(identity.getUserId())
        || !isNoteId(objectId)) {
      return false;
    }
    Page note = getPersonalNote(noteService, objectId);
    return note != null && StringUtils.equals(note.getWikiOwner(), identity.getUserId());
  }

  /**
   * @param objectId an object id, as the client sent it
   * @return whether it is a note id: digits only, within a {@code long}, so
   *         that an id of any other shape is refused unread, as an absent
   *         note, rather than failing deeper in the read
   */
  static boolean isNoteId(String objectId) {
    if (!StringUtils.isNumeric(objectId)) {
      return false;
    }
    try {
      Long.parseLong(objectId);
      return true;
    } catch (NumberFormatException e) {
      return false;
    }
  }

  /**
   * @param noteService the note service
   * @param noteId a note id, as {@link #isNoteId(String)} accepts
   * @return the published note of a personal notebook with that id; null when
   *         it does not exist, is a draft or deleted, or belongs to any other
   *         notebook
   */
  @SneakyThrows
  static Page getPersonalNote(NoteService noteService, String noteId) {
    Page note = noteService.getNoteById(noteId);
    if (note == null
        || note.isDraftPage()
        || note.isDeleted()
        || !StringUtils.equalsIgnoreCase(WikiType.USER.name(), note.getWikiType())
        || StringUtils.isBlank(note.getWikiOwner())) {
      return null;
    }
    return note;
  }

}
