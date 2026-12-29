/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2025 Meeds Association contact@meeds.io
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
package io.meeds.notes.service;

import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.portal.localization.LocaleContextInfoUtils;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.portal.pom.data.PageKey;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.services.resources.LocaleConfigService;
import org.exoplatform.services.resources.LocaleContextInfo;
import org.exoplatform.services.security.Identity;
import org.exoplatform.services.security.IdentityConstants;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.PageUpdateType;
import org.exoplatform.wiki.service.WikiService;
import org.exoplatform.wiki.service.plugin.WikiPageAttachmentPlugin;

import io.meeds.notes.model.NotePageData;
import io.meeds.social.cms.model.CMSSetting;
import io.meeds.social.cms.service.CMSService;
import io.meeds.social.hidden.service.HiddenApplicationService;

import lombok.SneakyThrows;

public class NotePageViewService {

  /** Message code of a save under a language the page's site does not offer */
  public static final String LANG_NOT_OFFERED = "notePageView.lang.notOffered";

  public static final String   CMS_CONTENT_TYPE             = "notePage";

  private static final Pattern NOTES_ATTACHMENT_URI_PATTERN = Pattern.compile("wikiPage/(\\d*)/(\\d*)\"");

  private static final String  DEFAULT_CONTENT_LANG         = "";

  private static final Log     LOG                          = ExoLogger.getLogger(NotePageViewService.class);

  private NoteService          noteService;

  private WikiService          noteBookService;

  private CMSService           cmsService;

  // Social's Spring service, looked up at first use: this Kernel component
  // starts before the Spring contexts
  private HiddenApplicationService hiddenApplicationService;

  private AttachmentService    attachmentService;

  private IdentityManager      identityManager;

  private UserACL              userACL;

  private LocaleConfigService  localeConfigService;

  private LayoutService        layoutService;

  public NotePageViewService(NoteService noteService,
                             WikiService noteBookService,
                             CMSService cmsService,
                             AttachmentService attachmentService,
                             IdentityManager identityManager,
                             UserACL userACL,
                             LocaleConfigService localeConfigService) {
    this.noteService = noteService;
    this.noteBookService = noteBookService;
    this.cmsService = cmsService;
    this.attachmentService = attachmentService;
    this.identityManager = identityManager;
    this.userACL = userACL;
    this.localeConfigService = localeConfigService;
  }

  /**
   * Stores whether each user may hide the block of content from its page.
   * Turning it off shows the block again to every user who hid it.
   *
   * @param name block setting name
   * @param allowed whether the block allows hiding
   * @param currentUserAclIdentity user saving the option
   * @throws ObjectNotFoundException when the block doesn't exist
   * @throws IllegalAccessException when the user can't edit the block
   */
  public void saveHideAllowed(String name,
                              boolean allowed,
                              Identity currentUserAclIdentity) throws ObjectNotFoundException, IllegalAccessException {
    if (!cmsService.isSettingNameExists(CMS_CONTENT_TYPE, name)) {
      throw new ObjectNotFoundException(String.format("Block of content %s doesn't exist", name));
    } else if (!cmsService.hasEditPermission(currentUserAclIdentity, CMS_CONTENT_TYPE, name)) {
      throw new IllegalAccessException(String.format("User %s can't edit the block of content %s",
                                                     currentUserAclIdentity == null ? IdentityConstants.ANONIM :
                                                                                    currentUserAclIdentity.getUserId(),
                                                     name));
    }
    getHiddenApplicationService().setHideAllowed(CMS_CONTENT_TYPE, name, allowed);
  }

  /**
   * @param name block setting name
   * @return true when each user may hide the block from its page
   */
  public boolean isHideAllowed(String name) {
    return getHiddenApplicationService().isHideAllowed(CMS_CONTENT_TYPE, name);
  }

  /**
   * @param name block setting name
   * @param username user reading the block
   * @return true when the block allows hiding and the user hid it
   */
  public boolean isHidden(String name, String username) {
    return isHideAllowed(name) && getHiddenApplicationService().isHidden(CMS_CONTENT_TYPE, name, username);
  }

