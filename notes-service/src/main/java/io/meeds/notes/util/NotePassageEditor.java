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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;

import io.meeds.notes.constant.NotePassageRefusal;
import io.meeds.notes.model.NoteHtmlElement;
import io.meeds.notes.model.NoteHtmlTag;
import io.meeds.notes.model.NotePassageChange;
import io.meeds.notes.model.NotePassageChanges;
import io.meeds.notes.model.NoteSourceEdit;

/**
 * Changes passages of a note's stored HTML (EXO-98465). A passage is found by
 * its visible words, exactly once, within one block. Only the words that differ
 * are rewritten: the others keep their formatting, links and images as stored.
 * Every place is found on the one content given, then all the changes are made
 * together. A change that can't be made surely is refused, alone.
 * <p>
 * The new texts are written as they come, but for the tags no change may add:
 * their mentions are converted, and their HTML sanitized, by the caller.
 */
public final class NotePassageEditor {

  /** The tags a new text may add around the words it changes. */
  private static final Set<String> ADDED_NAMES     = Set.of("a", "b", "big", "cite", "code", "del", "em", "font", "i", "ins",
                                                            "mark", "s", "samp", "small", "span", "strike", "strong", "sub",
                                                            "sup", "tt", "u");

  /** The blocks a new paragraph may come in. */
  private static final Set<String> PARAGRAPH_NAMES = Set.of("li", "p");

  /** The marks of a heading written in Markdown, which a model may add or drop. */
  private static final Pattern     HEADING_MARKS   = Pattern.compile("(?:^#{1,6} )|[*`]");

  private static final String      IMAGE           = "img";

  private static final String      ITEM            = "li";

  /** The blocks a paragraph can be added after. */
  private static final Set<String> FOLLOWED_NAMES  = Set.of("blockquote", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "p");

  /**
   * Holds static methods only.
   */
  private NotePassageEditor() {
  }

  /**
   * Makes the changes of a note's content that can be made. A passage found
   * under another heading than the one it was read under is refused; two
   * headings of the same text can't be told apart, and count as one.
   *
   * @param content the content as stored
   * @param changes the changes, in the order they were proposed
   * @return the new content, and why each other change is not made
   */
  public static NotePassageChanges apply(String content, List<NotePassageChange> changes) {
    NoteHtmlText stored = new NoteHtmlText(content);
    Map<Integer, NotePassageRefusal> refusals = new LinkedHashMap<>();
    List<NoteSourceEdit> paragraphs = new ArrayList<>();
    List<NoteSourceEdit> replacements = new ArrayList<>();
    List<int[]> taken = new ArrayList<>();
    Map<Integer, String> headings = new HashMap<>();
    for (int i = 0; i < changes.size(); i++) {
      NotePassageChange change = changes.get(i);
      NoteHtmlText passage = new NoteHtmlText(change.passage());
      NoteHtmlText newText = new NoteHtmlText(change.newText());
      List<Integer> places = stored.find(passage.getWords());
      NotePassageRefusal refusal = checkTexts(passage, newText, places);
      if (refusal == null) {
        int from = places.get(0);
        int to = from + passage.getWords().length();
        String heading = stored.getHeadingAbove(from);
        if (!heading.isEmpty()) {
          headings.put(i, heading);
        }
        if (!withoutMarks(heading).equals(withoutMarks(new NoteHtmlText(change.heading()).toLine()))) {
          // read elsewhere: the same words may not say the same thing here
          refusal = heading.isEmpty() ? NotePassageRefusal.NO_HEADING : NotePassageRefusal.OTHER_HEADING;
        } else if (change.newParagraph()) {
          // its passage isn't changed: it may be another change's
          refusal = addParagraph(stored, from, to, newText, paragraphs);
        } else if (taken.stream().anyMatch(range -> isTouching(stored, range, from, to))) {
          refusal = NotePassageRefusal.OVERLAP;
        } else {
          refusal = replace(stored, from, to, passage, newText, replacements);
          if (refusal == null) {
            taken.add(new int[] { from, to });
          }
        }
      }
      if (refusal != null) {
        refusals.put(i, refusal);
      }
    }
    // a paragraph added where a changed text starts comes before that text
    paragraphs.addAll(replacements);
    return new NotePassageChanges(paragraphs.isEmpty() ? content : write(stored.getHtml(), paragraphs), refusals, headings);
  }

