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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.parser.Parser;

import io.meeds.notes.model.NoteHtmlElement;
import io.meeds.notes.model.NoteHtmlTag;
import io.meeds.notes.model.NoteSourceEdit;

/**
 * The text a reader sees in a note's HTML, each of its characters tied to the
 * part of the HTML that writes it (EXO-98465). A character reference counts as
 * the character it stands for; a run of spaces, non-breaking ones and line
 * breaks included, counts as one space. The blocks (paragraphs, items, titles,
 * cells...) are kept apart by {@link #BLOCK_END}, so that no passage is found
 * across two of them. The HTML itself is never parsed into a tree nor written
 * back from one: what isn't changed stays as stored, byte for byte.
 */
public final class NoteHtmlText {

  /** Stands in the text for each tag that starts or ends a block, or hides what it holds. */
  public static final char         BLOCK_END   = '\u0000';

  private static final Set<String> BLOCK_NAMES = Set.of("address", "article", "aside", "blockquote", "caption", "center",
                                                        "dd", "details", "div", "dl", "dt", "figcaption", "figure", "footer",
                                                        "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr", "li", "main", "nav",
                                                        "ol", "p", "pre", "section", "summary", "table", "tbody", "td", "tfoot",
                                                        "th", "thead", "tr", "ul");

  private static final Set<String> HEADING_NAMES = Set.of("h1", "h2", "h3", "h4", "h5", "h6");

  /** The elements a reader sees nothing of: a content link holds its target. */
  private static final Set<String> HIDDEN_NAMES = Set.of("content-link", "script", "style");

  /** A name written after « @ », a full stop or a hyphen within it included. */
  private static final Pattern     MENTION     = Pattern.compile("@\\w+(?:[.:-]\\w+)*+");

  /** A comment, a tag, a character reference or one character. */
  private static final Pattern     TOKEN       =
                                         Pattern.compile("<!--[\\s\\S]*?(?:-->|\\z)"
                                             + "|</?([a-zA-Z][a-zA-Z0-9:-]*)(?:\"[^\"]*+\"|'[^']*+'|[^'\"<>]++)*+>"
                                             + "|&(?:#\\d+|#[xX][0-9a-fA-F]+|\\w+);"
                                             + "|[\\s\\S]");

  private final String             html;

  private final StringBuilder      text        = new StringBuilder();

  private final List<NoteHtmlTag>  tags        = new ArrayList<>();

  private final List<NoteHtmlElement> elements = new ArrayList<>();

  /** The images and the line breaks, in order. */
  private final List<NoteHtmlTag>  marks       = new ArrayList<>();

  private List<NoteHtmlElement>     inlineElements;

  private int[]                    starts;

  private int[]                    ends;

  /** The spaces that aren't shown as they follow another one, past a tag. */
  private final Map<Integer, List<NoteSourceEdit>> repeats = new HashMap<>();

  /** How many line breaks each space stands for, for those that hold one. */
  private final Map<Integer, Integer> breaks   = new HashMap<>();

  /**
   * @param html a note's HTML, or a passage of it
   */
  public NoteHtmlText(String html) {
    this.html = StringUtils.defaultString(html);
    this.starts = new int[this.html.length() + 1];
    this.ends = new int[this.html.length() + 1];
    Matcher token = TOKEN.matcher(this.html);
    String hidden = null;
    while (token.find()) {
      String name = StringUtils.lowerCase(token.group(1), Locale.ROOT);
      if (hidden != null) {
        // nothing in it is read, up to its closing tag
        if (hidden.equals(name) && token.group().startsWith("</")) {
          hidden = null;
        }
      } else if (HIDDEN_NAMES.contains(StringUtils.defaultString(name))) {
        hidden = token.group().startsWith("</") ? null : name;
        append(String.valueOf(BLOCK_END), token.start(), token.end());
      } else if (name != null) {
        readTag(token, name);
      } else if (!token.group().startsWith("<!--")) {
        readCharacter(token);
      }
    }
    pairTags();
    inlineElements = elements.stream()
                             .filter(element -> !isBlock(element.name()))
                             .sorted(Comparator.comparingInt(element -> element.open().start()))
                             .toList();
  }

