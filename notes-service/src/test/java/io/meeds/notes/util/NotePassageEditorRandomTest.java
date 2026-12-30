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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.junit.jupiter.api.Test;

import io.meeds.notes.constant.NotePassageRefusal;
import io.meeds.notes.model.NotePassageChange;
import io.meeds.notes.model.NotePassageChanges;

/**
 * Makes thousands of random changes, always the same ones, in small random
 * notes (EXO-98465). A change made must leave every word, image, line break and
 * link where a list of the note's pieces, changed apart, says; the notes are
 * read by jsoup, not by the code under test. A refused change must leave the
 * note as it was.
 */
class NotePassageEditorRandomTest {

  private static final int    CHANGES = 4_000;

  private static final String BREAK   = "br";

  private static final String IMAGE   = "img";

  /** How many words were made, so that no two are the same. */
  private int                 made;

  @Test
  void aChangeQuotedWithItsTagsKeepsEverythingAtItsPlace() {
    Random random = new Random(98465);
    int accepted = 0;
    for (int i = 0; i < CHANGES; i++) {
      accepted += change(random, true);
    }
    assertTrue(accepted > CHANGES / 4, "Only " + accepted + " changes made");
  }

  @Test
  void aChangeQuotedAsPlainTextKeepsEverythingAtItsPlace() {
    Random random = new Random(56489);
    int accepted = 0;
    for (int i = 0; i < CHANGES; i++) {
      accepted += change(random, false);
    }
    assertTrue(accepted > CHANGES / 4, "Only " + accepted + " changes made");
  }

  /**
   * Makes one random change in one random note, and checks the note.
   *
   * @param random gives the note and the change
   * @param tagged whether the passage is quoted with its tags: any change is
   *          then tried. Without them, words are only replaced one by one, as
   *          nothing else has one right place for sure
   * @return 1 when the change is made, 0 when it is refused
   */
  private int change(Random random, boolean tagged) {
    made = 0;
    List<NotePiece> note = makeNote(random);
    List<Integer> words = IntStream.range(0, note.size()).filter(index -> note.get(index).isWord()).boxed().toList();
    int first = random.nextInt(words.size());
    int from = words.get(first);
    int to = words.get(Math.min(words.size() - 1, first + random.nextInt(5))) + 1;
    List<NotePiece> passage = note.subList(from, to);
    List<NotePiece> newText = tagged ? edit(passage, random) : replaceWords(passage, random);
    String stored = "<p>" + write(note, random) + "</p>";
    String quoted = tagged ? write(passage, null) : writePlain(passage);
    String proposed = tagged ? write(newText, null) : writePlain(newText);
    String message = stored + "\n" + quoted + "\n" + proposed;
    assertEquals(describe(note, true), read(stored, true), message);

    NotePassageChanges changes = NotePassageEditor.apply(stored, List.of(new NotePassageChange(quoted, proposed, false)));
    if (passage.stream().anyMatch(piece -> IMAGE.equals(piece.kind()))) {
      assertEquals(Map.of(0, NotePassageRefusal.IMAGE_WITHIN), changes.refusals(), message);
    }
    if (!changes.refusals().isEmpty()) {
      assertEquals(stored, changes.content(), message);
      return 0;
    }
    List<NotePiece> expected = new ArrayList<>(note.subList(0, from));
    expected.addAll(newText);
    expected.addAll(note.subList(to, note.size()));
    // a plain quote says nothing of the bold
    assertEquals(describe(expected, tagged), read(changes.content(), tagged), message);
    assertEquals(readImageLinks(stored), readImageLinks(changes.content()), message);
    return 1;
  }

  private List<NotePiece> makeNote(Random random) {
    List<NotePiece> note = new ArrayList<>();
    String link = null;
    boolean bold = false;
    int size = 4 + random.nextInt(8);
    for (int i = 0; i < size; i++) {
      if (random.nextInt(3) == 0) {
        link = random.nextInt(2) == 0 ? "/n/" + i : null;
      }
      if (random.nextInt(3) == 0) {
        bold = !bold;
      }
      int kind = random.nextInt(10);
      if (kind == 0) {
        note.add(new NotePiece(IMAGE, "/i/" + i, null, false));
      } else if (kind == 1) {
        note.add(new NotePiece(BREAK, "", null, false));
      }
      note.add(makeWord(link, bold));
    }
    if (random.nextInt(5) == 0) {
      note.add(new NotePiece(IMAGE, "/i/last", null, false));
    }
    return note;
  }

  private NotePiece makeWord(String link, boolean bold) {
    return new NotePiece("word", "w" + made++ + "x", link, bold);
  }