  /**
   * Tells the words a change reads as once made: those of the passage it keeps
   * are shown with the formatting they keep.
   *
   * @param content the content as stored
   * @param change a change that can be made
   * @return what the note holds there now, then what it will hold, as HTML; for
   *         a new paragraph, the passage it follows, then that paragraph
   */
  public static List<String> preview(String content, NotePassageChange change) {
    NoteHtmlText stored = new NoteHtmlText(content);
    NoteHtmlText newText = new NoteHtmlText(change.newText());
    String words = new NoteHtmlText(change.passage()).getWords();
    int from = stored.find(words).getFirst();
    String before = stored.write(from, from + words.length(), element -> true);
    if (change.newParagraph()) {
      return List.of(before, newText.write(newText.getFirstWord(), newText.getLastWordEnd(), element -> true));
    }
    // what comes before the passage stays: the new words start where it did
    NoteHtmlText changed = new NoteHtmlText(apply(content, List.of(change)).content());
    return List.of(before, changed.write(from, from + newText.getWords().length(), element -> true));
  }

  /**
   * @param heading a heading's text on one line
   * @return it without what may be Markdown, to be compared
   */
  private static String withoutMarks(String heading) {
    return StringUtils.normalizeSpace(HEADING_MARKS.matcher(heading).replaceAll(""));
  }

  /**
   * @param stored the note
   * @param range where the passage of an earlier change starts and ends
   * @param from where another passage starts
   * @param to where it ends, exclusive
   * @return whether both share words, or touch with no image to keep their new
   *         words apart
   */
  private static boolean isTouching(NoteHtmlText stored, int[] range, int from, int to) {
    if (range[0] < to && from < range[1]) {
      return true;
    }
    return (range[0] == to || from == range[1])
           && stored.getMarks().stream().noneMatch(mark -> mark.textIndex() == Math.max(range[0], from));
  }

  /**
   * Makes edits of an HTML together.
   *
   * @param html the HTML
   * @param edits the edits, none within another; at one place, the insertions
   *          come first, in the order given
   * @return the new HTML
   */
  static String write(String html, List<NoteSourceEdit> edits) {
    List<NoteSourceEdit> ordered = new ArrayList<>(edits);
    ordered.sort(Comparator.comparingInt(NoteSourceEdit::start).thenComparing(edit -> edit.end() > edit.start()));
    StringBuilder changed = new StringBuilder();
    int place = 0;
    for (NoteSourceEdit edit : ordered) {
      // two characters written by one reference are deleted by one edit each
      if (edit.start() >= place) {
        changed.append(html, place, edit.start()).append(edit.replacement());
        place = edit.end();
      }
    }
    return changed.append(html, place, html.length()).toString();
  }

  /**
   * Checks what a change needs before its place is looked at.
   *
   * @param passage the passage
   * @param newText the new text
   * @param places where the note holds the passage
   * @return why it can't be made, null to go on
   */
  private static NotePassageRefusal checkTexts(NoteHtmlText passage, NoteHtmlText newText, List<Integer> places) {
    if (passage.getWords().isEmpty() || newText.getWords().isEmpty()) {
      return NotePassageRefusal.EMPTY;
    } else if (passage.getWords().indexOf(NoteHtmlText.BLOCK_END) >= 0
               || newText.getWords().indexOf(NoteHtmlText.BLOCK_END) >= 0) {
      return NotePassageRefusal.SEVERAL_BLOCKS;
    } else if (places.isEmpty()) {
      return NotePassageRefusal.NOT_FOUND;
    }
    return places.size() > 1 ? NotePassageRefusal.FOUND_SEVERAL_TIMES : null;
  }

