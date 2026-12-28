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
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.parser.Parser;

import io.meeds.notes.constant.NotePassageRefusal;
import io.meeds.notes.model.NoteHtmlElement;
import io.meeds.notes.model.NoteHtmlTag;
import io.meeds.notes.model.NoteSourceEdit;
import io.meeds.notes.model.NoteTextDifference;
import io.meeds.notes.model.NoteTextToken;

/**
 * The replacement of one passage of a note by a new text (EXO-98465). Only the
 * words that differ, by themselves or by their formatting, are rewritten.
 * <p>
 * The formatting the passage was quoted with follows the new text. The one the
 * quote doesn't show is <i>hidden</i>: new words take it when all the words
 * they replace, or both words they come between, have it. An image, an anchor
 * or any other tag that shows no word stays. The result is read again before
 * it is accepted: it must say the new text, with its formatting, and leave the
 * rest of the note as it was.
 */
public final class NotePassageReplacement {

  private static final String                LINK               = "a";

  /** The attributes the sanitizer adds or that say nothing of what a tag shows. */
  private static final Set<String>           IGNORED_ATTRIBUTES = Set.of("class", "rel", "target");

  private static final Pattern               ATTRIBUTE          =
                                                       Pattern.compile("([a-zA-Z][\\w:-]*)\\s*=\\s*"
                                                           + "(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");

  /** A word, or one character that belongs to none. */
  private static final Pattern               WORD               = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+|[\\s\\S]");

  private final NoteHtmlText                 stored;

  private final int                          from;

  private final int                          to;

  private final NoteHtmlText                 passage;

  private final NoteHtmlText                 newText;

  private final int                          newFrom;

  /** The note's inline elements that hold, touch or are within the passage. */
  private final List<NoteHtmlElement>        inlines;

  /** How the quoted passage describes each of them; the others are hidden. */
  private final Map<NoteHtmlElement, String> shown              = new HashMap<>();

  private final BitSet                       deleted            = new BitSet();

  private final List<Integer>                insertions         = new ArrayList<>();

  private final List<NoteSourceEdit>         edits              = new ArrayList<>();

  /**
   * @param stored the note
   * @param from where the passage starts in its visible text
   * @param passage the passage as quoted, whose words the note holds there
   * @param newText the text that replaces it
   */
  public NotePassageReplacement(NoteHtmlText stored, int from, NoteHtmlText passage, NoteHtmlText newText) {
    this.stored = stored;
    this.from = from;
    this.to = from + passage.getWords().length();
    this.passage = passage;
    this.newText = newText;
    this.newFrom = newText.getFirstWord();
    this.inlines = stored.getInlineElements()
                         .stream()
                         .filter(element -> element.open().textIndex() <= to && element.close().textIndex() >= from)
                         .toList();
    readShownElements();
  }

  /**
   * Prepares the replacement.
   *
   * @return why it can't be made, null when {@link #getEdits()} makes it
   */
  public NotePassageRefusal prepare() {
    if (countLinks(newText) < countLinks(passage)) {
      return NotePassageRefusal.LINK_MOVED;
    }
    List<NoteTextDifference> differences = NoteTextComparison.compare(readTokens(passage), readTokens(newText));
    if (differences.isEmpty()) {
      return NotePassageRefusal.NO_CHANGE;
    }
    differences.forEach(difference -> deleted.set(from + difference.oldFrom(), from + difference.oldTo()));
    for (NoteTextDifference difference : differences) {
      if (difference.newTo() > difference.newFrom() && !insert(difference)) {
        return NotePassageRefusal.FORMATTING;
      }
    }
    if (inlines.stream().anyMatch(this::isHiddenLinkChanged)) {
      return NotePassageRefusal.LINK_MOVED;
    }
    deleted.stream().forEach(index -> edits.add(new NoteSourceEdit(stored.getStart(index), stored.getEnd(index), "")));
    inlines.stream().filter(this::isEmptied).forEach(element -> {
      edits.add(new NoteSourceEdit(element.open().start(), element.open().end(), ""));
      edits.add(new NoteSourceEdit(element.close().start(), element.close().end(), ""));
    });
    return isAsProposed() ? null : NotePassageRefusal.FORMATTING;
  }

  /**
   * @return the edits of the note's HTML that make the replacement
   */
  public List<NoteSourceEdit> getEdits() {
    return edits;
  }

