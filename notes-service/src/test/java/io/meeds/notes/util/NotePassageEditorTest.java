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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;

import org.exoplatform.commons.utils.HTMLSanitizer;

import io.meeds.notes.constant.NotePassageRefusal;
import io.meeds.notes.model.NotePassageChange;
import io.meeds.notes.model.NotePassageChanges;

/**
 * Pins what a change of a passage writes in a note's stored HTML, and what is
 * refused (EXO-98465).
 */
class NotePassageEditorTest {

  private static final String LINK = "<p>Read the <a href=\"https://example.org/plan?year=2027&amp;view=full\">full plan</a> first.</p>";

  /**
   * The heading of a passage is the last one above it that holds a word,
   * whatever its level and whatever holds it. The passage of a heading is under
   * the one before it.
   */
  @Test
  void aPassageIsUnderTheLastHeadingAboveIt() {
    String content = "<p>Zero.</p><h1>Plan</h1><p>One.</p><h3>Part<br />one</h3><h2> <img src=\"a.png\" /></h2><p>Two.</p>"
        + "<table><tr><td><h4>In a cell</h4></td><td>Three.</td></tr></table>";
    Map<String, String> headings = new LinkedHashMap<>();
    headings.put("Zero.", null);
    headings.put("Plan", "");
    headings.put("One.", "Plan");
    headings.put("Part one", "Plan");
    headings.put("Two.", "Part one");
    headings.put("Three.", "In a cell");
    headings.forEach((passage, heading) -> {
      NotePassageChanges changes = NotePassageEditor.apply(content, List.of(new NotePassageChange(passage, "New.", true, heading)));
      assertFalse(changes.refusals().containsValue(NotePassageRefusal.OTHER_HEADING)
                  || changes.refusals().containsValue(NotePassageRefusal.NO_HEADING), passage);
      assertEquals(StringUtils.trimToNull(heading), changes.headings().get(0), passage);
      changes = NotePassageEditor.apply(content, List.of(new NotePassageChange(passage, "New.", true, "Elsewhere")));
      assertEquals(Map.of(0, StringUtils.isEmpty(heading) ? NotePassageRefusal.NO_HEADING : NotePassageRefusal.OTHER_HEADING),
                   changes.refusals(),
                   passage);
      assertEquals(content, changes.content(), passage);
      changes = NotePassageEditor.apply(content, List.of(new NotePassageChange(passage, "New.", true, null)));
      assertEquals(!StringUtils.isEmpty(heading), changes.refusals().containsValue(NotePassageRefusal.OTHER_HEADING), passage);
    });
  }

  /**
   * The marks of Markdown don't count in a heading, those the note shows
   * included.
   */
  @Test
  void theMarksOfAHeadingDoNotCount() {
    for (String shown : List.of("5 * 3 boxes", "**5** 3 boxes")) {
      for (String given : List.of("5 * 3 boxes", "## **5** 3 boxes", "5 3 boxes")) {
        String content = "<h2>" + shown + "</h2><p>One.</p>";
        NotePassageChanges changes = NotePassageEditor.apply(content, List.of(new NotePassageChange("One.", "1.", false, given)));
        assertTrue(changes.refusals().isEmpty(), shown + " / " + given);
      }
    }
  }

  /**
   * Two headings of the same text count as one: a passage of the second section
   * is changed there, and one both sections hold is refused as ever.
   */
  @Test
  void twoHeadingsOfTheSameTextCountAsOne() {
    String content = "<h2>Notes</h2><p>One.</p><p>Same.</p><h2>Notes</h2><p>Two.</p><p>Same.</p>";
    assertEquals("<h2>Notes</h2><p>One.</p><p>Same.</p><h2>Notes</h2><p>2.</p><p>Same.</p>",
                 NotePassageEditor.apply(content, List.of(new NotePassageChange("Two.", "2.", false, "Notes"))).content());
    assertEquals(Map.of(0, NotePassageRefusal.FOUND_SEVERAL_TIMES),
                 NotePassageEditor.apply(content, List.of(new NotePassageChange("Same.", "New.", false, "Notes"))).refusals());
  }