  public Page getNotePage(String name, String lang, Identity currentUserAclIdentity) throws IllegalAccessException {
    CMSSetting setting = cmsService.getSetting(CMS_CONTENT_TYPE, name);
    if (setting == null) {
      return null;
    } else {
      if (!cmsService.hasAccessPermission(currentUserAclIdentity, CMS_CONTENT_TYPE, name)) {
        throw new IllegalAccessException("Note page isn't accessible");
      }
      return getNotePage(setting, lang);
    }
  }

  public NotePageData getNotePageData(String name) {
    Map<String, Page> pages = getNotePages(name);
    NotePageData pageData = new NotePageData();
    pageData.setPages(new HashMap<>());
    pages.entrySet()
         .forEach(e -> pageData.getPages()
                               .put(e.getKey(), e.getValue().getContent()));
    return pageData;
  }

  /**
   * Creates the note of a setting from the contents of the window's
   * {@code data.init} preference, at the window's first render, as the super
   * user: the default content, then each translation. It only creates: no
   * path of it updates a note, and a setting whose note already exists, when
   * the lookup before the creation finds it, is left untouched and its note
   * returned. No file is copied: the contents keep naming the files as they
   * were written.
   *
   * @param  name     the setting name of the note to create
   * @param  pageData the contents per language, the default content under the
   *                    empty key
   * @return          the setting's note, null when the data holds no
   *                  contents
   */
  @SneakyThrows
  public Page savePageData(String name, NotePageData pageData) {
    Map<String, String> pages = pageData.getPages();
    if (MapUtils.isEmpty(pages)) {
      return null;
    }
    Page page = createNotePage(name, pages.get(DEFAULT_CONTENT_LANG));
    if (page == null) {
      return getNotePage(cmsService.getSetting(CMS_CONTENT_TYPE, name), null);
    }
    pages.forEach((lang, content) -> {
      if (!StringUtils.equals(lang, page.getLang())) {
        try {
          page.setContent(content);
          page.setLang(lang);
          noteService.createVersionOfNote(page, userACL.getSuperUser());
        } catch (Exception e) {
          LOG.warn("Error saving SNV {} content for lang {}", name, lang, e);
        }
      }
    });
    return page;
  }

  @SneakyThrows
  public Map<String, Page> getNotePages(String name) {
    CMSSetting setting = cmsService.getSetting(CMS_CONTENT_TYPE, name);
    if (setting == null) {
      return Collections.emptyMap();
    } else {
      PageKey pageKey = getPageKey(setting);
      String noteType = pageKey.getType();
      String noteOwner = pageKey.getId();
      Page page = noteService.getNoteOfNoteBookByName(noteType, noteOwner, name);
      if (page == null) {
        return Collections.emptyMap();
      }
      Map<String, Page> pages = new HashMap<>();
      pages.put(DEFAULT_CONTENT_LANG, page);
      long pageId = Long.parseLong(page.getId());
      List<String> languages = noteService.getPageAvailableTranslationLanguages(pageId, false);
      languages.forEach(lang -> {
        if (!pages.containsKey(lang)) {
          Page pageByLang = noteService.getNoteByIdAndLang(pageId, lang);
          if (pageByLang != null) {
            pages.put(lang, pageByLang);
          }
        }
      });
      return pages;
    }
  }

  public Page getNotePage(String name, String lang) {
    CMSSetting setting = cmsService.getSetting(CMS_CONTENT_TYPE, name);
    if (setting == null) {
      return null;
    } else {
      return getNotePage(setting, lang);
    }
  }

  public Page saveNotePage(String name,
                           String content,
                           String lang,
                           Identity currentUserAclIdentity) throws IllegalAccessException, ObjectNotFoundException {
    requireEditableSetting(name, currentUserAclIdentity);
    return persistNotePage(name, content, lang, currentUserAclIdentity);
  }

