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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.time.Instant;
import java.time.ZoneId;

import org.junit.Test;

/**
 * Pins how {@code get_space_note_tree} reads the {@code since} argument.
 */
public class NoteMcpToolSinceTest {

  private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

  /**
   * A date alone is the start of that day, and a date-time without an
   * offset is read, in the user's time zone, not in UTC nor in the server's.
   * Mutants: the zone ignored, the date read as the end of the day, the value
   * not trimmed.
   */
  @Test
  public void aDateOrADateTimeWithoutOffsetIsReadInTheUsersZone() {
    assertEquals(Instant.parse("2026-12-09T23:00:00Z").toEpochMilli(), NoteMcpTool.parseSince("2026-12-10", PARIS).getTime());
    assertEquals(Instant.parse("2026-12-09T23:00:00Z").toEpochMilli(), NoteMcpTool.parseSince(" 2026-12-10 ", PARIS).getTime());
    assertEquals(Instant.parse("2026-12-10T07:30:00Z").toEpochMilli(),
                 NoteMcpTool.parseSince("2026-12-10T08:30:00", PARIS).getTime());
    assertEquals(Instant.parse("2026-12-10T08:30:00Z").toEpochMilli(),
                 NoteMcpTool.parseSince("2026-12-10T08:30:00", ZoneId.of("UTC")).getTime());
  }

  /**
   * A date-time that carries {@code Z} or an offset is that instant whatever
   * the user's zone. Mutants: the offset dropped and the zone applied.
   */
  @Test
  public void aDateTimeWithAnOffsetKeepsIt() {
    assertEquals(Instant.parse("2026-12-10T08:30:00Z").toEpochMilli(),
                 NoteMcpTool.parseSince("2026-12-10T08:30:00Z", PARIS).getTime());
    assertEquals(Instant.parse("2026-12-10T06:30:00Z").toEpochMilli(),
                 NoteMcpTool.parseSince("2026-12-10T08:30:00+02:00", ZoneId.of("Asia/Tokyo")).getTime());
  }

  /**
   * What is not a date is refused with a message naming the expected forms,
   * not read as something else, with an offset or without: the kernel's
   * lenient parser would read 25:00:00Z as the next day. Mutants: a lenient
   * fallback to the epoch or to now, the offset path through that parser.
   */
  @Test
  public void aValueThatIsNotADateIsRefused() {
    for (String bad : new String[] { "yesterday", "2026-13-45", "10/12/2026", "2026-12-10T25:00:00",
        "2026-12-10T25:00:00Z", "2026-13-10T08:30:00+02:00", "2026-12-10T08:30:00+25:00",
        "2026-12-10T08:30:00+0200", "2026-12-10T08:30:00+02" }) {
      IllegalArgumentException e = assertThrows(bad, IllegalArgumentException.class, () -> NoteMcpTool.parseSince(bad, PARIS));
      assertEquals("'since' must be a date YYYY-MM-DD or an ISO-8601 date-time, got '" + bad + "'", e.getMessage());
    }
  }

}
