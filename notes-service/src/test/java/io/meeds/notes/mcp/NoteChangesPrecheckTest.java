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
package io.meeds.notes.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.portal.config.UserACL;
import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.NoteService;

import io.meeds.mcp.server.model.McpToolCallItem;

/**
 * Pins which changes of a note are refused before the user is asked.
 */
@RunWith(MockitoJUnitRunner.class)
public class NoteChangesPrecheckTest {

  private static final long   NOTE_ID = 5L;

  private static final String USER    = "john";

  @Mock
  private NoteService         noteService;

  @Mock
  private UserACL             userAcl;

  @InjectMocks
  private NoteChangesPrecheck precheck;

  private Page                note;

  private Identity            identity;

  /**
   * Gives the user a note they can change, with a French translation.
   *
   * @throws Exception when a stub fails
   */
  @Before
  public void setUp() throws Exception { // NOSONAR
    identity = new Identity(USER);
    lenient().when(userAcl.getUserIdentity(USER)).thenReturn(identity);
    note = mock(Page.class);
    lenient().when(note.getContent()).thenReturn("<p>One.</p><p>Two.</p><p>Two.</p>");
    lenient().when(noteService.getNoteByIdAndLang(NOTE_ID, identity, null, null)).thenReturn(note);
    lenient().when(noteService.canViewNote(note, USER)).thenReturn(true);
    lenient().when(noteService.canEditNote(note, USER)).thenReturn(true);
    Page french = mock(Page.class);
    lenient().when(noteService.canViewNote(french, USER)).thenReturn(true);
    lenient().when(french.getLang()).thenReturn("fr");
    lenient().when(french.getContent()).thenReturn("<p>Un.</p>");
    lenient().when(noteService.getPageAvailableTranslationLanguages(NOTE_ID, false)).thenReturn(List.of("fr"));
    lenient().when(noteService.getNoteByIdAndLang(NOTE_ID, identity, null, "fr")).thenReturn(french);
  }

  @Test
  public void onlyTheChangesToolIsChecked() {
    assertTrue(precheck.supports("suggest_note_changes"));
    assertFalse(precheck.supports("update_note"));
    assertFalse(precheck.supports(null));
  }

  @Test
  public void changesThatCanAllBeMadePass() {
    precheck.check(NoteChangesPrecheck.TOOL, arguments(null, change("One.", "1.")), USER);
    precheck.check(NoteChangesPrecheck.TOOL, arguments("FR", change("Un.", "1.")), USER);
    Map<String, Object> decimal = arguments(null, change("One.", "1."));
    decimal.put("noteId", 5.0);
    precheck.check(NoteChangesPrecheck.TOOL, decimal, USER);
    verify(note, never()).setContent(any());
  }

  /**
   * One change that can't be made refuses the call, and is told by its number.
   */
  @Test
  public void eachImpossibleChangeIsTold() {
    String message = refusal(arguments(null, change("One.", "1."), change("Two.", "2."), change("Three.", "3.")));
    assertFalse(message, message.contains("Change 1:"));
    assertTrue(message, message.contains("Change 2: The note holds this passage more than once"));
    assertTrue(message, message.contains("Change 3: The note no longer holds this passage"));
  }

  /**
   * A heading that isn't the passage's is refused before any card, and the
   * right one is told; its formatting, its spaces and Markdown don't count.
   */
  @Test
  public void aPassageIsCheckedUnderItsHeading() {
    when(note.getContent()).thenReturn("<p>One.</p><h2>The <b>cost</b> &amp;&nbsp;date</h2><p>Four.</p>");
    for (String heading : List.of("The cost & date", " The  <i>cost</i> &amp; date ", "## The **cost** & date")) {
      precheck.check(NoteChangesPrecheck.TOOL, arguments(null, changeUnder(heading, "Four.")), USER);
    }
    for (Map<String, Object> change : List.of(change("Four.", "4."), changeUnder("Place", "Four."), changeUnder(" ", "Four."))) {
      String message = refusal(arguments(null, change));
      assertTrue(message, message.contains("Change 1: This passage stands under the heading 'The cost & date'"));
    }
    precheck.check(NoteChangesPrecheck.TOOL, arguments(null, changeUnder("", "One.")), USER);
    String message = refusal(arguments(null, changeUnder("The cost & date", "One.")));
    assertTrue(message, message.contains("Change 1: No heading stands above this passage"));
  }

  /**
   * The card shows the note's own heading and formatting, and the text as it
   * will be written; a change no longer possible shows neither heading nor
   * place. Whoever can read the note sees them, whoever can't sees none.
   */
  @Test
  public void theItemsAreToldAsTheNoteReads() {
    when(note.getContent()).thenReturn("<p>One.</p><h2>The <b>cost</b></h2><p>Pay <b>40</b> euros now.</p>");
    lenient().when(noteService.canEditNote(note, USER)).thenReturn(false);
    Map<String, Object> added = new HashMap<>(changeUnder("the wrong one", "One."));
    added.put("new_paragraph", true);
    added.put("heading", "");
    added.put("new_text", "And **two**.");
    Map<String, Object> cost = new HashMap<>(changeUnder("The cost", "40 euros now"));
    cost.put("new_text", "40 euros **later**");
    Map<String, Object> arguments = arguments(null, added, cost, changeUnder("Place", "Pay"));

    List<McpToolCallItem> items = precheck.getItems(NoteChangesPrecheck.TOOL, arguments, USER);

    assertEquals(new McpToolCallItem(null, "One.", "And <strong>two</strong>.", true, true), items.get(0));
    assertEquals(new McpToolCallItem("The cost", "<b>40</b> euros now", "<b>40</b> euros <strong>later</strong>", false, true), items.get(1));
    assertEquals(new McpToolCallItem(null, "Pay", "New.", false, false), items.get(2));
    when(noteService.canViewNote(note, USER)).thenReturn(false);
    assertNull(precheck.getItems(NoteChangesPrecheck.TOOL, arguments, USER));
    arguments.put("changes", "One.");
    assertNull(precheck.getItems(NoteChangesPrecheck.TOOL, arguments, USER));
  }

