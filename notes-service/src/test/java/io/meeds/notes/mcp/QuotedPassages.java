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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.parser.Parser;

/**
 * Cuts the passages a model may quote from a note as get_note returns it, and
 * counts where each one stands in the note as stored, in three ways: word for
 * word, with the special characters decoded, and by its visible words
 * (EXO-98465). The third is the candidate for the tool that writes one change.
 */
final class QuotedPassages {

  /** A block holding text, up to its end or to the list nested in it. */
  private static final Pattern BLOCK_TEXT = Pattern.compile("<(p|h[1-6]|li|td|th|figcaption|code)\\b[^>]*>([\\s\\S]*?)(?=</\\1>|<ul>)");

  private static final Pattern BLOCK_TAG  =
                                         Pattern.compile("</?(?:p|h[1-6]|li|ul|ol|td|th|tr|table|thead|tbody|blockquote|pre|figure|figcaption|div)\\b[\\s\\S]*");

  /** A tag, a character reference or one character. */
  private static final Pattern TOKEN      = Pattern.compile("<[^>]+>|&(?:#\\d+|#[xX][0-9a-fA-F]+|\\w+);|[\\s\\S]");

  private static final String  SENTENCE   = "(?<=[.!?]) +(?=[A-ZÀ-Ý<@])";

  private static final char    BLOCK_END  = '\u0000';

  private QuotedPassages() {
  }

  static List<String> of(String html) {
    List<String> passages = new ArrayList<>();
    Matcher block = BLOCK_TEXT.matcher(html);
    while (block.find()) {
      String text = block.group(2).trim();
      if (!words(text).isEmpty()) {
        passages.addAll(Stream.concat(Stream.of(text), Arrays.stream(text.split(SENTENCE))).toList());
      }
    }
    return passages.stream().distinct().toList();
  }

  static int countWordForWord(String stored, String passage) {
    return StringUtils.countMatches(stored, passage);
  }

  static int countDecoded(String stored, String passage) {
    return StringUtils.countMatches(Parser.unescapeEntities(stored, false), Parser.unescapeEntities(passage, false));
  }

  static int countVisibleWords(String stored, String passage) {
    return StringUtils.countMatches(visible(stored), words(passage));
  }

  private static String words(String html) {
    return Arrays.stream(visible(html).replace(BLOCK_END, ' ').split(" ")).filter(StringUtils::isNotEmpty).collect(Collectors.joining(" "));
  }

  /**
   * The text a reader sees, its blocks kept apart so that a passage never
   * spans two of them, every run of spaces, non-breaking ones included, as one.
   */
  private static String visible(String html) {
    StringBuilder text = new StringBuilder();
    Matcher token = TOKEN.matcher(html);
    while (token.find()) {
      String value = token.group();
      if (value.length() > 1 && value.charAt(0) == '<') {
        if (BLOCK_TAG.matcher(value).matches()) {
          text.append(BLOCK_END);
        }
        continue;
      }
      String shown = value.length() > 1 && value.charAt(0) == '&' ? Parser.unescapeEntities(value, false) : value;
      if (StringUtils.isBlank(shown) || "\u00a0".equals(shown)) {
        char last = text.isEmpty() ? ' ' : text.charAt(text.length() - 1);
        if (last != ' ' && last != BLOCK_END) {
          text.append(' ');
        }
      } else {
        text.append(shown);
      }
    }
    return text.toString();
  }

}
