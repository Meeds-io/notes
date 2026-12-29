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
package io.meeds.notes.mcp;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import org.exoplatform.portal.config.UserACL;
import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.mcp.server.plugin.McpToolCallPrecheck;
import io.meeds.notes.mcp.model.NoteChangeModel;
import io.meeds.notes.model.NotePassageChanges;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Refuses, before the user is asked, changes of a note that can't all be made
 * (EXO-98465): each passage is found once in the note as it stands, and no two
 * changes touch. The model reads which ones to correct, and the user is never
 * shown a change that is impossible from the start.
 */
@Service(NoteChangesPrecheck.BEAN_NAME)
@Profile("mcp-server")
public class NoteChangesPrecheck implements McpToolCallPrecheck {

  /** The bean's name, unique across the add-ons' prechecks. */
  public static final String      BEAN_NAME  = "noteChangesPrecheck";

  /** The tool whose calls are checked. */
  public static final String      TOOL       = "suggest_note_changes";

  /** Said alike for a missing note and one the user can't read. */
  static final String             NO_NOTE    = "There is no note with id '%s' that the user can read.";

  static final String             NOT_EDITOR = "The user can't change the note with id '%s'.";

  static final String             UNREADABLE =
                                             "'changes' is a list of objects, each with 'passage', 'new_text' and, for a paragraph to add, 'new_paragraph'.";

  static final String             REFUSED    =
                                          "Nothing was written and the user was not asked: some changes can't be made. %s Correct them, then propose all the changes again.";

  private static final JsonMapper MAPPER     = JsonMapper.builder().build();

  private final NoteService       noteService;

  private final UserACL           userAcl;

  /**
   * @param noteService reads the note and the user's rights on it
   * @param userAcl gives the user's identity
   */
  @Autowired
  public NoteChangesPrecheck(NoteService noteService, UserACL userAcl) {
    this.noteService = noteService;
    this.userAcl = userAcl;
  }

  /**
   * @param toolName the MCP tool name
   * @return true for {@value #TOOL}
   */
  @Override
  public boolean supports(String toolName) {
    return TOOL.equals(toolName);
  }

  /**
   * @param toolName the MCP tool name
   * @param arguments the call arguments
   * @param username the user the call runs as
   * @throws IllegalArgumentException when the user can't change the note, or
   *           when one of the changes can't be made
   */
  @Override
  public void check(String toolName, Map<String, Object> arguments, String username) {
    List<NoteChangeModel> changes = readChanges(arguments.get("changes"));
    NoteMcpTool.checkNoteChanges(changes);
    long noteId = NumberUtils.toLong(Objects.toString(arguments.get("noteId"), null));
    Page note = readNote(noteId, Objects.toString(arguments.get("language"), null), username);
    Map<Integer, String> refusals = findRefusals(note.getContent(), changes);
    if (!refusals.isEmpty()) {
      throw new IllegalArgumentException(REFUSED.formatted(refusals.entrySet()
                                                                   .stream()
                                                                   .sorted(Map.Entry.comparingByKey())
                                                                   .map(refusal -> "Change " + refusal.getKey() + ": " + refusal.getValue())
                                                                   .collect(Collectors.joining(" "))));
    }
  }

  /**
   * @param changes the list of changes, as parsed from the call
   * @return the changes as the tool receives them, null when there are none
   */
  private static List<NoteChangeModel> readChanges(Object changes) {
    try {
      return changes == null ? null : MAPPER.convertValue(changes, new TypeReference<List<NoteChangeModel>>() { });
    } catch (JacksonException | IllegalArgumentException e) {
      throw new IllegalArgumentException(UNREADABLE, e);
    }
  }

  /**
   * Reads the version of a note a call changes, as the user it runs as.
   *
   * @param noteId the note id
   * @param language the translation, null or blank for the default
   * @param username the user
   * @return the version
   * @throws IllegalArgumentException when the user can't read or change it, or
   *           when the note has no such translation
   */
  private Page readNote(long noteId, String language, String username) {
    try {
      Identity identity = userAcl.getUserIdentity(username);
      Page note = noteService.getNoteByIdAndLang(noteId, identity, null, null);
      if (note == null || note.isDeleted() || !noteService.canViewNote(note, username)) {
        throw new IllegalArgumentException(NO_NOTE.formatted(noteId));
      } else if (!noteService.canEditNote(note, username)) {
        throw new IllegalArgumentException(NOT_EDITOR.formatted(noteId));
      } else if (StringUtils.isBlank(language)) {
        return note;
      }
      String lang = NoteMcpTool.matchStoredLanguage(language.trim(), noteService.getPageAvailableTranslationLanguages(noteId, false));
      Page translation = noteService.getNoteByIdAndLang(noteId, identity, null, lang);
      if (translation == null || !StringUtils.equalsIgnoreCase(translation.getLang(), lang)) {
        throw new IllegalArgumentException(NoteMcpTool.NOTE_CHANGES_NO_TRANSLATION.formatted(lang));
      }
      return translation;
    } catch (IllegalAccessException e) {
      throw new IllegalArgumentException(NO_NOTE.formatted(noteId), e);
    } catch (WikiException e) {
      throw new IllegalStateException("The note '%s' couldn't be read".formatted(noteId), e);
    }
  }

  /**
   * @param content the content of the note, as stored
   * @param changes the changes proposed
   * @return why each change that can't be made isn't, by its number, from 1
   */
  private static Map<Integer, String> findRefusals(String content, List<NoteChangeModel> changes) {
    NotePassageChanges result;
    try {
      result = NoteMcpTool.applyNoteChanges(content, changes);
    } catch (Exception e) {
      throw new IllegalStateException("The changes couldn't be compared with the note", e);
    }
    return result.refusals()
                 .entrySet()
                 .stream()
                 .collect(Collectors.toMap(refusal -> refusal.getKey() + 1, refusal -> refusal.getValue().getReason()));
  }

}