  /**
   * @return the visible text
   */
  public String getText() {
    return text.toString();
  }

  /**
   * @return the HTML it was read from
   */
  public String getHtml() {
    return html;
  }

  /**
   * @return the tags, in order
   */
  public List<NoteHtmlTag> getTags() {
    return tags;
  }

  /**
   * @return the images and the line breaks, in order, each with the first
   *         character of the visible text after it
   */
  public List<NoteHtmlTag> getMarks() {
    return marks;
  }

  /**
   * @return the elements whose opening and closing tags are both there, in the
   *         order they close
   */
  public List<NoteHtmlElement> getElements() {
    return elements;
  }

  /**
   * @param index a character of the visible text
   * @return where its HTML starts
   */
  public int getStart(int index) {
    return starts[index];
  }

  /**
   * @param index a character of the visible text
   * @return where its HTML ends, exclusive
   */
  public int getEnd(int index) {
    return ends[index];
  }

  /**
   * @param index a character of the visible text
   * @return the edits that delete it, with the spaces it shows for
   */
  public List<NoteSourceEdit> delete(int index) {
    List<NoteSourceEdit> edits = new ArrayList<>(repeats.getOrDefault(index, List.of()));
    edits.add(new NoteSourceEdit(starts[index], ends[index], ""));
    return edits;
  }

  /**
   * @return the first character of the text that is neither a space nor the
   *         end of a block, the text's length when it holds no word
   */
  public int getFirstWord() {
    int index = 0;
    while (index < text.length() && isSeparator(text.charAt(index))) {
      index++;
    }
    return index;
  }

  /**
   * @return the end, exclusive, of the last character that is neither a space
   *         nor the end of a block, 0 when the text holds no word
   */
  public int getLastWordEnd() {
    int index = text.length();
    while (index > 0 && isSeparator(text.charAt(index - 1))) {
      index--;
    }
    return index;
  }

  /**
   * @return the text without the spaces and the ends of blocks around it,
   *         empty when it holds no word
   */
  public String getWords() {
    int first = getFirstWord();
    return first == text.length() ? "" : text.substring(first, getLastWordEnd());
  }

  /**
   * @return the text on one line, a space standing for the end of a block, with
   *         none around it
   */
  public String toLine() {
    return toLine(0, text.length());
  }

  /**
   * @param from the first character of a part of the visible text
   * @param to its end, exclusive
   * @return that part as {@link #toLine()} gives the whole
   */
  private String toLine(int from, int to) {
    return StringUtils.normalizeSpace(text.substring(from, to).replace(BLOCK_END, ' '));
  }

  /**
   * Tells the heading a reader sees last before a part of the text, whatever its
   * level; one that holds no word doesn't count. A heading isn't under itself.
   *
   * @param index the first character of that part
   * @return the heading's text on one line, empty when none stands above
   */
  public String getHeadingAbove(int index) {
    return elements.stream()
                   .filter(element -> HEADING_NAMES.contains(element.name()) && element.close().textIndex() < index)
                   .sorted(Comparator.comparingInt((NoteHtmlElement element) -> element.open().start()).reversed())
                   .map(element -> toLine(element.open().textIndex(), element.close().textIndex()))
                   .filter(StringUtils::isNotEmpty)
                   .findFirst()
                   .orElse("");
  }

  /**
   * Finds a text within the blocks of this one. A part of a word doesn't
   * count: « 10 January » isn't found in « 110 January », nor « @john » in
   * « @john.doe ».
   *
   * @param words the text, as {@link #getWords()} gives it
   * @return where each occurrence starts in the visible text
   */
  public List<Integer> find(String words) {
    List<Integer> places = new ArrayList<>();
    if (StringUtils.isEmpty(words)) {
      return places;
    }
    String visible = getText();
    int place = visible.indexOf(words);
    while (place >= 0) {
      if (!isInsideWord(visible, place) && !isInsideWord(visible, place + words.length())
          && !isInsideMention(visible, place) && !isInsideMention(visible, place + words.length())) {
        places.add(place);
      }
      place = visible.indexOf(words, place + 1);
    }
    return places;
  }

