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
package io.meeds.notes.plugin;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import org.exoplatform.commons.ObjectAlreadyExistsException;
import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.model.Page;

import io.meeds.layout.model.EmailBlock;
import io.meeds.layout.model.EmailRenderContext;
import io.meeds.layout.model.EmailRendererSettingContext;
import io.meeds.layout.plugin.EmailRendererPlugin;
import io.meeds.notes.model.NotePageData;
import io.meeds.notes.service.NotePageViewService;
import io.meeds.social.cms.model.CMSSetting;
import io.meeds.social.cms.service.CMSService;
import io.meeds.social.hidden.service.HiddenApplicationService;
import io.meeds.social.util.JsonUtils;

/**
 * Block of content's answers to the newsletter module: its setting is a CMS
 * setting of type {@link NotePageViewService#CMS_CONTENT_TYPE} whose content is
 * the note named after it.
 */
@Service
@Profile("layout")
public class NotePageViewEmailRendererPlugin implements EmailRendererPlugin {

  public static final String       APPLICATION_KEY      = "notes/NotePageView";

  public static final String       DATA_INIT_PREFERENCE = "data.init";

  public static final String       NAME_PREFERENCE      = "name";

  @Autowired
  private CMSService               cmsService;

  @Autowired
  private NotePageViewService      notePageViewService;

  @Autowired
  private HiddenApplicationService hiddenApplicationService;

  @Override
  public String getApplicationKey() {
    return APPLICATION_KEY;
  }

  @Override
  public String getSettingType() {
    return NotePageViewService.CMS_CONTENT_TYPE;
  }

  @Override
  public String getSettingPageReference(String settingName) {
    CMSSetting setting = cmsService.getSetting(NotePageViewService.CMS_CONTENT_TYPE, settingName);
    return setting == null ? null : setting.getPageReference();
  }

  @Override
  public List<String> getSettingNames(String pageReference) {
    return cmsService.getSettingsByTypeAndPageReference(NotePageViewService.CMS_CONTENT_TYPE, pageReference)
                     .stream()
                     .map(CMSSetting::getName)
                     .toList();
  }

  /**
   * The note's content as it is stored: the newsletter module copies its
   * pictures, resolves its content links and makes its text
   */
  @Override
  public EmailBlock render(EmailRenderContext context) {
    String name = context.preferences().get(NAME_PREFERENCE);
    if (StringUtils.isBlank(name)) {
      return null;
    }
    try {
      Page page = notePageViewService.getNotePage(name, context.locale().toString(), context.identity());
      return page == null || StringUtils.isBlank(page.getContent()) ? null : new EmailBlock(page.getContent(), null, null);
    } catch (IllegalAccessException _) {
      return null;
    }
  }

  /**
   * Records the setting, then imports the window's {@code data.init}, as
   * {@code NotePageViewPortlet} does at a first render
   */
  @Override
  public String createSetting(EmailRendererSettingContext context) {
    String name = saveSettingName(context);
    String data = context.getPreferences() == null ? null : context.getPreferences().get(DATA_INIT_PREFERENCE);
    if (StringUtils.isNotBlank(data)) {
      notePageViewService.savePageData(name, JsonUtils.fromJsonString(data, NotePageData.class));
    }
    return name;
  }

  /**
   * Copies the note in every published language with its attachments, then
   * the hide option and the hidden choices, which the note copy does not carry
   */
  @Override
  public String copySetting(String sourceSettingName,
                            EmailRendererSettingContext context) throws IllegalAccessException, ObjectNotFoundException {
    if (!cmsService.isSettingNameExists(NotePageViewService.CMS_CONTENT_TYPE, sourceSettingName)) {
      throw new ObjectNotFoundException(String.format("Block of content %s doesn't exist", sourceSettingName));
    } else if (!cmsService.hasAccessPermission(context.getIdentity(), NotePageViewService.CMS_CONTENT_TYPE, sourceSettingName)) {
      throw new IllegalAccessException(String.format("Block of content %s isn't readable by the user", sourceSettingName));
    }
    String name = saveSettingName(context);
    notePageViewService.copyNotePage(sourceSettingName, name, context.getIdentity());
    hiddenApplicationService.setHideAllowed(NotePageViewService.CMS_CONTENT_TYPE,
                                            name,
                                            hiddenApplicationService.isHideAllowed(NotePageViewService.CMS_CONTENT_TYPE,
                                                                                   sourceSettingName));
    hiddenApplicationService.copyHiddenChoices(NotePageViewService.CMS_CONTENT_TYPE, sourceSettingName, name);
    return name;
  }

  @Override
  public void deleteSetting(String settingName, Identity identity) throws IllegalAccessException, ObjectNotFoundException {
    notePageViewService.deleteNotePage(settingName, identity);
  }

  private String saveSettingName(EmailRendererSettingContext context) {
    String name = context.getSettingName();
    try {
      cmsService.saveSettingName(NotePageViewService.CMS_CONTENT_TYPE,
                                 name,
                                 context.getPageReference(),
                                 context.getSpaceId(),
                                 context.getIdentityId());
    } catch (ObjectAlreadyExistsException e) {
      throw new IllegalStateException(String.format("Block of content setting %s already exists", name), e);
    }
    return name;
  }

}
