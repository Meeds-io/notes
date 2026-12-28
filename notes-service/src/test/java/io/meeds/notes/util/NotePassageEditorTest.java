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
package io.meeds.notes.util;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.Map;

import org.junit.Test;

import io.meeds.notes.constant.NotePassageRefusal;
import io.meeds.notes.model.NotePassageChange;
import io.meeds.notes.model.NotePassageChanges;

/**
 * Pins what a change of a passage writes in a note's stored HTML, and what is
 * refused (EXO-98465).
 */
public class NotePassageEditorTest {

  private static final String LINK = "<p>Read the <a href=\"https://example.org/plan?year=2027&amp;view=full\">full plan</a> first.</p>";

  @Test
  public void onlyTheWordsThatDifferAreRewritten() {
    assertChanged("<p>The launch is planned for <strong>17 January</strong>, not before.</p>",
                  "<p>The launch is planned for <strong>10 January</strong>, not before.</p>",
                  "The launch is planned for 10 January, not before.",
                  "The launch is planned for 17 January, not before.");
  }

  @Test
  public void thePassageMayBeQuotedWithItsTagsAndItsBlock() {
    assertChanged("<p>The launch is planned for <strong>17 January</strong>, not before.</p>",
                  "<p>The launch is planned for <strong>10 January</strong>, not before.</p>",
                  "<p>planned for <strong>10 January</strong></p>",
                  "<p>planned for <strong>17 January</strong></p>");
  }

  @Test
  public void charactersStoredAsReferencesAreFoundAndTheOthersStay() {
    assertChanged("<p>L&#39;&eacute;quipe se r&eacute;unit chaque mardi &agrave; 10 h.</p>",
                  "<p>L&#39;&eacute;quipe se r&eacute;unit chaque lundi &agrave; 10 h.</p>",
                  "L&#39;équipe se réunit chaque lundi à 10 h.",
                  "L'équipe se réunit chaque mardi à 10 h.");
  }

  @Test
  public void nonBreakingSpacesReadAsSpacesAndStay() {
    assertChanged("<p>Prix&nbsp;: 45&nbsp;500&nbsp;euros.</p>",
                  "<p>Prix&nbsp;: 42&nbsp;500&nbsp;euros.</p>",
                  "Prix : 42 500 euros.",
                  "Prix : 45 500 euros.");
  }

  @Test
  public void aLoneAngleBracketOrAmpersandIsEscaped() {
    assertChanged("<p>The rule is a &lt; b &amp; c.</p>", "<p>The rule is simple.</p>", "is simple.", "is a < b & c.");
  }

  @Test
  public void formattingAddedOnNewWordsIsWritten() {
    assertChanged("<p>The review is in <strong>March</strong>.</p>",
                  "<p>The review is late.</p>",
                  "The review is late.",
                  "The review is in <strong>March</strong>.");
  }

  @Test
  public void aBoldPassageReplacedWholeStaysBold() {
    assertChanged("<p>Now: <strong>done</strong>!</p>", "<p>Now: <strong>late</strong>!</p>", "late", "done");
  }

  @Test
  public void anElementLeftWithNoWordGoes() {
    assertChanged("<p>The step is next.</p>", "<p>The <em>big</em> step is next.</p>", "The big step is next.", "The step is next.");
  }

  @Test
  public void anEmptyAnchorTheNoteHeldStays() {
    assertChanged("<p><a id=\"top\"></a>New title</p>", "<p><a id=\"top\"></a>Old title</p>", "Old title", "New title");
  }

  @Test
  public void anImageStaysWhenTheWordsAroundItChange() {
    assertChanged("<p>Our old logo: <img src=\"/a.png\" /> was final.</p>",
                  "<p>The new logo: <img src=\"/a.png\" /> is final.</p>",
                  "The new logo: is final.",
                  "Our old logo: was final.");
  }

  @Test
  public void aLinkKeepsItsPlaceWhenItsWordsStay() {
    assertChanged(LINK.replace("first", "today"), LINK, "Read the full plan first.", "Read the full plan today.");
  }

  @Test
  public void aLinkQuotedTakesItsNewWords() {
    assertChanged(LINK.replace("full plan", "complete plan"),
                  LINK,
                  "the <a href=\"https://example.org/plan?year&#61;2027&amp;view&#61;full\" rel=\"nofollow\">full plan</a> first",
                  "the <a href=\"https://example.org/plan?year&#61;2027&amp;view&#61;full\" rel=\"nofollow\">complete plan</a> first");
  }

  @Test
  public void aLinkThatWouldChangeItsWordsUnsaidIsRefused() {
    assertRefused(NotePassageRefusal.LINK_MOVED, LINK, "Read the full plan first.", "Read the short summary first.");
  }

  @Test
  public void aLinkRemovedIsRefused() {
    assertRefused(NotePassageRefusal.LINK_MOVED,
                  LINK,
                  "Read the <a href=\"https://example.org/plan?year=2027&amp;view=full\">full plan</a> first.",
                  "Read the full plan today.");
  }

