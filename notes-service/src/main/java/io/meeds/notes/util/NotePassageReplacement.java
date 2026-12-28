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

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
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
 * they replace, or both words they come between, have it. An anchor or any
 * other tag that shows no word stays.
 * <p>
 * No image may stand between the words of the passage: one is before it or
 * after it, and stays there. New words never go before an image or a line break
 * that comes before them. The result is read again before it is accepted: it
 * must say the new text, with its formatting, and leave the rest of the note,
 * its images and its line breaks as they were.
 */
public final class NotePassageReplacement {

  private static final String                IMAGE              = "img";

  private static final String                LINK               = "a";

  private static final String                LINK_TARGET        = "href";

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

  /** The links that no longer lead where the quote says. */
  private final List<NoteHtmlElement>        otherLinks         = new ArrayList<>();

  /** The names of the elements quoted on words that don't have them. */
  private final Set<String>                  misquoted          = new HashSet<>();

  private final BitSet                       deleted            = new BitSet();

  private List<NoteTextDifference>           differences        = List.of();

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
    if (hasImageWithin(stored, from, to) || hasImageWithin(passage, passage.getFirstWord(), passage.getLastWordEnd())) {
      return NotePassageRefusal.IMAGE_WITHIN;
    } else if (countLinks(newText) < countLinks(passage) || !otherLinks.isEmpty()) {
      return NotePassageRefusal.LINK_MOVED;
    } else if (!describeImages(newText).equals(describeImages(passage))) {
      return NotePassageRefusal.UNSUPPORTED_MARKUP;
    } else if (!getMarksBesideWords(newText).equals(getMarksBesideWords(passage))) {
      return NotePassageRefusal.FORMATTING;
    }
    differences = NoteTextComparison.compare(readTokens(passage),
                                             readTokens(newText),
                                             index -> stored.countBreaks(from + index, from + index + 1) == 0);
    if (differences.isEmpty()) {
      return NotePassageRefusal.NO_CHANGE;
    } else if (differences.stream().anyMatch(this::isUnsureOfItsSide)) {
      return NotePassageRefusal.FORMATTING;
    }
    differences.forEach(difference -> deleted.set(from + difference.oldFrom(), from + difference.oldTo()));
    for (NoteTextDifference difference : differences) {
      NotePassageRefusal refusal = difference.newTo() > difference.newFrom() ? insert(difference) : null;
      if (refusal != null) {
        return refusal;
      }
    }
    if (inlines.stream().anyMatch(this::isHiddenLinkChanged)) {
      return NotePassageRefusal.LINK_MOVED;
    }
    deleted.stream().forEach(index -> edits.addAll(stored.delete(index)));
    inlines.stream().filter(this::isEmptied).forEach(element -> {
      edits.add(new NoteSourceEdit(element.open().start(), element.open().end(), ""));
      edits.add(new NoteSourceEdit(element.close().start(), element.close().end(), ""));
    });
    String changed = NotePassageEditor.write(stored.getHtml(), edits);
    if (changed.equals(stored.getHtml())) {
      return NotePassageRefusal.NO_CHANGE;
    }
    return isAsProposed(new NoteHtmlText(changed)) ? null : NotePassageRefusal.FORMATTING;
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
    return tag.name() + readAttributes(tag);
  }

  /**
   * @param tag a tag
   * @return what its attributes say, by their names
   */
  private static Map<String, String> readAttributes(NoteHtmlTag tag) {
    Map<String, String> attributes = new TreeMap<>();
    Matcher attribute = ATTRIBUTE.matcher(tag.source());
    while (attribute.find()) {
      String name = attribute.group(1).toLowerCase(Locale.ROOT);
      if (!IGNORED_ATTRIBUTES.contains(name)) {
        String value = ObjectUtils.firstNonNull(attribute.group(2), attribute.group(3), attribute.group(4));
        value = StringUtils.deleteWhitespace(Parser.unescapeEntities(value, true));
        attributes.put(name, LINK_TARGET.equals(name) ? decode(value) : StringUtils.removeEnd(value, ";"));
      }
    }
    return attributes;
  }

  /**
   * @param target where a link leads
   * @return the same with no character escaped: the sanitizer escapes some, a
   *         parenthesis for instance
   */
  private static String decode(String target) {
    try {
      return URLDecoder.decode(target.replace("+", "%2B"), StandardCharsets.UTF_8);
    } catch (IllegalArgumentException e) {
      return target;
    }
  }

  /**
   * Matches the elements the passage was quoted with to the note's: same name,
   * on the same words.
   */
  private void readShownElements() {
    int start = passage.getFirstWord();
    int end = passage.getLastWordEnd();
    List<NoteHtmlElement> quoted = new ArrayList<>(passage.getInlineElements());
    for (NoteHtmlElement element : inlines) {
      List<Integer> words = getWordRange(stored, element, from, to);
      quoted.stream()
            .filter(quote -> !words.isEmpty() && quote.name().equals(element.name())
                             && getWordRange(passage, quote, start, end).equals(words))
            .findFirst()
            .ifPresent(quote -> {
              shown.put(element, describe(quote.open()));
              if (LINK.equals(element.name())
                  && !Objects.equals(readAttributes(quote.open()).get(LINK_TARGET),
                                     readAttributes(element.open()).get(LINK_TARGET))) {
                otherLinks.add(element);
              }
              quoted.remove(quote);
            });
    }
    quoted.stream()
          .filter(quote -> !getWordRange(passage, quote, start, end).isEmpty())
          .forEach(quote -> misquoted.add(quote.name()));
  }

  /**
   * @param text a text
   * @param element one of its elements
   * @param start where a passage starts in the text
   * @param end where it ends, exclusive
   * @return where the words of the passage the element holds start and end,
   *         from the start of the passage; empty when it holds none
   */
  private static List<Integer> getWordRange(NoteHtmlText text, NoteHtmlElement element, int start, int end) {
    int first = Math.max(element.open().textIndex(), start);
    int last = Math.min(element.close().textIndex(), end);
    while (first < last && text.isSpace(first)) {
      first++;
    }
    while (first < last && text.isSpace(last - 1)) {
      last--;
    }
    return first < last ? List.of(first - start, last - start) : List.of();
  }

  /**
   * Tells whether new words could belong on either side of a line break
   * the quote doesn't show: they are next to it, and aren't as many as the words
   * they replace.
   *
   * @param difference a difference
   * @return whether nobody can tell their side
   */
  private boolean isUnsureOfItsSide(NoteTextDifference difference) {
    String oldWords = stored.getText().substring(from + difference.oldFrom(), from + difference.oldTo());
    String newWords = newText.getText().substring(newFrom + difference.newFrom(), newFrom + difference.newTo());
    return StringUtils.split(oldWords).length != StringUtils.split(newWords).length
           && IntStream.of(from + difference.oldFrom() - 1, from + difference.oldTo())
                       .filter(index -> index > from && index < to && stored.isSpace(index))
                       .anyMatch(index -> countHiddenBreaks(index) > 0);
  }

  /**
   * @param index a space of the passage, in the note's visible text
   * @return how many line breaks it holds that the quote doesn't show
   */
  private int countHiddenBreaks(int index) {
    int quoted = index - from + passage.getFirstWord();
    return stored.countBreaks(index, index + 1) - passage.countBreaks(quoted, quoted + 1);
  }

  /**
   * Finds where the new words of a difference go, and writes them there: the
   * place that already has the most of their formatting, and no other.
   *
   * @param difference the difference
   * @return why they can't be written, null once they are
   */
  private NotePassageRefusal insert(NoteTextDifference difference) {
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
      return NotePassageRefusal.FORMATTING;
    }
    Set<String> present = context.stream()
                                 .map(element -> shown.getOrDefault(element, describe(element.open())))
                                 .collect(Collectors.toSet());
    boolean addsLink = newText.getInlineElements(newFrom + difference.newFrom(), newFrom + difference.newTo())
                              .stream()
                              .anyMatch(element -> LINK.equals(element.name()) && !present.contains(describe(element.open())));
    if (addsLink && context.stream().anyMatch(element -> LINK.equals(element.name()))) {
      return NotePassageRefusal.LINK_MOVED;
    }
    String html = newText.write(newFrom + difference.newFrom(),
                                newFrom + difference.newTo(),
                                element -> !present.contains(describe(element.open())));
    insertions.add(place);
    edits.add(new NoteSourceEdit(place, place, html));
    return null;
  }

  /**
   * @param start where a difference starts in the note's visible text
   * @param end where it ends, exclusive
   * @return the hidden elements its new words take: those around all the words
   *         they replace, or around both words they come between; words added
   *         at an end of the passage don't go on with a link that is there
   */
  private Set<NoteHtmlElement> getHiddenElements(int start, int end) {
    List<Integer> words = IntStream.range(start, end).filter(index -> !stored.isSpace(index)).boxed().toList();
    if (words.isEmpty()) {
      words = IntStream.of(start - 1, end).filter(index -> index >= from && index < to).boxed().toList();
    }
    List<Integer> references = words;
    boolean atEnd = start == end && references.size() < 2;
    return inlines.stream()
                  .filter(element -> !shown.containsKey(element)
                                     && !(atEnd && LINK.equals(element.name()) && !element.holds(from, to))
                                     && references.stream().allMatch(index -> element.holds(index, index + 1)))
                  .collect(Collectors.toSet());
  }

  /**
   * @param start where a difference starts in the note's visible text
   * @param end where it ends, exclusive
   * @return the places of the HTML where its new words can go: first where the
   *         words they replace start, or right after the word before, then on
   *         either side of each tag between the words that stay; none before
   *         an image or a line break that comes before these words, nor after an
   *         image that follows the passage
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
    int first = stored.getMarks()
                      .stream()
                      .filter(mark -> mark.textIndex() <= Math.min(start, to - 1))
                      .mapToInt(NoteHtmlTag::end)
                      .max()
                      .orElse(0);
    int last = stored.getMarks()
                     .stream()
                     .filter(mark -> mark.textIndex() >= to)
                     .mapToInt(NoteHtmlTag::start)
                     .min()
                     .orElse(stored.getHtml().length());
    places.removeIf(place -> place < first || place > last);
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
   *         if not the spaces around them, with no image nor anchor among them
   */
  private boolean isEmptied(NoteHtmlElement element) {
    int start = element.open().textIndex();
    int end = element.close().textIndex();
    return !deleted.get(start, end).isEmpty()
           && IntStream.range(start, end).allMatch(index -> deleted.get(index) || stored.isSpace(index))
           && insertions.stream().noneMatch(element::isAround)
           && stored.getTags()
                    .stream()
                    .filter(tag -> tag.start() > element.open().start() && tag.start() < element.close().start())
                    .allMatch(tag -> inlines.stream()
                                            .anyMatch(other -> other.hasText()
                                                               && (tag.equals(other.open()) || tag.equals(other.close()))));
  }

  /**
   * Reads the changed note again.
   *
   * @param changed the changed note
   * @return whether the passage says the new text, with its formatting and its
   *         line breaks, and the rest of the note reads as before, each image
   *         and line break at its place
   */
  private boolean isAsProposed(NoteHtmlText changed) {
    String words = newText.getWords();
    if (!changed.getText().equals(stored.getText().substring(0, from) + words + stored.getText().substring(to))) {
      return false;
    }
    if (!areBreaksAsProposed(changed)
        || !getMarksAround(changed, from, from + words.length()).equals(getMarksAround(stored, from, to))) {
      return false;
    }
    Map<String, String> quoted = new HashMap<>();
    shown.forEach((element, description) -> quoted.put(describe(element.open()), description));
    Set<String> hidden = inlines.stream()
                                .filter(element -> !shown.containsKey(element) && !misquoted.contains(element.name()))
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
   * @param changed the changed note
   * @return whether each space of the new text holds the line breaks the new
   *         text says, and those of the note the quote doesn't show
   */
  private boolean areBreaksAsProposed(NoteHtmlText changed) {
    Map<Integer, Integer> hidden = new HashMap<>();
    for (int index = from; index < to; index++) {
      int count = stored.isSpace(index) ? countHiddenBreaks(index) : 0;
      if (count != 0 && deleted.get(index)) {
        return false;
      } else if (count != 0) {
        hidden.put(getNewIndex(index - from), count);
      }
    }
    return IntStream.range(0, newText.getWords().length())
                    .filter(index -> newText.isSpace(newFrom + index))
                    .allMatch(index -> changed.countBreaks(from + index, from + index + 1)
                        == newText.countBreaks(newFrom + index, newFrom + index + 1) + hidden.getOrDefault(index, 0));
  }

  /**
   * @param index a character of the passage that stays, from its start
   * @return where it is in the new text, from its start
   */
  private int getNewIndex(int index) {
    int moved = index;
    for (NoteTextDifference difference : differences) {
      if (difference.oldTo() <= index) {
        moved = index + difference.newTo() - difference.oldTo();
      }
    }
    return moved;
  }

  /**
   * @param text a note
   * @param start where a passage starts in its visible text
   * @param end where it ends, exclusive
   * @return the images and line breaks before and after the passage, each with
   *         how far it is from the note's start or from the passage's end
   */
  private static List<List<Object>> getMarksAround(NoteHtmlText text, int start, int end) {
    return text.getMarks()
               .stream()
               .filter(mark -> mark.textIndex() <= start || mark.textIndex() >= end)
               .map(mark -> List.<Object> of(mark.source(),
                                             mark.textIndex() <= start,
                                             mark.textIndex() <= start ? mark.textIndex() : mark.textIndex() - end))
               .toList();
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
                                                     .mapToObj(i -> describe(text.getInlineElementsAt(i)))
                                                     .map(names -> new TreeSet<>(names).toString())
                                                     .distinct()
                                                     .collect(Collectors.joining("|"));
      tokens.add(new NoteTextToken(word.group(), format, text.countBreaks(index, start + word.end())));
    }
    return tokens;
  }

  /**
   * @param text a text
   * @param start where a passage starts in it
   * @param end where it ends, exclusive
   * @return whether an image stands between the words of the passage
   */
  private static boolean hasImageWithin(NoteHtmlText text, int start, int end) {
    return text.getTags()
               .stream()
               .anyMatch(tag -> IMAGE.equals(tag.name()) && tag.textIndex() > start && tag.textIndex() < end);
  }

  /**
   * @param text a text
   * @return its images, in order, each with the link it is in and whether it
   *         comes before the first word or after the last one
   */
  private static List<String> describeImages(NoteHtmlText text) {
    return text.getTags()
               .stream()
               .filter(tag -> IMAGE.equals(tag.name()))
               .map(tag -> describe(tag) + (tag.textIndex() <= text.getFirstWord())
                   + (tag.textIndex() >= text.getLastWordEnd())
                   + text.getInlineElements()
                         .stream()
                         .filter(element -> LINK.equals(element.name()) && element.isAround(tag.start()))
                         .map(element -> describe(element.open()))
                         .toList())
               .toList();
  }

  /**
   * @param text a text
   * @return the images and line breaks before its first word, then those after
   *         its last one, in order: only the note says which it holds there, so
   *         a change can't add nor remove one
   */
  private static List<String> getMarksBesideWords(NoteHtmlText text) {
    return text.getMarks()
               .stream()
               .filter(mark -> mark.textIndex() <= text.getFirstWord() || mark.textIndex() >= text.getLastWordEnd())
               .map(mark -> mark.name() + (mark.textIndex() <= text.getFirstWord()))
               .toList();
  }

  /**
   * @param elements elements
   * @return what their opening tags say
   */
  private static Set<String> describe(List<NoteHtmlElement> elements) {
    return elements.stream().map(element -> describe(element.open())).collect(Collectors.toSet());
  }

  /**
   * @param text a text
   * @return how many links it holds that have words
   */
  private static long countLinks(NoteHtmlText text) {
    return text.getInlineElements().stream().filter(element -> LINK.equals(element.name()) && element.hasText()).count();
  }

}
