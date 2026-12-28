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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.parser.Parser;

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
  private static final Set<String> ADDED_NAMES      = Set.of("a", "b", "code", "del", "em", "i", "ins", "mark", "s", "small",
                                                             "span", "strong", "sub", "sup", "u");

  /** The tags a new text may repeat, whose content no change rewrites. */
  private static final Set<String> KEPT_NAMES       = Set.of("img");

  /** The blocks a paragraph can be added after. */
  private static final Set<String> FOLLOWED_NAMES   = Set.of("blockquote", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "p");

  /** The attributes the sanitizer adds or that say nothing of what a tag shows. */
  private static final Set<String> IGNORED_ATTRIBUTES = Set.of("class", "rel", "target");

  private static final Pattern     ATTRIBUTE        = Pattern.compile("([a-zA-Z][\\w:-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");

  /** A word, or one character that belongs to none. */
  private static final Pattern     WORD             = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+|[\\s\\S]");

  private static final Pattern     EMPTY_ELEMENT    =
                                                 Pattern.compile("<(a|b|code|del|em|i|ins|mark|s|small|span|strong|sub|sup|u)\\b[^>]*></\\1>",
                                                                 Pattern.CASE_INSENSITIVE);

  /** The most pairs of words compared one by one; past it, one range is replaced. */
  private static final long        MAX_COMPARED     = 4_000_000;

  private NotePassageEditor() {
  }

  /**
   * Makes the changes of a note's content that can be made.
   *
   * @param content the content as stored
   * @param changes the changes, in the order they were proposed
   * @return the new content, and why each other change is not made
   */
  public static NotePassageChanges apply(String content, List<NotePassageChange> changes) {
    NoteHtmlText stored = new NoteHtmlText(content);
    Map<Integer, NotePassageRefusal> refusals = new LinkedHashMap<>();
    List<NoteSourceEdit> edits = new ArrayList<>();
    List<int[]> taken = new ArrayList<>();
    for (int i = 0; i < changes.size(); i++) {
      NotePassageChange change = changes.get(i);
      NoteHtmlText passage = new NoteHtmlText(change.passage());
      List<Integer> places = stored.find(passage.getWords());
      List<NoteSourceEdit> changeEdits = new ArrayList<>();
      NotePassageRefusal refusal = checkTexts(passage, new NoteHtmlText(change.newText()), places);
      if (refusal == null) {
        int from = places.get(0);
        int to = from + passage.getWords().length();
        // the passage a paragraph is added after isn't changed: it may be another change's
        if (!change.newParagraph() && taken.stream().anyMatch(range -> range[0] < to && from < range[1])) {
          refusal = NotePassageRefusal.OVERLAP;
        } else if (change.newParagraph()) {
          refusal = addParagraph(stored, from, to, new NoteHtmlText(change.newText()), changeEdits);
        } else {
          refusal = replace(stored, from, to, passage, new NoteHtmlText(change.newText()), changeEdits);
          if (refusal == null) {
            taken.add(new int[] { from, to });
          }
        }
      }
      if (refusal == null) {
        edits.addAll(changeEdits);
      } else {
        refusals.put(i, refusal);
      }
    }
    return new NotePassageChanges(edits.isEmpty() ? content : write(stored.getHtml(), edits), refusals);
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
    } else if (passage.getWords().indexOf(NoteHtmlText.BLOCK_END) >= 0 || newText.getWords().indexOf(NoteHtmlText.BLOCK_END) >= 0) {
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
    if (block == null || !FOLLOWED_NAMES.contains(block.name())) {
      return NotePassageRefusal.NO_PLACE_FOR_PARAGRAPH;
    } else if (hasTagOtherThan(newText, ADDED_NAMES, tag -> false)) {
      return NotePassageRefusal.UNSUPPORTED_MARKUP;
    }
    String name = "li".equals(block.name()) ? "li" : "p";
    int end = block.close().end();
    String text = writeText(newText, newText.getFirstWord(), newText.getLastWordEnd(), element -> true);
    edits.add(new NoteSourceEdit(end, end, "\n<" + name + ">" + text + "</" + name + ">"));
    return null;
  }

  /**
   * Replaces the words of a passage that differ from the new text's.
   *
   * @param stored the note
   * @param from where the passage starts in its visible text
   * @param to where it ends, exclusive
   * @param passage the passage as proposed
   * @param newText the text that replaces it
   * @param edits where the edits are added
   * @return why it can't be replaced, null once it is
   */
  private static NotePassageRefusal replace(NoteHtmlText stored, // NOSONAR the place and the texts, each one its own
                                            int from,
                                            int to,
                                            NoteHtmlText passage,
                                            NoteHtmlText newText,
                                            List<NoteSourceEdit> edits) {
    // what the passage already holds, as proposed or as stored: the new text
    // repeats it, it doesn't add it
    Set<String> known = passage.getTags().stream().map(NotePassageEditor::describe).collect(Collectors.toCollection(HashSet::new));
    stored.getTags()
          .stream()
          .filter(tag -> tag.textIndex() >= from && tag.textIndex() <= to)
          .map(NotePassageEditor::describe)
          .forEach(known::add);
    if (hasTagOtherThan(newText, ADDED_NAMES, tag -> KEPT_NAMES.contains(tag.name()) && known.contains(describe(tag)))) {
      return NotePassageRefusal.UNSUPPORTED_MARKUP;
    }
    int newFrom = newText.getFirstWord();
    List<int[]> differences = compare(stored.getText().substring(from, to), newText.getWords());
    List<NoteHtmlElement> added = newText.getElements()
                                         .stream()
                                         .filter(element -> !NoteHtmlText.isBlock(element.name())
                                                            && element.open().textIndex() < element.close().textIndex()
                                                            && !known.contains(describe(element.open())))
                                         .toList();
    if (added.stream()
             .anyMatch(element -> differences.stream().noneMatch(range -> element.isWithin(newFrom + range[2], newFrom + range[3])))) {
      return NotePassageRefusal.FORMATTING;
    } else if (differences.isEmpty()) {
      return NotePassageRefusal.NO_CHANGE;
    }
    List<NoteSourceEdit> changeEdits = new ArrayList<>();
    for (int[] range : differences) {
      String text = writeText(newText, newFrom + range[2], newFrom + range[3], added::contains);
      changeEdits.add(replaceText(stored, from, from + range[0], from + range[1], text));
    }
    NoteHtmlText changed = new NoteHtmlText(write(stored.getHtml(), changeEdits));
    if (isLinkMoved(stored, from, to, passage, newText, changed)) {
      return NotePassageRefusal.LINK_MOVED;
    }
    edits.addAll(changeEdits);
    return null;
  }

  /**
   * Replaces a part of the visible text. The tags within it stay when they
   * open or close beyond it, or show something of their own (an image); the
   * elements it holds whole go with their words.
   *
   * @param stored the note
   * @param passageFrom where the passage starts in the visible text
   * @param from where the replaced part starts
   * @param to where it ends, exclusive; the start for an insertion
   * @param text the HTML that takes its place
   * @return the edit
   */
  private static NoteSourceEdit replaceText(NoteHtmlText stored, int passageFrom, int from, int to, String text) {
    if (from == to) {
      int place = from > passageFrom ? stored.getEnd(from - 1) : stored.getStart(from);
      return new NoteSourceEdit(place, place, text);
    }
    int start = stored.getStart(from);
    int end = stored.getEnd(to - 1);
    Set<NoteHtmlTag> gone = new HashSet<>();
    stored.getElements()
          .stream()
          .filter(element -> ADDED_NAMES.contains(element.name()) && element.open().start() >= start && element.close().end() <= end)
          .forEach(element -> {
            gone.add(element.open());
            gone.add(element.close());
          });
    String kept = stored.getTags()
                        .stream()
                        .filter(tag -> tag.start() >= start && tag.end() <= end && !gone.contains(tag))
                        .map(NoteHtmlTag::source)
                        .collect(Collectors.joining());
    return new NoteSourceEdit(start, end, text + kept);
  }

  /**
   * Writes a part of a text as HTML: its characters as they were written, a
   * lone « &lt; » or « &amp; » escaped, and the elements asked for that it holds
   * whole.
   *
   * @param text the text
   * @param from where the part starts in the visible text
   * @param to where it ends, exclusive
   * @param kept the elements to write
   * @return the HTML
   */
  private static String writeText(NoteHtmlText text, int from, int to, Predicate<NoteHtmlElement> kept) {
    List<NoteHtmlTag> tags = text.getElements()
                                 .stream()
                                 .filter(element -> ADDED_NAMES.contains(element.name())
                                                    && element.open().textIndex() < element.close().textIndex()
                                                    && element.isWithin(from, to))
                                 .filter(kept)
                                 .flatMap(element -> List.of(element.open(), element.close()).stream())
                                 .sorted(Comparator.comparingInt(NoteHtmlTag::start))
                                 .toList();
    StringBuilder html = new StringBuilder();
    int next = 0;
    int written = -1;
    for (int i = from; i <= to; i++) {
      while (next < tags.size() && tags.get(next).textIndex() == i) {
        html.append(tags.get(next++).source());
      }
      // a character written as a reference may stand for two of the text
      if (i < to && text.getStart(i) != written) {
        written = text.getStart(i);
        String source = text.getHtml().substring(written, text.getEnd(i));
        html.append("<".equals(source) ? "&lt;" : "&".equals(source) ? "&amp;" : source); // NOSONAR two characters to escape
      }
    }
    return html.toString();
  }

  /**
   * Tells whether the links end up on other words than the new text says. When
   * neither the passage nor the new text shows a link the note holds there, the
   * link must keep its words, unless the whole passage is in it.
   *
   * @param stored the note
   * @param from where the passage starts in its visible text
   * @param to where it ends, exclusive
   * @param passage the passage as proposed
   * @param newText the new text
   * @param changed the note once changed
   * @return whether a link moved, was lost or was added elsewhere
   */
  private static boolean isLinkMoved(NoteHtmlText stored, // NOSONAR the place and the texts, each one its own
                                     int from,
                                     int to,
                                     NoteHtmlText passage,
                                     NoteHtmlText newText,
                                     NoteHtmlText changed) {
    List<NoteHtmlElement> storedLinks = getLinks(stored);
    List<String> expected = getLinks(newText).stream().map(link -> describe(newText, link)).toList();
    boolean shown = !expected.isEmpty() || !getLinks(passage).isEmpty();
    if (!shown && storedLinks.stream().anyMatch(link -> link.holds(from, to))) {
      return false;
    }
    List<NoteHtmlElement> touched = storedLinks.stream()
                                               .filter(link -> link.open().textIndex() < to && link.close().textIndex() > from)
                                               .toList();
    if (!shown) {
      expected = touched.stream().map(link -> describe(stored, link)).toList();
    }
    int before = (int) storedLinks.stream().filter(link -> link.close().textIndex() <= from).count();
    int after = storedLinks.size() - before - touched.size();
    List<NoteHtmlElement> changedLinks = getLinks(changed);
    if (changedLinks.size() < before + after) {
      return true;
    }
    return !changedLinks.subList(before, changedLinks.size() - after)
                        .stream()
                        .map(link -> describe(changed, link))
                        .toList()
                        .equals(expected);
  }

  /**
   * @param text a text
   * @return its links that show something, in order
   */
  private static List<NoteHtmlElement> getLinks(NoteHtmlText text) {
    return text.getElements()
               .stream()
               .filter(element -> "a".equals(element.name()) && element.open().textIndex() < element.close().textIndex())
               .sorted(Comparator.comparingInt(element -> element.open().start()))
               .toList();
  }

  /**
   * @param text a text
   * @param link one of its links
   * @return where it leads and the words it is on
   */
  private static String describe(NoteHtmlText text, NoteHtmlElement link) {
    return describe(link.open()) + text.getText().substring(link.open().textIndex(), link.close().textIndex()).trim();
  }

  /**
   * Describes a tag so that a stored one and the one a reader was given, its
   * characters escaped otherwise, compare equal.
   *
   * @param tag a tag
   * @return its name and what its attributes say, in the order of their names
   */
  private static String describe(NoteHtmlTag tag) {
    List<String> attributes = new ArrayList<>();
    Matcher attribute = ATTRIBUTE.matcher(tag.source());
    while (attribute.find()) {
      String name = attribute.group(1).toLowerCase(Locale.ROOT);
      if (!IGNORED_ATTRIBUTES.contains(name)) {
        String value = ObjectUtils.firstNonNull(attribute.group(2), attribute.group(3), attribute.group(4));
        attributes.add(name + "=" + StringUtils.deleteWhitespace(StringUtils.removeEnd(Parser.unescapeEntities(value, true).trim(), ";")));
      }
    }
    return tag.name() + attributes.stream().sorted().toList();
  }

  /**
   * @param text a new text
   * @param names the tags it may hold
   * @param exception tells the other tags it may hold
   * @return whether it holds another tag within its words
   */
  private static boolean hasTagOtherThan(NoteHtmlText text, Set<String> names, Predicate<NoteHtmlTag> exception) {
    return text.getTags()
               .stream()
               .anyMatch(tag -> !NoteHtmlText.isBlock(tag.name()) && !names.contains(tag.name()) && !exception.test(tag));
  }

  /**
   * Compares two texts word by word.
   *
   * @param oldText a text
   * @param newText another one
   * @return the parts that differ, in order: where each one starts and ends in
   *         the old text, then in the new one
   */
  private static List<int[]> compare(String oldText, String newText) {
    List<String> oldWords = split(oldText);
    List<String> newWords = split(newText);
    int prefix = 0;
    while (prefix < Math.min(oldWords.size(), newWords.size()) && oldWords.get(prefix).equals(newWords.get(prefix))) {
      prefix++;
    }
    int suffix = 0;
    while (suffix < Math.min(oldWords.size(), newWords.size()) - prefix
           && oldWords.get(oldWords.size() - 1 - suffix).equals(newWords.get(newWords.size() - 1 - suffix))) {
      suffix++;
    }
    int rows = oldWords.size() - prefix - suffix;
    int columns = newWords.size() - prefix - suffix;
    // the longest run of words both keep, from each pair of words to the end
    int[][] common = (long) rows * columns > MAX_COMPARED ? null : new int[rows + 1][columns + 1];
    for (int i = rows - 1; common != null && i >= 0; i--) {
      for (int j = columns - 1; j >= 0; j--) {
        common[i][j] = oldWords.get(prefix + i).equals(newWords.get(prefix + j)) ? common[i + 1][j + 1] + 1
                                                                                 : Math.max(common[i + 1][j], common[i][j + 1]);
      }
    }
    List<int[]> differences = new ArrayList<>();
    int oldPlace = lengthOf(oldWords, 0, prefix);
    int newPlace = oldPlace;
    int i = 0;
    int j = 0;
    while (i < rows || j < columns) {
      int oldStart = oldPlace;
      int newStart = newPlace;
      while ((i < rows || j < columns)
             && (common == null || i == rows || j == columns || !oldWords.get(prefix + i).equals(newWords.get(prefix + j)))) {
        if (j == columns || i < rows && (common == null || common[i + 1][j] >= common[i][j + 1])) {
          oldPlace += oldWords.get(prefix + i++).length();
        } else {
          newPlace += newWords.get(prefix + j++).length();
        }
      }
      if (oldPlace > oldStart || newPlace > newStart) {
        differences.add(new int[] { oldStart, oldPlace, newStart, newPlace });
      }
      while (common != null && i < rows && j < columns && oldWords.get(prefix + i).equals(newWords.get(prefix + j))) {
        oldPlace += oldWords.get(prefix + i++).length();
        newPlace += newWords.get(prefix + j++).length();
      }
    }
    return differences;
  }

  private static List<String> split(String text) {
    List<String> words = new ArrayList<>();
    Matcher word = WORD.matcher(text);
    while (word.find()) {
      words.add(word.group());
    }
    return words;
  }

  private static int lengthOf(List<String> words, int from, int to) {
    return words.subList(from, to).stream().mapToInt(String::length).sum();
  }

  /**
   * Makes edits of an HTML together, then removes the inline elements they
   * emptied; one the HTML already held empty (an anchor) stays.
   *
   * @param html the HTML
   * @param edits the edits, none within another
   * @return the new HTML
   */
  private static String write(String html, List<NoteSourceEdit> edits) {
    StringBuilder changed = new StringBuilder(html);
    // from the end, so that the places before stay; at one place, the last
    // paragraph added is written first and ends up after the others
    List<NoteSourceEdit> ordered = new ArrayList<>(edits);
    ordered.sort(Comparator.comparingInt(NoteSourceEdit::start));
    for (NoteSourceEdit edit : ordered.reversed()) {
      changed.replace(edit.start(), edit.end(), edit.replacement());
    }
    String result = changed.toString();
    boolean emptied = true;
    while (emptied) {
      emptied = false;
      Matcher empty = EMPTY_ELEMENT.matcher(result);
      while (!emptied && empty.find()) {
        if (!html.contains(empty.group())) {
          result = result.substring(0, empty.start()) + result.substring(empty.end());
          emptied = true;
        }
      }
    }
    return result;
  }

}