  @Test
  public void aPassageOfTwoBlocksIsRefused() {
    String stored = "<p>One two.</p>\n<p>Three four.</p>";
    assertRefused(NotePassageRefusal.SEVERAL_BLOCKS, stored, "<p>One two.</p><p>Three four.</p>", "Five.");
    assertRefused(NotePassageRefusal.SEVERAL_BLOCKS, stored, "One two.", "<p>Five.</p><p>Six.</p>");
    assertRefused(NotePassageRefusal.NOT_FOUND, stored, "One two. Three four.", "Five.");
  }

  @Test
  public void aPassageNotFoundOnceIsRefused() {
    String stored = "<table><tr><td>10 January</td><td>10 January</td><td>110 March</td></tr></table>";
    assertRefused(NotePassageRefusal.FOUND_SEVERAL_TIMES, stored, "10 January", "17 January");
    assertRefused(NotePassageRefusal.NOT_FOUND, stored, "12 January", "17 January");
    assertRefused(NotePassageRefusal.NOT_FOUND, stored, "10 March", "17 March");
  }

  @Test
  public void aChangeThatSaysNothingNewIsRefused() {
    String stored = "<p>One <b>two</b>.</p>";
    assertRefused(NotePassageRefusal.NO_CHANGE, stored, "One two.", "One two.");
    assertRefused(NotePassageRefusal.FORMATTING, stored, "One two.", "<em>One</em> two.");
    assertRefused(NotePassageRefusal.EMPTY, stored, "One two.", "<p>&nbsp;</p>");
    assertRefused(NotePassageRefusal.EMPTY, stored, " ", "One");
  }

  @Test
  public void anImageOrAScriptIsNeverAdded() {
    String stored = "<p>One two.</p>";
    assertRefused(NotePassageRefusal.UNSUPPORTED_MARKUP, stored, "One two.", "One <img src=\"/b.png\"> three.");
    assertRefused(NotePassageRefusal.UNSUPPORTED_MARKUP, stored, "One two.", "One <script>x</script> three.");
    assertEquals(Map.of(0, NotePassageRefusal.UNSUPPORTED_MARKUP),
                 NotePassageEditor.apply(stored, List.of(new NotePassageChange("One two.", "<img src=\"/b.png\"> three", true)))
                                  .refusals());
  }

  @Test
  public void aParagraphIsAddedAfterTheBlockOfThePassage() {
    assertAdded("<h2>Plan</h2>\n<p>New <em>line</em>.</p><p>One.</p>", "<h2>Plan</h2><p>One.</p>", "Plan", "<p>New <em>line</em>.</p>");
    assertAdded("<ul><li>One<ul><li>In</li></ul></li>\n<li>Two</li></ul>", "<ul><li>One<ul><li>In</li></ul></li></ul>", "One", "Two");
  }

  @Test
  public void noParagraphIsAddedAfterACellOrCode() {
    for (String stored : List.of("<table><tr><td>One</td></tr></table>", "<pre><code>One</code></pre>", "One")) {
      assertEquals(Map.of(0, NotePassageRefusal.NO_PLACE_FOR_PARAGRAPH),
                   NotePassageEditor.apply(stored, List.of(new NotePassageChange("One", "Two", true))).refusals());
    }
  }

  @Test
  public void theChangesAreMadeTogetherAndARefusedOneAlone() {
    NotePassageChanges changes = NotePassageEditor.apply("<p>Date: 10 January.</p><p>Budget: 40 euros. Place: Paris.</p>",
                                                         List.of(new NotePassageChange("Place: Paris.", "Place: Nice.", false),
                                                                 new NotePassageChange("Team: five.", "Team: six.", false),
                                                                 new NotePassageChange("Date: 10 January.", "Date: 17 January.", false),
                                                                 new NotePassageChange("Date: 10 January.", "First.", true),
                                                                 new NotePassageChange("Date: 10 January.", "Second.", true),
                                                                 new NotePassageChange("40 euros. Place", "50 euros. Place", false)));
    assertEquals("<p>Date: 17 January.</p>\n<p>First.</p>\n<p>Second.</p><p>Budget: 40 euros. Place: Nice.</p>", changes.content());
    assertEquals(Map.of(1, NotePassageRefusal.NOT_FOUND, 5, NotePassageRefusal.OVERLAP), changes.refusals());
  }

  @Test
  public void aVeryLongAttributeIsRead() {
    String image = "<img src=\"data:image/png;base64," + "A".repeat(200_000) + "\" />";
    assertChanged("<p>" + image + " Done.</p>", "<p>" + image + " Late.</p>", "Late.", "Done.");
  }

  private static void assertChanged(String expected, String stored, String passage, String newText) {
    NotePassageChanges changes = NotePassageEditor.apply(stored, List.of(new NotePassageChange(passage, newText, false)));
    assertEquals(Map.of(), changes.refusals());
    assertEquals(expected, changes.content());
  }

  private static void assertAdded(String expected, String stored, String passage, String newText) {
    NotePassageChanges changes = NotePassageEditor.apply(stored, List.of(new NotePassageChange(passage, newText, true)));
    assertEquals(Map.of(), changes.refusals());
    assertEquals(expected, changes.content());
  }

  private static void assertRefused(NotePassageRefusal expected, String stored, String passage, String newText) {
    NotePassageChanges changes = NotePassageEditor.apply(stored, List.of(new NotePassageChange(passage, newText, false)));
    assertEquals(Map.of(0, expected), changes.refusals());
    assertEquals(stored, changes.content());
  }

}
