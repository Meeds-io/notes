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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import org.exoplatform.commons.utils.HTMLSanitizer;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.mcp.server.model.McpToolCallItem;
import io.meeds.mcp.server.plugin.McpToolCallPrecheck;
import io.meeds.notes.mcp.model.NoteChangeModel;
import io.meeds.notes.model.NotePassageChange;
import io.meeds.notes.model.NotePassageChanges;
import io.meeds.notes.util.NotePassageEditor;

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
                                             "'changes' is a list of objects, each with 'passage', 'new_text', the 'heading' above it if any and, for a paragraph to add, 'new_paragraph'.";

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
    long noteId = readId(arguments.get("noteId"));
    Page version = readNote(noteId, Objects.toString(arguments.get("language"), null), username);
    Map<Integer, String> refusals = findRefusals(version.getContent(), changes);
    if (!refusals.isEmpty()) {
      throw new IllegalArgumentException(REFUSED.formatted(refusals.entrySet()
                                                                   .stream()
                                                                   .sorted(Map.Entry.comparingByKey())
                                                                   .map(refusal -> "Change " + refusal.getKey() + ": " + refusal.getValue())
                                                                   .collect(Collectors.joining(" "))));
    }
    // told last: someone else may then be asked to accept changes that can be made
    Page note = read(noteId, () -> readVersion(noteId, userAcl.getUserIdentity(username), null));
    if (note == null || !read(noteId, () -> noteService.canEditNote(note, username))) {
      throw new IllegalArgumentException(NOT_EDITOR.formatted(noteId));
    }
  }

  /**
   * @param toolName the MCP tool name
   * @param arguments the call arguments
   * @param reader the user who reads the card
   * @return each change as the note reads now: its heading and its texts as the
   *         note has and would have them; for one that can't be made any more,
   *         its texts as proposed and no heading. Null when the reader can't
   *         read the note, or when the changes aren't ones
   */
  @Override
  public List<McpToolCallItem> getItems(String toolName, Map<String, Object> arguments, String reader) {
    try {
      List<NoteChangeModel> changes = readChanges(arguments.get("changes"));
      NoteMcpTool.checkNoteChanges(changes);
      Page version = readNote(readId(arguments.get("noteId")), Objects.toString(arguments.get("language"), null), reader);
      return describe(version.getContent(), changes);
    } catch (IllegalArgumentException e) {
      return null; // NOSONAR nothing to show isn't an empty list of changes
    }
  }

  /**
   * @param content the content of the note, as stored
   * @param changes the changes proposed
   * @return what the card shows of each
   */
  private static List<McpToolCallItem> describe(String content, List<NoteChangeModel> changes) {
    try {
      List<NotePassageChange> passages = NoteMcpTool.toPassageChanges(changes);
      NotePassageChanges result = NotePassageEditor.apply(content, passages);
      List<McpToolCallItem> items = new ArrayList<>();
      for (int i = 0; i < passages.size(); i++) {
        NotePassageChange change = passages.get(i);
        boolean possible = !result.refusals().containsKey(i);
        List<String> texts = possible ? NotePassageEditor.preview(content, change) : List.of(change.passage(), change.newText());
        items.add(new McpToolCallItem(possible ? result.headings().get(i) : null,
                                      toShown(texts.getFirst()),
                                      toShown(texts.getLast()),
                                      change.newParagraph(),
                                      possible));
      }
      return items;
    } catch (Exception e) {
      throw new IllegalStateException("The changes couldn't be compared with the note", e);
    }
  }

  /**
   * @param html a text of the note, as stored, or of the call
   * @return it as a page may show it, sanitized as a note is when it is read
   * @throws Exception when it can't be sanitized
   */
  private static String toShown(String html) throws Exception { // NOSONAR what the sanitizer declares
    return HTMLSanitizer.sanitize(html).replace("&#64;", "@");
  }

  /**
   * @param noteId the note id, as parsed from the call
   * @return the id as the tool receives it, 0 when it isn't one
   */
  private static long readId(Object noteId) {
    return noteId instanceof Number number ? number.longValue() : NumberUtils.toLong(Objects.toString(noteId, null));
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
   * @throws IllegalArgumentException when the user can't read it, or when the
   *           note has no such translation
   */
  private Page readNote(long noteId, String language, String username) {
    Identity identity = userAcl.getUserIdentity(username);
    Page note = read(noteId, () -> readVersion(noteId, identity, null));
    if (note == null) {
      throw new IllegalArgumentException(NO_NOTE.formatted(noteId));
    } else if (StringUtils.isBlank(language)) {
      return note;
    }
    List<String> languages = read(noteId, () -> noteService.getPageAvailableTranslationLanguages(noteId, false));
    String lang = NoteMcpTool.matchStoredLanguage(language.trim(), languages);
    Page translation = read(noteId, () -> readVersion(noteId, identity, lang));
    if (translation == null || !StringUtils.equalsIgnoreCase(translation.getLang(), lang)) {
      throw new IllegalArgumentException(NoteMcpTool.NOTE_CHANGES_NO_TRANSLATION.formatted(lang));
    }
    return translation;
  }

  /**
   * @param noteId the note id
   * @param identity the user
   * @param lang the translation, null for the default
   * @return what the note service answers, null when the user can't read it
   */
  private Page readVersion(long noteId, Identity identity, String lang) {
    try {
      Page note = noteService.getNoteByIdAndLang(noteId, identity, null, lang);
      return note == null || note.isDeleted() || !noteService.canViewNote(note, identity.getUserId()) ? null : note;
    } catch (IllegalAccessException e) {
      return null;
    }
  }

  /**
   * Reads something of a note: a failure's message, a storage's included, is
   * never one the model reads as a refusal.
   *
   * @param <T> what is read
   * @param noteId the note id
   * @param reading the reading
   * @return what it gives
   * @throws IllegalStateException when it fails
   */
  private static <T> T read(long noteId, Supplier<T> reading) {
    try {
      return reading.get();
    } catch (RuntimeException e) {
      throw new IllegalStateException("The note '%s' couldn't be read".formatted(noteId), e);
    }
  }

  /**
   * @param content the content of the note, as stored
   * @param changes the changes proposed
   * @return what would become of them
   */
  private static NotePassageChanges apply(String content, List<NoteChangeModel> changes) {
    try {
      return NoteMcpTool.applyNoteChanges(content, changes);
    } catch (Exception e) {
      throw new IllegalStateException("The changes couldn't be compared with the note", e);
    }
  }

  /**
   * @param content the content of the note, as stored
   * @param changes the changes proposed
   * @return why each change that can't be made isn't, by its number, from 1
   */
  private static Map<Integer, String> findRefusals(String content, List<NoteChangeModel> changes) {
    NotePassageChanges result = apply(content, changes);
    return result.refusals()
                 .entrySet()
                 .stream()
                 .collect(Collectors.toMap(refusal -> refusal.getKey() + 1, refusal -> result.getReason(refusal.getKey())));
  }

}