  @Test
  void onlyTheWordsThatDifferAreRewritten() {
    assertChanged("<p>The launch is planned for <strong>17 January</strong>, not before.</p>",
                  "<p>The launch is planned for <strong>10 January</strong>, not before.</p>",
                  "The launch is planned for 10 January, not before.",
                  "The launch is planned for 17 January, not before.");
  }

  @Test
  void thePassageMayBeQuotedWithItsTagsAndItsBlock() {
    assertChanged("<p>The launch is planned for <strong>17 January</strong>, not before.</p>",
                  "<p>The launch is planned for <strong>10 January</strong>, not before.</p>",
                  "<p>planned for <strong>10 January</strong></p>",
                  "<p>planned for <strong>17 January</strong></p>");
  }

  @Test
  void charactersStoredAsReferencesAreFoundAndTheOthersStay() {
    assertChanged("<p>L&#39;&eacute;quipe se r&eacute;unit chaque mardi &agrave; 10 h.</p>",
                  "<p>L&#39;&eacute;quipe se r&eacute;unit chaque lundi &agrave; 10 h.</p>",
                  "L&#39;équipe se réunit chaque lundi à 10 h.",
                  "L'équipe se réunit chaque mardi à 10 h.");
  }

  @Test
  void nonBreakingSpacesReadAsSpacesAndStay() {
    assertChanged("<p>Prix&nbsp;: 45&nbsp;500&nbsp;euros.</p>",
                  "<p>Prix&nbsp;: 42&nbsp;500&nbsp;euros.</p>",
                  "Prix : 42 500 euros.",
                  "Prix : 45 500 euros.");
  }

  @Test
  void aLoneAngleBracketOrAmpersandIsEscaped() {
    assertChanged("<p>The rule is a &lt; b &amp; c.</p>", "<p>The rule is simple.</p>", "is simple.", "is a < b & c.");
  }

  @Test
  void formattingAddedOnNewWordsIsWritten() {
    assertChanged("<p>The review is in <strong>March</strong>.</p>",
                  "<p>The review is late.</p>",
                  "The review is late.",
                  "The review is in <strong>March</strong>.");
  }

  @Test
  void aBoldPassageReplacedWholeStaysBold() {
    assertChanged("<p>Now: <strong>done</strong>!</p>", "<p>Now: <strong>late</strong>!</p>", "late", "done");
  }

  @Test
  void anElementLeftWithNoWordGoes() {
    assertChanged("<p>The step is next.</p>",
                  "<p>The <em>big</em> step is next.</p>",
                  "The big step is next.",
                  "The step is next.");
  }

  @Test
  void anEmptyAnchorTheNoteHeldStays() {
    assertChanged("<p><a id=\"top\"></a>New title</p>", "<p><a id=\"top\"></a>Old title</p>", "Old title", "New title");
  }

  @Test
  void aPassageWithAnImageBetweenItsWordsIsRefusedAndEachSideCanBeChanged() {
    String image = "<img src=\"/a.png\" />";
    String stored = "<p>Click " + image + " to save.</p>";
    String quoted = "Click " + image + " to save.";
    assertRefused(NotePassageRefusal.IMAGE_WITHIN, stored, quoted, "Press " + image + " and wait.");
    assertRefused(NotePassageRefusal.IMAGE_WITHIN, stored, quoted, "Press and wait.");
    assertRefused(NotePassageRefusal.IMAGE_WITHIN, stored, "Click to save.", "Press and wait.");
    assertRefused(NotePassageRefusal.IMAGE_WITHIN, "<p>One two.</p>", "One " + image + " two.", "One " + image + " three.");
    assertTrue(NotePassageRefusal.IMAGE_WITHIN.getReason().contains("only the words on one side of the image"));
    NotePassageChanges changes = NotePassageEditor.apply(stored,
                                                         List.of(new NotePassageChange("Click", "Press", false),
                                                                 new NotePassageChange("to save.", "and wait.", false)));
    assertEquals(Map.of(), changes.refusals());
    assertEquals("<p>Press " + image + " and wait.</p>", changes.content());
  }

