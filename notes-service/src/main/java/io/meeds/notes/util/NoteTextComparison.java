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
import java.util.List;
import java.util.function.IntPredicate;

import io.meeds.notes.model.NoteTextDifference;
import io.meeds.notes.model.NoteTextToken;

/**
 * Compares two texts word by word (EXO-98465).
 */
public final class NoteTextComparison {

  /** The most pairs of words compared one by one; past it, one part is replaced. */
  private static final long MAX_COMPARED = 4_000_000;

  /**
   * Holds static methods only.
   */
  private NoteTextComparison() {
  }

  /**
   * Finds what differs between two texts. Two differences with a lone space
   * between them make one: a space is no sign that the words around it match.
   *
   * @param oldTokens the first text
   * @param newTokens the second one
   * @param loneSpace tells, by its place in the first text, whether a space
   *          stands alone, with no line break the words must stay around
   * @return the differences, in order
   */
  public static List<NoteTextDifference> compare(List<NoteTextToken> oldTokens,
                                                 List<NoteTextToken> newTokens,
                                                 IntPredicate loneSpace) {
    int shortest = Math.min(oldTokens.size(), newTokens.size());
    int prefix = 0;
    while (prefix < shortest && oldTokens.get(prefix).equals(newTokens.get(prefix))) {
      prefix++;
    }
    int suffix = 0;
    while (suffix < shortest - prefix
           && oldTokens.get(oldTokens.size() - 1 - suffix).equals(newTokens.get(newTokens.size() - 1 - suffix))) {
      suffix++;
    }
    List<NoteTextToken> oldPart = oldTokens.subList(prefix, oldTokens.size() - suffix);
    List<NoteTextToken> newPart = newTokens.subList(prefix, newTokens.size() - suffix);
    int start = lengthOf(oldTokens.subList(0, prefix));
    if ((long) oldPart.size() * newPart.size() > MAX_COMPARED) {
      return List.of(new NoteTextDifference(start, start + lengthOf(oldPart), start, start + lengthOf(newPart)));
    }
    return merge(walk(oldPart, newPart, start), oldTokens, loneSpace);
  }

  /**
   * Walks two texts along the longest run of words they share.
   *
   * @param oldPart the first text
   * @param newPart the second one
   * @param start how many characters come before both
   * @return the differences, in order
   */
  private static List<NoteTextDifference> walk(List<NoteTextToken> oldPart, List<NoteTextToken> newPart, int start) {
    int[][] common = new int[oldPart.size() + 1][newPart.size() + 1];
    for (int i = oldPart.size() - 1; i >= 0; i--) {
      for (int j = newPart.size() - 1; j >= 0; j--) {
        common[i][j] = oldPart.get(i).equals(newPart.get(j)) ? common[i + 1][j + 1] + 1
                                                             : Math.max(common[i + 1][j], common[i][j + 1]);
      }
    }
    List<NoteTextDifference> differences = new ArrayList<>();
    int oldPlace = start;
    int newPlace = start;
    int oldStart = start;
    int newStart = start;
    int i = 0;
    int j = 0;
    while (i < oldPart.size() || j < newPart.size()) {
      if (i < oldPart.size() && j < newPart.size() && oldPart.get(i).equals(newPart.get(j))) {
        addDifference(differences, oldStart, oldPlace, newStart, newPlace);
        oldPlace += oldPart.get(i++).text().length();
        newPlace += newPart.get(j++).text().length();
        oldStart = oldPlace;
        newStart = newPlace;
      } else if (j == newPart.size() || i < oldPart.size() && common[i + 1][j] >= common[i][j + 1]) {
        oldPlace += oldPart.get(i++).text().length();
      } else {
        newPlace += newPart.get(j++).text().length();
      }
    }
    addDifference(differences, oldStart, oldPlace, newStart, newPlace);
    return differences;
  }

  /**
   * Adds a difference, unless it is empty.
   *
   * @param differences where it is added
   * @param oldFrom where it starts in the first text
   * @param oldTo where it ends there
   * @param newFrom where it starts in the second text
   * @param newTo where it ends there
   */
  private static void addDifference(List<NoteTextDifference> differences, int oldFrom, int oldTo, int newFrom, int newTo) {
    if (oldTo > oldFrom || newTo > newFrom) {
      differences.add(new NoteTextDifference(oldFrom, oldTo, newFrom, newTo));
    }
  }

  /**
   * Joins the differences that only a space parts.
   *
   * @param differences the differences, in order
   * @param oldTokens the first text
   * @param loneSpace tells whether a space of it stands alone
   * @return the joined ones
   */
  private static List<NoteTextDifference> merge(List<NoteTextDifference> differences,
                                                List<NoteTextToken> oldTokens,
                                                IntPredicate loneSpace) {
    StringBuilder text = new StringBuilder();
    oldTokens.forEach(token -> text.append(token.text()));
    List<NoteTextDifference> merged = new ArrayList<>();
    for (NoteTextDifference difference : differences) {
      NoteTextDifference last = merged.isEmpty() ? null : merged.getLast();
      if (last != null && text.substring(last.oldTo(), difference.oldFrom()).isBlank() && loneSpace.test(last.oldTo())) {
        merged.set(merged.size() - 1,
                   new NoteTextDifference(last.oldFrom(), difference.oldTo(), last.newFrom(), difference.newTo()));
      } else {
        merged.add(difference);
      }
    }
    return merged;
  }

  /**
   * @param tokens words
   * @return how many characters they have
   */
  private static int lengthOf(List<NoteTextToken> tokens) {
    return tokens.stream().mapToInt(token -> token.text().length()).sum();
  }

}