  /** What the card shows is sanitized, as a note is when it is read, a change no longer possible included. */
  @Test
  public void theItemsAreSanitized() {
    when(note.getContent()).thenReturn("<p>Pay <b onclick=\"alert(1)\">40</b> <a href=\"javascript:alert(1)\">euros</a> now.</p>");
    Map<String, Object> gone = new HashMap<>(change("Not there", "New."));
    gone.put("passage", "<b onclick=\"alert(1)\">Not there</b>");
    List<McpToolCallItem> items = precheck.getItems(NoteChangesPrecheck.TOOL, arguments(null, change("40 euros now", "50 euros now"), gone), USER);
    assertTrue(items.get(0).possible());
    assertTrue(items.get(0).before(), items.get(0).before().contains("40") && items.get(0).after().contains("50"));
    for (McpToolCallItem item : items) {
      String shown = item.before() + item.after();
      assertFalse(shown, shown.contains("onclick") || shown.contains("javascript:"));
    }
  }

  @Test
  public void changesThatTouchAreRefused() {
    String message = refusal(arguments(null, change("One.", "1."), change("One", "1")));
    assertTrue(message, message.contains("Change 2: This passage touches"));
  }

  @Test
  public void aPassageIsLookedForInTheTranslation() {
    assertTrue(refusal(arguments("fr", change("One.", "1."))).contains("Change 1:"));
    String message = refusal(arguments("de", change("One.", "1.")));
    assertTrue(message, message.contains("no translation in 'de'") && message.contains("without 'language'"));
  }

  @Test
  public void aListThatIsNotOneIsRefused() {
    for (Object changes : new Object[] { "One.", List.of("One."), Map.of("passage", List.of()) }) {
      Map<String, Object> arguments = arguments(null);
      arguments.put("changes", changes);
      assertEquals(NoteChangesPrecheck.UNREADABLE, refusal(arguments));
    }
    Map<String, Object> none = arguments(null);
    none.put("changes", null);
    assertTrue(refusal(none).startsWith("Propose 1 to 10"));
    Map<String, Object> many = arguments(null);
    many.put("changes", Collections.nCopies(11, change("One.", "1.")));
    assertTrue(refusal(many).startsWith("Propose 1 to 10"));
  }

  /**
   * A note the user can't read is refused in the words of a missing one.
   *
   * @throws Exception when a stub fails
   */
  @Test
  public void aNoteTheUserCannotReadOrChangeIsRefused() throws Exception { // NOSONAR
    Map<String, Object> arguments = arguments(null, change("One.", "1."));
    when(noteService.canEditNote(note, USER)).thenReturn(false);
    assertEquals(NoteChangesPrecheck.NOT_EDITOR.formatted(NOTE_ID), refusal(arguments));
    assertEquals(NoteChangesPrecheck.NOT_EDITOR.formatted(NOTE_ID), refusal(arguments("fr", change("Un.", "1."))));
    // what can't be made is told first: someone else may accept the rest
    assertTrue(refusal(arguments(null, change("Three.", "3."))).contains("Change 1:"));
    when(noteService.canViewNote(note, USER)).thenReturn(false);
    String unreadable = refusal(arguments);
    assertEquals(NoteChangesPrecheck.NO_NOTE.formatted(NOTE_ID), unreadable);
    when(noteService.getNoteByIdAndLang(NOTE_ID, identity, null, null)).thenThrow(new IllegalAccessException("x"));
    assertEquals(unreadable, refusal(arguments));
    lenient().when(noteService.getNoteByIdAndLang(0L, identity, null, null)).thenReturn(null);
    arguments.put("noteId", "abc");
    assertEquals(NoteChangesPrecheck.NO_NOTE.formatted(0), refusal(arguments));
  }

  /**
   * A failed reading is no refusal the model reads.
   *
   * @throws Exception when a stub fails
   */
  @Test
  public void aFailedReadingIsNotARefusal() throws Exception { // NOSONAR
    Map<String, Object> arguments = arguments(null, change("One.", "1."));
    for (RuntimeException failure : List.of(new WikiException("SQL"), new IllegalArgumentException("SQL"))) {
      doThrow(failure).when(noteService).getNoteByIdAndLang(NOTE_ID, identity, null, null);
      IllegalStateException e = assertThrows(IllegalStateException.class,
                                             () -> precheck.check(NoteChangesPrecheck.TOOL, arguments, USER));
      assertFalse(e.getMessage(), e.getMessage().contains("SQL"));
    }
  }

  private String refusal(Map<String, Object> arguments) {
    return assertThrows(IllegalArgumentException.class,
                        () -> precheck.check(NoteChangesPrecheck.TOOL, arguments, USER)).getMessage();
  }

  private static Map<String, Object> change(String passage, String newText) {
    return Map.of("passage", passage, "new_text", newText);
  }

  private static Map<String, Object> changeUnder(String heading, String passage) {
    return Map.of("passage", passage, "new_text", "New.", "heading", heading);
  }

  @SafeVarargs
  private static Map<String, Object> arguments(String language, Map<String, Object>... changes) {
    Map<String, Object> arguments = new HashMap<>();
    arguments.put("noteId", (int) NOTE_ID);
    arguments.put("changes", List.of(changes));
    arguments.put("language", language);
    return arguments;
  }

}