  @Test
  void newWordsNeverGoBeforeAnImageOrALineBreakThatComesBeforeThem() {
    assertChanged("<p><img src=\"/a.png\" /> Note: do not restart.</p>",
                  "<p><img src=\"/a.png\" /> <strong>Warning:</strong> do not restart.</p>",
                  "<strong>Warning:</strong> do not restart.",
                  "Note: do not restart.");
    assertChanged("<p><b>Contact: </b><br>Call <a href=\"/1\">Ann</a> or Bob</p>",
                  "<p><b>Contact: </b><br><a href=\"/1\">Ann</a> or Bob</p>",
                  "<b>Contact:</b><br><a href=\"/1\">Ann</a> or Bob",
                  "<b>Contact:</b><br>Call <a href=\"/1\">Ann</a> or Bob");
    assertChanged("<p><br>New text</p>", "<p><br><b>Old</b> text</p>", "<b>Old</b> text", "New text");
  }

  @Test
  void aLinkKeepsItsPlaceWhenItsWordsStay() {
    assertChanged(LINK.replace("first", "today"), LINK, "Read the full plan first.", "Read the full plan today.");
  }

  @Test
  void aLinkQuotedTakesItsNewWords() {
    assertChanged(LINK.replace("full plan", "complete plan"),
                  LINK,
                  "the <a href=\"https://example.org/plan?year&#61;2027&amp;view&#61;full\" rel=\"nofollow\">full plan</a> first",
                  "the <a href=\"https://example.org/plan?year&#61;2027&amp;view&#61;full\" rel=\"nofollow\">complete plan</a> first");
  }

  @Test
  void aLinkThatWouldChangeItsWordsUnsaidIsRefused() {
    assertRefused(NotePassageRefusal.LINK_MOVED, LINK, "Read the full plan first.", "Read the short summary first.");
  }

  @Test
  void aLinkRemovedIsRefused() {
    assertRefused(NotePassageRefusal.LINK_MOVED,
                  LINK,
                  "Read the <a href=\"https://example.org/plan?year=2027&amp;view=full\">full plan</a> first.",
                  "Read the full plan today.");
  }

  @Test
  void aPassageOfTwoBlocksIsRefused() {
    String stored = "<p>One two.</p>\n<p>Three four.</p>";
    assertRefused(NotePassageRefusal.SEVERAL_BLOCKS, stored, "<p>One two.</p><p>Three four.</p>", "Five.");
    assertRefused(NotePassageRefusal.SEVERAL_BLOCKS, stored, "One two.", "<p>Five.</p><p>Six.</p>");
    assertRefused(NotePassageRefusal.NOT_FOUND, stored, "One two. Three four.", "Five.");
  }

  @Test
  void aPassageNotFoundOnceIsRefused() {
    String stored = "<table><tr><td>10 January</td><td>10 January</td><td>110 March</td></tr></table>";
    assertRefused(NotePassageRefusal.FOUND_SEVERAL_TIMES, stored, "10 January", "17 January");
    assertRefused(NotePassageRefusal.NOT_FOUND, stored, "12 January", "17 January");
    assertRefused(NotePassageRefusal.NOT_FOUND, stored, "10 March", "17 March");
  }

  @Test
  void aChangeThatSaysNothingNewIsRefused() {
    String stored = "<p>One <b>two</b>.</p>";
    assertRefused(NotePassageRefusal.NO_CHANGE, stored, "One two.", "One two.");
    assertRefused(NotePassageRefusal.EMPTY, stored, "One two.", "<p>&nbsp;</p>");
    assertRefused(NotePassageRefusal.EMPTY, stored, " ", "One");
  }