  /**
   * @return the elements that start or end no block, in the order they open
   */
  public List<NoteHtmlElement> getInlineElements() {
    return inlineElements;
  }

  /**
   * @param from the first character of a part of the visible text
   * @param to its end, exclusive
   * @return the inline elements that hold some of it, in the order they open
   */
  public List<NoteHtmlElement> getInlineElements(int from, int to) {
    return getInlineElements().stream()
                              .filter(element -> element.open().textIndex() < to && element.close().textIndex() > from)
                              .toList();
  }

  /**
   * @param index a character of the visible text
   * @return the inline elements that hold it, in the order they open
   */
  public List<NoteHtmlElement> getInlineElementsAt(int index) {
    return getInlineElements(index, index + 1);
  }

  /**
   * @param index a character of the visible text
   * @return whether it is a space, or a line break
   */
  public boolean isSpace(int index) {
    return text.charAt(index) == ' ';
  }

  /**
   * @param from the first character of a part of the visible text
   * @param to its end, exclusive
   * @return how many line breaks it holds
   */
  public int countBreaks(int from, int to) {
    return breaks.entrySet()
                 .stream()
                 .filter(entry -> entry.getKey() >= from && entry.getKey() < to)
                 .mapToInt(Map.Entry::getValue)
                 .sum();
  }

  /**
   * Writes a part of the text as HTML: its characters as they were written, a
   * lone « &lt; » or « &amp; » escaped, each in the inline elements asked for
   * that hold it. Every element it opens, it closes.
   *
   * @param from where the part starts in the visible text
   * @param to where it ends, exclusive
   * @param kept tells the elements to write
   * @return the HTML
   */
  public String write(int from, int to, Predicate<NoteHtmlElement> kept) {
    List<NoteHtmlElement> around = getInlineElements(from, to).stream().filter(kept).toList();
    List<NoteHtmlElement> opened = new ArrayList<>();
    StringBuilder written = new StringBuilder();
    for (int i = from; i < to; i++) {
      int index = i;
      List<NoteHtmlElement> wanted = around.stream().filter(element -> element.holds(index, index + 1)).toList();
      int same = 0;
      while (same < Math.min(opened.size(), wanted.size()) && opened.get(same).equals(wanted.get(same))) {
        same++;
      }
      while (opened.size() > same) {
        written.append(opened.removeLast().close().source());
      }
      for (NoteHtmlElement element : wanted.subList(same, wanted.size())) {
        written.append(element.open().source());
        opened.add(element);
      }
      // a character written as a reference may stand for two of the text
      if (i == from || starts[i] != starts[i - 1]) {
        written.append(writeCharacter(i));
      }
    }
    while (!opened.isEmpty()) {
      written.append(opened.removeLast().close().source());
    }
    return written.toString();
  }

  /**
   * @param name a tag's name, in lower case
   * @return whether that tag starts or ends a block
   */
  public static boolean isBlock(String name) {
    return BLOCK_NAMES.contains(name);
  }

  /**
   * Reads one tag: a block's ends the text before it, a line break reads as a
   * space, any other leaves the text as it is.
   *
   * @param token the tag found
   * @param name its name, in lower case
   */
  private void readTag(Matcher token, String name) {
    if ("br".equals(name)) {
      append(" ", token.start(), token.end());
      if (!text.isEmpty() && isSpace(text.length() - 1)) {
        breaks.merge(text.length() - 1, 1, Integer::sum);
      }
      marks.add(new NoteHtmlTag(name, token.group(), token.start(), token.end(), text.length(), false));
      return;
    }
    boolean closing = token.group().startsWith("</");
    boolean block = isBlock(name);
    if (block && closing) {
      append(String.valueOf(BLOCK_END), token.start(), token.end());
    }
    // the text of a block starts after its opening tag's mark and ends before
    // its closing tag's
    tags.add(new NoteHtmlTag(name,
                             token.group(),
                             token.start(),
                             token.end(),
                             block && closing ? text.length() - 1 : text.length() + (block ? 1 : 0),
                             closing));
    if ("img".equals(name)) {
      marks.add(tags.getLast());
    }
    if (block && !closing) {
      append(String.valueOf(BLOCK_END), token.start(), token.end());
    }
  }

