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

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.social.cms.model.ContentLinkExtension;
import io.meeds.social.cms.model.ContentLinkSearchResult;
import io.meeds.social.cms.plugin.ContentLinkPlugin;
import io.meeds.social.cms.service.ContentLinkPluginService;

import jakarta.annotation.PostConstruct;

/**
 * The title of a personal note named as a
 * {@value PersonalNoteAclPlugin#OBJECT_TYPE} (EXO-94916), which the assistant
 * shows on the source its author selected. The type is hidden from the
 * editor's insert menu and its search finds nothing: a personal note is never
 * offered as a link in other content. Read for a user, through
 * {@code ContentLinkService#getLink(identifier, username)}, the title is
 * given out only once {@link PersonalNoteAclPlugin} let that user view the
 * note, that is to its owner.
 */
@Component
public class PersonalNoteContentLinkPlugin implements ContentLinkPlugin {

  private static final String               TITLE_KEY = "contentLink.personalNote";

  /**
   * The one label of a link its reader may not view, whether the note is
   * someone else's or does not exist: a refused link and a missing one must
   * read the same, or the label would tell that the note exists.
   */
  private static final String               PRIVATE_TITLE_KEY = "contentLink.personalNote.private";

  private static final String               ICON      = "fa fa-clipboard";

  private static final String               COMMAND   = "personalNote";

  private static final ContentLinkExtension EXTENSION = new ContentLinkExtension(PersonalNoteAclPlugin.OBJECT_TYPE,
                                                                                 TITLE_KEY,
                                                                                 ICON,
                                                                                 COMMAND,
                                                                                 false,
                                                                                 true,
                                                                                 PRIVATE_TITLE_KEY);

  @Autowired
  private ContentLinkPluginService          contentLinkPluginService;

  @Autowired
  private NoteService                       noteService;

  /**
   * Registers the plugin with the content link plugins.
   */
  @PostConstruct
  public void init() {
    contentLinkPluginService.addPlugin(this);
  }

  /**
   * @return the hidden extension of {@value PersonalNoteAclPlugin#OBJECT_TYPE}
   */
  @Override
  public ContentLinkExtension getExtension() {
    return EXTENSION;
  }

  /**
   * @param keyword the searched keyword
   * @param identity the caller
   * @param locale the caller's locale
   * @param offset the results offset
   * @param limit the results limit
   * @return nothing: a personal note is never offered as a link
   */
  @Override
  public List<ContentLinkSearchResult> search(String keyword, Identity identity, Locale locale, int offset, int limit) {
    return Collections.emptyList();
  }

  /**
   * @param objectId the note's id
   * @param locale the reader's locale, for the note's translation in it
   * @return the title of the published personal note with that id, in the
   *         locale when the note has a translation in it; null when the id
   *         names no such note
   */
  @Override
  public String getContentTitle(String objectId, Locale locale) {
    if (!PersonalNoteAclPlugin.isNoteId(objectId)) {
      return null;
    }
    Page note = PersonalNoteAclPlugin.getPersonalNote(noteService, objectId);
    if (note == null) {
      return null;
    }
    Page translation = locale == null ? null : noteService.getNoteByIdAndLang(Long.parseLong(objectId), locale.toLanguageTag());
    return translation == null || StringUtils.isBlank(translation.getTitle()) ? note.getTitle() : translation.getTitle();
  }

}