  @Test
  void anImageOrAScriptIsNeverAdded() {
    String stored = "<p>One two.</p>";
    assertRefused(NotePassageRefusal.UNSUPPORTED_MARKUP, stored, "One two.", "One <img src=\"/b.png\"> three.");
    assertRefused(NotePassageRefusal.SEVERAL_BLOCKS, stored, "One two.", "One <script>x</script> three.");
    assertChanged("<p>Three.</p>", stored, "One two.", "<script>x</script>Three.");
    assertEquals(Map.of(0, NotePassageRefusal.UNSUPPORTED_MARKUP),
                 NotePassageEditor.apply(stored, List.of(new NotePassageChange("One two.", "<img src=\"/b.png\"> three", true)))
                                  .refusals());
  }

  @Test
  void aParagraphIsAddedAfterTheBlockOfThePassage() {
    assertAdded("<h2>Plan</h2>\n<p>New <em>line</em>.</p><p>One.</p>", "<h2>Plan</h2><p>One.</p>", "Plan", "<p>New <em>line</em>.</p>");
    assertAdded("<ul><li>One<ul><li>In</li></ul></li>\n<li>Two</li></ul>", "<ul><li>One<ul><li>In</li></ul></li></ul>", "One", "Two");
  }

  @Test
  void noParagraphIsAddedAfterACellOrCode() {
    for (String stored : List.of("<table><tr><td>One</td></tr></table>", "<pre><code>One</code></pre>", "One")) {
      assertEquals(Map.of(0, NotePassageRefusal.NO_PLACE_FOR_PARAGRAPH),
                   NotePassageEditor.apply(stored, List.of(new NotePassageChange("One", "Two", true))).refusals());
    }
  }