  /**
   * Reads one character, written as such or as a character reference.
   *
   * @param token the character found
   */
  private void readCharacter(Matcher token) {
    String value = token.group();
    String shown = value.length() > 1 && value.charAt(0) == '&' ? Parser.unescapeEntities(value, false) : value;
    append(shown.codePoints().allMatch(NoteHtmlText::isSpaceCharacter) ? " " : shown, token.start(), token.end());
  }

  /**
   * Adds what a part of the HTML shows. A space after a space, or at the start
   * of a block, isn't shown: the one before it takes its HTML in, or keeps its
   * place when a tag stands between them.
   *
   * @param shown what is shown
   * @param start where its HTML starts
   * @param end where its HTML ends, exclusive
   */
  private void append(String shown, int start, int end) {
    int last = text.length() - 1;
    if (" ".equals(shown)) {
      if (last < 0 || text.charAt(last) == BLOCK_END) {
        return;
      } else if (text.charAt(last) == ' ') {
        if (ends[last] == start) {
          ends[last] = end;
        } else {
          repeats.computeIfAbsent(last, index -> new ArrayList<>()).add(new NoteSourceEdit(start, end, ""));
        }
        return;
      }
    }
    int length = text.length() + shown.length();
    if (length > starts.length) {
      starts = Arrays.copyOf(starts, length * 2);
      ends = Arrays.copyOf(ends, length * 2);
    }
    Arrays.fill(starts, text.length(), length, start);
    Arrays.fill(ends, text.length(), length, end);
    text.append(shown);
  }

  /**
   * Pairs each closing tag with the last opening one of its name still open. A
   * tag with no pair (an image, a tag the HTML never closes) makes no element.
   */
  private void pairTags() {
    Deque<NoteHtmlTag> opened = new ArrayDeque<>();
    for (NoteHtmlTag tag : tags) {
      if (!tag.closing()) {
        opened.push(tag);
        continue;
      }
      Iterator<NoteHtmlTag> candidates = opened.iterator();
      while (candidates.hasNext()) {
        NoteHtmlTag candidate = candidates.next();
        if (candidate.name().equals(tag.name())) {
          candidates.remove();
          elements.add(new NoteHtmlElement(candidate, tag));
          break;
        }
      }
    }
  }

  /**
   * @param index a character of the visible text
   * @return its HTML
   */
  private String writeCharacter(int index) {
    if (breaks.containsKey(index)) {
      return "<br />".repeat(breaks.get(index));
    }
    String source = html.substring(starts[index], ends[index]);
    if ("<".equals(source)) {
      return "&lt;";
    }
    return "&".equals(source) ? "&amp;" : source;
  }

  /**
   * @param character a character
   * @return whether it shows as a space, one that doesn't break included
   */
  private static boolean isSpaceCharacter(int character) {
    return Character.isWhitespace(character) || Character.isSpaceChar(character);
  }

  /**
   * @param text a text
   * @param index a place between two of its characters
   * @return whether it is within the name of a mention
   */
  private static boolean isInsideMention(String text, int index) {
    int start = index;
    while (start > 0 && text.charAt(start - 1) != ' ' && text.charAt(start - 1) != BLOCK_END) {
      start--;
    }
    Matcher mention = MENTION.matcher(text).region(start, text.length());
    while (mention.find() && mention.start() < index) {
      if (mention.end() > index) {
        return true;
      }
    }
    return false;
  }

  /**
   * @param character a character of the visible text
   * @return whether it is a space or the end of a block
   */
  private static boolean isSeparator(char character) {
    return character == ' ' || character == BLOCK_END;
  }

  /**
   * @param text a text
   * @param index a place between two of its characters
   * @return whether a letter or a digit stands on both sides of it
   */
  private static boolean isInsideWord(String text, int index) {
    return index > 0 && index < text.length() && Character.isLetterOrDigit(text.codePointBefore(index))
           && Character.isLetterOrDigit(text.codePointAt(index));
  }

}