  /**
   * Writes the content of the page note in a language as a new published
   * version of that language, attributed to the user, creating the
   * translation when the note holds none in that language. The language is
   * the stored form ({@code Locale.toString()}, as {@code es_ES}), whatever
   * the platform's default language. The default content and the metadata of
   * every language stay as stored; the note's update date moves and every
   * draft of the note is removed, as the drawer's save does.
   *
   * @param  name                    the setting name of the window
   * @param  content                 the content to publish in the language
   * @param  lang                    the language, in its stored form
   * @param  currentUserAclIdentity  the writing user
   * @return                         the note as read in that language
   * @throws ObjectNotFoundException when no setting carries the name
   * @throws IllegalAccessException  when the user may not edit the setting's
   *                                   page
   * @throws IllegalArgumentException when the language is blank, or when the
   *                                    note has no default content yet
   */
  public Page createNoteTranslation(String name,
                                    String content,
                                    String lang,
                                    Identity currentUserAclIdentity) throws IllegalAccessException,
                                                                     ObjectNotFoundException {
    requireEditableSetting(name, currentUserAclIdentity);
    if (StringUtils.isBlank(lang)) {
      throw new IllegalArgumentException("lang is mandatory");
    }
    PageKey pageKey = getPageKey(cmsService.getSetting(CMS_CONTENT_TYPE, name));
    Page page = getNotePage(pageKey, name, null);
    if (page == null) {
      throw new IllegalArgumentException(String.format("Note page %s has no default content yet", name));
    }
    try {
      persistNoteTranslation(page, content, lang, currentUserAclIdentity);
    } catch (WikiException e) {
      throw new IllegalStateException(String.format("Error saving note with name %s referenced in page %s in language %s",
                                                    name,
                                                    pageKey,
                                                    lang),
                                      e);
    }
    return getNotePage(pageKey, name, lang);
  }

  /**
   * Deletes a Block of content with all it holds, for one who may edit it:
   * the choices of the users who hid it and its hide option, its note for
   * good, in every language, with its versions, drafts and attachments, then
   * its setting.
   *
   * @param  name                    the setting name
   * @param  currentUserAclIdentity  the user deleting it
   * @throws ObjectNotFoundException when no setting has that name
   * @throws IllegalAccessException  when the user may not edit the setting
   */
  public void deleteNotePage(String name, Identity currentUserAclIdentity) throws ObjectNotFoundException, IllegalAccessException {
    requireEditableSetting(name, currentUserAclIdentity);
    CMSSetting setting = cmsService.getSetting(CMS_CONTENT_TYPE, name);
    getHiddenApplicationService().clearHiddenChoices(CMS_CONTENT_TYPE, name);
    getHiddenApplicationService().setHideAllowed(CMS_CONTENT_TYPE, name, false);
    Page page = getNotePage(setting, null);
    if (page != null) {
      try {
        noteService.deleteNotePermanently(page.getId());
      } catch (WikiException e) {
        throw new IllegalStateException(String.format("The note of the Block of content %s can't be deleted", name), e);
      }
    }
    cmsService.deleteSetting(currentUserAclIdentity, CMS_CONTENT_TYPE, name);
  }