  @Test
  void theChangesAreMadeTogetherAndARefusedOneAlone() {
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
  void changesThatTouchAreNotMadeTogether() {
    for (boolean reversed : List.of(true, false)) {
      List<NotePassageChange> changes = List.of(new NotePassageChange(", world", "; world", false),
                                                new NotePassageChange("Hello", "Hello dear", false));
      NotePassageChanges result = NotePassageEditor.apply("<p>Hello, world</p>", reversed ? changes.reversed() : changes);
      assertEquals(reversed ? "<p>Hello dear, world</p>" : "<p>Hello; world</p>", result.content());
      assertEquals(Map.of(1, NotePassageRefusal.OVERLAP), result.refusals());
    }
  }

  @Test
  void aParagraphAddedWhereAChangedTextStartsComesBeforeIt() {
    List<NotePassageChange> changes = List.of(new NotePassageChange("Two.", "Three.", false),
                                              new NotePassageChange("One.", "New.", true));
    for (List<NotePassageChange> ordered : List.of(changes, changes.reversed())) {
      NotePassageChanges result = NotePassageEditor.apply("<ul><li><p>One.</p>Two.</li></ul>", ordered);
      assertEquals("<ul><li><p>One.</p>\n<p>New.</p>Three.</li></ul>", result.content());
      assertEquals(Map.of(), result.refusals());
    }
  }

  @Test
  void newWordsAreBoldOnlyWhereTheNewTextSaysSo() {
    String march = "<p>The review is in <strong>March</strong>.</p>";
    String quoted = "The review is in <strong>March</strong>.";
    assertChanged("<p>The review is postponed again.</p>", march, quoted, "The review is postponed again.");
    assertChanged("<p>The review is postponed again.</p>", march, "The review is in March.", "The review is postponed again.");
    assertChanged("<p>The review is in <strong>early March</strong>.</p>",
                  march,
                  quoted,
                  "The review is in <strong>early March</strong>.");
    assertChanged("<p>The review is in <strong>March</strong> at noon.</p>",
                  march,
                  quoted,
                  "The review is in <strong>March</strong> at noon.");
    assertChanged("<p>The review is in <strong>March</strong> at noon.</p>",
                  march,
                  "The review is in March.",
                  "The review is in March at noon.");
    assertChanged("<p>Done</p>", "<p><strong>Warning</strong> text</p>", "<strong>Warning</strong> text", "Done");
  }

  @Test
  void boldIsAddedMovedOrRemovedAsTheNewTextSays() {
    String stored = "<p>The <strong>budget</strong> is 30 euros.</p>";
    String quoted = "The <strong>budget</strong> is 30 euros.";
    assertChanged("<p>The <strong>budget</strong> is <strong>40</strong> euros.</p>",
                  stored,
                  quoted,
                  "The <strong>budget</strong> is <strong>40</strong> euros.");
    assertChanged("<p>The budget is <strong>final</strong>.</p>", stored, quoted, "The budget is <strong>final</strong>.");
    assertChanged("<p>The budget is 30 euros.</p>", stored, quoted, "The budget is 30 euros.");
    assertChanged("<p><em>One</em> <b>two</b>.</p>", "<p>One <b>two</b>.</p>", "One two.", "<em>One</em> two.");
  }

  @Test
  void aPartOfABoldTextIsMadePlainOnlyAtItsEdge() {
    assertChanged("<p>17 March<strong> 2027</strong></p>",
                  "<p><strong>10 January 2027</strong></p>",
                  "<strong>10 January</strong>",
                  "17 March");
    assertRefused(NotePassageRefusal.FORMATTING,
                  "<p><strong>On 10 January 2027</strong></p>",
                  "<strong>10 January</strong>",
                  "17 March");
  }

  @Test
  void aStyleTheQuoteDoesNotShowIsKept() {
    assertChanged("<p>Now: <span style=\"color:#e74c3c;\"><strong>very late</strong></span>!</p>",
                  "<p>Now: <span style=\"color:#e74c3c;\"><strong>done</strong></span>!</p>",
                  "Now: <strong>done</strong>!",
                  "Now: <strong>very late</strong>!");
  }

  @Test
  void aSentenceGoesOnAfterItsLink() {
    String stored = "<p>See <a href=\"/n/1\">the note</a>.</p>";
    String expected = "<p>See <a href=\"/n/1\">the note</a> and the plan.</p>";
    assertChanged(expected, stored, "See the note.", "See the note and the plan.");
    assertChanged(expected, stored, "See <a href=\"/n/1\">the note</a>.", "See <a href=\"/n/1\">the note</a> and the plan.");
  }

  @Test
  void newWordsNeverGoAfterTheImageThatFollowsThePassage() {
    assertChanged("<p>One <b>two</b> now<img src=\"/a.png\"></p>",
                  "<p>One <b>two</b><img src=\"/a.png\"></p>",
                  "One <b>two</b>",
                  "One <b>two</b> now");
  }

  @Test
  void twoPassagesThatOnlyAnImagePartsAreBothChanged() {
    List<NotePassageChange> changes = List.of(new NotePassageChange("Click", "Press here", false),
                                              new NotePassageChange(", then save.", "; then wait.", false));
    for (List<NotePassageChange> ordered : List.of(changes, changes.reversed())) {
      NotePassageChanges result = NotePassageEditor.apply("<p>Click<img src=\"/a.png\">, then save.</p>", ordered);
      assertEquals(Map.of(), result.refusals());
      assertEquals("<p>Press here<img src=\"/a.png\">; then wait.</p>", result.content());
    }
  }

  @Test
  void aLineBreakIsNotAddedNorRemovedBesideThePassage() {
    assertRefused(NotePassageRefusal.FORMATTING, "<p>Address: Paris</p>", "Address:", "New address:<br>");
    assertRefused(NotePassageRefusal.FORMATTING, "<p>Address:<br>Paris</p>", "Address:<br>", "New address:");
    assertRefused(NotePassageRefusal.FORMATTING,
                  "<p><img src=\"/a.png\"> Old</p>",
                  "<img src=\"/a.png\"> Old",
                  "<img src=\"/a.png\"><br>New");
    assertChanged("<p>New address:<br>Paris</p>", "<p>Address:<br>Paris</p>", "Address:<br>", "New address:<br>");
  }

  @Test
  void anAnchorAmongTheReplacedWordsOrALinkedImageBesideThemStays() {
    assertChanged("<p>Title<a id=\"top\"></a></p>", "<p>Old <a id=\"top\"></a>big page</p>", "Old big page", "Title");
    assertChanged("<p><a href=\"/x\"><img src=\"/a.png\" /></a> Brand</p>",
                  "<p><a href=\"/x\"><img src=\"/a.png\" /></a> old logo</p>",
                  "old logo",
                  "Brand");
  }

  @Test
  void anImageQuotedBesideTheWordsIsNeitherDroppedAddedNorLinkedElsewhere() {
    String image = "<img src=\"/a.png\" />";
    String stored = "<p>" + image + " to save.</p>";
    assertRefused(NotePassageRefusal.UNSUPPORTED_MARKUP, stored, image + " to save.", "and wait.");
    assertRefused(NotePassageRefusal.UNSUPPORTED_MARKUP, stored, "to save.", image + " and wait.");
    assertRefused(NotePassageRefusal.UNSUPPORTED_MARKUP, stored, image + " to save.", image + image + " and wait.");
    assertRefused(NotePassageRefusal.UNSUPPORTED_MARKUP,
                  "<p><a href=\"/1\">" + image + "</a> here.</p>",
                  "<a href=\"/1\">" + image + "</a> here.",
                  "<a href=\"/2\">" + image + "</a> there.");
  }

  @Test
  void anImageDoesNotGoFromOneEndToTheOther() {
    String image = "<img src=\"/a.png\" />";
    String stored = "<p>" + image + " Old logo</p>";
    assertRefused(NotePassageRefusal.UNSUPPORTED_MARKUP, stored, image + " Old logo", "New logo " + image);
    assertChanged("<p>" + image + " New logo</p>", stored, image + " Old logo", image + " New logo");
  }

  @Test
  void wordsAreAddedOnTheirSideOfAnImage() {
    String image = "<img src=\"/a.png\" />";
    String stored = "<p>Click " + image + " now.</p>";
    assertChanged("<p>Click " + image + " right now.</p>", stored, image + " now.", image + " right now.");
    assertChanged("<p>Click " + image + " right now.</p>", stored, "now.", "right now.");
    assertChanged("<p>Click here " + image + " now.</p>", stored, "Click", "Click here");
  }

  @Test
  void wordsThatCouldGoOnEitherSideOfAHiddenLineBreakAreRefused() {
    String stored = "<p>12 Main St<br>Paris France</p>";
    assertRefused(NotePassageRefusal.FORMATTING, stored, "12 Main St Paris France", "12 Main Road North London France");
    assertRefused(NotePassageRefusal.FORMATTING, stored, "12 Main St Paris France", "12 Main St North Paris France");
    assertChanged("<p>12 Main Road<br>North London France</p>",
                  stored,
                  "12 Main St<br>Paris France",
                  "12 Main Road<br>North London France");
  }

  @Test
  void aLinkWhoseAddressTheSanitizerRewritesIsRecognized() throws Exception {
    String link = "<a href=\"https://example.org/Page_(x)?a=1&amp;b=%C3%A9+c\">the page</a>";
    String quoted = HTMLSanitizer.sanitize("See " + link + " first.");
    assertChanged("<p>See " + link + " today.</p>", "<p>See " + link + " first.</p>", quoted, quoted.replace("first", "today"));
  }

  @Test
  void boldQuotedOnFewerWordsThanTheNoteHasIsRefused() {
    assertRefused(NotePassageRefusal.FORMATTING,
                  "<p><strong>10 January</strong></p>",
                  "<strong>10</strong> January",
                  "10 February");
  }

  @Test
  void aLinkThatIsNotTheOneQuotedIsRefused() {
    assertRefused(NotePassageRefusal.LINK_MOVED,
                  "<p>See <a href=\"/n/2\">the note</a>.</p>",
                  "See <a href=\"/n/1\">the note</a>.",
                  "See <a href=\"/n/1\">the report</a>.");
  }

  @Test
  void aLinkIsNeverWrittenInAnother() {
    String stored = "<p>See <a href=\"/n/1\">the note</a>.</p>";
    assertRefused(NotePassageRefusal.LINK_MOVED, stored, "the note", "<a href=\"/n/2\">the report</a>");
    assertChanged("<p>See <a href=\"/n/2\">the report</a>.</p>",
                  stored,
                  "<a href=\"/n/1\">the note</a>",
                  "<a href=\"/n/2\">the report</a>");
  }

  @Test
  void boldThatHoldsTheSpaceAfterItsWordsIsRemoved() {
    assertChanged("<p>10 January is fixed.</p>",
                  "<p><strong>10 January </strong>is fixed.</p>",
                  "<strong>10 January</strong> is fixed.",
                  "10 January is fixed.");
  }

  @Test
  void formattingTheNoteDoesNotHaveIsNotSaidToBeThere() {
    String stored = "<p>10 January</p>";
    assertRefused(NotePassageRefusal.FORMATTING, stored, "<strong>10</strong> January", "<strong>10</strong> February");
    assertRefused(NotePassageRefusal.NO_CHANGE, stored, "<strong>10</strong> January", "10 January");
  }

  @Test
  void wordsOnBothSidesOfALineBreakAreChanged() {
    String stored = "<p>12 Main St<br>Paris France</p>";
    String expected = "<p>12 Main Rd<br>London France</p>";
    assertChanged(expected, stored, "12 Main St Paris France", "12 Main Rd London France");
    assertChanged(expected, stored, "12 Main St<br>Paris France", "12 Main Rd<br>London France");
  }

  @Test
  void anOlderTagIsRepeated() {
    assertChanged("<p>It is <font color=\"#f00\">early</font> now.</p>",
                  "<p>It is <font color=\"#f00\">late</font> now.</p>",
                  "It is <font color=\"#f00\">late</font> now.",
                  "It is <font color=\"#f00\">early</font> now.");
  }

  @Test
  void aLineGoesOnAfterItsLastLink() {
    String stored = "<ul><li>See <a href=\"/n/1\">the note</a></li></ul>";
    String expected = "<ul><li>See <a href=\"/n/1\">the note</a> and the plan</li></ul>";
    assertChanged(expected, stored, "See the note", "See the note and the plan");
    assertChanged("<ul><li>See <a href=\"/n/1\">the note of May</a></li></ul>", stored, "the note", "the note of May");
  }

  @Test
  void wordsAreAddedBeforeThePassage() {
    assertChanged("<p>Now the <b>plan</b>.</p>", "<p>the <b>plan</b>.</p>", "the plan.", "Now the plan.");
  }

  @Test
  void aLineBreakIsAddedKeptOrRefusedButNeverLost() {
    assertChanged("<p>One.<br />Two was here.</p>", "<p>One. Two is here.</p>", "One. Two is here.", "One.<br>Two was here.");
    assertChanged("<p>One.<br />Two.</p>", "<p>One. Two.</p>", "One. Two.", "One.<br>Two.");
    assertChanged("<p>One.<br>Three.</p>", "<p>One.<br>Two.</p>", "One. Two.", "One. Three.");
    assertChanged("<p>Four.</p>", "<p>One.<br>Two.</p>", "One.<br>Two.", "Four.");
    assertRefused(NotePassageRefusal.FORMATTING, "<p>One.<br>Two.</p>", "One. Two.", "Four.");
  }

  @Test
  void noParagraphIsAddedFarFromItsPassage() {
    String stored = "<div>Intro.<p>A</p><p>B</p></div>";
    assertEquals(Map.of(0, NotePassageRefusal.NO_PLACE_FOR_PARAGRAPH),
                 NotePassageEditor.apply(stored, List.of(new NotePassageChange("Intro.", "New.", true))).refusals());
    assertAdded("<div>Intro.<p>A</p><p>B</p>\n<p>New.</p></div>", stored, "B", "New.");
  }

  @Test
  void aTitleIsNotAddedAsAParagraphNorAParagraphMadeATitle() {
    assertEquals(Map.of(0, NotePassageRefusal.UNSUPPORTED_MARKUP),
                 NotePassageEditor.apply("<p>One.</p>", List.of(new NotePassageChange("One.", "<h2>Two</h2>", true))).refusals());
    assertRefused(NotePassageRefusal.UNSUPPORTED_MARKUP, "<p>One.</p>", "One.", "<h2>Two</h2>");
    assertChanged("<h2>Two</h2>", "<h2>One</h2>", "One", "<h2>Two</h2>");
  }

  @Test
  void everyKindOfSpaceReadsAsASpace() {
    assertChanged("<p>43&#8239;500 euros</p>", "<p>42&#8239;500 euros</p>", "42 500 euros", "43 500 euros");
  }

  @Test
  void whatTheReaderDoesNotSeeIsNeverFound() {
    assertRefused(NotePassageRefusal.NOT_FOUND,
                  "<p>See <content-link style=\"display: none;\">/notes:12</content-link></p>",
                  "notes",
                  "news");
    assertRefused(NotePassageRefusal.NOT_FOUND, "<style>p { color:red }</style><p>One</p>", "red", "blue");
    assertRefused(NotePassageRefusal.NOT_FOUND, "<p>One</p><!-- secret", "secret", "blue");
  }

  @Test
  void aPartOfAMentionIsNotFound() {
    String stored = "<p>Ask @john.doe.</p>";
    assertRefused(NotePassageRefusal.NOT_FOUND, stored, "@john", "@mary");
    assertRefused(NotePassageRefusal.NOT_FOUND, stored, "doe", "smith");
    assertChanged("<p>Ask @mary.</p>", stored, "Ask @john.doe.", "Ask @mary.");
    assertChanged("<p>@mary: send it.</p>", "<p>@john: send it.</p>", "@john", "@mary");
  }

  /**
   * A very long name written after « @ » is read without filling the stack.
   * Mutant: the repetition not possessive.
   */
  @Test
  void aVeryLongMentionIsRead() {
    String mention = "@john" + ".doe".repeat(20_000);
    assertRefused(NotePassageRefusal.NOT_FOUND, "<p>Ask " + mention + "</p>", "@john", "@mary");
  }

  @Test
  void upperCaseTagsCommentsEmojiAndCodeAreRead() {
    assertChanged("<P>A <B>new</B><!-- x --> day \uD83D\uDE80</P>",
                  "<P>A <B>good</B><!-- x --> day \uD83D\uDE00</P>",
                  "good day \uD83D\uDE00",
                  "new day \uD83D\uDE80");
    assertChanged("<pre><code>a = 2;\nb = 1;</code></pre>", "<pre><code>a = 1;\nb = 1;</code></pre>", "a = 1;", "a = 2;");
  }

  @Test
  void crossedTagsAreWrittenClosed() {
    assertChanged("<p>One <b>x<i>y</i></b><i>z</i></p>", "<p>One two</p>", "One two", "One <b>x<i>y</b>z</i>");
  }

  @Test
  void aVeryLongPassageIsReplacedInOnePart() {
    String oldWords = "a b ".repeat(1500).trim();
    String newWords = "c d ".repeat(1500).trim();
    assertChanged("<p>One " + newWords + " end</p>",
                  "<p>One " + oldWords + " end</p>",
                  "One " + oldWords + " end",
                  "One " + newWords + " end");
  }

  @Test
  void aHeavyNoteIsReadInAReasonableTime() {
    String image = "<img src=\"data:image/png;base64," + "A".repeat(5_000_000) + "\" />";
    String crowded = "<span " + "data-a=\"1\" ".repeat(20_000) + ">x</span>";
    String blocks = "<p>Some <b>text</b></p>".repeat(3_000);
    String unclosed = "a <b ".repeat(20_000);
    String start = "<p>" + image + " ";
    String end = "</p>" + blocks + "<p>" + crowded + "</p><p>" + unclosed + "</p>";
    assertTimeoutPreemptively(Duration.ofSeconds(20),
                              () -> assertChanged(start + "Done." + end, start + "Late." + end, "Late.", "Done."));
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
