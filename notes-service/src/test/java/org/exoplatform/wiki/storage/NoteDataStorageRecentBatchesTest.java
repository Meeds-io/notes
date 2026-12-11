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
package org.exoplatform.wiki.storage;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import org.exoplatform.wiki.jpa.dao.DraftPageDAO;
import org.exoplatform.wiki.jpa.dao.PageDAO;
import org.exoplatform.wiki.jpa.dao.PageMoveDAO;
import org.exoplatform.wiki.jpa.dao.PageVersionDAO;
import org.exoplatform.wiki.jpa.dao.TemplateDAO;
import org.exoplatform.wiki.jpa.dao.WikiDAO;
import org.exoplatform.wiki.jpa.entity.PageEntity;
import org.exoplatform.wiki.model.Page;

/**
 * Pins the batch loop of {@link NoteDataStorage#getRecentPagesOfWiki}, with a
 * mocked {@link PageDAO} that answers by offset, so that a loop that doesn't
 * advance or doesn't stop fails instead of hanging.
 */
public class NoteDataStorageRecentBatchesTest {

  private static final long HOME_ID = 1L;

  private static final Date SINCE   = new Date(1_796_860_800_000L);

  /**
   * Two full batches of pages outside the tree, then a short batch holding
   * the two notes of the tree: with a limit of 2 the loop asks offsets 0, 50
   * and 100, in that order and once each, and returns those two notes. The DAO
   * fails the test on a repeated offset or a fourth call.
   * Mutants: the offset not advanced (a repeated offset), the loop continued
   * after a short batch ({@code == batchSize} replaced by true: a fourth
   * call), the limit counted on the candidates read instead of the notes
   * accepted (no note returned).
   */
  @Test
  public void batchesAreFollowedUntilTheLimitIsFilled() {
    PageDAO pageDAO = mock(PageDAO.class);
    List<Integer> offsets = new ArrayList<>();
    when(pageDAO.getRecentPagesOfWiki(any(), any(), any(), anyInt(), anyInt())).thenAnswer(invocation -> {
      int offset = invocation.getArgument(3);
      assertEquals("a fourth call", offsets.size() < 3, true);
      assertEquals("a repeated offset " + offset, false, offsets.contains(offset));
      offsets.add(offset);
      if (offset == 0) {
        return outOfTree(100, 50);
      } else if (offset == 50) {
        return outOfTree(200, 50);
      } else {
        return List.of(inTree(10), inTree(11));
      }
    });

    List<Page> pages = recent(pageDAO, 2);

    assertEquals(List.of("10", "11"), pages.stream().map(Page::getId).toList());
    InOrder order = inOrder(pageDAO);
    order.verify(pageDAO).getRecentPagesOfWiki("group", "/spaces/a", SINCE, 0, 50);
    order.verify(pageDAO).getRecentPagesOfWiki("group", "/spaces/a", SINCE, 50, 50);
    order.verify(pageDAO).getRecentPagesOfWiki("group", "/spaces/a", SINCE, 100, 50);
    verify(pageDAO, times(3)).getRecentPagesOfWiki(any(), any(), any(), anyInt(), anyInt());
  }

  /**
   * A limit above the matches ends the loop on the short batch: offsets 0 and
   * 50 only, the notes found returned. Mutants: {@code == batchSize} replaced
   * by true (a third call, which the DAO refuses), the loop ended on the
   * first batch.
   */
  @Test
  public void aShortBatchEndsTheLoopWhateverTheLimit() {
    PageDAO pageDAO = mock(PageDAO.class);
    AtomicInteger calls = new AtomicInteger();
    when(pageDAO.getRecentPagesOfWiki(any(), any(), any(), anyInt(), anyInt())).thenAnswer(invocation -> {
      int offset = invocation.getArgument(3);
      assertEquals("a third call", true, calls.incrementAndGet() <= 2);
      return offset == 0 ? outOfTree(100, 50) : List.of(inTree(10), inTree(11));
    });

    List<Page> pages = recent(pageDAO, 5);

    assertEquals(List.of("10", "11"), pages.stream().map(Page::getId).toList());
    verify(pageDAO).getRecentPagesOfWiki(eq("group"), eq("/spaces/a"), eq(SINCE), eq(0), eq(50));
    verify(pageDAO).getRecentPagesOfWiki(eq("group"), eq("/spaces/a"), eq(SINCE), eq(50), eq(50));
    verify(pageDAO, times(2)).getRecentPagesOfWiki(any(), any(), any(), anyInt(), anyInt());
  }

  /**
   * @param pageDAO the DAO that answers the batches
   * @param limit the limit asked
   * @return what the storage returns for the notebook, the conversion to a
   *         page being reduced to the page id
   */
  private static List<Page> recent(PageDAO pageDAO, int limit) {
    NoteDataStorage storage = new NoteDataStorage(mock(WikiDAO.class),
                                                  pageDAO,
                                                  mock(DraftPageDAO.class),
                                                  mock(PageVersionDAO.class),
                                                  mock(PageMoveDAO.class),
                                                  mock(TemplateDAO.class));
    try (MockedStatic<EntityConverter> converter = mockStatic(EntityConverter.class)) {
      converter.when(() -> EntityConverter.convertPageEntityToPage(any(PageEntity.class))).thenAnswer(invocation -> {
        Page page = new Page();
        page.setId(String.valueOf(invocation.<PageEntity> getArgument(0).getId()));
        return page;
      });
      return storage.getRecentPagesOfWiki("group", "/spaces/a", HOME_ID, SINCE, limit);
    }
  }

  /**
   * @param firstId the id of the first page
   * @param count how many pages
   * @return parentless pages, which are not in the home note's tree
   */
  private static List<PageEntity> outOfTree(long firstId, int count) {
    List<PageEntity> pages = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      PageEntity page = new PageEntity();
      page.setId(firstId + i);
      pages.add(page);
    }
    return pages;
  }

  /**
   * @param id the page id
   * @return a page whose parent is the home note
   */
  private static PageEntity inTree(long id) {
    PageEntity home = new PageEntity();
    home.setId(HOME_ID);
    PageEntity page = new PageEntity();
    page.setId(id);
    page.setParentPage(home);
    return page;
  }

}