  /**
   * Copies the content of a page note, in its default language and in every
   * published translation, onto the note of another setting, attributed to
   * the user: a file the source content names among the source note's
   * attachments is attached to the target note and the content copied names
   * it there. The target's content is replaced language by language; its
   * metadata and the source note stay as stored.
   *
   * @param  sourceName              the setting name of the note to copy
   * @param  newName                 the setting name of the note to write
   * @param  currentUserAclIdentity  the copying user
   * @return                         the target note's default content, null
   *                                 when the source holds no note yet
   * @throws ObjectNotFoundException when either setting does not exist
   * @throws IllegalAccessException  when the user may not read the source
   *                                   or edit the target's page
   */
  public Page copyNotePage(String sourceName,
                           String newName,
                           Identity currentUserAclIdentity) throws IllegalAccessException, ObjectNotFoundException {
    if (!cmsService.isSettingNameExists(CMS_CONTENT_TYPE, sourceName)) {
      throw new ObjectNotFoundException(String.format("CMS Setting name %s wasn't found", sourceName));
    } else if (!cmsService.hasAccessPermission(currentUserAclIdentity, CMS_CONTENT_TYPE, sourceName)) {
      throw new IllegalAccessException("Note page isn't accessible");
    }
    requireEditableSetting(newName, currentUserAclIdentity);
    Map<String, Page> sourcePages = getNotePages(sourceName);
    Page sourcePage = sourcePages.get(DEFAULT_CONTENT_LANG);
    if (sourcePage == null) {
      return null;
    }
    String sourcePageId = sourcePage.getId();
    Map<String, String> pages = new HashMap<>();
    sourcePages.forEach((lang, page) -> pages.put(lang, page.getContent()));
    long userIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(currentUserAclIdentity.getUserId()).getId());
    return writeNotePages(newName,
                          pages,
                          (pageId, content) -> clonePageAttachments(pageId,
                                                                    content,
                                                                    (oldPageId, fileId) -> StringUtils.equals(sourcePageId, oldPageId)
                                                                                           && isAttachment(oldPageId, fileId),
                                                                    userIdentityId),
                          currentUserAclIdentity);
  }

  /**
   * Writes the contents of a {@link NotePageData}, the window's
   * {@code data.init} preference, onto the note of a setting, attributed to
   * the user: the default content, then each translation. A file the
   * contents name among the attachments of a note the user can read is
   * attached to the target note by the user and the content written names it
   * there; any other named file is left as named. The preference is one any
   * editor of the page can write, so nothing is written as the super user.
   *
   * @param  name                    the setting name of the note to write
   * @param  pageData                the contents per language, the default
   *                                   content under the empty key
   * @param  currentUserAclIdentity  the importing user
   * @return                         the target note's default content, null
   *                                 when the data holds no default content
   * @throws ObjectNotFoundException when the setting does not exist
   * @throws IllegalAccessException  when the user may not edit the setting's
   *                                   page
   */
  public Page importNotePageData(String name,
                                 NotePageData pageData,
                                 Identity currentUserAclIdentity) throws IllegalAccessException, ObjectNotFoundException {
    requireEditableSetting(name, currentUserAclIdentity);
    if (pageData == null || MapUtils.isEmpty(pageData.getPages())) {
      return null;
    }
    long userIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(currentUserAclIdentity.getUserId()).getId());
    return writeNotePages(name,
                          pageData.getPages(),
                          (pageId, content) -> clonePageAttachments(pageId,
                                                                    content,
                                                                    (oldPageId, fileId) -> isReadableAttachment(oldPageId,
                                                                                                                fileId,
                                                                                                                currentUserAclIdentity),
                                                                    userIdentityId),
                          currentUserAclIdentity);
  }

  /**
   * Creates the note of a setting, owned by the system, and writes nothing on
   * a note that already exists.
   *
   * @return the created note, null when the setting's note already exists
   */
  private Page createNotePage(String name, String content) {
    CMSSetting setting = cmsService.getSetting(CMS_CONTENT_TYPE, name);
    PageKey pageKey = PageKey.create(setting.getPageReference());
    try {
      Wiki noteBook = getNote(pageKey);
      if (getNotePage(pageKey, name, null) != null) {
        return null;
      }
      createSystemNote(noteBook, name, content);
      return getNotePage(pageKey, name, null);
    } catch (Exception e) {
      throw new IllegalStateException(String.format("Error creating note with name %s referenced in page %s",
                                                    name,
                                                    pageKey),
                                      e);
    }
  }

  /**
   * Creates the note of a setting, owned by the system, through the creation
   * that takes no identity, so that the content's rights stay those of the
   * setting.
   */
  private void createSystemNote(Wiki noteBook, String name, String content) throws WikiException {
    Page page = new Page(name, name);
    page.setContent(content);
    page.setCreatedDate(new Date());
    page.setUpdatedDate(new Date());
    page.setOwner(IdentityConstants.SYSTEM);
    noteService.createNote(noteBook, noteBook.getWikiHome(), page);
  }

  /**
   * Writes the content of the page note as edited under a language. On a site
   * with languages, a language other than the site's default language writes
   * that language's version, created when missing, and leaves the default
   * content as stored; the site's default language and a blank language write
   * the default content. On a site with languages, an empty note, one
   * missing or holding no text in any language, also takes the content as
   * its default content; a blank content is never written as a version of an
   * empty note, so the editor's empty save when it opens on a block leaves it
   * empty. The site's default language writes its own version when the note
   * holds one. On a site with no languages, the default content is written
   * unless the language already has a version.
   */
  private Page persistNotePage(String name,
                            String content,
                            String lang,
                            Identity userIdentity) {
    CMSSetting setting = cmsService.getSetting(CMS_CONTENT_TYPE, name);
    String pageReference = setting.getPageReference();
    PageKey pageKey = PageKey.create(pageReference);
    try {
      Wiki noteBook = getNote(pageKey);
      Page page = getNotePage(pageKey, name, null);
      boolean noContent = isEmpty(page);
      boolean firstText = noContent && hasSiteLanguages(pageReference);
      String translationLang = getTranslationLang(pageKey, name, lang);
      boolean writeVersion = translationLang != null && !(firstText && StringUtils.isBlank(content));
      if (page == null) {
        createSystemNote(noteBook, name, content);
        page = getNotePage(pageKey, name, null);
      } else if (translationLang == null || firstText) {
        page.setLang(null);
        page.setContent(content);
        page.setUpdatedDate(new Date());
        page = noteService.updateNote(page, PageUpdateType.EDIT_PAGE_CONTENT, userIdentity);
        noteService.createVersionOfNote(page, userIdentity.getUserId());
        noteService.removeDraftOfNote(page);
      }
      if (writeVersion) {
        persistNoteTranslation(page, content, translationLang, userIdentity);
      }
      return getNotePage(pageKey, name, translationLang == null ? lang : translationLang);
    } catch (IllegalArgumentException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException(String.format("Error retrieving note with name %s referenced in page %s",
                                                    name,
                                                    pageKey),
                                      e);
    }
  }

  /**
   * @param  lang      the language the content is edited under, as the page
   *                     sends it ({@code pt-BR}) or in its stored form
   *                     ({@code pt_BR})
   * @return           the stored form of the language whose version the
   *                   content is written to, null when it is written to the
   *                   default content only
   */
  private String getTranslationLang(PageKey pageKey, String name, String lang) {
    if (StringUtils.isBlank(lang)) {
      return null;
    }
    PortalConfig site = getLayoutService().getPortalConfig(pageKey.getType(), pageKey.getId());
    List<Locale> siteLocales = LocaleContextInfoUtils.getSiteLocales(site);
    if (siteLocales.isEmpty()) {
      Page pageWithLang = getNotePage(pageKey, name, lang);
      return pageWithLang == null
             || StringUtils.isBlank(pageWithLang.getLang())
             || StringUtils.equals(getDefaultLanguage(), pageWithLang.getLang()) ? null : pageWithLang.getLang();
    }
    String storedLang = LocaleContextInfo.getLocale(lang.trim().replace('-', '_')).toString();
    if (!isSiteLanguage(siteLocales, storedLang)) {
      throw new IllegalArgumentException(LANG_NOT_OFFERED);
    } else if (!isSiteDefaultLanguage(site, siteLocales, storedLang)) {
      return storedLang;
    }
    Page pageWithLang = getNotePage(pageKey, name, storedLang);
    return pageWithLang != null && StringUtils.equals(storedLang, pageWithLang.getLang()) ? storedLang : null;
  }

  /**
   * @param  pageReference the reference of the window's page
   *                         ({@code portal::classic::home})
   * @param  lang          a language in its stored form ({@code pt_BR})
   * @return               whether the language is the default language of
   *                       the page's site: the site's when it has languages,
   *                       else the platform's
   */
  public boolean isSiteDefaultLanguage(String pageReference, String lang) {
    PortalConfig site = getSite(pageReference);
    return isSiteDefaultLanguage(site, LocaleContextInfoUtils.getSiteLocales(site), lang);
  }

  /**
   * @param  pageReference the reference of the window's page
   *                         ({@code portal::classic::home})
   * @param  lang          a language in its stored form ({@code pt_BR})
   * @return               whether the page's site offers the language: any
   *                       language when the site has no languages of its own
   */
  public boolean isSiteLanguage(String pageReference, String lang) {
    return isSiteLanguage(LocaleContextInfoUtils.getSiteLocales(getSite(pageReference)), lang);
  }

  /**
   * @param  pageReference the reference of the window's page
   *                         ({@code portal::classic::home})
   * @return               whether the page's site offers languages of its own
   */
  public boolean hasSiteLanguages(String pageReference) {
    return !LocaleContextInfoUtils.getSiteLocales(getSite(pageReference)).isEmpty();
  }

  private static boolean isSiteLanguage(List<Locale> siteLocales, String lang) {
    return siteLocales.isEmpty() || siteLocales.stream().anyMatch(locale -> StringUtils.equals(locale.toString(), lang));
  }

  private boolean isSiteDefaultLanguage(PortalConfig site, List<Locale> siteLocales, String lang) {
    Locale defaultLocale = siteLocales.isEmpty() ? localeConfigService.getDefaultLocaleConfig().getLocale()
                                                 : LocaleContextInfoUtils.getSiteDefaultLocale(site, siteLocales);
    return StringUtils.equals(defaultLocale.toString(), lang);
  }

  private PortalConfig getSite(String pageReference) {
    PageKey pageKey = StringUtils.isBlank(pageReference) ? null : PageKey.create(pageReference);
    return pageKey == null ? null : getLayoutService().getPortalConfig(pageKey.getType(), pageKey.getId());
  }

  /**
   * @param  name              the setting name of the note to write
   * @param  pages             the contents per language, the default under
   *                             the empty key
   * @param  attachmentsCloner maps a content to the one written, given the
   *                             target note id
   * @return                   the target note's default content, null when
   *                           the pages hold no default content
   */
  private Page writeNotePages(String name,
                              Map<String, String> pages,
                              BiFunction<String, String, String> attachmentsCloner,
                              Identity userIdentity) {
    String defaultContent = pages.get(DEFAULT_CONTENT_LANG);
    if (defaultContent == null) {
      return null;
    }
    Page page = persistNotePage(name, defaultContent, null, userIdentity);
    String pageId = page.getId();
    try {
      String content = attachmentsCloner.apply(pageId, defaultContent);
      if (!StringUtils.equals(content, defaultContent)) {
        page.setLang(null);
        page.setContent(content);
        page.setUpdatedDate(new Date());
        page = noteService.updateNote(page, PageUpdateType.EDIT_PAGE_CONTENT);
      }
      for (Map.Entry<String, String> translation : pages.entrySet()) {
        if (StringUtils.isNotBlank(translation.getKey()) && translation.getValue() != null) {
          page = persistNoteTranslation(page,
                                        attachmentsCloner.apply(pageId, translation.getValue()),
                                        translation.getKey(),
                                        userIdentity);
        }
      }
    } catch (WikiException e) {
      throw new IllegalStateException(String.format("Error writing the languages of note with name %s", name), e);
    }
    return getNotePage(name, null);
  }

  private Page persistNoteTranslation(Page page, String content, String lang, Identity userIdentity) throws WikiException {
    page.setUpdatedDate(new Date());
    Page updatedPage = noteService.updateNote(page, PageUpdateType.EDIT_PAGE_CONTENT);
    Page version = new Page(updatedPage);
    version.setContent(content);
    version.setLang(lang);
    version.setProperties(null);
    noteService.createVersionOfNote(version, userIdentity.getUserId());
    noteService.removeDraftOfNote(version);
    return updatedPage;
  }

  private void requireEditableSetting(String name, Identity currentUserAclIdentity) throws ObjectNotFoundException,
                                                                                    IllegalAccessException {
    if (!cmsService.isSettingNameExists(CMS_CONTENT_TYPE, name)) {
      throw new ObjectNotFoundException(String.format("CMS Setting name %s wasn't found", name));
    } else if (!cmsService.hasEditPermission(currentUserAclIdentity, CMS_CONTENT_TYPE, name)) {
      throw new IllegalAccessException("Note page isn't editable");
    }
  }

  /**
   * @param  pageId            the note the files are attached to
   * @param  pageContent       the content naming the files, each as a note
   *                             id and a file id
   * @param  cloned            whether a named file, given the note id and
   *                             the file id it is named with, is cloned
   * @param  creatorIdentityId the identity the attachments are created by
   * @return                   the content naming the cloned files on the
   *                           target note
   */
  private String clonePageAttachments(String pageId,
                                      String pageContent,
                                      BiPredicate<String, String> cloned,
                                      long creatorIdentityId) {
    Matcher matcher = NOTES_ATTACHMENT_URI_PATTERN.matcher(pageContent);
    String pageContentReplacement = pageContent;
    while (matcher.find()) {
      String oldPageId = matcher.group(1);
      String fileId = matcher.group(2);
      try {
        if (cloned.test(oldPageId, fileId)) {
          createAttachment(pageId, fileId, creatorIdentityId);
          pageContentReplacement = pageContentReplacement.replace(String.format("wikiPage/%s/%s\"", oldPageId, fileId),
                                                                  String.format("wikiPage/%s/%s\"", pageId, fileId));
        }
      } catch (Exception e) {
        LOG.warn("Error while creating File attachment {} for page with id {}", fileId, pageId);
      }
    }
    return pageContentReplacement;
  }

  private Wiki getNote(PageKey pageKey) throws WikiException {
    Wiki noteBook = noteBookService.getWikiByTypeAndOwner(pageKey.getType(), pageKey.getId());
    if (noteBook == null) {
      return noteBookService.createWiki(pageKey.getType(), pageKey.getId());
    } else {
      return noteBook;
    }
  }

  private Page getNotePage(CMSSetting setting, String lang) {
    PageKey pageKey = getPageKey(setting);
    return getNotePage(pageKey, setting.getName(), lang);
  }

  private Page getNotePage(PageKey pageKey, String name, String lang) {
    try {
      String ownerType = pageKey.getType();
      String ownerName = pageKey.getId();
      Page page = noteService.getNoteOfNoteBookByName(ownerType, ownerName, name);
      if (page != null && StringUtils.isNotBlank(lang) && !StringUtils.equals(lang, page.getLang())) {
        Page publishedVersion = noteService.getPublishedVersionByPageIdAndLang(Long.parseLong(page.getId()), lang);
        if (publishedVersion != null) {
          page.setTitle(publishedVersion.getTitle());
          page.setContent(publishedVersion.getContent());
          page.setLang(publishedVersion.getLang());
        }
      }
      return page;
    } catch (WikiException e) {
      throw new IllegalStateException(String.format("Error retrieving note with name %s referenced in page %s",
                                                    name,
                                                    pageKey),
                                      e);
    }
  }

  private PageKey getPageKey(CMSSetting setting) {
    String pageReference = setting.getPageReference();
    return PageKey.create(pageReference);
  }

  private String getDefaultLanguage() {
    return localeConfigService.getDefaultLocaleConfig().getLocale().toLanguageTag();
  }

  private boolean isAttachment(String pageId, String fileId) {
    return attachmentService.getAttachment(WikiPageAttachmentPlugin.OBJECT_TYPE, pageId, fileId) != null;
  }

  /**
   * @return whether the note is not deleted, the user may view it and the file
   *         is one of its attachments
   */
  private boolean isReadableAttachment(String pageId, String fileId, Identity userAclIdentity) {
    try {
      Page note = noteService.getNoteById(pageId);
      return note != null
          && !note.isDeleted()
          && noteService.canViewNote(note, userAclIdentity.getUserId())
          && isAttachment(pageId, fileId);
    } catch (WikiException e) {
      LOG.debug("Note {} named by an imported content could not be read for {}", pageId, userAclIdentity.getUserId(), e);
      return false;
    }
  }

  @SneakyThrows
  private void createAttachment(String pageId, String fileId, long creatorIdentityId) {
    if (!isAttachment(pageId, fileId)) {
      attachmentService.createAttachment(fileId,
                                         WikiPageAttachmentPlugin.OBJECT_TYPE,
                                         pageId,
                                         null,
                                         creatorIdentityId,
                                         Collections.emptyMap());
    }
  }

  /**
   * @return whether the note is missing, or holds no text: a blank default
   *         content and a blank version in every language, as the editor's
   *         empty saves and the import of a block exported blank leave it
   */
  private boolean isEmpty(Page page) throws WikiException {
    if (page == null) {
      return true;
    } else if (StringUtils.isNotBlank(page.getContent())) {
      return false;
    }
    long pageId = Long.parseLong(page.getId());
    return noteService.getPageAvailableTranslationLanguages(pageId, false)
                      .stream()
                      .filter(StringUtils::isNotBlank)
                      .map(lang -> noteService.getNoteByIdAndLang(pageId, lang))
                      .allMatch(version -> version == null || StringUtils.isBlank(version.getContent()));
  }

  protected LayoutService getLayoutService() {
    if (layoutService == null) {
      layoutService = ExoContainerContext.getService(LayoutService.class);
    }
    return layoutService;
  }

  protected HiddenApplicationService getHiddenApplicationService() {
    if (hiddenApplicationService == null) {
      hiddenApplicationService = ExoContainerContext.getService(HiddenApplicationService.class);
    }
    return hiddenApplicationService;
  }

}