  /**
   * Adds a paragraph after the block that holds a passage, an item after an
   * item.
   *
   * @param stored the note
   * @param from where the passage starts in its visible text
   * @param to where it ends, exclusive
   * @param newText the paragraph's text
   * @param edits where the edit is added
   * @return why it can't be added, null once it is
   */
  private static NotePassageRefusal addParagraph(NoteHtmlText stored,
                                                 int from,
                                                 int to,
                                                 NoteHtmlText newText,
                                                 List<NoteSourceEdit> edits) {
    NoteHtmlElement block = stored.getElements()
                                  .stream()
                                  .filter(element -> NoteHtmlText.isBlock(element.name()) && element.holds(from, to))
                                  .max(Comparator.comparingInt(element -> element.open().start()))
                                  .orElse(null);
    if (block == null || !FOLLOWED_NAMES.contains(block.name())
        || !ITEM.equals(block.name()) && isFollowedWithin(stored, to, block)) {
      return NotePassageRefusal.NO_PLACE_FOR_PARAGRAPH;
    } else if (newText.getTags()
                      .stream()
                      .anyMatch(tag -> !ADDED_NAMES.contains(tag.name()) && !PARAGRAPH_NAMES.contains(tag.name()))) {
      return NotePassageRefusal.UNSUPPORTED_MARKUP;
    }
    String name = ITEM.equals(block.name()) ? ITEM : "p";
    int end = block.close().end();
    String text = newText.write(newText.getFirstWord(), newText.getLastWordEnd(), element -> true);
    edits.add(new NoteSourceEdit(end, end, "\n<" + name + ">" + text + "</" + name + ">"));
    return null;
  }

  /**
   * @param stored the note
   * @param to where a passage ends in its visible text, exclusive
   * @param block the block that holds it
   * @return whether another block starts after it in the same one: what is
   *         added after the outer block would be far from the passage
   */
  private static boolean isFollowedWithin(NoteHtmlText stored, int to, NoteHtmlElement block) {
    return stored.getTags()
                 .stream()
                 .anyMatch(tag -> !tag.closing() && NoteHtmlText.isBlock(tag.name()) && tag.textIndex() > to
                                  && tag.start() < block.close().start());
  }

  /**
   * Replaces a passage by a new text.
   *
   * @param stored the note
   * @param from where the passage starts in its visible text
   * @param to where it ends, exclusive
   * @param passage the passage as quoted
   * @param newText the text that replaces it
   * @param edits where the edits are added
   * @return why it can't be replaced, null once it is
   */
  private static NotePassageRefusal replace(NoteHtmlText stored,
                                            int from,
                                            int to,
                                            NoteHtmlText passage,
                                            NoteHtmlText newText,
                                            List<NoteSourceEdit> edits) {
    // an image or a block the passage already holds is repeated, not added
    Set<String> known = Stream.concat(passage.getTags().stream(),
                                      stored.getTags().stream().filter(tag -> tag.textIndex() >= from && tag.textIndex() <= to))
                              .filter(tag -> IMAGE.equals(tag.name()) || NoteHtmlText.isBlock(tag.name()))
                              .map(NotePassageEditor::nameOf)
                              .collect(Collectors.toSet());
    if (newText.getTags()
               .stream()
               .anyMatch(tag -> !ADDED_NAMES.contains(tag.name()) && !"p".equals(tag.name()) && !known.contains(nameOf(tag)))) {
      return NotePassageRefusal.UNSUPPORTED_MARKUP;
    }
    NotePassageReplacement replacement = new NotePassageReplacement(stored, from, passage, newText);
    NotePassageRefusal refusal = replacement.prepare();
    if (refusal == null) {
      edits.addAll(replacement.getEdits());
    }
    return refusal;
  }

  /**
   * @param tag a tag
   * @return what tells it from another: which image it is, or the block's name
   */
  private static String nameOf(NoteHtmlTag tag) {
    return IMAGE.equals(tag.name()) ? NotePassageReplacement.describe(tag) : tag.name();
  }

}
