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
package org.exoplatform.wiki.utils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import org.exoplatform.commons.api.notification.NotificationContext;
import org.exoplatform.commons.api.notification.command.NotificationCommand;
import org.exoplatform.commons.api.notification.command.NotificationExecutor;
import org.exoplatform.commons.notification.impl.NotificationContextImpl;
import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.model.Profile;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.social.core.storage.api.IdentityStorage;
import org.exoplatform.social.core.utils.MentionUtils;
import org.exoplatform.social.notification.LinkProviderUtils;
import org.exoplatform.wiki.model.Page;

import io.meeds.notes.notifications.plugin.MentionInNoteNotificationPlugin;

@ExtendWith(MockitoExtension.class)
class UtilsMentionNotificationTest {

  private static final String AUTHOR = "john";

  @Mock
  private SpaceService        spaceService;

  @Mock
  private IdentityManager     identityManager;

  @Mock
  private IdentityStorage     identityStorage;

  /**
   * A personal note's text holding an email address matches the mention
   * pattern, but the note belongs to no space: no notification is built. The
   * collaborators the method reaches before the space are answered, so that
   * reverting the guard fails on reading the missing space's id, as on a
   * server, and not on an unanswered call.
   */
  @Test
  void personalNoteWithAnEmailAddressSendsNoMentionNotification() {
    Page note = note(AUTHOR, "Write to john.doe@example.com");
    when(spaceService.getSpaceByGroupId(AUTHOR)).thenReturn(null);
    Identity authorIdentity = mock(Identity.class);
    lenient().when(authorIdentity.getProfile()).thenReturn(mock(Profile.class));
    lenient().when(identityManager.getOrCreateUserIdentity(AUTHOR)).thenReturn(authorIdentity);
    NotificationContext context = mock(NotificationContext.class, RETURNS_SELF);

    try (MockedStatic<CommonsUtils> commonsUtils = mockStatic(CommonsUtils.class);
        MockedStatic<LinkProviderUtils> linkProviderUtils = mockStatic(LinkProviderUtils.class);
        MockedStatic<MentionUtils> mentionUtils = mockStatic(MentionUtils.class);
        MockedStatic<NotificationContextImpl> notificationContext = mockStatic(NotificationContextImpl.class)) {
      commonsUtils.when(() -> CommonsUtils.getService(SpaceService.class)).thenReturn(spaceService);
      commonsUtils.when(() -> CommonsUtils.getService(IdentityManager.class)).thenReturn(identityManager);
      notificationContext.when(NotificationContextImpl::cloneInstance).thenReturn(context);

      assertDoesNotThrow(() -> Utils.sendMentionInNoteNotification(note, null, AUTHOR));

      notificationContext.verify(NotificationContextImpl::cloneInstance, never());
    }
  }

  /**
   * A space note still builds and sends the mention notification, carrying the
   * space's id: the guard skips only the notes that belong to no space.
   */
  @Test
  void spaceNoteSendsTheMentionNotificationWithTheSpaceId() {
    String spaceGroupId = "/spaces/team";
    Page note = note(spaceGroupId, "A note for the team");
    Space space = new Space();
    space.setId("3");
    space.setPrettyName("team");
    when(spaceService.getSpaceByGroupId(spaceGroupId)).thenReturn(space);
    Identity authorIdentity = mock(Identity.class);
    Profile authorProfile = mock(Profile.class);
    when(authorIdentity.getProfile()).thenReturn(authorProfile);
    when(identityManager.getOrCreateUserIdentity(AUTHOR)).thenReturn(authorIdentity);

    NotificationContext context = mock(NotificationContext.class, RETURNS_SELF);
    NotificationExecutor executor = mock(NotificationExecutor.class);
    NotificationCommand command = mock(NotificationCommand.class);
    when(context.makeCommand(any())).thenReturn(command);
    when(context.getNotificationExecutor()).thenReturn(executor);
    when(executor.with(command)).thenReturn(executor);

    try (MockedStatic<CommonsUtils> commonsUtils = mockStatic(CommonsUtils.class);
        MockedStatic<LinkProviderUtils> linkProviderUtils = mockStatic(LinkProviderUtils.class);
        MockedStatic<NotificationContextImpl> notificationContext = mockStatic(NotificationContextImpl.class)) {
      commonsUtils.when(() -> CommonsUtils.getService(SpaceService.class)).thenReturn(spaceService);
      commonsUtils.when(() -> CommonsUtils.getService(IdentityManager.class)).thenReturn(identityManager);
      commonsUtils.when(() -> CommonsUtils.getService(IdentityStorage.class)).thenReturn(identityStorage);
      linkProviderUtils.when(() -> LinkProviderUtils.getUserAvatarUrl(authorProfile)).thenReturn("/avatar/john");
      notificationContext.when(NotificationContextImpl::cloneInstance).thenReturn(context);

      Utils.sendMentionInNoteNotification(note, null, AUTHOR);

      verify(context).append(MentionInNoteNotificationPlugin.SPACE_ID, "3");
      verify(executor).execute(context);
    }
  }

  private Page note(String wikiOwner, String content) {
    Page note = new Page("mentionNote", "Mention note");
    note.setAuthor(AUTHOR);
    note.setWikiOwner(wikiOwner);
    note.setContent(content);
    return note;
  }
}