  /**
   * @return the passage with words replaced, added, deleted or made bold or
   *         plain; its first and last words are never deleted
   */
  private List<NotePiece> edit(List<NotePiece> passage, Random random) {
    List<NotePiece> edited = new ArrayList<>();
    for (int i = 0; i < passage.size(); i++) {
      NotePiece piece = passage.get(i);
      boolean edge = i == 0 || i == passage.size() - 1;
      if (random.nextInt(6) == 0) {
        edited.add(random.nextBoolean() ? makeWord(null, false) : makeWord(piece.link(), piece.bold()));
      }
      int action = piece.isWord() ? random.nextInt(8) : 7;
      if (action < 2) {
        edited.add(makeWord(piece.link(), piece.bold()));
      } else if (action == 2) {
        edited.add(new NotePiece(piece.kind(), piece.value(), piece.link(), !piece.bold()));
      } else if (action > 3 || edge) {
        edited.add(piece);
      }
    }
    if (random.nextInt(6) == 0) {
      edited.add(makeWord(null, false));
    }
    return edited;
  }

  private List<NotePiece> replaceWords(List<NotePiece> passage, Random random) {
    return passage.stream()
                  .map(piece -> piece.isWord() && random.nextInt(3) == 0 ? makeWord(piece.link(), piece.bold()) : piece)
                  .toList();
  }

  private static String writePlain(List<NotePiece> pieces) {
    return pieces.stream().filter(NotePiece::isWord).map(NotePiece::value).collect(Collectors.joining(" "));
  }

  /**
   * Writes pieces as HTML.
   *
   * @param random puts the spaces, images and line breaks on any side of the
   *          tags beside them, as notes do; null to write them outside
   */
  private static String write(List<NotePiece> pieces, Random random) {
    StringBuilder html = new StringBuilder();
    NotePiece style = null;
    boolean apart = true;
    for (int i = 0; i < pieces.size(); i++) {
      NotePiece piece = pieces.get(i);
      NotePiece next = pieces.stream().skip(i).filter(NotePiece::isWord).findFirst().orElse(null);
      boolean same = style != null && next != null && style.hasStyleOf(next);
      boolean space = i > 0 && (random == null || random.nextInt(3) > 0 || piece.isWord() && !apart);
      int side = random == null ? 1 : random.nextInt(3);
      if (space && (same || side == 0)) {
        html.append(' ');
      }
      if (!same && (piece.isWord() || random == null || random.nextBoolean())) {
        html.append(close(style));
        style = null;
        if (space && side == 1) {
          html.append(' ');
        }
        if (next != null && (piece.isWord() || random != null && random.nextBoolean())) {
          html.append(open(next));
          style = next;
        }
        if (space && side == 2) {
          html.append(' ');
        }
      } else if (space && !same && side > 0) {
        html.append(' ');
      }
      if (piece.isWord()) {
        html.append(piece.value());
        apart = false;
      } else if (IMAGE.equals(piece.kind())) {
        html.append("<img src=\"").append(piece.value()).append("\">");
        apart |= space;
      } else {
        html.append("<br>");
        apart = true;
      }
    }
    return html.append(close(style)).toString();
  }

  private static String open(NotePiece style) {
    return (style.link() == null ? "" : "<a href=\"" + style.link() + "\">") + (style.bold() ? "<b>" : "");
  }

  private static String close(NotePiece style) {
    return style == null ? "" : (style.bold() ? "</b>" : "") + (style.link() == null ? "" : "</a>");
  }

  private static String describe(List<NotePiece> pieces, boolean withBold) {
    return pieces.stream()
                 .map(piece -> piece.isWord() ? describeWord(piece.value(), piece.link(), withBold && piece.bold())
                                              : "[" + piece.kind() + piece.value() + "]")
                 .collect(Collectors.joining(" "));
  }

  private static String describeWord(String word, String link, boolean bold) {
    return word + (link == null ? "" : "(" + link + ")") + (bold ? "*" : "");
  }

  private static String read(String html, boolean withBold) {
    StringBuilder read = new StringBuilder();
    Jsoup.parseBodyFragment(html).body().traverse((node, depth) -> readNode(node, withBold, read));
    return read.toString().trim().replaceAll("\\s+", " ");
  }

  private static void readNode(Node node, boolean withBold, StringBuilder read) {
    if (node instanceof TextNode text) {
      Element parent = (Element) text.parent();
      Element link = parent.closest("a");
      boolean bold = withBold && parent.closest("b") != null;
      for (String part : text.getWholeText().splitWithDelimiters("\\s+", 0)) {
        read.append(part.isBlank() ? part : describeWord(part, link == null ? null : link.attr("href"), bold));
      }
    } else if (IMAGE.equals(node.nodeName()) || BREAK.equals(node.nodeName())) {
      read.append(" [").append(node.nodeName()).append(node.attr("src")).append("] ");
    }
  }

  private static List<String> readImageLinks(String html) {
    return Jsoup.parseBodyFragment(html)
                .select(IMAGE)
                .stream()
                .map(image -> image.closest("a") == null ? "" : image.closest("a").attr("href"))
                .toList();
  }

}