  /**
   * Describes a tag so that a stored one and the one a reader was given, its
   * characters escaped otherwise, compare equal.
   *
   * @param tag a tag
   * @return its name and what its attributes say, in the order of their names
   */
  public static String describe(NoteHtmlTag tag) {
    Set<String> attributes = new TreeSet<>();
    Matcher attribute = ATTRIBUTE.matcher(tag.source());
    while (attribute.find()) {
      String name = attribute.group(1).toLowerCase(Locale.ROOT);
      if (!IGNORED_ATTRIBUTES.contains(name)) {
        String value = ObjectUtils.firstNonNull(attribute.group(2), attribute.group(3), attribute.group(4));
        value = StringUtils.deleteWhitespace(Parser.unescapeEntities(value, true));
        attributes.add(name + "=" + StringUtils.removeEnd(value, ";"));
      }
    }
    return tag.name() + attributes;
  }

  /**
   * Matches the elements the passage was quoted with to the note's: same name,
   * on the same words.
   */
  private void readShownElements() {
    int shift = from - passage.getFirstWord();
    List<NoteHtmlElement> quoted = new ArrayList<>(passage.getInlineElements());
    for (NoteHtmlElement element : inlines) {
      if (element.hasText()) {
        quoted.stream()
              .filter(quote -> quote.hasText() && quote.name().equals(element.name())
                               && Math.max(quote.open().textIndex() + shift, from) == Math.max(element.open().textIndex(), from)
                               && Math.min(quote.close().textIndex() + shift, to) == Math.min(element.close().textIndex(), to))
              .findFirst()
              .ifPresent(quote -> {
                shown.put(element, describe(quote.open()));
                quoted.remove(quote);
              });
      }
    }
  }

  /**
   * Finds where the new words of a difference go, and writes them there: the
   * place that already has the most of their formatting, and no other.
   *
   * @param difference the difference
   * @return whether there is such a place
   */
  private boolean insert(NoteTextDifference difference) {
    int start = from + difference.oldFrom();
    int end = from + difference.oldTo();
    Set<NoteHtmlElement> hidden = getHiddenElements(start, end);
    Set<String> wanted = IntStream.range(newFrom + difference.newFrom(), newFrom + difference.newTo())
                                  .filter(index -> !newText.isSpace(index))
                                  .mapToObj(index -> describe(newText.getInlineElementsAt(index)))
                                  .reduce((all, others) -> all.stream().filter(others::contains).collect(Collectors.toSet()))
                                  .orElseGet(Set::of);
    int place = -1;
    List<NoteHtmlElement> context = List.of();
    for (int candidate : getPlaces(start, end)) {
      List<NoteHtmlElement> around = inlines.stream().filter(element -> element.isAround(candidate)).toList();
      boolean fits = around.stream().filter(element -> !shown.containsKey(element)).collect(Collectors.toSet()).equals(hidden)
                     && around.stream().filter(shown::containsKey).allMatch(element -> wanted.contains(shown.get(element)));
      if (fits && (place < 0 || around.size() > context.size())) {
        place = candidate;
        context = around;
      }
    }
    if (place < 0) {
      return false;
    }
    Set<String> present = context.stream()
                                 .map(element -> shown.getOrDefault(element, describe(element.open())))
                                 .collect(Collectors.toSet());
    String html = newText.write(newFrom + difference.newFrom(),
                                newFrom + difference.newTo(),
                                element -> !present.contains(describe(element.open())));
    insertions.add(place);
    edits.add(new NoteSourceEdit(place, place, html));
    return true;
  }

  /**
   * @param start where a difference starts in the note's visible text
   * @param end where it ends, exclusive
   * @return the hidden elements its new words take: those around all the words
   *         they replace, or around both words they come between
   */
  private Set<NoteHtmlElement> getHiddenElements(int start, int end) {
    List<Integer> words = IntStream.range(start, end).filter(index -> !stored.isSpace(index)).boxed().toList();
    if (words.isEmpty()) {
      words = IntStream.of(start - 1, end).filter(index -> index >= from && index < to).boxed().toList();
    }
    List<Integer> references = words;
    return inlines.stream()
                  .filter(element -> !shown.containsKey(element)
                                     && references.stream().allMatch(index -> element.holds(index, index + 1)))
                  .collect(Collectors.toSet());
  }

  /**
   * @param start where a difference starts in the note's visible text
   * @param end where it ends, exclusive
   * @return the places of the HTML where its new words can go: first where the
   *         words they replace start, or right after the word before, then on
   *         either side of each tag between the words that stay
   */
  private Collection<Integer> getPlaces(int start, int end) {
    Set<Integer> places = new LinkedHashSet<>();
    places.add(start == end && start > from ? stored.getEnd(start - 1) : stored.getStart(start));
    IntStream.rangeClosed(start, end).forEach(index -> {
      if (index > 0) {
        places.add(stored.getEnd(index - 1));
      }
      if (index < stored.getText().length()) {
        places.add(stored.getStart(index));
      }
    });
    stored.getTags()
          .stream()
          .filter(tag -> !NoteHtmlText.isBlock(tag.name()) && tag.textIndex() >= start && tag.textIndex() <= end)
          .forEach(tag -> {
            places.add(tag.start());
            places.add(tag.end());
          });
    return places;
  }

  /**
   * @param element an element of the note
   * @return whether it is a link the quote doesn't show, whose words would
   *         change; not when the whole passage is in it
   */
  private boolean isHiddenLinkChanged(NoteHtmlElement element) {
    return LINK.equals(element.name()) && element.hasText() && !shown.containsKey(element) && !element.holds(from, to)
           && (insertions.stream().anyMatch(element::isAround)
               || deleted.get(element.open().textIndex(), element.close().textIndex()).cardinality() > 0);
  }

  /**
   * @param element an element of the note
   * @return whether the replacement takes everything it shows: all its words,
   *         with no image nor anchor among them
   */
  private boolean isEmptied(NoteHtmlElement element) {
    int start = element.open().textIndex();
    int end = element.close().textIndex();
    return element.hasText() && deleted.nextClearBit(start) >= end && insertions.stream().noneMatch(element::isAround)
           && stored.getTags()
                    .stream()
                    .filter(tag -> tag.start() > element.open().start() && tag.start() < element.close().start())
                    .allMatch(tag -> inlines.stream()
                                            .anyMatch(other -> other.hasText() && (tag.equals(other.open()) || tag.equals(other.close()))));
  }

  /**
   * Reads the changed note again.
   *
   * @return whether the passage says the new text, with its formatting and line
   *         breaks, and the rest of the note reads as before
   */
  private boolean isAsProposed() {
    NoteHtmlText changed = new NoteHtmlText(NotePassageEditor.write(stored.getHtml(), edits));
    String words = newText.getWords();
    if (!changed.getText().equals(stored.getText().substring(0, from) + words + stored.getText().substring(to))) {
      return false;
    }
    int hiddenBreaks = stored.countBreaks(from, to)
                       - passage.countBreaks(passage.getFirstWord(), passage.getLastWordEnd());
    if (changed.countBreaks(from, from + words.length()) != newText.countBreaks(newFrom, newText.getLastWordEnd()) + hiddenBreaks) {
      return false;
    }
    Map<String, String> quoted = new HashMap<>();
    shown.forEach((element, description) -> quoted.put(describe(element.open()), description));
    Set<String> hidden = inlines.stream()
                                .filter(element -> !shown.containsKey(element))
                                .map(element -> describe(element.open()))
                                .collect(Collectors.toSet());
    List<NoteHtmlElement> changedElements = changed.getInlineElements(from, from + words.length());
    return IntStream.range(0, words.length()).filter(index -> !newText.isSpace(newFrom + index)).allMatch(index -> {
      Set<String> wanted = describe(newText.getInlineElementsAt(newFrom + index));
      Set<String> written = describe(changedElements.stream()
                                                    .filter(element -> element.holds(from + index, from + index + 1))
                                                    .toList());
      Set<String> read = new HashSet<>(written);
      written.forEach(description -> read.add(quoted.getOrDefault(description, description)));
      return read.containsAll(wanted)
             && written.stream()
                       .allMatch(description -> wanted.contains(description) || hidden.contains(description)
                                                || wanted.contains(quoted.get(description)));
    });
  }

  /**
   * Splits a text into words, each with its formatting.
   *
   * @param text the text
   * @return its words, and the characters between them
   */
  private static List<NoteTextToken> readTokens(NoteHtmlText text) {
    int start = text.getFirstWord();
    List<NoteTextToken> tokens = new ArrayList<>();
    Matcher word = WORD.matcher(text.getWords());
    while (word.find()) {
      int index = start + word.start();
      String format = text.isSpace(index) ? ""
                                          : IntStream.range(index, start + word.end())
                                                     .mapToObj(i -> new TreeSet<>(describe(text.getInlineElementsAt(i))).toString())
                                                     .distinct()
                                                     .collect(Collectors.joining("|"));
      tokens.add(new NoteTextToken(word.group(), format, text.countBreaks(index, start + word.end())));
    }
    return tokens;
  }

  private static Set<String> describe(List<NoteHtmlElement> elements) {
    return elements.stream().map(element -> describe(element.open())).collect(Collectors.toSet());
  }

  private static long countLinks(NoteHtmlText text) {
    return text.getInlineElements().stream().filter(element -> LINK.equals(element.name()) && element.hasText()).count();
  }

}
