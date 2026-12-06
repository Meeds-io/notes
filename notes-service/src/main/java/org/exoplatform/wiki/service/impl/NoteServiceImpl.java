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
package org.exoplatform.wiki.service.impl;

import static io.meeds.notes.service.TermsAndConditionsService.TC_NOTE_NAME;
import static io.meeds.notes.service.TermsAndConditionsService.TC_NOTE_TYPE;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.meeds.notes.rest.model.NoteReorder;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.LocaleUtils;
import org.apache.commons.lang3.StringUtils;
import org.gatein.api.EntityNotFoundException;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.commons.file.model.FileInfo;
import org.exoplatform.commons.file.model.FileItem;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.commons.file.services.FileStorageException;
import org.exoplatform.commons.utils.ObjectPageList;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.commons.utils.PageList;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.portal.pom.data.PageKey;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.services.resources.LocaleConfigService;
import org.exoplatform.services.security.Identity;
import org.exoplatform.services.security.IdentityConstants;
import org.exoplatform.services.thumbnail.ImageThumbnailService;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.attachment.model.UploadedAttachmentDetail;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.social.metadata.MetadataService;
import org.exoplatform.social.metadata.model.MetadataItem;
import org.exoplatform.social.metadata.model.MetadataKey;
import org.exoplatform.social.metadata.model.MetadataObject;
import org.exoplatform.social.metadata.model.MetadataType;
import org.exoplatform.upload.UploadResource;
import org.exoplatform.upload.UploadService;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.ImportList;
import org.exoplatform.wiki.model.NoteToExport;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageTreeEntry;
import org.exoplatform.wiki.model.PageHistory;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.PermissionType;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.model.WikiType;
import org.exoplatform.wiki.resolver.TitleResolver;
import org.exoplatform.wiki.service.BreadcrumbData;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.PageUpdateType;
import org.exoplatform.wiki.service.WikiPageParams;
import org.exoplatform.wiki.service.WikiService;
import org.exoplatform.wiki.service.listener.PageWikiListener;
import org.exoplatform.wiki.service.plugin.WikiDraftPageAttachmentPlugin;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.service.search.SearchResultType;
import org.exoplatform.wiki.service.search.WikiSearchData;
import org.exoplatform.wiki.storage.NoteDataStorage;
import org.exoplatform.wiki.utils.NoteConstants;
import org.exoplatform.wiki.utils.Utils;

import io.meeds.notes.model.NoteFeaturedImage;
import io.meeds.notes.model.NoteMetadataObject;
import io.meeds.notes.model.NotePageProperties;
import io.meeds.notes.plugin.NoteContentLinkPlugin;
import io.meeds.notes.service.NotePageViewService;
import io.meeds.notes.util.NoteMarkdownNodeVisitor;
import io.meeds.notes.util.NoteMarkdownRenderer;
import io.meeds.social.cms.model.CMSSetting;
import io.meeds.social.cms.service.CMSService;
import io.meeds.social.search.model.SearchMatchRequest;
import io.meeds.social.search.model.SearchMatches;
import io.meeds.social.search.service.SearchMatchService;
import io.meeds.social.html.model.HtmlProcessorContext;
import io.meeds.social.html.utils.HtmlUtils;

import lombok.SneakyThrows;

public class NoteServiceImpl implements NoteService {

  /**
   * The unified-search content type of the notes section, which the notes
   * search contributors declare.
   */
  public static final String                              NOTES_SEARCH_CONTENT_TYPE              = "notes";

  private static final String                             DRAFT_PAGE_ID_PROP_NAME                = "draftPageId";

  private static final String                             PAGE_VERSION_ID_PROP_NAME              = "pageVersionId";

  private static final String                             UNTITLED_PREFIX                        = "Untitled_";

  private static final String                             TEMP_DIRECTORY_PATH                    = "java.io.tmpdir";

  private static final String                             FEATURED_IMAGE_FOLDER                  = "featuredImages";

  private static final String                             FILE_NAME_SPACE                        = "wiki";

  private static final String                             ATTACHMENT_FILE_NAME_SPACE             = "attachment";

  private static final String                             IMAGE_URL_REPLACEMENT_PREFIX           = "//-";

  private static final String                             IMAGE_URL_REPLACEMENT_SUFFIX           = "-//";

  private static final String                             CONTENT_LINK_TAG                       = "content-link";

  private static final String                             CONTENT_LINK_TAG_REPLACEMENT           = "--content--link-to-insert";

  // Matches the note id carried by a "content-link" anchor data-object attribute: data-object="notes:12345"
  private static final Pattern                            DATA_OBJECT_NOTE_ID_PATTERN            =
                                                                                Pattern.compile("(data-object=\"notes:)(\\d+)");

  // Matches the note id carried by a "content-link" anchor href attribute: href="/portal/.../notes/12345"
  private static final Pattern                            HREF_NOTE_ID_PATTERN                   =
                                                                                Pattern.compile("(href=\"[^\"]*?/notes/)(\\d+)");

  private static final Pattern                            IMAGES_IMPORT_PATTERN                  =
                                                                                Pattern.compile("src=\"//-(.*?)-//\"");

  // The attachment an image target of a Markdown source points at: type, object id, file id
  private static final Pattern                            ATTACHMENT_TARGET_PATTERN              =
                                                                                Pattern.compile("/attachments/([^/]+)/([^/]+)/([^/?#\\s]+)$");

  private static final Log                                log                                    =
                                                              ExoLogger.getLogger(NoteServiceImpl.class);

  private static final MetadataType                       NOTES_METADATA_TYPE                    =
                                                                              new MetadataType(1001, "notes");

  private static final MetadataKey                        NOTES_METADATA_KEY                     =
                                                                             new MetadataKey(NOTES_METADATA_TYPE.getName(),
                                                                                             Utils.NOTES_METADATA_OBJECT_TYPE,
                                                                                             0);

  public static final String                              NOTE_METADATA_PAGE_OBJECT_TYPE         = "notePage";

  public static final String                              NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE   = "noteDraftPage";

  public static final String                              NOTE_METADATA_VERSION_PAGE_OBJECT_TYPE = "noteVersionPage";

  public static final String                              SUMMARY_PROP                           = "summary";

  public static final String                              HIDE_AUTHOR_PROP                       = "hideAuthor";

  public static final String                              HIDE_REACTION_PROP                     = "hideReaction";

  public static final String                              FEATURED_IMAGE_ID                      = "featuredImageId";

  public static final String                              FEATURED_IMAGE_UPDATED_DATE            = "featuredImageUpdatedDate";

  public static final String                              FEATURED_IMAGE_ALT_TEXT                = "featuredImageAltText";

  public static final String                              NOTE_DELETED                           = "note.deleted";

  private final WikiService                               wikiService;

  private final NoteDataStorage                           dataStorage;

  private final IdentityManager                           identityManager;

  private final SpaceService                              spaceService;

  private final CMSService                                cmsService;

  /** The service merging the search contributors, looked up when a search runs. */
  private SearchMatchService                              searchMatchService;

  private final ListenerService                           listenerService;

  private final FileService                               fileService;

  private final UploadService                             uploadService;

  private final MetadataService                           metadataService;

  private final ImageThumbnailService                     imageThumbnailService;

  private final AttachmentService                         attachmentService;

  private final LocaleConfigService                       localeConfigService;

  private final LayoutService                             layoutService;

  private final UserACL                                   userAcl;

  public NoteServiceImpl(NoteDataStorage dataStorage, // NOSONAR
                         WikiService wikiService,
                         IdentityManager identityManager,
                         SpaceService spaceService,
                         CMSService cmsService,
                         ListenerService listenerService,
                         LocaleConfigService localeConfigService,
                         FileService fileService,
                         UploadService uploadService,
                         MetadataService metadataService,
                         ImageThumbnailService imageThumbnailService,
                         AttachmentService attachmentService,
                         LayoutService layoutService,
                         UserACL userAcl) {
    this.userAcl = userAcl;
    this.layoutService = layoutService;
    this.dataStorage = dataStorage;
    this.wikiService = wikiService;
    this.identityManager = identityManager;
    this.localeConfigService = localeConfigService;
    this.spaceService = spaceService;
    this.listenerService = listenerService;
    this.cmsService = cmsService;
    this.fileService = fileService;
    this.uploadService = uploadService;
    this.metadataService = metadataService;
    this.imageThumbnailService = imageThumbnailService;
    this.attachmentService = attachmentService;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page createNote(Wiki noteBook,
                         String parentNoteName,
                         Page note,
                         Identity userIdentity,
                         boolean importMode,
                         boolean broadcast) throws WikiException, IllegalAccessException {
    if (userIdentity == null
        || !wikiService.canManageWiki(noteBook.getType(), noteBook.getOwner(), userIdentity.getUserId())) {
      throw new IllegalAccessException(String.format("Authorization error while addin new note in wiki %s:%s",
                                                     noteBook.getType(),
                                                     noteBook.getOwner()));
    }
    prepareNewNoteContent(note);
    if (importMode) {
      String pageName = TitleResolver.getId(note.getName(), false);
      if (pageName == null) {
        pageName = TitleResolver.getId(note.getTitle(), false);
      }
      note.setName(pageName);
    }
    if (isExisting(noteBook.getType(), noteBook.getOwner(), note.getName())) {
      throw new WikiException("Page " + noteBook.getType() + ":" + noteBook.getOwner() + ":" + note.getName() +
          " already exists, cannot create it.");
    }

    Page parentPage = getNoteOfNoteBookByName(noteBook.getType(), noteBook.getOwner(), parentNoteName);
    if (parentPage != null) {
      note.setOwner(userIdentity.getUserId());
      note.setAuthor(userIdentity.getUserId());
      note.setContent(note.getContent());
      Page createdPage = createNote(noteBook, parentPage, note, broadcast);
      NotePageProperties properties = note.getProperties();
      String draftPageId = properties != null && properties.isDraft() ? String.valueOf(properties.getNoteId()) : null;
      if (draftPageId != null && !isDraftAuthor(getDraftNoteById(draftPageId), userIdentity.getUserId())) {
        // Only a draft of the creating user brings its attachments to the note
        draftPageId = null;
      }
      try {
        if (properties != null) {
          Long draftFeaturedImageId = getPublishedDraftFeaturedImageId(properties, note.getLang(), userIdentity.getUserId(), null);
          properties.setNoteId(Long.parseLong(createdPage.getId()));
          properties.setDraft(false);
          properties = saveNoteMetadata(properties,
                                        note.getLang(),
                                        Long.valueOf(identityManager.getOrCreateUserIdentity(userIdentity.getUserId()).getId()),
                                        draftFeaturedImageId);
        }
      } catch (Exception e) {
        log.error("Failed to save note metadata", e);
      }
      createdPage.setProperties(properties);
      if (StringUtils.isNotEmpty(createdPage.getContent())) {
        createdPage.setAttachmentObjectType(note.getAttachmentObjectType());
        createdPage = processImagesOnNoteCreation(createdPage,
                                                  draftPageId,
                                                  Long.valueOf(identityManager.getOrCreateUserIdentity(userIdentity.getUserId())
                                                                              .getId()));
      }
      createdPage.setCanManage(canEditNote(note, note.getAuthor()));
      createdPage.setCanImport(canEditNote(note, note.getAuthor()));
      createdPage.setCanView(canViewNote(note, note.getAuthor()));
      dataStorage.addPageVersion(createdPage, userIdentity.getUserId());
      PageVersion pageVersion = dataStorage.getPublishedVersionByPageIdAndLang(Long.valueOf(createdPage.getId()),
                                                                               createdPage.getLang());
      createdPage.setLatestVersionId(pageVersion != null ? pageVersion.getId() : null);
      if (pageVersion != null && draftPageId != null) {
        Map<String, String> eventData = new HashMap<>();
        eventData.put(DRAFT_PAGE_ID_PROP_NAME, draftPageId);
        eventData.put(PAGE_VERSION_ID_PROP_NAME, pageVersion.getId());
        Utils.broadcast(listenerService, "note.page.version.created", this, eventData);
      }
      pageVersion.setId(createdPage.getId() + "-" + pageVersion.getName());
      copyNotePageProperties(createdPage,
              pageVersion,
              note.getLang(),
              null,
              NOTE_METADATA_PAGE_OBJECT_TYPE,
              NOTE_METADATA_VERSION_PAGE_OBJECT_TYPE,
              userIdentity.getUserId());
      return createdPage;
    } else {
      throw new EntityNotFoundException("Parent note not found");
    }
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page createNote(Wiki noteBook, String parentNoteName, Page note, Identity userIdentity) throws WikiException,
                                                                                                 IllegalAccessException {
    return createNote(noteBook, parentNoteName, note, userIdentity, true);
  }

  @Override
  public Page createNote(Wiki noteBook,
                         String parentNoteName,
                         Page note,
                         Identity userIdentity,
                         boolean broadcast) throws WikiException, IllegalAccessException {
    return createNote(noteBook, parentNoteName, note, userIdentity, true, broadcast);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page createNote(Wiki noteBook, Page parentPage, Page note) throws WikiException {
    return createNote(noteBook, parentPage, note, true);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page createNote(Wiki noteBook, Page parentPage, Page note, boolean broadcast) throws WikiException {
    Page createdPage = dataStorage.createPage(noteBook, parentPage, note);
    createdPage.setToBePublished(note.isToBePublished());
    createdPage.setToBePublished(note.isToBePublished());
    createdPage.setAppName(note.getAppName());
    createdPage.setUrl(Utils.getPageUrl(createdPage));
    createdPage.setLang(note.getLang());

    Utils.broadcast(listenerService, "note.posted", note.getAuthor(), createdPage);
    processPageContent(createdPage, note.getLang());
    if (broadcast) {
      postAddPage(noteBook.getType(), noteBook.getOwner(), note.getName(), createdPage);
      Matcher mentionMatcher = Utils.MENTION_PATTERN.matcher(createdPage.getContent());
      if (mentionMatcher.find()) {
        Utils.sendMentionInNoteNotification(createdPage, null, createdPage.getAuthor());
      }
    }
    return createdPage;
  }

  /**
   * {@inheritDoc}
   */
  @SneakyThrows
  @Override
  public Page updateNote(Page note, PageUpdateType type) throws WikiException {
    return saveNote(note, type, null, true);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page updateNote(Page note, PageUpdateType type, Identity userIdentity) throws Exception {
    return updateNote(note, type, userIdentity, true);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page updateNote(Page note, PageUpdateType type, Identity userIdentity, boolean broadcast) throws Exception {
    Page existingNote = getNoteById(note.getId());
    if (existingNote == null) {
      throw new EntityNotFoundException("Note to update not found");
    } else if (userIdentity == null || !canEditNote(existingNote, userIdentity.getUserId())) {
      throw new IllegalAccessException("User does not have edit the note.");
    }
    if (PageUpdateType.EDIT_PAGE_TITLE.equals(type) || PageUpdateType.EDIT_PAGE_CONTENT.equals(type) || PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE.equals(type)
        || PageUpdateType.EDIT_PAGE_PROPERTIES.equals(type)) {
      note.setUpdatedDate(Calendar.getInstance().getTime());
    }
    return saveNote(note, type, userIdentity, broadcast);
  }

  @Override
  public Page updateNote(Page note) {
    return saveNote(note, null, null, false);
  }

  @Override
  public void deleteNote(String noteId) {
    removeDraftsOfNoteTree(noteId);
    dataStorage.deletePage(noteId);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public boolean deleteNote(String wikiType, String wikiOwner, String noteName) {
    if (NoteConstants.NOTE_HOME_NAME.equals(noteName) || noteName == null) {
      return false;
    }

    Page note = getNoteOfNoteBookByName(wikiType, wikiOwner, noteName);
    if (note != null) {
      removeDraftsOfNoteTree(note.getId());
    }
    dataStorage.deletePage(wikiType, wikiOwner, noteName);
    return true;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public boolean deleteNote(String wikiType, String wikiOwner, String noteName, Identity userIdentity) throws WikiException,
                                                                                                       IllegalAccessException,
                                                                                                       EntityNotFoundException {
    if (NoteConstants.NOTE_HOME_NAME.equals(noteName) || noteName == null) {
      return false;
    }

    Page note = getNoteOfNoteBookByName(wikiType, wikiOwner, noteName);
    if (note == null) {
      log.error("Can't delete note '" + noteName + "'. This note does not exist.");
      throw new EntityNotFoundException("Note to delete not found");
    } else if (userIdentity == null || !canEditNote(note, userIdentity.getUserId())) {
      throw new IllegalAccessException("User does not have edit permissions on the note.");
    }

    // Store all children to launch post deletion listeners
    List<Page> allChrildrenPages = new ArrayList<>();
    Queue<Page> queue = new LinkedList<>();
    queue.add(note);
    Page tempPage;
    while (!queue.isEmpty()) {
      tempPage = queue.poll();
      List<Page> childrenPages = getChildrenNoteOf(tempPage, false, false);
      for (Page childPage : childrenPages) {
        queue.add(childPage);
        allChrildrenPages.add(childPage);
      }
    }

    deleteNote(wikiType, wikiOwner, noteName);
    postDeletePage(wikiType, wikiOwner, noteName, note);
    Utils.broadcast(listenerService, NOTE_DELETED, userIdentity, note);
    processPageContent(note.getId(), "", null);
    // Post delete activity for all children pages
    for (Page childNote : allChrildrenPages) {
      postDeletePage(childNote.getWikiType(), childNote.getWikiOwner(), childNote.getName(), childNote);
    }
    return true;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public boolean renameNote(String noteType,
                            String noteOwner,
                            String noteName,
                            String newName,
                            String newTitle) throws WikiException {
    if (NoteConstants.NOTE_HOME_NAME.equals(noteName) || noteName == null) {
      return false;
    }

    if (!noteName.equals(newName) && isExisting(noteType, noteOwner, newName)) {
      throw new WikiException("Note " + noteType + ":" + noteOwner + ":" + newName + " already exists, cannot rename it.");
    }

    dataStorage.renamePage(noteType, noteOwner, noteName, newName, newTitle);

    // Invaliding cache
    Page page = new Page(noteName);
    page.setWikiType(noteType);
    page.setWikiOwner(noteOwner);
    return true;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void moveNote(WikiPageParams currentLocationParams, WikiPageParams newLocationParams) throws WikiException {
    dataStorage.movePage(currentLocationParams, newLocationParams);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public boolean moveNote(WikiPageParams currentLocationParams,
                          WikiPageParams newLocationParams,
                          Identity userIdentity) throws WikiException, IllegalAccessException, EntityNotFoundException {
    try {
      Page moveNote = getNoteOfNoteBookByName(currentLocationParams.getType(),
                                              currentLocationParams.getOwner(),
                                              currentLocationParams.getPageName());
      if (moveNote == null) {
        throw new EntityNotFoundException("Note to move not found");
      } else if (userIdentity == null || !canEditNote(moveNote, userIdentity.getUserId())) {
        throw new IllegalAccessException("User does not have edit the note.");
      }
      Page destinationNote = getNoteOfNoteBookByName(newLocationParams.getType(),
                                                     newLocationParams.getOwner(),
                                                     newLocationParams.getPageName());
      if (destinationNote == null) {
        throw new EntityNotFoundException("Destination note not found");
      }
      checkMoveDestination(moveNote, destinationNote, userIdentity);
      dataStorage.movePage(currentLocationParams,
                           newLocationParams,
                           (type, owner) -> canMoveIntoWiki(type, owner, userIdentity.getUserId()));

      Page note = new Page(currentLocationParams.getPageName());
      note.setWikiType(currentLocationParams.getType());
      note.setWikiOwner(currentLocationParams.getOwner());

      postUpdatePage(newLocationParams.getType(),
                     newLocationParams.getOwner(),
                     moveNote.getName(),
                     moveNote,
                     PageUpdateType.MOVE_PAGE);
    } catch (WikiException e) {
      log.error("Can't move note '" + currentLocationParams.getPageName() + "' ", e);
      return false;
    }
    return true;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getNoteOfNoteBookByName(String noteType, String noteOwner, String noteName) throws WikiException {
    Page page = null;

    // check in the cache first
    page = dataStorage.getPageOfWikiByName(noteType, noteOwner, noteName);
    // Check to remove the domain in page url
    checkToRemoveDomainInUrl(page);

    return page;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getNoteOfNoteBookByName(String noteType,
                                      String noteOwner,
                                      String noteName,
                                      Identity userIdentity,
                                      String source) throws IllegalAccessException, WikiException {
    Page page = getNoteOfNoteBookByName(noteType, noteOwner, noteName, userIdentity);
    if (StringUtils.isNotEmpty(source)) {
      if (source.equals("tree")) {
        postOpenByTree(noteType, noteOwner, noteName, page);
      }
      if (source.equals("breadCrumb")) {
        postOpenByBreadCrumb(noteType, noteOwner, noteName, page);
      }
    }
    return page;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getNoteOfNoteBookByName(String noteType,
                                      String noteOwner,
                                      String noteName,
                                      String lang,
                                      Identity userIdentity) throws WikiException, IllegalAccessException {
    Page page = getNoteOfNoteBookByName(noteType, noteOwner, noteName, userIdentity);
    if (lang != null) {
      page.setMetadatas(retrieveMetadataItems(page.getId() + "-" + lang, userIdentity.getUserId()));
    }
    return page;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getNoteOfNoteBookByName(String noteType,
                                      String noteOwner,
                                      String noteName,
                                      Identity userIdentity) throws IllegalAccessException, WikiException {
    Page page = getNoteOfNoteBookByName(noteType, noteOwner, noteName);
    if (page == null) {
      throw new EntityNotFoundException("page not found");
    } else if (!canViewNote(page, userIdentity.getUserId())) {
      throw new IllegalAccessException("User does not have view the note.");
    }
    page.setCanView(true);
    page.setCanManage(canEditNote(page, userIdentity.getUserId()));
    page.setCanImport(wikiService.canManageWiki(page.getWikiType(), page.getWikiOwner(), userIdentity.getUserId()));
    Map<String, List<MetadataItem>> metadata = retrieveMetadataItems(page.getId(), userIdentity.getUserId());
    page.setMetadatas(metadata);
    return page;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getNoteById(String id) {
    if (StringUtils.isBlank(id)) {
      return null;
    }
    return dataStorage.getPageById(id);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage getDraftNoteById(String id, String userId) throws IllegalAccessException {
    if (StringUtils.isBlank(id)) {
      return null;
    }
    DraftPage draftPage = getDraftNoteById(id);
    computeDraftProps(draftPage, userId);
    return draftPage;
  }

  @Override
  public DraftPage getDraftNoteById(String id) {
    if (StringUtils.isBlank(id)) {
      return null;
    }
    return dataStorage.getDraftPageById(id);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage getLatestDraftOfPage(Page targetPage) throws WikiException {
    if (targetPage == null) {
      return null;
    }
    return dataStorage.getLatestDraftOfPage(targetPage);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage getLatestDraftOfPage(Page targetPage, String username) throws WikiException {
    return getLatestDraftOfPage(targetPage);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getNoteById(String id, Identity userIdentity) throws IllegalAccessException, WikiException {
    Page page = getNoteById(id);
    if (page == null) {
      return null;
    } else if (!canViewNote(page, userIdentity.getUserId())) {
      throw new IllegalAccessException("User does not have view the note.");
    }
    page.setCanView(true);
    page.setCanManage(canEditNote(page, userIdentity.getUserId()));
    page.setCanImport(canEditNote(page, userIdentity.getUserId()));
    return page;
  }

  @Override
  public boolean canViewNote(Page page, String username) {
    if (page == null) {
      return false;
    }
    String wikiOwner = page.getWikiOwner();
    String wikiType = page.getWikiType();
    String pageOwner = page.getOwner();

    if (page.isDraftPage()) {
      return canEditNote(page, username);
    } else if (TC_NOTE_TYPE.equals(wikiType) && TC_NOTE_NAME.equals(page.getName())) {
      return true;
    } else if (isCmsNote(page)
               && cmsService.hasAccessPermission(Utils.getIdentity(username),
                                                 NotePageViewService.CMS_CONTENT_TYPE,
                                                 page.getName())) {
      return true;
    } else if (StringUtils.equalsIgnoreCase(WikiType.PORTAL.name(), wikiType)) {
      PortalConfig portalConfig = layoutService.getPortalConfig(wikiOwner);
      return userAcl.hasAccessPermission(portalConfig, userAcl.getUserIdentity(username));
    } else if (StringUtils.isBlank(wikiType) || StringUtils.equalsIgnoreCase(WikiType.GROUP.name(), wikiType)) {
      Space space = getSpaceByWiki(wikiType, wikiOwner);
      return space == null ? userAcl.hasPermission(userAcl.getUserIdentity(username),
                                                   String.format("%s:%s",
                                                                 userAcl.getAdminMSType(),
                                                                 wikiOwner)) :
                           spaceService.canViewSpace(space, username);
    } else if (StringUtils.isBlank(wikiType) || StringUtils.equalsIgnoreCase(WikiType.USER.name(), wikiType)) {
      return wikiOwner.equals(username);
    } else {
      return spaceService.isSuperManager(username) || StringUtils.equals(pageOwner, username);
    }
  }

  @Override
  public boolean canEditNote(Page page, String username) {
    if (page == null) {
      return false;
    } else if (wikiService.canManageWiki(page.getWikiType(), page.getWikiOwner(), username)) {
      return true;
    } else if (page.isDraftPage()) {
      return page.getParent() == null && StringUtils.equals(username, page.getAuthor());
    } else if (isCmsNote(page)
               && cmsService.hasEditPermission(Utils.getIdentity(username),
                                               NotePageViewService.CMS_CONTENT_TYPE,
                                               page.getName())) {
      return true;
    } else if (StringUtils.equalsIgnoreCase(WikiType.PORTAL.name(), page.getWikiType())) {
      PortalConfig portalConfig = layoutService.getPortalConfig(page.getWikiOwner());
      return userAcl.hasEditPermission(portalConfig, userAcl.getUserIdentity(username));
    } else {
      return false;
    }
  }

  /**
   * Checks whether a note is ruled by the CMS content type: a note owned by
   * the system or without owner that holds a page's content, meaning a CMS
   * setting of its notebook is named after it. The other ones, a Home note
   * included, follow the rules of their notebook. The terms and conditions
   * note is the only one ruled without such a setting.
   */
  private boolean isCmsNote(Page page) {
    if (!StringUtils.equals(page.getOwner(), IdentityConstants.SYSTEM) && StringUtils.isNotBlank(page.getOwner())) {
      return false;
    }
    if (isTermsAndConditionsNote(page)) {
      return true;
    }
    CMSSetting setting = cmsService.getSetting(NotePageViewService.CMS_CONTENT_TYPE, page.getName());
    if (setting == null) {
      return false;
    }
    PageKey notebookKey = PageKey.create(setting.getPageReference());
    String wikiType = StringUtils.isBlank(page.getWikiType()) ? WikiType.GROUP.name() : page.getWikiType();
    return StringUtils.equalsIgnoreCase(wikiType, notebookKey.getType())
           && StringUtils.equals(notebookKey.getId(), page.getWikiOwner());
  }

  private boolean isTermsAndConditionsNote(Page page) {
    return TC_NOTE_TYPE.equals(page.getWikiType())
           && StringUtils.equals(page.getOwner(), IdentityConstants.SYSTEM)
           && TC_NOTE_NAME.equals(page.getName());
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getNoteById(String id, Identity userIdentity, String source) throws IllegalAccessException, WikiException {
    Page page = getNoteById(id);
    String username = userIdentity == null ? null : userIdentity.getUserId();
    if (page == null) {
      return null;
    } else if (!canViewNote(page, username)) {
      throw new IllegalAccessException("User does not have view the note.");
    }
    page.setCanView(true);
    page.setUrl(Utils.getPageUrl(page));
    boolean canManageNotes = wikiService.canManageWiki(page.getWikiType(), page.getWikiOwner(), username);
    page.setCanManage(canManageNotes || canEditNote(page, username));
    page.setCanImport(canManageNotes);
    if (username != null) {
      Map<String, List<MetadataItem>> metadata = retrieveMetadataItems(id, username);
      page.setMetadatas(metadata);
    }
    if (StringUtils.isNotBlank(source)) {
      if (source.equals("tree")) {
        postOpenByTree(page.getWikiType(), page.getWikiOwner(), page.getName(), page);
      }
      if (source.equals("breadCrumb")) {
        postOpenByBreadCrumb(page.getWikiType(), page.getWikiOwner(), page.getName(), page);
      }
    }
    return page;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getParentNoteOf(Page note) throws WikiException {
    return dataStorage.getParentPageOf(note);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public NoteToExport getParentNoteOf(NoteToExport note) throws WikiException {
    Page page = new Page();
    page.setId(note.getId());
    page.setName(note.getName());
    page.setWikiId(note.getWikiId());
    page.setWikiOwner(note.getWikiOwner());
    page.setWikiType(note.getWikiType());
    page.setPosition(note.getPosition());

    Page parent = getParentNoteOf(page);
    if (parent == null) {
      return null;
    }
    return new NoteToExport(parent.getId(),
                            parent.getName(),
                            parent.getOwner(),
                            parent.getAuthor(),
                            parent.getContent(),
                            parent.getSyntax(),
                            parent.getTitle(),
                            parent.getComment(),
                            parent.getWikiId(),
                            parent.getWikiType(),
                            parent.getWikiOwner(),
                            parent.getPosition());
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<Page> getChildrenNoteOf(Page note, boolean withDrafts, boolean withChild) throws WikiException {
    return dataStorage.getChildrenPageOf(note, withDrafts, withChild);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public boolean hasChildren(long pageId) {
    return dataStorage.hasChildren(pageId);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public boolean hasDrafts(long pageId) {
    return dataStorage.hasDrafts(pageId);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<Page> getChildrenNoteOf(Page note, String userId, boolean withDrafts, boolean withChild) throws WikiException {
    return getChildrenNoteOf(note, withDrafts, withChild);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<NoteToExport> getChildrenNoteOf(NoteToExport note) throws WikiException {

    Page page = new Page();
    page.setId(note.getId());
    page.setName(note.getName());
    page.setWikiId(note.getWikiId());
    page.setWikiOwner(note.getWikiOwner());
    page.setWikiType(note.getWikiType());

    List<Page> pages = getChildrenNoteOf(page, false, false);
    List<NoteToExport> children = new ArrayList<>();

    for (Page child : pages) {
      if (child == null) {
        continue;
      }
      children.add(new NoteToExport(child.getId(),
                                    child.getName(),
                                    child.getOwner(),
                                    child.getAuthor(),
                                    child.getContent(),
                                    child.getSyntax(),
                                    child.getTitle(),
                                    child.getComment(),
                                    child.getWikiId(),
                                    child.getWikiType(),
                                    child.getWikiOwner(),
                                    child.getPosition()));
    }
    return children;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<NoteToExport> getChildrenNoteOf(NoteToExport note, String userId) throws WikiException {
    return getChildrenNoteOf(note);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<BreadcrumbData> getBreadCrumb(String noteType,
                                            String noteOwner,
                                            String noteName,
                                            boolean isDraftNote) throws WikiException, IllegalAccessException {
    return getBreadCrumb(null, noteType, noteOwner, noteName, null, null, isDraftNote);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<BreadcrumbData> getBreadCrumb(String noteType,
                                            String noteOwner,
                                            String noteName,
                                            String lang,
                                            Identity userIdentity,
                                            boolean isDraftNote) throws WikiException, IllegalAccessException {
    return getBreadCrumb(null, noteType, noteOwner, noteName, lang, userIdentity, isDraftNote);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<Page> getDuplicateNotes(Page parentNote,
                                      Wiki targetNoteBook,
                                      List<Page> resultList) throws WikiException {
    if (resultList == null) {
      resultList = new ArrayList<>();
    }

    // if the result list have more than 6 elements then return
    if (resultList.size() > 6) {
      return resultList;
    }

    // if parent note is duppicated then add to list
    if (isExisting(targetNoteBook.getType(), targetNoteBook.getOwner(), parentNote.getName())) {
      resultList.add(parentNote);
    }

    // Check the duplication of all children
    List<Page> childrenNotes = getChildrenNoteOf(parentNote, false, false);
    for (Page note : childrenNotes) {
      getDuplicateNotes(note, targetNoteBook, resultList);
    }
    return resultList;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<Page> getDuplicateNotes(Page parentNote,
                                      Wiki targetNoteBook,
                                      List<Page> resultList,
                                      String userId) throws WikiException {
    return getDuplicateNotes(parentNote, targetNoteBook, resultList);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void removeDraftOfNote(WikiPageParams param) throws WikiException {
    Page page = getNoteOfNoteBookByName(param.getType(), param.getOwner(), param.getPageName());
    removeDraftOfNote(page);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void removeDraftOfNote(Page page, String username) throws WikiException {
    removeDraftOfNote(page);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void removeDraftOfNote(Page page) throws WikiException {
    List<DraftPage> draftPages = dataStorage.getDraftsOfPage(Long.valueOf(page.getId()));
    for (DraftPage draftPage : draftPages) {
      if (draftPage != null) {
        try {
          deleteNoteMetadataProperties(draftPage, draftPage.getLang(), NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE);
        } catch (Exception e) {
          log.error("Error while deleting draft properties");
        }
      }
    }
    dataStorage.deleteDraftOfPage(page);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage getDraftOfPageByLang(WikiPageParams param, String lang) throws WikiException {
    Page page = getNoteOfNoteBookByName(param.getType(), param.getOwner(), param.getPageName());
    return dataStorage.getDraftOfPageByLang(page, lang);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void removeDraftOfNote(WikiPageParams param, String lang) throws Exception {
    DraftPage draftPage = getDraftOfPageByLang(param, lang);
    if (draftPage != null) {
      removeDraftById(draftPage.getId());
    }
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void removeDraft(String draftName) throws WikiException {
    dataStorage.deleteDraftByName(draftName);
  }

  /**
   * Removes the drafts of a note and of every note below it, with their
   * metadata, before the note is deleted: a deleted note keeps no draft.
   *
   * @param noteId the technical identifier of the note to delete
   */
  private void removeDraftsOfNoteTree(String noteId) {
    for (DraftPage draftPage : dataStorage.getDraftsOfNoteTree(noteId)) {
      try {
        deleteNoteMetadataProperties(draftPage, draftPage.getLang(), NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE);
      } catch (Exception e) {
        log.error("Error while deleting the properties of the draft {} of the deleted note {}", draftPage.getId(), noteId, e);
      }
      dataStorage.deleteDraftById(draftPage.getId());
    }
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void removeDraftById(String draftId) throws Exception {
    DraftPage draftNote = dataStorage.getDraftPageById(draftId);
    deleteNoteMetadataProperties(draftNote, draftNote.getLang(), NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE);
    dataStorage.deleteDraftById(draftId);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<PageHistory> getVersionsHistoryOfNote(Page note) {
    return dataStorage.getHistoryOfPage(note);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void createVersionOfNote(Page note, String userName, boolean broadcast) throws WikiException {
    prepareVersionContent(note, userName);
    DraftPage draftPage = dataStorage.getLatestDraftPageByTargetPageAndLang(Long.valueOf(note.getId()), note.getLang());
    PageVersion previousPageVersion = getPublishedVersionByPageIdAndLang(Long.parseLong(note.getId()), note.getLang());
    PageVersion pageVersion = dataStorage.addPageVersion(note, userName);
    pageVersion.setAttachmentObjectType(note.getAttachmentObjectType());
    updateVersionContentImages(pageVersion);
    String pageVersionId = pageVersion.getId();
    note.setLatestVersionId(pageVersionId);
    if (note.getLang() != null) {
      try {
        NotePageProperties properties = note.getProperties();
        if (properties != null) {
          Long draftFeaturedImageId = getPublishedDraftFeaturedImageId(properties, note.getLang(), userName, note.getId());
          properties.setNoteId(Long.parseLong(note.getId()));
          properties.setDraft(false);
          saveNoteMetadata(properties,
                           note.getLang(),
                           Long.valueOf(identityManager.getOrCreateUserIdentity(userName).getId()),
                           draftFeaturedImageId);
        }
      } catch (Exception e) {
        log.error("Error while saving note version language metadata", e);
      }
    } else {
      pageVersion.setId(note.getId() + "-" + pageVersion.getName());
      copyNotePageProperties(note,
                             pageVersion,
                             note.getLang(),
                             null,
                             NOTE_METADATA_PAGE_OBJECT_TYPE,
                             NOTE_METADATA_VERSION_PAGE_OBJECT_TYPE,
                             userName);
    }
    if (broadcast) {
      String versionLangId = note.getLang()!= null ? note.getId() + "-" + note.getLang() : note.getId();
      postUpdatePageVersionLanguage(versionLangId);
    }
    broadcastPageVersionCreationEvent(pageVersionId,
                                      draftPage != null ? draftPage.getId() : null,
                                      previousPageVersion != null ? previousPageVersion.getId() : null);
    processPageContent(note, note.getLang());
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void createVersionOfNote(Page note, String userName) throws WikiException {
    createVersionOfNote(note, userName, false);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void restoreVersionOfNote(String versionName, Page note, String userName) throws WikiException {
    PageVersion pageVersion = dataStorage.restoreVersionOfPage(versionName, note);
    if (isMarkdown(dataStorage.getPageById(note.getId()))) {
      // Both columns come from the restored version, whatever the caller sent
      note.setContent(pageVersion.getContent());
      note.setMarkdownContent(pageVersion.getMarkdownContent());
    }
    pageVersion.setId(note.getId() + "-" + pageVersion.getName());
    copyNotePageProperties(pageVersion,
                           note,
                           null,
                           null,
                           NOTE_METADATA_VERSION_PAGE_OBJECT_TYPE,
                           NOTE_METADATA_PAGE_OBJECT_TYPE,
                           userName);
    createVersionOfNote(note, userName, true);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<String> getPreviousNamesOfNote(Page note) throws WikiException {
    return dataStorage.getPreviousNamesOfPage(note);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<Page> getNotesOfWiki(String noteType, String noteOwner) {
    return dataStorage.getPagesOfWiki(noteType, noteOwner);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<PageTreeEntry> getPageTreeOfWiki(String noteType, String noteOwner) {
    return dataStorage.getPageTreeOfWiki(noteType, noteOwner);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public boolean isExisting(String noteBookType, String noteBookOwner, String noteId) throws WikiException {
    return getNoteByRootPermission(noteBookType, noteBookOwner, noteId) != null;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage updateDraftForExistPage(DraftPage draftNoteToUpdate,
                                           Page targetPage,
                                           String revision,
                                           long clientTime,
                                           String username) throws WikiException {
    DraftPage storedDraft = getDraftNoteById(draftNoteToUpdate.getId());
    if (storedDraft != null && !StringUtils.equals(storedDraft.getTargetPageId(), targetPage.getId())) {
      // A draft of another note, or of a new note, is left untouched: the
      // content goes to a new draft of the target note
      draftNoteToUpdate.setId(null);
      return createDraftForExistPage(draftNoteToUpdate, targetPage, revision, clientTime, username);
    }
    // Create suffix for draft name
    String draftSuffix = getDraftNameSuffix(clientTime);
    Long userIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(username).getId());
    DraftPage newDraftPage = new DraftPage();
    newDraftPage.setId(draftNoteToUpdate.getId());
    newDraftPage.setName(targetPage.getName() + "_" + draftSuffix);
    newDraftPage.setNewPage(false);
    newDraftPage.setTitle(draftNoteToUpdate.getTitle());
    newDraftPage.setTargetPageId(draftNoteToUpdate.getTargetPageId());
    newDraftPage.setParentPageId(draftNoteToUpdate.getParentPageId());
    newDraftPage.setLang(draftNoteToUpdate.getLang());
    newDraftPage.setSyntax(draftSyntaxOfExistingPage(draftNoteToUpdate, targetPage));
    if (isMarkdown(targetPage)) {
      newDraftPage.setMarkdownContent(processDraftMarkdownImages(draftNoteToUpdate,
                                                                 getDraftMarkdownSource(draftNoteToUpdate,
                                                                                        storedDraft,
                                                                                        targetPage.getId()),
                                                                 userIdentityId));
      renderMarkdown(newDraftPage);
    } else {
      newDraftPage.setContent(processImagesOnDraftUpdate(draftNoteToUpdate, userIdentityId));
    }
    newDraftPage.setCreatedDate(new Date(clientTime));
    newDraftPage.setUpdatedDate(new Date(clientTime));
    if (StringUtils.isEmpty(revision)) {
      List<PageHistory> versions = getVersionsHistoryOfNote(targetPage);
      if (versions != null && !versions.isEmpty()) {
        newDraftPage.setTargetPageRevision(String.valueOf(versions.get(0).getVersionNumber()));
      } else {
        newDraftPage.setTargetPageRevision("1");
      }
    } else {
      newDraftPage.setTargetPageRevision(revision);
    }
    newDraftPage = dataStorage.updateDraftPageForUser(newDraftPage, username);
    NotePageProperties properties = draftNoteToUpdate.getProperties();
    try {
      if (properties != null) {
        properties = saveNoteMetadata(properties,
                                      newDraftPage.getLang(),
                                      Long.valueOf(identityManager.getOrCreateUserIdentity(username).getId()));
      }
    } catch (Exception e) {
      log.error("Failed to save draft note metadata", e);
    }
    newDraftPage.setProperties(properties);
    return newDraftPage;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage updateDraftForNewPage(DraftPage draftNoteToUpdate, long clientTime, long userIdentityId) throws WikiException {
    DraftPage storedDraft = getDraftNoteById(draftNoteToUpdate.getId());
    if (storedDraft != null
        && (!isDraftAuthor(storedDraft, identityManager.getIdentity(userIdentityId).getRemoteId())
            || StringUtils.isNotBlank(storedDraft.getTargetPageId()))) {
      // Another user's draft, or a draft of an existing note, is left
      // untouched: the content goes to a new draft of the caller
      draftNoteToUpdate.setId(null);
      String username = identityManager.getIdentity(userIdentityId).getRemoteId();
      return createDraftForNewPage(draftNoteToUpdate,
                                   clientTime,
                                   userIdentityId,
                                   StringUtils.isBlank(storedDraft.getTargetPageId()) && canEditNote(storedDraft, username) ?
                                                                      getStoredFeaturedImageId(storedDraft,
                                                                                               draftNoteToUpdate.getLang(),
                                                                                               NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE) :
                                                                      null);
    }
    // Create suffix for draft name
    String draftSuffix = getDraftNameSuffix(clientTime);

    DraftPage newDraftPage = new DraftPage();
    newDraftPage.setId(draftNoteToUpdate.getId());
    newDraftPage.setName(UNTITLED_PREFIX + draftSuffix);
    newDraftPage.setNewPage(true);
    newDraftPage.setTitle(draftNoteToUpdate.getTitle());
    newDraftPage.setTargetPageId(draftNoteToUpdate.getTargetPageId());
    newDraftPage.setParentPageId(draftNoteToUpdate.getParentPageId());
    newDraftPage.setTargetPageRevision("1");
    newDraftPage.setLang(draftNoteToUpdate.getLang());
    // A stored draft keeps its format
    boolean markdown = storedDraft != null ? isMarkdown(storedDraft) : isMarkdown(draftNoteToUpdate);
    if (markdown) {
      newDraftPage.setSyntax(NoteConstants.MARKDOWN_SYNTAX);
      newDraftPage.setMarkdownContent(processDraftMarkdownImages(draftNoteToUpdate,
                                                                 getDraftMarkdownSource(draftNoteToUpdate, storedDraft, null),
                                                                 userIdentityId));
      renderMarkdown(newDraftPage);
    } else {
      newDraftPage.setSyntax(storedDraft != null && isMarkdown(draftNoteToUpdate) ? storedDraft.getSyntax()
                                                                                    : draftNoteToUpdate.getSyntax());
      newDraftPage.setContent(processImagesOnDraftUpdate(draftNoteToUpdate, userIdentityId));
    }
    newDraftPage.setCreatedDate(new Date(clientTime));
    newDraftPage.setUpdatedDate(new Date(clientTime));

    org.exoplatform.social.core.identity.model.Identity userIdentity = identityManager.getIdentity(userIdentityId);
    newDraftPage = dataStorage.updateDraftPageForUser(newDraftPage, userIdentity.getRemoteId());
    NotePageProperties properties = draftNoteToUpdate.getProperties();
    try {
      properties = saveNoteMetadata(properties, newDraftPage.getLang(), userIdentityId);
    } catch (Exception e) {
      log.error("Failed to save draft note metadata", e);
    }
    newDraftPage.setProperties(properties);
    return newDraftPage;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage createDraftForExistPage(DraftPage draftPage,
                                           Page targetPage,
                                           String revision,
                                           long clientTime,
                                           String username) throws WikiException {
    // Create suffix for draft name
    String draftSuffix = getDraftNameSuffix(clientTime);

    org.exoplatform.social.core.identity.model.Identity userIdentity = identityManager.getOrCreateUserIdentity(username);

    DraftPage newDraftPage = new DraftPage();
    newDraftPage.setName(targetPage.getName() + "_" + draftSuffix);
    newDraftPage.setNewPage(false);
    newDraftPage.setTitle(draftPage.getTitle());
    newDraftPage.setContent(draftPage.getContent());
    newDraftPage.setTargetPageId(targetPage.getId());
    newDraftPage.setParentPageId(draftPage.getParentPageId());
    newDraftPage.setLang(draftPage.getLang());
    newDraftPage.setSyntax(draftSyntaxOfExistingPage(draftPage, targetPage));
    if (isMarkdown(targetPage)) {
      newDraftPage.setMarkdownContent(getDraftMarkdownSource(draftPage, null, targetPage.getId()));
      renderMarkdown(newDraftPage);
    }
    newDraftPage.setCreatedDate(new Date(clientTime));
    newDraftPage.setUpdatedDate(new Date(clientTime));
    if (StringUtils.isEmpty(revision)) {
      List<PageHistory> versions = getVersionsHistoryOfNote(targetPage);
      if (versions != null && !versions.isEmpty()) {
        newDraftPage.setTargetPageRevision(String.valueOf(versions.get(0).getVersionNumber()));
      } else {
        newDraftPage.setTargetPageRevision("1");
      }
    } else {
      newDraftPage.setTargetPageRevision(revision);
    }
    newDraftPage = dataStorage.createDraftPageForUser(newDraftPage, username);
    NotePageProperties properties = draftPage.getProperties();
    try {
      if (properties != null) {
        properties.setNoteId(Long.parseLong(newDraftPage.getId()));
        properties = saveNoteMetadata(properties, draftPage.getLang(), Long.valueOf(userIdentity.getId()));
      }
    } catch (Exception e) {
      log.error("Failed to save draft note metadata", e);
    }
    newDraftPage.setProperties(properties);
    newDraftPage.setAttachmentObjectType(draftPage.getAttachmentObjectType());
    newDraftPage = processImagesOnDraftCreation(newDraftPage, Long.parseLong(userIdentity.getId()));
    //
    PageVersion pageVersion = getPublishedVersionByPageIdAndLang(Long.valueOf(newDraftPage.getTargetPageId()),
                                                                 newDraftPage.getLang());
    if (pageVersion != null) {
      Map<String, String> eventData = new HashMap<>();
      eventData.put(PAGE_VERSION_ID_PROP_NAME, pageVersion.getId());
      eventData.put("draftForExistingPageId", newDraftPage.getId());
      Utils.broadcast(listenerService, "note.draft.for.exist.page.created", this, eventData);
    }
    return newDraftPage;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage createDraftForNewPage(DraftPage draftPage, long clientTime, long userIdentityId) throws WikiException {
    return createDraftForNewPage(draftPage, clientTime, userIdentityId, null);
  }

  /**
   * @param acceptedFeaturedImageId the cover of the draft this one is forked
   *          from, when the user may edit that draft
   */
  private DraftPage createDraftForNewPage(DraftPage draftPage,
                                          long clientTime,
                                          long userIdentityId,
                                          Long acceptedFeaturedImageId) throws WikiException {
    // Create suffix for draft name
    String draftSuffix = getDraftNameSuffix(clientTime);

    DraftPage newDraftPage = new DraftPage();
    newDraftPage.setName(UNTITLED_PREFIX + draftSuffix);
    newDraftPage.setNewPage(true);
    newDraftPage.setTitle(draftPage.getTitle());
    newDraftPage.setTargetPageId(draftPage.getTargetPageId());
    newDraftPage.setTargetPageRevision("1");
    newDraftPage.setContent(draftPage.getContent());
    newDraftPage.setParentPageId(draftPage.getParentPageId());
    newDraftPage.setAuthor(draftPage.getAuthor());
    newDraftPage.setLang(draftPage.getLang());
    newDraftPage.setSyntax(draftPage.getSyntax());
    if (isMarkdown(newDraftPage)) {
      newDraftPage.setMarkdownContent(draftPage.getMarkdownContent());
      renderMarkdown(newDraftPage);
    }
    newDraftPage.setCreatedDate(new Date(clientTime));
    newDraftPage.setUpdatedDate(new Date(clientTime));

    org.exoplatform.social.core.identity.model.Identity identity = identityManager.getIdentity(userIdentityId);
    newDraftPage = dataStorage.createDraftPageForUser(newDraftPage, identity.getRemoteId());
    NotePageProperties properties = draftPage.getProperties();
    try {
      if (properties != null) {
        properties.setNoteId(Long.parseLong(newDraftPage.getId()));
        properties = saveNoteMetadata(properties, draftPage.getLang(), userIdentityId, acceptedFeaturedImageId);
      }
    } catch (Exception e) {
      log.error("Failed to save draft note metadata", e);
    }
    newDraftPage.setProperties(properties);
    newDraftPage.setAttachmentObjectType(draftPage.getAttachmentObjectType());
    newDraftPage = processImagesOnDraftCreation(newDraftPage, userIdentityId);
    return newDraftPage;
  }

  @Override
  public boolean hasPermissionOnPage(Page page, PermissionType permissionType, String username) {
    if (StringUtils.equals(IdentityConstants.SYSTEM, page.getOwner())) {
      return false;
    } else {
      return switch (permissionType) {
      case VIEWPAGE -> canViewNote(page, username);
      case EDITPAGE, ADMINPAGE -> canEditNote(page, username);
      default -> wikiService.canManageWiki(page.getWikiType(), page.getWikiOwner(), username);
      };
    }
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getNoteByRootPermission(String wikiType, String wikiOwner, String pageId) throws WikiException {
    return dataStorage.getPageOfWikiByName(wikiType, wikiOwner, pageId);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void importNotes(String zipLocation, Page parent, String conflict, Identity userIdentity) throws Exception {
    List<String> files = Utils.unzip(zipLocation, System.getProperty(TEMP_DIRECTORY_PATH));
    importNotes(files, parent, conflict, userIdentity);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void importNotes(List<String> files, Page parent, String conflict, Identity userIdentity) throws Exception {

    Map<String, String> featuredImages = new HashMap<>();
    String notesFilePath = "";
    for (String file : files) {
      if (file.contains("notesExport_")) {
        notesFilePath = file;
      }
      if (file.contains("/" + FEATURED_IMAGE_FOLDER + "/")) {
        String fileName = file.substring(file.lastIndexOf("/") + 1);
        String imageId = fileName.substring(0, fileName.lastIndexOf("."));
        featuredImages.put(imageId, file);
      }
    }
    if (!notesFilePath.isEmpty()) {
      ObjectMapper mapper = new ObjectMapper();
      File notesFile = new File(notesFilePath);
      ImportList notes = mapper.readValue(notesFile, new TypeReference<ImportList>() {
      });
      Wiki wiki = wikiService.getWikiByTypeAndOwner(parent.getWikiType(), parent.getWikiOwner());
      if (StringUtils.isNotEmpty(conflict) && (conflict.equals("replaceAll"))) {
        List<Page> notesTodelete = getAllNotes(parent);
        for (Page noteTodelete : notesTodelete) {
          if (!NoteConstants.NOTE_HOME_NAME.equals(noteTodelete.getName()) && !noteTodelete.getId().equals(parent.getId())) {
            try {
              // The note may have already been deleted as part of the cascade deletion of one
              // of its ancestors processed earlier in this loop.
              if (getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), noteTodelete.getName()) != null) {
                deleteNote(wiki.getType(), wiki.getOwner(), noteTodelete.getName(), userIdentity);
              }
            } catch (Exception e) {
              log.warn("Note {} connot be deleted for import", noteTodelete.getName(), e);
            }
          }
        }
      }
      // Map of imported notes ids, used to reindex inserted note links: by name for the
      // legacy "content-link" element format, by source id for the "content-link" anchor format.
      Map<String, String> importedNotesIdsByName = new HashMap<>();
      Map<String, String> importedNotesIdsBySourceId = new HashMap<>();
      for (Page note : notes.getNotes()) {
        importNote(note,
                   parent,
                   featuredImages,
                   wikiService.getWikiByTypeAndOwner(parent.getWikiType(), parent.getWikiOwner()),
                   conflict,
                   userIdentity,
                   importedNotesIdsByName,
                   importedNotesIdsBySourceId);
      }
      for (Page note : notes.getNotes()) {
        replaceInsertedNotes(note, wiki, userIdentity, importedNotesIdsByName, importedNotesIdsBySourceId);
        replaceIncludedPages(note, wiki, userIdentity);
      }
      cleanUp(notesFile);
    }

  }

  /**
   * {@inheritDoc}
   */
  @Override
  public PageList<SearchResult> search(WikiSearchData data) throws WikiException {
    try {
      SearchMatches searchMatches = collectFieldMatches(data, getSearchMatchService());
      PageList<SearchResult> result = dataStorage.search(data);
      attachFieldMatches(result.getAll(), searchMatches);

      if ((data.getTitle() != null) && (data.getWikiType() != null)
          && (data.getWikiOwner() != null)
          && (result.getPageSize() > 0)) {
        Page homePage = wikiService.getWikiByTypeAndOwner(data.getWikiType(), data.getWikiOwner()).getWikiHome();
        if (data.getTitle().equals("") || homePage != null && homePage.getTitle().contains(data.getTitle())) {
          Calendar wikiHomeCreateDate = Calendar.getInstance();
          wikiHomeCreateDate.setTime(homePage.getCreatedDate());

          Calendar wikiHomeUpdateDate = Calendar.getInstance();
          wikiHomeUpdateDate.setTime(homePage.getUpdatedDate());

          SearchResult wikiHomeResult = new SearchResult(data.getWikiType(),
                                                         data.getWikiOwner(),
                                                         homePage.getName(),
                                                         null,
                                                         homePage.getTitle(),
                                                         SearchResultType.PAGE,
                                                         wikiHomeUpdateDate,
                                                         wikiHomeCreateDate);
          List<SearchResult> tempSearchResult = result.getAll();
          tempSearchResult.add(wikiHomeResult);
          result = new ObjectPageList<>(tempSearchResult, result.getPageSize());
        }
      }
      return result;
    } catch (Exception e) {
      log.error("Cannot search on wiki " + data.getWikiType() + ":" + data.getWikiOwner() + " - Cause : " + e.getMessage(), e);
    }
    return new ObjectPageList<>(new ArrayList<SearchResult>(), 0);
  }

  /**
   * Asks the notes search contributors, once, for the notes matching the
   * keyword in their own data, and adds the ids they found to the search
   * data, so that the query returns those of them the viewer may read. Nothing
   * is asked when the search does not ask for field matches, has no keyword,
   * filters the notes tree, or has no viewer.
   *
   * The contributors are asked for the page's end ({@code offset + limit}),
   * capped at {@link SearchMatchService#MAX_CONTRIBUTED}, the most ids the
   * service keeps, and at least 1: a client-chosen offset or limit, or the
   * unbounded default limit, never sizes a contributor's search. The
   * contributed set therefore depends on the page asked, so offset paging is
   * not stable with form-value matches: a caller grows the limit instead.
   *
   * @param data the search data, given the contributed ids
   * @param searchMatchService the service merging the contributors, may be null
   * @return what the contributors found, {@link SearchMatches#EMPTY} when
   *         nothing was asked or found
   */
  static SearchMatches collectFieldMatches(WikiSearchData data, SearchMatchService searchMatchService) {
    if (searchMatchService == null || data == null || !data.isFieldMatches() || data.isNotesTreeFilter()
        || StringUtils.isBlank(data.getKeyword()) || data.getViewer() == null) {
      return SearchMatches.EMPTY;
    }
    List<Long> spaceIds = data.getSpaceIds() == null ? List.of()
                                                      : data.getSpaceIds()
                                                            .stream()
                                                            .filter(StringUtils::isNumeric)
                                                            .map(Long::parseLong)
                                                            .toList();
    long pageEnd = data.getOffset() + data.getLimit();
    SearchMatchRequest request = new SearchMatchRequest(data.getViewer(),
                                                        data.getKeyword().trim(),
                                                        spaceIds,
                                                        (int) Math.min(Math.max(pageEnd, 1),
                                                                       SearchMatchService.MAX_CONTRIBUTED),
                                                        data.getLocale() == null ? Locale.ENGLISH : data.getLocale());
    SearchMatches searchMatches = searchMatchService.collect(NOTES_SEARCH_CONTENT_TYPE, request, List.of());
    if (searchMatches == null || searchMatches.ids() == null || searchMatches.ids().isEmpty()) {
      return SearchMatches.EMPTY;
    }
    data.setContributedIds(searchMatches.ids());
    return searchMatches;
  }

  /**
   * Attaches to each returned note what matched in a contributor's data, when
   * its index document is the one a contributed id names: a translation found
   * by its text gets nothing, and a note the query did not return gets
   * nothing.
   *
   * @param results the returned notes
   * @param searchMatches what the contributors found
   */
  static void attachFieldMatches(List<SearchResult> results, SearchMatches searchMatches) {
    if (results == null || searchMatches == null || searchMatches.matches() == null || searchMatches.matches().isEmpty()) {
      return;
    }
    results.stream()
           .filter(result -> result != null && result.getDocumentId() != null)
           .forEach(result -> result.setFieldMatches(searchMatches.matches().get(result.getDocumentId())));
  }

  /**
   * The service merging the search contributors, looked up when a search runs,
   * or null when it is not deployed.
   *
   * @return the service, or null
   */
  private SearchMatchService getSearchMatchService() {
    if (searchMatchService == null) {
      searchMatchService = ExoContainerContext.getService(SearchMatchService.class);
    }
    return searchMatchService;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Page getNoteByIdAndLang(Long pageId, Identity userIdentity, String source, String lang) throws WikiException,
                                                                                                 IllegalAccessException {
    Page page = getNoteById(String.valueOf(pageId), userIdentity, source);
    PageVersion publishedVersion = dataStorage.getPublishedVersionByPageIdAndLang(pageId, lang);
    if (page != null && publishedVersion != null) {
      page.setTitle(publishedVersion.getTitle());
      page.setContent(publishedVersion.getContent());
      page.setMarkdownContent(publishedVersion.getMarkdownContent());
      page.setLang(publishedVersion.getLang());
      page.setProperties(publishedVersion.getProperties());
      page.setLatestVersionId(publishedVersion.getId());
      page.setLastUpdater(publishedVersion.getAuthor());
      if (lang != null) {
        page.setMetadatas(retrieveMetadataItems(pageId + "-" + lang, userIdentity.getUserId()));
      }
    }
    if (page != null && publishedVersion == null && lang != null) {
      // no version with lang, set the latest version id without lang
      publishedVersion = dataStorage.getPublishedVersionByPageIdAndLang(pageId, null);
      page.setLatestVersionId(publishedVersion == null ? null : publishedVersion.getId());
    }
    return page;
  }

  @Override
  @SneakyThrows
  public Page getNoteByIdAndLang(Long pageId, String lang) {
    Page page = getNoteById(String.valueOf(pageId));
    PageVersion publishedVersion = dataStorage.getPublishedVersionByPageIdAndLang(pageId, lang);
    if (page != null && publishedVersion != null) {
      page.setTitle(publishedVersion.getTitle());
      page.setContent(publishedVersion.getContent());
      page.setMarkdownContent(publishedVersion.getMarkdownContent());
      page.setLang(publishedVersion.getLang());
      page.setProperties(publishedVersion.getProperties());
      page.setLatestVersionId(publishedVersion.getId());
    }
    return page;
  }

  /**
   * {@inheritDoc}
   */
  public PageVersion getPublishedVersionByPageIdAndLang(Long pageId, String lang) {
    return dataStorage.getPublishedVersionByPageIdAndLang(pageId, lang);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<String> getPageAvailableTranslationLanguages(Long pageId,
                                                           boolean withDrafts) throws WikiException {
    Set<String> langs = new HashSet<>(dataStorage.getPageAvailableTranslationLanguages(pageId));
    if (withDrafts) {
      List<DraftPage> drafts = dataStorage.getDraftsOfPage(pageId);
      drafts = drafts.stream()
                     .filter(jsonNodeData -> StringUtils.isNotBlank(jsonNodeData.getLang()))
                     .toList();
      langs.addAll(drafts.stream().map(DraftPage::getLang).toList());
    }
    return langs.stream().toList();
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<String> getPageAvailableTranslationLanguages(Long pageId,
                                                           Identity identity,
                                                           boolean withDrafts) throws ObjectNotFoundException, WikiException {
    Page note = pageId == null ? null : getNoteById(String.valueOf(pageId));
    if (note == null || note.isDeleted() || !canViewNote(note, identity.getUserId())) {
      // A deleted note, or one the user cannot view, is answered like a missing one
      throw new ObjectNotFoundException("note not found");
    }
    return getPageAvailableTranslationLanguages(pageId, withDrafts && canEditNote(note, identity.getUserId()));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<String> getPageAvailableTranslationLanguages(Long pageId, String userId, boolean withDrafts) throws WikiException {
    return getPageAvailableTranslationLanguages(pageId, withDrafts);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<PageHistory> getVersionsHistoryOfNoteByLang(Page note, String userName, String lang) throws WikiException {
    List<PageHistory> pageHistories = dataStorage.getPageHistoryVersionsByPageIdAndLang(Long.valueOf(note.getId()), lang);
    if (lang == null && pageHistories.isEmpty()) {
      PageVersion pageVersion = dataStorage.addPageVersion(note, userName);
      pageVersion.setId(note.getId() + "-" + pageVersion.getName());
      copyNotePageProperties(note,
                             pageVersion,
                             note.getLang(),
                             null,
                             NOTE_METADATA_PAGE_OBJECT_TYPE,
                             NOTE_METADATA_VERSION_PAGE_OBJECT_TYPE,
                             userName);
      pageHistories = dataStorage.getPageHistoryVersionsByPageIdAndLang(Long.valueOf(note.getId()), null);
    }
    return pageHistories;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage getLatestDraftPageByTargetPageAndLang(Long targetPageId, String lang) {
    return dataStorage.getLatestDraftPageByTargetPageAndLang(targetPageId, lang);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public DraftPage getLatestDraftPageByUserAndTargetPageAndLang(Long targetPageId, String username, String lang) {
    return getLatestDraftPageByTargetPageAndLang(targetPageId, lang);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void deleteVersionsByNoteIdAndLang(Long noteId, String lang, boolean broadcast) throws Exception {
    Page note = getNoteById(String.valueOf(noteId));
    if (note != null) {
      deleteNoteMetadataProperties(note, lang, NOTE_METADATA_PAGE_OBJECT_TYPE);
    }
    dataStorage.deleteVersionsByNoteIdAndLang(noteId, lang);
    List<DraftPage> drafts = dataStorage.getDraftsOfPage(noteId);
    for (DraftPage draftPage : drafts) {
      if (StringUtils.equals(draftPage.getLang(), lang)) {
        removeDraftById(draftPage.getId());
      }
    }
    processPageContent(String.valueOf(noteId), StringUtils.EMPTY, lang);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void deleteVersionsByNoteIdAndLang(Long noteId, String lang) throws Exception {
    deleteVersionsByNoteIdAndLang(noteId, lang, false);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void deleteVersionsByNoteIdAndLang(Long noteId, String userName, String lang) throws Exception {
    deleteVersionsByNoteIdAndLang(noteId, lang);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void deleteTranslation(Long noteId, String lang, Identity userIdentity) throws Exception {
    Page note;
    try {
      note = getNoteById(String.valueOf(noteId), userIdentity);
    } catch (IllegalAccessException e) {
      // A note the user cannot view is answered as a missing one
      throw new ObjectNotFoundException("note not found");
    }
    if (note == null || note.isDeleted()) {
      throw new ObjectNotFoundException("note not found");
    }
    if (!note.isCanManage()) {
      throw new IllegalAccessException("User does not have edit permissions on the note.");
    }
    deleteVersionsByNoteIdAndLang(noteId, lang, true);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<DraftPage> getDraftsOfWiki(String wikiOwner, String wikiType, String wikiHome) {
    return dataStorage.getDraftsOfWiki(wikiOwner, wikiType, wikiHome);
  }

  public void removeOrphanDraftPagesByParentPage(long parentPageId) {
    dataStorage.deleteOrphanDraftPagesByParentPage(parentPageId);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public Long saveNoteFeaturedImage(Page note, NoteFeaturedImage featuredImage) throws Exception {
    if (featuredImage == null) {
      return null;
    }
    long featuredImageId = featuredImage.getId() != null ? featuredImage.getId() : 0L;
    String uploadId = featuredImage.getUploadId();
    if (uploadId != null) {

      UploadResource uploadResource = uploadService.getUploadResource(uploadId);
      if (uploadResource != null && uploadResource.getStatus() != UploadResource.UPLOADING_STATUS) {
        String fileDiskLocation = uploadResource.getStoreLocation();
        try (InputStream inputStream = new FileInputStream(fileDiskLocation);) {
          FileItem fileItem = new FileItem(featuredImageId,
                                           note.getName(),
                                           featuredImage.getMimeType(),
                                           FILE_NAME_SPACE,
                                           inputStream.available(),
                                           new Date(),
                                           null,
                                           false,
                                           inputStream);
          if (featuredImageId == 0) {
            fileItem = fileService.writeFile(fileItem);
          } else {
            fileItem = fileService.updateFile(fileItem);
          }
          if (fileItem != null && fileItem.getFileInfo() != null) {
            return fileItem.getFileInfo().getId();
          }
        } catch (Exception e) {
          log.error("Error while saving note featured image", e);
        } finally {
          uploadService.removeUploadResource(uploadId);
        }
      }
    }
    return featuredImageId;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public NoteFeaturedImage getNoteFeaturedImageInfo(Long noteId,
                                                    String lang,
                                                    boolean isDraft,
                                                    String thumbnailSize,
                                                    long userIdentityId,
                                                    Long versionNumber) throws Exception {
    if (noteId == null) {
      throw new IllegalArgumentException("note id is mandatory");
    }
    org.exoplatform.social.core.identity.model.Identity identity = identityManager.getIdentity(userIdentityId);
    String metadataType = isDraft ? NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE : NOTE_METADATA_PAGE_OBJECT_TYPE;
    Page note;
    if (isDraft) {
      note = getDraftNoteById(String.valueOf(noteId), identity.getRemoteId());
    } else {
      note = getNoteByIdAndLang(noteId, lang);
    }
    // A deleted note is answered like a missing one
    if (note == null || note.isDeleted()) {
      throw new ObjectNotFoundException("Note with id: " + noteId + " and lang: " + lang + " not found");
    }
    if (versionNumber != null) {
      note.setId(note.getId() + "-" + String.valueOf(versionNumber));
      metadataType = NOTE_METADATA_VERSION_PAGE_OBJECT_TYPE;
    }
    MetadataItem metadataItem = getNoteMetadataItem(note,
                                                    lang,
                                                    metadataType);
    if (metadataItem != null && !MapUtils.isEmpty(metadataItem.getProperties())) {
      String featuredImageIdProp = metadataItem.getProperties().get(FEATURED_IMAGE_ID);
      String featuredImageAltText = metadataItem.getProperties().get(FEATURED_IMAGE_ALT_TEXT);
      long noteFeaturedImageId = featuredImageIdProp != null
                                 && !featuredImageIdProp.equals("null") ? Long.parseLong(featuredImageIdProp) : 0L;
      FileItem fileItem = fileService.getFile(noteFeaturedImageId);
      if (fileItem != null && fileItem.getFileInfo() != null) {
        FileInfo fileInfo = fileItem.getFileInfo();
        if (thumbnailSize != null) {
          int[] dimension = org.exoplatform.social.common.Utils.parseDimension(thumbnailSize);
          fileItem = imageThumbnailService.getOrCreateThumbnail(fileItem, dimension[0], dimension[1]);
        }
        return new NoteFeaturedImage(fileInfo.getId(),
                                     fileInfo.getName(),
                                     fileInfo.getMimetype(),
                                     fileInfo.getSize(),
                                     fileInfo.getUpdatedDate().getTime(),
                                     fileItem.getAsStream(),
                                     featuredImageAltText);
      }
    }
    return null;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void removeNoteFeaturedImage(Long noteId,
                                      Long featuredImageId,
                                      String lang,
                                      boolean isDraft,
                                      Long userIdentityId) throws Exception {
    boolean removeFeaturedImageFile = true;
    Page note;
    if (isDraft) {
      DraftPage draftPage = getDraftNoteById(String.valueOf(noteId),
                                             identityManager.getIdentity(userIdentityId).getRemoteId());
      if (draftPage != null && (draftPage.getTargetPageId() == null
                                || isOriginalFeaturedImage(draftPage,
                                                           getNoteByIdAndLang(Long.valueOf(draftPage.getTargetPageId()),
                                                                              lang)))) {
        removeFeaturedImageFile = false;
      }
      note = draftPage;
    } else {
      note = getNoteByIdAndLang(noteId, lang);
    }
    if (note == null) {
      throw new ObjectNotFoundException("note not found");
    }
    MetadataItem metadataItem = getNoteMetadataItem(note,
                                                    lang,
                                                    isDraft ? NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE :
                                                            NOTE_METADATA_PAGE_OBJECT_TYPE);
    // The file is kept while another note or draft still names it. A draft's
    // cover may also be named by a version of its page, which a published
    // note's own removal never counts: its versions hold the cover it replaced.
    if (removeFeaturedImageFile && featuredImageId != null && featuredImageId > 0
        && !isFeaturedImageReferenced(featuredImageId, metadataItem, isDraft)) {
      fileService.deleteFile(featuredImageId);
    }
    if (metadataItem != null) {
      Map<String, String> properties = metadataItem.getProperties();
      properties.remove(FEATURED_IMAGE_ID);
      properties.remove(FEATURED_IMAGE_UPDATED_DATE);
      properties.remove(FEATURED_IMAGE_ALT_TEXT);
      metadataItem.setProperties(properties);
      metadataService.updateMetadataItem(metadataItem, userIdentityId, false);
    }
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public NotePageProperties saveNoteMetadata(NotePageProperties notePageProperties,
                                             String lang,
                                             Long userIdentityId) throws Exception {
    return saveNoteMetadata(notePageProperties, lang, userIdentityId, null);
  }

  /**
   * @param publishedDraftFeaturedImageId the cover of the draft being
   *          published to this note, when the caller wrote it or may edit it,
   *          accepted besides the note's own
   */
  private NotePageProperties saveNoteMetadata(NotePageProperties notePageProperties,
                                              String lang,
                                              Long userIdentityId,
                                              Long publishedDraftFeaturedImageId) throws Exception {
    if (notePageProperties == null) {
      return null;
    }
    Page note;
    Long featuredImageId = null;
    NoteFeaturedImage featuredImage = notePageProperties.getFeaturedImage();
    if (notePageProperties.isDraft()) {
      note = getDraftNoteById(String.valueOf(notePageProperties.getNoteId()),
                              identityManager.getIdentity(userIdentityId).getRemoteId());
    } else {
      note = getNoteByIdAndLang(notePageProperties.getNoteId(), lang);
    }
    if (note == null) {
      throw new ObjectNotFoundException("note not found");
    }

    Long keptFeaturedImageId = null;
    Long replacedFeaturedImageId = null;
    if (featuredImage != null) {
      // only the note's own cover, the one it shares with its page or its
      // default language, or the cover of the draft being published, is
      // accepted; an upload is always written to a new file
      String objectType = notePageProperties.isDraft() ? NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE : NOTE_METADATA_PAGE_OBJECT_TYPE;
      Long ownFeaturedImageId = getStoredFeaturedImageId(note, lang, objectType);
      Set<Long> sharedFeaturedImageIds = getSharedFeaturedImageIds(note,
                                                                   lang,
                                                                   notePageProperties.isDraft(),
                                                                   identityManager.getIdentity(userIdentityId).getRemoteId());
      if (publishedDraftFeaturedImageId != null) {
        sharedFeaturedImageIds.add(publishedDraftFeaturedImageId);
      }
      Long requestedFeaturedImageId = featuredImage.getId();
      boolean accepted = requestedFeaturedImageId != null
          && (requestedFeaturedImageId.equals(ownFeaturedImageId) || sharedFeaturedImageIds.contains(requestedFeaturedImageId));
      if (featuredImage.isToDelete()) {
        // a removal naming a cover the note does not show leaves its own
        if (accepted || requestedFeaturedImageId == null || requestedFeaturedImageId <= 0) {
          removeNoteFeaturedImage(Long.valueOf(note.getId()),
                                  accepted && requestedFeaturedImageId.equals(ownFeaturedImageId) ? ownFeaturedImageId : null,
                                  lang,
                                  notePageProperties.isDraft(),
                                  userIdentityId);
        }
      } else {
        if (featuredImage.getUploadId() != null) {
          featuredImage.setId(null);
        } else if (!accepted && requestedFeaturedImageId != null && requestedFeaturedImageId > 0) {
          featuredImage.setId(ownFeaturedImageId);
        }
        featuredImageId = saveNoteFeaturedImage(note, featuredImage);
        if (featuredImage.getUploadId() != null && (featuredImageId == null || featuredImageId <= 0)) {
          // an upload that could not be written leaves the current cover
          featuredImageId = null;
          keptFeaturedImageId = ownFeaturedImageId;
        } else if (featuredImage.getUploadId() != null && (notePageProperties.isDraft() || lang != null)
            && ownFeaturedImageId != null && !ownFeaturedImageId.equals(featuredImageId)
            && !sharedFeaturedImageIds.contains(ownFeaturedImageId)) {
          // the cover a draft or a translation replaces is released once the
          // new one is saved, unless something still names it
          replacedFeaturedImageId = ownFeaturedImageId;
        }
      }
    }
    NoteMetadataObject noteMetadataObject =
                                          buildNoteMetadataObject(note,
                                                                  lang,
                                                                  notePageProperties.isDraft() ?
                                                                                               NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE :
                                                                                               NOTE_METADATA_PAGE_OBJECT_TYPE);
    MetadataItem metadataItem = getNoteMetadataItem(note,
                                                    lang,
                                                    notePageProperties.isDraft() ? NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE :
                                                                                 NOTE_METADATA_PAGE_OBJECT_TYPE);

    Map<String, String> properties = new HashMap<>();
    if (metadataItem != null && metadataItem.getProperties() != null) {
      properties = metadataItem.getProperties();
    }
    properties.put(SUMMARY_PROP, notePageProperties.getSummary() != null ? notePageProperties.getSummary() : "");
    properties.put(HIDE_AUTHOR_PROP, String.valueOf(notePageProperties.isHideAuthor()));
    properties.put(HIDE_REACTION_PROP, String.valueOf(notePageProperties.isHideReaction()));
    if (featuredImageId != null) {
      properties.put(FEATURED_IMAGE_ID, String.valueOf(featuredImageId));
      properties.put(FEATURED_IMAGE_UPDATED_DATE, String.valueOf(new Date().getTime()));
      properties.put(FEATURED_IMAGE_ALT_TEXT, notePageProperties.getFeaturedImage().getAltText());
    }
    if (metadataItem == null) {
      metadataService.createMetadataItem(noteMetadataObject, NOTES_METADATA_KEY, properties, userIdentityId, false);
    } else {
      metadataItem.setProperties(properties);
      metadataService.updateMetadataItem(metadataItem, userIdentityId, false);
    }
    if (replacedFeaturedImageId != null && !isFeaturedImageReferenced(replacedFeaturedImageId, null, true)) {
      fileService.deleteFile(replacedFeaturedImageId);
    }
    if (featuredImage != null) {
      featuredImage.setId(featuredImageId != null ? featuredImageId : keptFeaturedImageId);
      featuredImage.setLastUpdated(Long.valueOf(properties.getOrDefault(FEATURED_IMAGE_UPDATED_DATE, "0")));
      featuredImage.setUploadId(null);
      notePageProperties.setFeaturedImage(featuredImage);
    }
    return notePageProperties;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public NotePageProperties saveNoteMetadata(NotePageProperties pageProperties,
                                             String lang,
                                             Identity userIdentity) throws Exception {
    if (pageProperties == null) {
      return null;
    }
    String noteId = String.valueOf(pageProperties.getNoteId());
    Page note = pageProperties.isDraft() ? getDraftNoteById(noteId, userIdentity.getUserId())
                                        : getNoteById(noteId, userIdentity);
    if (note == null || note.isDeleted()) {
      throw new ObjectNotFoundException("note not found");
    }
    if (!note.isCanManage()) {
      throw new IllegalAccessException("User does not have edit permissions on the note.");
    }
    long userIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(userIdentity.getUserId()).getId());
    return saveNoteMetadata(pageProperties, lang, userIdentityId);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public PageVersion getPageVersionById(Long versionId) {
    if (versionId == null) {
      throw new IllegalArgumentException("version id is mandatory");
    }
    return dataStorage.getPageVersionById(versionId);
  }

  // ******* Listeners *******/

  public void postUpdatePageVersionLanguage(String versionPageId) {
    List<PageWikiListener> listeners = wikiService.getPageListeners();
    for (PageWikiListener l : listeners) {
      l.postUpdatePageVersion(versionPageId);
    }
  }

  public void postDeletePageVersionLanguage(PageVersion pageVersion) {
    List<PageWikiListener> listeners = wikiService.getPageListeners();
    for (PageWikiListener l : listeners) {
      l.postDeletePageVersion(pageVersion);
    }
  }

  public void postUpdatePage(final String wikiType,
                             final String wikiOwner,
                             final String pageId,
                             Page page,
                             PageUpdateType wikiUpdateType) throws WikiException {
    List<PageWikiListener> listeners = wikiService.getPageListeners();
    for (PageWikiListener l : listeners) {
      try {
        l.postUpdatePage(wikiType, wikiOwner, pageId, page, wikiUpdateType);
      } catch (WikiException e) {
        if (log.isWarnEnabled()) {
          log.warn(String.format("Executing listener [%s] on [%s] failed", l, page.getName()), e);
        }
      }
    }
  }

  public void postAddPage(final String wikiType, final String wikiOwner, final String pageId, Page page) throws WikiException {
    List<PageWikiListener> listeners = wikiService.getPageListeners();
    for (PageWikiListener l : listeners) {
      try {
        l.postAddPage(wikiType, wikiOwner, pageId, page);
      } catch (WikiException e) {
        if (log.isWarnEnabled()) {
          log.warn(String.format("Executing listener [%s] on [%s] failed", l, page.getName()), e);
        }
      }
    }
  }

  public void postDeletePage(String wikiType, String wikiOwner, String pageId, Page page) throws WikiException {
    List<PageWikiListener> listeners = wikiService.getPageListeners();
    for (PageWikiListener l : listeners) {
      try {
        l.postDeletePage(wikiType, wikiOwner, pageId, page);
      } catch (WikiException e) {
        if (log.isWarnEnabled()) {
          log.warn(String.format("Executing listener [%s] on [%s] failed", l, page.getName()), e);
        }
      }
    }
  }

  public void postOpenByTree(String wikiType, String wikiOwner, String pageId, Page page) throws WikiException {
    List<PageWikiListener> listeners = wikiService.getPageListeners();
    for (PageWikiListener l : listeners) {
      try {
        l.postgetPagefromTree(wikiType, wikiOwner, pageId, page);
      } catch (WikiException e) {
        if (log.isWarnEnabled()) {
          log.warn(String.format("Executing listener [%s] on [%s] failed", l, page.getName()), e);
        }
      }
    }
  }

  public void postOpenByBreadCrumb(String wikiType, String wikiOwner, String pageId, Page page) throws WikiException {
    List<PageWikiListener> listeners = wikiService.getPageListeners();
    for (PageWikiListener l : listeners) {
      try {
        l.postgetPagefromBreadCrumb(wikiType, wikiOwner, pageId, page);
      } catch (WikiException e) {
        if (log.isWarnEnabled()) {
          log.warn(String.format("Executing listener [%s] on [%s] failed", l, page.getName()), e);
        }
      }
    }
  }

  @Override
  public void markNoteAsViewed(Page note, Identity userIdentity) {
    List<PageWikiListener> listeners = wikiService.getPageListeners();
    for (PageWikiListener l : listeners) {
      try {
        l.markNoteAsViewed(note, userIdentity.getUserId());
      } catch (Exception e) {
        if (log.isWarnEnabled()) {
          log.warn(String.format("Executing listener [%s] on [%s] failed", l, note.getName()), e);
        }
      }
    }
  }

  public void updateNotesPosition(NoteReorder noteReorder, Identity userIdentity) throws IllegalAccessException {
    Page existingNote = getNoteById(noteReorder.getPageId());
    if (existingNote == null || existingNote.isDeleted()) {
      throw new EntityNotFoundException("Note to update not found");
    } else if (userIdentity == null || !canEditNote(existingNote, userIdentity.getUserId())) {
      throw new IllegalAccessException("User does not have edit the note.");
    }
    // The storage re-parents the note whenever the request names a source
    // parent other than its target parent
    if (noteReorder.getSourceParentId() != null
        && !noteReorder.getSourceParentId().equals(noteReorder.getTargetParentId())
        && StringUtils.isNotBlank(noteReorder.getTargetParentId())) {
      Page destinationNote = getNoteById(noteReorder.getTargetParentId());
      if (destinationNote == null) {
        throw new EntityNotFoundException("Destination note not found");
      }
      checkMoveDestination(existingNote, destinationNote, userIdentity);
    }
    if (StringUtils.isNotBlank(noteReorder.getTargetParentId())) {
      Page targetParent = getNoteById(noteReorder.getTargetParentId());
      if (targetParent != null && targetParent.isDeleted()) {
        throw new IllegalArgumentException("Destination parent note not found");
      }
    }
    dataStorage.updateNotesPosition(noteReorder, (type, owner) -> canMoveIntoWiki(type, owner, userIdentity.getUserId()));
    Page updatedPage = getNoteById(noteReorder.getPageId());
    PageUpdateType updateType = StringUtils.equals(existingNote.getParentPageId(),
                                                   updatedPage.getParentPageId()) ? PageUpdateType.EDIT_PAGE_PROPERTIES :
                                                                                  PageUpdateType.MOVE_PAGE;
    postUpdatePage(updatedPage.getWikiType(),
                   updatedPage.getWikiOwner(),
                   updatedPage.getName(),
                   new Page(updatedPage),
                   updateType);
  }

  /******* Private methods *******/

  /**
   * Whether a user may put notes into a notebook: the notebook's own edit
   * check, {@link WikiService#canManageWiki(String, String, String)}, the one
   * that governs creating a note in it.
   */
  private boolean canMoveIntoWiki(String wikiType, String wikiOwner, String username) {
    return wikiService.canManageWiki(wikiType, wikiOwner, username);
  }

  private void deleteNoteMetadataProperties(Page note, String lang, String objectType) throws Exception {
    MetadataItem draftNoteMetadataItem = getNoteMetadataItem(note, lang, objectType);
    if (draftNoteMetadataItem != null) {
      Map<String, String> properties = draftNoteMetadataItem.getProperties();
      if (properties != null && properties.getOrDefault(FEATURED_IMAGE_ID, null) != null) {
        String featuredImageId = properties.get(FEATURED_IMAGE_ID);
        if (note.isDraftPage() && ((DraftPage) note).getTargetPageId() != null) {
          removeNoteFeaturedImage(Long.parseLong(note.getId()),
                                  Long.parseLong(featuredImageId),
                                  lang,
                                  true,
                                  Long.parseLong(identityManager.getOrCreateUserIdentity(note.getOwner()).getId()));
        } else if (note.isDraftPage()) {
          // When delete a draft of non-existing page
          // check if its featured image was linked to a saved page
          if (!isFeaturedImageReferenced(Long.parseLong(featuredImageId), draftNoteMetadataItem, true)) {
            fileService.deleteFile(Long.parseLong(featuredImageId));
          }
        } else if (!isFeaturedImageReferenced(Long.parseLong(featuredImageId), draftNoteMetadataItem, false)) {
          fileService.deleteFile(Long.parseLong(featuredImageId));
        }
      }
      metadataService.deleteMetadataItem(draftNoteMetadataItem.getId(), false);
    }
  }

  /**
   * @return true when a note or a draft metadata item other than the excluded
   *         one still names the cover file, or, with includeVersions, a
   *         version of a note does
   */
  private boolean isFeaturedImageReferenced(Long featuredImageId, MetadataItem excludedItem, boolean includeVersions) {
    if (featuredImageId == null) {
      return false;
    }
    List<String> objectTypes = includeVersions ? List.of(NOTE_METADATA_PAGE_OBJECT_TYPE,
                                                         NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE,
                                                         NOTE_METADATA_VERSION_PAGE_OBJECT_TYPE) :
                                               List.of(NOTE_METADATA_PAGE_OBJECT_TYPE, NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE);
    for (String objectType : objectTypes) {
      List<MetadataItem> items =
                               metadataService.getMetadataItemsByMetadataNameAndTypeAndObjectAndMetadataItemProperty(NOTES_METADATA_TYPE.getName(),
                                                                                                                     NOTES_METADATA_TYPE.getName(),
                                                                                                                     objectType,
                                                                                                                     FEATURED_IMAGE_ID,
                                                                                                                     String.valueOf(featuredImageId),
                                                                                                                     0,
                                                                                                                     0);
      if (items != null && items.stream().anyMatch(item -> excludedItem == null || item.getId() != excludedItem.getId())) {
        return true;
      }
    }
    return false;
  }

  /**
   * Tells whether an imported note changes the content of the stored note it
   * updates. An import carries HTML only, so it never changes a Markdown note's
   * content, whose HTML is the rendering of its source: comparing that
   * rendering with the imported HTML would version an unchanged source
   * (EXO-96501). A rich-text note compares its HTML, as before.
   *
   * @param storedNote the stored note the import updates
   * @param importedNote the imported note
   * @return true when the imported content differs from the stored one
   */
  private boolean isImportedContentChanged(Page storedNote, Page importedNote) {
    return !isMarkdown(storedNote) && !storedNote.getContent().equals(importedNote.getContent());
  }

  /**
   * Makes a Markdown note read from an export a rich-text note holding its
   * exported HTML. An export carries a note's syntax and HTML, never its
   * Markdown source: imported as a Markdown note, it would be rendered from no
   * source and saved empty (EXO-96501).
   *
   * @param note the note read from the export
   */
  private void importMarkdownNoteAsRichText(Page note) {
    if (isMarkdown(note)) {
      note.setSyntax(wikiService.getDefaultWikiSyntaxId());
      note.setMarkdownContent(null);
    }
  }

  private void importNote(Page note,
                          Page parent,
                          Map<String, String> featuredImages,
                          Wiki wiki,
                          String conflict,
                          Identity userIdentity,
                          Map<String, String> importedNotesIdsByName,
                          Map<String, String> importedNotesIdsBySourceId) throws Exception {

    Page targetNote = null;
    String originalNoteName = note.getName();
    String sourceNoteId = note.getId();
    importMarkdownNoteAsRichText(note);
    File featuredImageFile = extractNoteFeaturedImageFileToImport(note, featuredImages);
    Page parent_ = getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), parent.getName());
    if (parent_ == null) {
      parent_ = wiki.getWikiHome();
    }
    Page note_ = note;
    if (!NoteConstants.NOTE_HOME_NAME.equals(note.getName())) {
      note.setId(null);
      Page note_2 = getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), note.getName());
      if (note_2 == null) {
        note_ = createNote(wiki, parent_.getName(), note, userIdentity, false, true);
        targetNote = note_;
      } else {
        if (StringUtils.isNotEmpty(conflict)) {
          if (conflict.equals("overwrite") || conflict.equals("replaceAll")) {
            deleteNote(wiki.getType(), wiki.getOwner(), note.getName());
            note_ = createNote(wiki, parent_.getName(), note, userIdentity, false, true);
            targetNote = note_;
          }
          if (conflict.equals("duplicate")) {
            note_ = createNote(wiki, parent_.getName(), note, userIdentity, true, true);
            targetNote = note_;
          }
          if (conflict.equals("update")) {
            if (!note_2.getTitle().equals(note.getTitle()) || isImportedContentChanged(note_2, note)
                || !Objects.equals(note_2.getProperties(), note.getProperties())) {
              note_2.setTitle(note.getTitle());
              note_2 = updateNote(note_2, PageUpdateType.EDIT_PAGE_CONTENT, userIdentity);
              createVersionOfNote(note_2, userIdentity.getUserId(), true);
              targetNote = note_2;
            }
          }
        }
      }
    } else {
      if (StringUtils.isNotEmpty(conflict)
          && (conflict.equals("update") || conflict.equals("overwrite") || conflict.equals("replaceAll"))) {
        Page note_1 = getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), note.getName());
        if (isImportedContentChanged(note_1, note) || !Objects.equals(note_1.getProperties(), note.getProperties())) {
          note_1.setContent(note.getContent());
          note_1 = updateNote(note_1, PageUpdateType.EDIT_PAGE_CONTENT, userIdentity);
          createVersionOfNote(note_1, userIdentity.getUserId(), true);
          targetNote = note_1;
        }
      }
    }
    if (featuredImageFile != null) {
      saveImportedFeaturedImage(featuredImageFile,
                                targetNote,
                                Long.parseLong(identityManager.getOrCreateUserIdentity(userIdentity.getUserId()).getId()));
    }
    Page importedNote = targetNote;
    if (importedNote == null) {
      importedNote = getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), note.getName());
    }
    if (importedNote != null && importedNote.getId() != null) {
      if (StringUtils.isNotEmpty(originalNoteName)) {
        importedNotesIdsByName.put(originalNoteName, importedNote.getId());
      }
      if (StringUtils.isNotEmpty(sourceNoteId)) {
        importedNotesIdsBySourceId.put(sourceNoteId, importedNote.getId());
      }
    }
    if (note.getChildren() != null) {
      for (Page child : note.getChildren()) {
        importNote(child, note_, featuredImages, wiki, conflict, userIdentity, importedNotesIdsByName, importedNotesIdsBySourceId);
      }
    }
  }

  private List<Page> getAllNotes(Page note) throws WikiException {
    List<Page> listOfNotes = new ArrayList<>();
    addAllNodes(note, listOfNotes);
    return listOfNotes;
  }

  private void cleanUp(File file) throws IOException {
    if (Files.exists(file.toPath())) {
      Files.delete(file.toPath());
    }
  }

  private void computeDraftProps(DraftPage draftPage, String username) throws WikiException, IllegalAccessException {
    if (draftPage == null) {
      return;
    } else if (!canViewNote(draftPage, username)) {
      throw new IllegalAccessException("User does not have the right view the note.");
    }
    draftPage.setCanView(true);
    boolean canManageNotes = wikiService.canManageWiki(draftPage.getWikiType(), draftPage.getWikiOwner(), username);
    draftPage.setCanManage(canManageNotes || canEditNote(draftPage, username));
    draftPage.setCanImport(canManageNotes);
    String authorFullName = identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, draftPage.getAuthor())
                                           .getProfile()
                                           .getFullName();
    draftPage.setAuthorFullName(authorFullName);
  }

  private void checkToRemoveDomainInUrl(Page note) {
    if (note == null) {
      return;
    }

    String url = note.getUrl();
    if (url != null && url.contains("://")) {
      try {
        URL oldURL = new URL(url);
        note.setUrl(oldURL.getPath());
      } catch (MalformedURLException ex) {
        if (log.isWarnEnabled()) {
          log.warn("Malformed url " + url, ex);
        }
      }
    }
  }

  private List<BreadcrumbData> getBreadCrumb(List<BreadcrumbData> list,
                                             String noteType,
                                             String noteOwner,
                                             String noteName,
                                             String lang,
                                             Identity userIdentity,
                                             boolean isDraftNote) throws WikiException, IllegalAccessException {
    if (list == null) {
      list = new ArrayList<>(5);
    }
    if (noteName == null) {
      return list;
    }
    Page note = isDraftNote ? dataStorage.getDraftPageById(noteName) : getNoteOfNoteBookByName(noteType, noteOwner, noteName);
    if (note == null) {
      return list;
    }
    list.add(0,
             new BreadcrumbData(note.getName(),
                                note.getId(),
                                getNoteTitleWithTraduction(note, userIdentity, "", lang),
                                noteType,
                                noteOwner));
    Page parentNote = isDraftNote ? getNoteById(note.getParentPageId()) : getParentNoteOf(note);
    if (parentNote != null) {
      getBreadCrumb(list, noteType, noteOwner, parentNote.getName(), lang, userIdentity, false);
    }

    return list;
  }

  private String getNoteTitleWithTraduction(Page note, Identity userIdentity, String source, String lang) throws WikiException,
                                                                                                          IllegalAccessException {
    if (userIdentity == null) {
      return note.getTitle();
    }
    Page page = getNoteByIdAndLang(Long.valueOf(note.getId()), userIdentity, source, lang);
    if (page != null && page.getLang() != null) {
      return page.getTitle();
    }
    Page publishedVersion = getPublishedVersionByPageIdAndLang(Long.valueOf(note.getId()), null);
    return Objects.requireNonNullElse(publishedVersion, note).getTitle();
  }

  private String getDraftNameSuffix(long clientTime) {
    return new SimpleDateFormat("yyyyMMddHHmmssSSS").format(new Date(clientTime));
  }

  private void replaceIncludedPages(Page note, Wiki wiki, Identity userIdentity) throws WikiException {
    Page note_ = getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), note.getName());
    if (note_ != null) {
      String content = note_.getContent();
      if (content.contains("class=\"noteLink\" href=\"//-")) {
        while (content.contains("class=\"noteLink\" href=\"//-")) {
          String linkedParams = content.split("class=\"noteLink\" href=\"//-")[1].split("-//\"")[0];
          String NoteName = linkedParams.split("-////-")[2];
          Page linkedNote = null;
          linkedNote = getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), NoteName);
          if (linkedNote != null) {
            content = content.replace("\"noteLink\" href=\"//-" + linkedParams + "-//",
                                      "\"noteLink\" href=\"" + linkedNote.getUrl());
          } else {
            content = content.replace("\"noteLink\" href=\"//-" + linkedParams + "-//", "\"noteLink\" href=\"" + NoteName);
          }
          if (content.equals(note_.getContent()))
            break;
        }
        if (!content.equals(note_.getContent())) {
          note_.setContent(content);
          updateNote(note_);
          createVersionOfNote(note_, userIdentity.getUserId(), true);
        }
      }
    }
    if (note.getChildren() != null) {
      for (Page child : note.getChildren()) {
        replaceIncludedPages(child, wiki, userIdentity);
      }
    }
  }

  private void replaceInsertedNotes(Page note,
                                    Wiki wiki,
                                    Identity userIdentity,
                                    Map<String, String> importedNotesIdsByName,
                                    Map<String, String> importedNotesIdsBySourceId) {
    Page note_ = resolveImportedNote(note.getName(), wiki, importedNotesIdsByName);
    if (note_ != null) {
      String originalContent = note_.getContent();
      String content = originalContent == null ? "" : originalContent;

      // Legacy "content-link" element format: <--content--link-to-insert ...>/notes:NAME</--...>,
      // remapped to the imported note id resolved by name.
      Pattern pattern = Pattern.compile("(<)" + CONTENT_LINK_TAG_REPLACEMENT + "([^>]*?>/notes:)([^<]+)(</)" + CONTENT_LINK_TAG_REPLACEMENT + "(>)");
      Matcher matcher = pattern.matcher(content);
      StringBuilder result = new StringBuilder();
      while (matcher.find()) {
        String noteName = matcher.group(3);
        Page noteToInsert = resolveImportedNote(noteName, wiki, importedNotesIdsByName);
        String noteId = "0";
        if (noteToInsert != null) {
          noteId = matcher.group(1) + CONTENT_LINK_TAG + matcher.group(2)
                  + noteToInsert.getId() + matcher.group(4) + CONTENT_LINK_TAG + matcher.group(5);
        }
        matcher.appendReplacement(result, Matcher.quoteReplacement(noteId));
      }
      matcher.appendTail(result);
      content = result.toString();

      // "content-link" anchor format: the note id is carried in the data-object="notes:ID"
      // and href=".../notes/ID" attributes, remapped from the source note id to the imported one.
      content = remapContentLinkAnchorIds(content, importedNotesIdsBySourceId);

      if (!content.equals(originalContent)) {
        note_.setContent(content);
        updateNote(note_);
        createVersionOfNote(note_, userIdentity.getUserId(), true);
      }
    }
    if (note.getChildren() != null) {
      for (Page child : note.getChildren()) {
        replaceInsertedNotes(child, wiki, userIdentity, importedNotesIdsByName, importedNotesIdsBySourceId);
      }
    }
  }

  /**
   * Remaps the note ids carried by "content-link" anchors (data-object="notes:ID" and
   * href=".../notes/ID") from the source note id to the id of the corresponding imported
   * note. References to notes that are not part of the current import are left unchanged.
   */
  private String remapContentLinkAnchorIds(String content, Map<String, String> importedNotesIdsBySourceId) {
    if (StringUtils.isEmpty(content) || importedNotesIdsBySourceId == null || importedNotesIdsBySourceId.isEmpty()) {
      return content;
    }
    content = remapNoteReferenceIds(content, DATA_OBJECT_NOTE_ID_PATTERN, importedNotesIdsBySourceId);
    content = remapNoteReferenceIds(content, HREF_NOTE_ID_PATTERN, importedNotesIdsBySourceId);
    return content;
  }

  private String remapNoteReferenceIds(String content, Pattern pattern, Map<String, String> importedNotesIdsBySourceId) {
    Matcher matcher = pattern.matcher(content);
    StringBuilder result = new StringBuilder();
    while (matcher.find()) {
      String sourceId = matcher.group(2);
      // References to notes outside the current import are left unchanged.
      String newId = importedNotesIdsBySourceId.getOrDefault(sourceId, sourceId);
      matcher.appendReplacement(result, Matcher.quoteReplacement(matcher.group(1) + newId));
    }
    matcher.appendTail(result);
    return result.toString();
  }

  private Page resolveImportedNote(String noteName, Wiki wiki, Map<String, String> importedNotesIdsByName) {
    if (StringUtils.isEmpty(noteName)) {
      return null;
    }
    String importedId = importedNotesIdsByName == null ? null : importedNotesIdsByName.get(noteName);
    if (importedId != null) {
      Page note = getNoteById(importedId);
      if (note != null) {
        return note;
      }
    }
    return getNoteOfNoteBookByName(wiki.getType(), wiki.getOwner(), noteName);
  }

  private void addAllNodes(Page note, List<Page> listOfNotes) throws WikiException {
    if (note != null) {
      listOfNotes.add(note);
      List<Page> children = getChildrenNoteOf(note, true, false);
      if (children != null) {
        for (Page child : children) {
          addAllNodes(child, listOfNotes);
        }
      }
    }
  }

  private Map<String, List<MetadataItem>> retrieveMetadataItems(String noteId, String username) {
    org.exoplatform.social.core.identity.model.Identity currentIdentity =
                                                                        identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME,
                                                                                                            username);
    long currentUserId = Long.parseLong(currentIdentity.getId());
    MetadataObject metadataObject = new MetadataObject(Utils.NOTES_METADATA_OBJECT_TYPE, noteId);
    List<MetadataItem> metadataItems = metadataService.getMetadataItemsByObject(metadataObject);
    Map<String, List<MetadataItem>> metadata = new HashMap<>();
    metadataItems.stream()
                 .filter(metadataItem -> metadataItem.getMetadata().getAudienceId() == 0
                                         || metadataItem.getMetadata().getAudienceId() == currentUserId)
                 .forEach(metadataItem -> {
                   String type = metadataItem.getMetadata().getType().getName();
                   metadata.computeIfAbsent(type, k -> new ArrayList<>());
                   metadata.get(type).add(metadataItem);
                 });
    return metadata;
  }

  private NoteMetadataObject buildNoteMetadataObject(Page note, String lang, String objectType) {
    Space space = spaceService.getSpaceByGroupId(note.getWikiOwner());
    long spaceId = space != null ? Long.parseLong(space.getId()) : 0L;
    String noteId = String.valueOf(note.getId());
    noteId = lang != null ? noteId + "-" + lang : noteId;
    return new NoteMetadataObject(objectType, noteId, note.getParentPageId(), spaceId);
  }

  /**
   * @return the cover of the draft being published: the draft the properties
   *         come from, or else the page's latest draft in that language, when
   *         the user is its author or may edit it; null for any other draft
   * @param targetPageId the page being published, null for a new page
   */
  private Long getPublishedDraftFeaturedImageId(NotePageProperties properties,
                                                String lang,
                                                String username,
                                                String targetPageId) {
    if (properties == null || username == null) {
      return null;
    }
    DraftPage draftPage = properties.isDraft() && properties.getNoteId() > 0 ? getDraftNoteById(String.valueOf(properties.getNoteId()))
                                                                             : null;
    if (!isPublishedDraft(draftPage, username, targetPageId) && targetPageId != null) {
      draftPage = dataStorage.getLatestDraftPageByTargetPageAndLang(Long.valueOf(targetPageId), lang);
    }
    return isPublishedDraft(draftPage, username, targetPageId) ? getStoredFeaturedImageId(draftPage,
                                                                                          lang,
                                                                                          NOTE_METADATA_DRAFT_PAGE_OBJECT_TYPE)
                                                               : null;
  }

  private boolean isPublishedDraft(DraftPage draftPage, String username, String targetPageId) {
    return (isDraftAuthor(draftPage, username) || canEditNote(draftPage, username))
        && StringUtils.equals(StringUtils.trimToNull(draftPage.getTargetPageId()), targetPageId);
  }

  private Long getStoredFeaturedImageId(Page note, String lang, String objectType) {
    MetadataItem metadataItem = getNoteMetadataItem(note, lang, objectType);
    String featuredImageId = metadataItem == null || metadataItem.getProperties() == null ? null
                                                                                         : metadataItem.getProperties()
                                                                                                       .get(FEATURED_IMAGE_ID);
    return StringUtils.isNumeric(featuredImageId) && Long.parseLong(featuredImageId) > 0 ? Long.valueOf(featuredImageId) : null;
  }

  /**
   * @return the covers the note may show without owning them: its page's, for
   *         a draft of an existing page the user can edit, and its default
   *         language's
   */
  private Set<Long> getSharedFeaturedImageIds(Page note, String lang, boolean isDraft, String username) {
    Set<Long> featuredImageIds = new HashSet<>();
    Page page = note;
    if (isDraft) {
      String targetPageId = note instanceof DraftPage draftPage ? draftPage.getTargetPageId() : null;
      page = StringUtils.isBlank(targetPageId) ? null : getNoteById(targetPageId);
      if (page != null && !canEditNote(page, username)) {
        page = null;
      }
      if (page != null) {
        featuredImageIds.add(getStoredFeaturedImageId(page, lang, NOTE_METADATA_PAGE_OBJECT_TYPE));
      }
    }
    if (page != null && (isDraft || lang != null)) {
      featuredImageIds.add(getStoredFeaturedImageId(page, null, NOTE_METADATA_PAGE_OBJECT_TYPE));
    }
    featuredImageIds.remove(null);
    return featuredImageIds;
  }

  private MetadataItem getNoteMetadataItem(Page note, String lang, String objectType) {
    NoteMetadataObject noteMetadataObject = buildNoteMetadataObject(note, lang, objectType);
    return metadataService.getMetadataItemsByMetadataAndObject(NOTES_METADATA_KEY, noteMetadataObject)
                          .stream()
                          .findFirst()
                          .orElse(null);
  }

  /**
   * Prepares the content of a note about to be created: a Markdown note's
   * content becomes the rendering of its source, whatever the request sent; a
   * rich-text note carries no source.
   *
   * @param note the note to create
   */
  private void prepareNewNoteContent(Page note) {
    if (isMarkdown(note)) {
      renderMarkdown(note);
    } else {
      note.setMarkdownContent(null);
    }
  }

  /**
   * Prepares the content of a version about to be stored. For a note stored
   * as Markdown, the version takes the source the caller states, or else the
   * stored source of that note and language, and its content becomes the
   * rendering of that source, its images attached to the note first. A
   * rich-text note's version carries no source.
   *
   * @param note the note, holding the language of the version
   * @param userName the user creating the version, whose rights attach the
   *          images
   */
  private void prepareVersionContent(Page note, String userName) {
    if (isMarkdown(dataStorage.getPageById(note.getId()))) {
      note.setSyntax(NoteConstants.MARKDOWN_SYNTAX);
      if (note.getMarkdownContent() == null) {
        note.setMarkdownContent(getStoredMarkdownContent(note.getId(), note.getLang()));
      }
      if (StringUtils.isNotBlank(userName)) {
        note.setMarkdownContent(processMarkdownImages(note.getMarkdownContent(),
                                                      note.getAttachmentObjectType(),
                                                      note.getId(),
                                                      Long.parseLong(identityManager.getOrCreateUserIdentity(userName).getId())));
      }
      renderMarkdown(note);
    } else {
      note.setMarkdownContent(null);
    }
  }

  /**
   * Sets a Markdown note's content to the rendering of its source.
   *
   * @param note a note, version or draft written in Markdown
   */
  private void renderMarkdown(Page note) {
    note.setContent(NoteMarkdownRenderer.render(note.getMarkdownContent()));
  }

  /**
   * Reads the stored Markdown source of a note in a language: the note's own
   * for the default language, a blank language included, else the published
   * version of that language.
   *
   * @param pageId the note id
   * @param lang the language, null or blank for the default one
   * @return the stored source, null when there is none
   */
  private String getStoredMarkdownContent(String pageId, String lang) {
    if (StringUtils.isBlank(pageId)) {
      return null;
    }
    if (StringUtils.isBlank(lang)) {
      Page storedPage = dataStorage.getPageById(pageId);
      return storedPage == null ? null : storedPage.getMarkdownContent();
    }
    PageVersion publishedVersion = dataStorage.getPublishedVersionByPageIdAndLang(Long.parseLong(pageId), lang.trim());
    return publishedVersion == null ? null : publishedVersion.getMarkdownContent();
  }

  /**
   * Resolves the Markdown source of a draft being saved: the one the request
   * states, else the stored draft's, else the stored source of its target note
   * in the draft's language.
   *
   * @param draft the draft sent by the caller
   * @param storedDraft the stored draft it updates, null on a creation
   * @param targetPageId the target note id, null for a draft of a new note
   * @return the source
   */
  private String getDraftMarkdownSource(DraftPage draft, DraftPage storedDraft, String targetPageId) {
    if (draft.getMarkdownContent() != null) {
      return draft.getMarkdownContent();
    }
    if (storedDraft != null && storedDraft.getMarkdownContent() != null) {
      return storedDraft.getMarkdownContent();
    }
    return getStoredMarkdownContent(targetPageId, draft.getLang());
  }

  /**
   * Returns the syntax of a draft of an existing note: the note's format is
   * fixed, so a draft of a Markdown note is Markdown, and a request claiming
   * Markdown on a rich-text note takes that note's syntax. Any other request
   * keeps its syntax, as before.
   *
   * @param draft the draft sent by the caller
   * @param targetPage the stored target note
   * @return the draft's syntax
   */
  private String draftSyntaxOfExistingPage(DraftPage draft, Page targetPage) {
    if (isMarkdown(targetPage)) {
      return NoteConstants.MARKDOWN_SYNTAX;
    }
    return isMarkdown(draft) ? targetPage.getSyntax() : draft.getSyntax();
  }

  private Page saveNote(Page note, PageUpdateType type, Identity userIdentity, boolean broadcast) {
    Page existingNote = getNoteById(note.getId());
    if (isMarkdown(existingNote)) {
      // The format is the stored note's, and the stored HTML is always the
      // rendering of the stored source: the request's content is discarded
      note.setSyntax(existingNote.getSyntax());
      if (note.getMarkdownContent() == null) {
        note.setMarkdownContent(existingNote.getMarkdownContent());
      }
      if (userIdentity != null) {
        note.setMarkdownContent(processMarkdownImages(note.getMarkdownContent(),
                                                      note.getAttachmentObjectType(),
                                                      note.getId(),
                                                      Long.parseLong(identityManager.getOrCreateUserIdentity(userIdentity.getUserId())
                                                                                    .getId())));
      }
      renderMarkdown(note);
    } else {
      note.setMarkdownContent(null);
      note.setContent(updateNoteContentImages(note, userIdentity));
    }
    Page updatedPage = dataStorage.updatePage(note);
    NotePageProperties properties = note.getProperties();
    String updater = userIdentity == null ? null : userIdentity.getUserId();
    if (properties != null && updater != null) {
      try {
        Long draftFeaturedImageId = getPublishedDraftFeaturedImageId(properties, note.getLang(), updater, updatedPage.getId());
        properties.setNoteId(Long.parseLong(updatedPage.getId()));
        properties.setDraft(false);
        properties = saveNoteMetadata(properties,
                                      note.getLang(),
                                      Long.valueOf(identityManager.getOrCreateUserIdentity(updater).getId()),
                                      draftFeaturedImageId);
        updatedPage.setProperties(properties);
      } catch (Exception e) {
        log.error("Error while updating note metadata properties", e);
      }
    }

    updatedPage.setUrl(Utils.getPageUrl(updatedPage));
    updatedPage.setToBePublished(note.isToBePublished());
    updatedPage.setCanManage(note.isCanManage());
    updatedPage.setCanImport(note.isCanImport());
    updatedPage.setCanView(note.isCanView());
    updatedPage.setAppName(note.getAppName());
    if (userIdentity != null) {
      Map<String, List<MetadataItem>> metadata = retrieveMetadataItems(note.getId(), updater);
      updatedPage.setMetadatas(metadata);
      note.setAuthor(updater);
      updatedPage.setLastUpdater(updater);
    }
    Utils.broadcast(listenerService, "note.updated", note.getAuthor(), updatedPage);
    processPageContent(updatedPage, note.getLang());
    if (broadcast) {
      postUpdatePage(updatedPage.getWikiType(), updatedPage.getWikiOwner(), updatedPage.getName(), new Page(updatedPage), type);
      Matcher mentionsMatcher = Utils.MENTION_PATTERN.matcher(note.getContent());
      if (mentionsMatcher.find()) {
        Utils.sendMentionInNoteNotification(note,
                                            existingNote,
                                            updater == null ? existingNote.getAuthor() : updater);
      }
    }
    updatedPage.setLang(note.getLang());
    return updatedPage;
  }

  private void copyNotePageProperties(Page oldNote,
                                      Page note,
                                      String oldLang,
                                      String lang,
                                      String oldObjectType,
                                      String newObjectType,
                                      String username) {
    if (note == null || oldNote == null) {
      return;
    }
    if (username != null) {
      org.exoplatform.social.core.identity.model.Identity identity =
                                                                   identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME,
                                                                                                       username);
      NoteMetadataObject newNoteMetadataObject = buildNoteMetadataObject(note, lang, newObjectType);
      MetadataItem oldNoteMetadataItem = getNoteMetadataItem(oldNote, oldLang, oldObjectType);
      MetadataItem newNoteMetadataItem = getNoteMetadataItem(note, lang, newObjectType);
      if (oldNoteMetadataItem != null && oldNoteMetadataItem.getProperties() != null) {
        if (newNoteMetadataItem != null) {
          newNoteMetadataItem.setProperties(oldNoteMetadataItem.getProperties());
          metadataService.updateMetadataItem(newNoteMetadataItem, Long.parseLong(identity.getId()), false);
        } else {
          try {
            metadataService.createMetadataItem(newNoteMetadataObject,
                                               NOTES_METADATA_KEY,
                                               oldNoteMetadataItem.getProperties(),
                                               Long.parseLong(identity.getId()),
                                               false);
          } catch (Exception e) {
            log.error("Error while creating note metadata item", e);
          }
        }
      }
    }
  }

  private boolean isOriginalFeaturedImage(Page draftPage, Page targetPage) {
    if (draftPage == null || targetPage == null) {
      return false;
    }
    if (draftPage.getProperties() == null || targetPage.getProperties() == null) {
      return false;
    }
    NoteFeaturedImage draftFeaturedImage = draftPage.getProperties().getFeaturedImage();
    NoteFeaturedImage targetFeaturedImage = targetPage.getProperties().getFeaturedImage();
    return draftFeaturedImage != null && targetFeaturedImage != null
           && targetFeaturedImage.getId().equals(draftFeaturedImage.getId());
  }

  private File extractNoteFeaturedImageFileToImport(Page note, Map<String, String> featuredImages) {
    File featuredImageFile = null;
    NotePageProperties properties = note.getProperties();
    if (properties != null && properties.getFeaturedImage() != null) {
      NoteFeaturedImage featuredImage = properties.getFeaturedImage();
      String path = featuredImages.getOrDefault(String.valueOf(featuredImage.getId()), null);
      if (path != null) {
        featuredImageFile = new File(path);
      }
    }
    return featuredImageFile;
  }

  private void saveImportedFeaturedImage(File featuredImage, Page note, long userIdentityId) {
    try (InputStream inputStream = new FileInputStream(featuredImage)) {
      String mimeType = Files.probeContentType(featuredImage.toPath());
      FileItem fileItem = new FileItem(0L,
                                       note.getName(),
                                       mimeType,
                                       FILE_NAME_SPACE,
                                       featuredImage.length(),
                                       new Date(),
                                       null,
                                       false,
                                       inputStream);
      fileItem = fileService.writeFile(fileItem);
      NoteMetadataObject noteMetadataObject = buildNoteMetadataObject(note, note.getLang(), NOTE_METADATA_PAGE_OBJECT_TYPE);
      MetadataItem metadataItem = getNoteMetadataItem(note, note.getLang(), NOTE_METADATA_PAGE_OBJECT_TYPE);
      Map<String, String> properties = new HashMap<>();
      if (metadataItem != null && metadataItem.getProperties() != null) {
        properties = metadataItem.getProperties();
      }
      if (fileItem != null && fileItem.getFileInfo() != null) {
        FileInfo fileInfo = fileItem.getFileInfo();
        properties.put(FEATURED_IMAGE_ID, String.valueOf(fileInfo.getId()));
        properties.put(FEATURED_IMAGE_UPDATED_DATE, String.valueOf(new Date().getTime()));
        properties.put(FEATURED_IMAGE_ALT_TEXT, note.getProperties().getFeaturedImage().getAltText());
      }
      if (metadataItem == null) {
        metadataService.createMetadataItem(noteMetadataObject, NOTES_METADATA_KEY, properties, userIdentityId);
      } else {
        metadataItem.setProperties(properties);
        metadataService.updateMetadataItem(metadataItem, userIdentityId);
      }
    } catch (Exception e) {
      log.error("Error while saving imported featured image");
    }
  }

  private DraftPage processImagesOnDraftCreation(DraftPage draftPage,
                                                 long userIdentityId) throws WikiException {
    if (isMarkdown(draftPage)) {
      String source = processDraftMarkdownImages(draftPage, draftPage.getMarkdownContent(), userIdentityId);
      if (!StringUtils.equals(source, draftPage.getMarkdownContent())) {
        // Second write: the draft id did not exist before its first store
        draftPage.setMarkdownContent(source);
        renderMarkdown(draftPage);
        return dataStorage.updateDraftContent(Long.parseLong(draftPage.getId()), draftPage.getContent(), source);
      }
      return draftPage;
    }
    String newDraftContent = saveUploadedContentImages(draftPage.getContent(),
                                                       draftPage.getAttachmentObjectType(),
                                                       StringUtils.isNotEmpty(draftPage.getTargetPageId()) ?
                                                                                                           draftPage.getTargetPageId() :
                                                                                                           draftPage.getId(),
                                                       userIdentityId);
    newDraftContent = saveCopiedContentImages(newDraftContent,
                                              draftPage.getAttachmentObjectType(),
                                              StringUtils.isNotEmpty(draftPage.getTargetPageId()) ? draftPage.getTargetPageId()
                                                                                                  : draftPage.getId(),
                                              userIdentityId);
    if (!newDraftContent.equals(draftPage.getContent())) {
      draftPage.setContent(newDraftContent);
      return updateDraftPageContent(Long.parseLong(draftPage.getId()), draftPage.getContent());
    }
    return draftPage;
  }

  private String processImagesOnDraftUpdate(DraftPage draftPage, long userIdentityId) {
    try {
      String updatedContent = saveUploadedContentImages(draftPage.getContent(),
                                                        draftPage.getAttachmentObjectType(),
                                                        StringUtils.isNotEmpty(draftPage.getTargetPageId()) ? draftPage.getTargetPageId() :
                                                                                                              draftPage.getId(),
                                                        userIdentityId);
      updatedContent = saveCopiedContentImages(updatedContent,
                                               draftPage.getAttachmentObjectType(),
                                               StringUtils.isNotEmpty(draftPage.getTargetPageId()) ? draftPage.getTargetPageId()
                                                                                                   : draftPage.getId(),
                                               userIdentityId);
      return updatedContent;
    } catch (Exception exception) {
      return draftPage.getContent();
    }
  }

  private Page processImagesOnNoteCreation(Page note, String draftId, long userIdentityId) throws WikiException {
    if (isMarkdown(note)) {
      return processMarkdownImagesOnNoteCreation(note, draftId, userIdentityId);
    }
    String newContent = note.getContent();
    if (StringUtils.isNotEmpty(draftId) && !draftId.equals("null")) {
      String sourceObjectType = WikiDraftPageAttachmentPlugin.OBJECT_TYPE;
      attachmentService.moveAttachments(sourceObjectType,
                                        draftId,
                                        note.getAttachmentObjectType(),
                                        note.getId(),
                                        null,
                                        userIdentityId);
      newContent = note.getContent()
                       .replace("/attachments/" + sourceObjectType + "/" + draftId + "/",
                                "/attachments/" + note.getAttachmentObjectType() + "/" + note.getId() + "/");
    }

    if (IMAGES_IMPORT_PATTERN.matcher(newContent).find()) {
      // process imported images
      newContent = processImportedNoteImages(note, userIdentityId);
    }
    newContent = saveCopiedContentImages(newContent, note.getAttachmentObjectType(), note.getId(), userIdentityId);
    if (!StringUtils.equals(newContent, note.getContent())) {
      return updateNoteContent(note, newContent);
    }
    return note;
  }

  /**
   * Attaches the images of a Markdown note just created, as
   * {@link #processImagesOnNoteCreation} does for a rich-text one, working on
   * the source: the images of the draft it comes from are moved to the note
   * and their paths rewritten in the source, then its uploads and copied
   * images are attached; when the source changed, it is rendered again and
   * both columns are written.
   *
   * @param note the created note
   * @param draftId the draft the note comes from, null when none
   * @param userIdentityId the creating user's identity id
   * @return the note, updated when its source changed
   * @throws WikiException when the second write fails
   */
  private Page processMarkdownImagesOnNoteCreation(Page note, String draftId, long userIdentityId) throws WikiException {
    String source = note.getMarkdownContent();
    if (StringUtils.isNotEmpty(draftId) && !draftId.equals("null")) {
      String sourceObjectType = WikiDraftPageAttachmentPlugin.OBJECT_TYPE;
      attachmentService.moveAttachments(sourceObjectType,
                                        draftId,
                                        note.getAttachmentObjectType(),
                                        note.getId(),
                                        null,
                                        userIdentityId);
      if (source != null) {
        source = source.replace("/attachments/" + sourceObjectType + "/" + draftId + "/",
                                "/attachments/" + note.getAttachmentObjectType() + "/" + note.getId() + "/");
      }
    }
    source = processMarkdownImages(source, note.getAttachmentObjectType(), note.getId(), userIdentityId);
    if (!StringUtils.equals(source, note.getMarkdownContent())) {
      note.setMarkdownContent(source);
      renderMarkdown(note);
      return dataStorage.updatePageContent(note, note.getContent(), source);
    }
    return note;
  }

  /**
   * Attaches the images of a Markdown draft's source to the object its
   * rich-text images go to: the target note, or the draft itself for a new
   * note.
   *
   * @param draft the draft sent by the caller
   * @param source the source to process
   * @param userIdentityId the user's identity id
   * @return the source with its image targets rewritten
   */
  private String processDraftMarkdownImages(DraftPage draft, String source, long userIdentityId) {
    return processMarkdownImages(source,
                                 draft.getAttachmentObjectType(),
                                 StringUtils.isNotEmpty(draft.getTargetPageId()) ? draft.getTargetPageId() : draft.getId(),
                                 userIdentityId);
  }

  /**
   * Attaches the images of a Markdown source to an object and rewrites their
   * targets in the source: an editor upload ({@code upload:<id>}) is saved as
   * an attachment, and an image attached to another object is copied when the
   * user may read that object. Any other target, and an image that cannot be
   * attached, stays as it is.
   *
   * @param source the Markdown source, may be null
   * @param objectType the attachment object type
   * @param objectId the attachment object id
   * @param userId the user's identity id
   * @return the source with its image targets rewritten
   */
  private String processMarkdownImages(String source, String objectType, String objectId, long userId) {
    if (StringUtils.isEmpty(source) || StringUtils.isEmpty(objectId)) {
      return source;
    }
    return NoteMarkdownRenderer.rewriteImageTargets(source,
                                                    target -> rewriteMarkdownImageTarget(target, objectType, objectId, userId));
  }

  /**
   * Attaches one image target of a Markdown source to an object.
   *
   * @param target the image target
   * @param objectType the attachment object type
   * @param objectId the attachment object id
   * @param userId the user's identity id
   * @return the attachment URL, or null to keep the target
   */
  private String rewriteMarkdownImageTarget(String target, String objectType, String objectId, long userId) {
    try {
      if (target.startsWith(NoteMarkdownNodeVisitor.UPLOAD_SCHEME)) {
        String fileId = saveUploadedImage(target.substring(NoteMarkdownNodeVisitor.UPLOAD_SCHEME.length()),
                                          objectType,
                                          objectId,
                                          userId);
        return fileId == null ? null : attachmentUrl(objectType, objectId, fileId);
      }
      Matcher matcher = ATTACHMENT_TARGET_PATTERN.matcher(target);
      if (matcher.find() && !matcher.group(2).equals(objectId)) {
        String copiedFileId = copyReadableAttachment(matcher.group(1), matcher.group(2), matcher.group(3), objectType, objectId, userId);
        return copiedFileId == null ? null : attachmentUrl(objectType, objectId, copiedFileId);
      }
    } catch (Exception e) {
      log.error("Error while saving an image of a Markdown note", e);
    }
    return null;
  }

  /**
   * Builds the URL an attached image is served at.
   *
   * @param objectType the attachment object type
   * @param objectId the attachment object id
   * @param fileId the file id
   * @return the attachment URL
   */
  private String attachmentUrl(String objectType, String objectId, String fileId) {
    return String.format("/portal/rest/v1/social/attachments/%s/%s/%s", objectType, objectId, fileId);
  }

  /**
   * Saves an uploaded image as an attachment of an object, then releases the
   * upload.
   *
   * @param uploadId the upload id
   * @param objectType the attachment object type
   * @param objectId the attachment object id
   * @param userId the user's identity id
   * @return the attached file id, or null when the upload is gone or not
   *         complete
   * @throws Exception when the attachment cannot be saved
   */
  private String saveUploadedImage(String uploadId, String objectType, String objectId, long userId) throws Exception {
    UploadResource uploadResource = uploadService.getUploadResource(uploadId);
    if (uploadResource == null || uploadResource.getStatus() == UploadResource.UPLOADING_STATUS) {
      return null;
    }
    try {
      UploadedAttachmentDetail uploadedAttachmentDetail = new UploadedAttachmentDetail(uploadResource);
      attachmentService.saveAttachment(uploadedAttachmentDetail, objectType, objectId, null, userId);
      return uploadedAttachmentDetail.getId();
    } finally {
      uploadService.removeUploadResource(uploadId);
    }
  }

  private String saveUploadedContentImages(String content, String objectType, String objectId, long userId) {
    if (StringUtils.isEmpty(content)) {
      return content;
    }
    try {
      String regex = "<img[^>]*cke_upload_id=\"([^\"]+)\"[^>]*(src=\"[^/][^>^\"]+\")?[^>]*>";
      Pattern pattern = Pattern.compile(regex);
      Matcher matcher = pattern.matcher(content);
      // Check if the pattern matches and extract the upload ID
      while (matcher.find()) {
        String imgElement = matcher.group(0);
        String uploadId = matcher.group(1);
        String imgSrc = matcher.group(2);
        String fileId = saveUploadedImage(uploadId, objectType, objectId, userId);
        if (fileId != null) {
          String newSrc = String.format("src=\"%s\"", attachmentUrl(objectType, objectId, fileId));
          String archivedUploadId = String.format("archived_cke_uploadId=\"%s\"", uploadId);
          // Replace the entire img tag with the new src
          String newImgTag =
                           imgElement.replaceAll("cke_upload_id=\"[^\"]*\"", String.format("%s %s", archivedUploadId, newSrc));
          if (StringUtils.isNotBlank(imgSrc)) {
            newImgTag = newImgTag.replace(imgSrc, "");
          }
          content = content.replace(imgElement, newImgTag);
        }
      }
    } catch (Exception e) {
      log.error("Error while saving uploaded content images");
      return content;
    }
    return content;
  }

  private String saveCopiedContentImages(String content, String objectType, String objectId, long userId) {
    if (StringUtils.isEmpty(content)) {
      return content;
    }
    try {
      String regex = "<img[^>]*src=[\"'][^\"']*/attachments/([^/]+)/([^/]+)/([^\"'/]+)[\"'][^>]*>";
      Pattern pattern = Pattern.compile(regex);
      Matcher matcher = pattern.matcher(content);
      while (matcher.find()) {
        String imgElement = matcher.group(0);
        String oldObjectType = matcher.group(1);
        String oldObjectId = matcher.group(2);
        String fileId = matcher.group(3);
        if (oldObjectId.equals(String.valueOf(objectId))) {
          continue;
        }
        String copiedFileId = copyReadableAttachment(oldObjectType, oldObjectId, fileId, objectType, objectId, userId);
        if (copiedFileId != null) {
          String newSrc = String.format("src=\"/portal/rest/v1/social/attachments/%s/%s/%s\"",
                                        objectType,
                                        objectId,
                                        copiedFileId);
          String newImgTag = imgElement.replaceAll("src=[\"'][^\"']+[\"']", newSrc);
          content = content.replace(imgElement, newImgTag);
        }
      }
    } catch (Exception e) {
      log.error("Error while saving copied content images");
      return content;
    }
    return content;
  }

  /**
   * Links to the target object a copy of an attached file, when the user may
   * read the object the file is attached to.
   *
   * @return the copied file identifier, or null when the file isn't an
   *         attachment of the source object, the user can't read that object,
   *         or the copy fails
   */
  private String copyReadableAttachment(String sourceObjectType,
                                        String sourceObjectId,
                                        String fileId,
                                        String objectType,
                                        String objectId,
                                        long userId) {
    Identity userAclIdentity = getUserAclIdentity(userId);
    if (userAclIdentity == null) {
      return null;
    }
    // Checked before looking for an attached copy, which compares the source
    // file's content with the target's files
    try {
      if (attachmentService.getAttachment(sourceObjectType, sourceObjectId, fileId, userAclIdentity) == null) {
        return null;
      }
    } catch (IllegalAccessException | ObjectNotFoundException e) {
      log.debug("User {} can't read the attachment {} of {}/{}",
                userAclIdentity.getUserId(),
                fileId,
                sourceObjectType,
                sourceObjectId,
                e);
      return null;
    }
    Long copiedFileId = null;
    try {
      String attachedCopyId = getAttachedCopyId(Long.parseLong(fileId), objectType, objectId);
      if (attachedCopyId != null) {
        return attachedCopyId;
      }
      FileItem sourceFile = fileService.getFile(Long.parseLong(fileId));
      if (sourceFile == null || sourceFile.getFileInfo() == null) {
        return null;
      }
      FileItem copiedFile = fileService.writeFile(new FileItem(null,
                                                               sourceFile.getFileInfo().getName(),
                                                               sourceFile.getFileInfo().getMimetype(),
                                                               ATTACHMENT_FILE_NAME_SPACE,
                                                               sourceFile.getFileInfo().getSize(),
                                                               new Date(),
                                                               String.valueOf(userId),
                                                               false,
                                                               sourceFile.getAsStream()));
      copiedFileId = copiedFile.getFileInfo().getId();
      attachmentService.createAttachment(String.valueOf(copiedFileId),
                                         objectType,
                                         objectId,
                                         null,
                                         userId,
                                         Collections.emptyMap());
      return String.valueOf(copiedFileId);
    } catch (Exception e) {
      log.warn("Error while copying the attachment {} of {}/{} to {}/{}",
               fileId,
               sourceObjectType,
               sourceObjectId,
               objectType,
               objectId,
               e);
      if (copiedFileId != null) {
        fileService.deleteFile(copiedFileId);
      }
      return null;
    }
  }

  /**
   * Retrieves a file already attached to the target object with the same name,
   * type and content as the source file, so that saving the same content again
   * doesn't copy the file again.
   */
  private String getAttachedCopyId(long sourceFileId, String objectType, String objectId) throws Exception {
    FileInfo sourceFileInfo = fileService.getFileInfo(sourceFileId);
    if (sourceFileInfo == null) {
      return null;
    }
    for (String attachedFileId : attachmentService.getAttachmentFileIds(objectType, objectId)) {
      FileInfo attachedFileInfo = fileService.getFileInfo(Long.parseLong(attachedFileId));
      if (attachedFileInfo != null
          && attachedFileInfo.getSize() == sourceFileInfo.getSize()
          && StringUtils.equals(attachedFileInfo.getName(), sourceFileInfo.getName())
          && StringUtils.equals(attachedFileInfo.getMimetype(), sourceFileInfo.getMimetype())
          && hasSameContent(sourceFileId, attachedFileInfo.getId())) {
        return attachedFileId;
      }
    }
    return null;
  }

  private boolean hasSameContent(long fileId, long otherFileId) throws FileStorageException, IOException {
    FileItem file = fileService.getFile(fileId);
    FileItem otherFile = fileService.getFile(otherFileId);
    if (file == null || otherFile == null) {
      return false;
    }
    try (InputStream fileStream = file.getAsStream();
        InputStream otherFileStream = otherFile.getAsStream()) {
      return IOUtils.contentEquals(fileStream, otherFileStream);
    }
  }

  private Identity getUserAclIdentity(long userIdentityId) {
    org.exoplatform.social.core.identity.model.Identity identity = identityManager.getIdentity(userIdentityId);
    return identity == null ? null : userAcl.getUserIdentity(identity.getRemoteId());
  }

  private boolean isDraftAuthor(DraftPage draftPage, String username) {
    return draftPage != null && StringUtils.isNotBlank(username) && StringUtils.equals(draftPage.getAuthor(), username);
  }

  private String updateNoteContentImages(Page note, Identity userIdentity) {
    String processedContent = note.getContent();
    if (userIdentity != null && note.getContent().contains("cke_upload_id=")) {
      processedContent = saveUploadedContentImages(note.getContent(),
                                                   note.getAttachmentObjectType(),
                                                   note.getId(),
                                                   Long.parseLong(identityManager.getOrCreateUserIdentity(userIdentity.getUserId())
                                                                                 .getId()));
    }

    if (userIdentity != null && IMAGES_IMPORT_PATTERN.matcher(processedContent).find()) {
      // process imported images
      processedContent = processImportedNoteImages(note,
                                                   Long.parseLong(identityManager.getOrCreateUserIdentity(userIdentity.getUserId())
                                                                                 .getId()));
    }
    if (userIdentity != null) {
      processedContent = saveCopiedContentImages(processedContent,
                                                 note.getAttachmentObjectType(),
                                                 note.getId(),
                                                 Long.parseLong(identityManager.getOrCreateUserIdentity(userIdentity.getUserId())
                                                                               .getId()));
    
    }
   return processedContent;
  }

  private void updateVersionContentImages(PageVersion pageVersion) throws WikiException {
    List<String> fileIds = Utils.getContentImagesIds(pageVersion.getContent(),
                                                     pageVersion.getAttachmentObjectType(),
                                                     pageVersion.getParentPageId());
    List<String> existingFiles = attachmentService.getAttachmentFileIds(pageVersion.getAttachmentObjectType(),
                                                                        pageVersion.getParentPageId());
    List<String> removedFiles = existingFiles.stream().filter(item -> !fileIds.contains(item)).toList();
    // remove image if not exist in any other version of note
    List<String> versionsOfNoteContentList = dataStorage.getVersionsOfPage(pageVersion.getParent())
                                                        .stream()
                                                        .map(PageVersion::getContent)
                                                        .toList();
    removedFiles.stream()
                .filter(fileId -> versionsOfNoteContentList.stream()
                                                           .noneMatch(content -> content.contains(pageVersion.getAttachmentObjectType()
                                                                                                             .concat("/".concat(pageVersion.getParentPageId()
                                                                                                                                           .concat("/".concat(fileId)))))))
                .forEach(fileId -> attachmentService.deleteAttachment(pageVersion.getAttachmentObjectType(),
                                                                      pageVersion.getParentPageId(),
                                                                      fileId));
  }

  private DraftPage updateDraftPageContent(long draftId, String content) throws WikiException {
    return dataStorage.updateDraftContent(draftId, content);
  }

  private Page updateNoteContent(Page note, String content) throws WikiException {
    return dataStorage.updatePageContent(note, content);
  }

  private String processImportedNoteImages(Page note, long userIdentityId) {
    String processedContent = note.getContent();
    Matcher matcher = IMAGES_IMPORT_PATTERN.matcher(processedContent);
    while (matcher.find()) {
      String fileName = processedContent.split("src=\"//-")[1].split("-//")[0];
      File file = new File(System.getProperty(TEMP_DIRECTORY_PATH) + File.separator + fileName);
      try (InputStream inputStream = new FileInputStream(file)) {
        String mimeType = Files.probeContentType(file.toPath());
        FileItem fileItem = new FileItem(0L,
                                         fileName,
                                         mimeType,
                                         "attachment",
                                         inputStream.available(),
                                         new Date(),
                                         null,
                                         false,
                                         inputStream);
        fileItem = fileService.writeFile(fileItem);
        if (fileItem.getFileInfo().getId() != null) {
          attachmentService.createAttachment(String.valueOf(fileItem.getFileInfo().getId()),
                                             note.getAttachmentObjectType(),
                                             note.getId(),
                                             null,
                                             userIdentityId,
                                             new HashMap<>());
          String urlToReplace = IMAGE_URL_REPLACEMENT_PREFIX + fileName + IMAGE_URL_REPLACEMENT_SUFFIX;
          String newImageUrl = new StringBuilder("/portal/rest/v1/social/attachments/").append(note.getAttachmentObjectType())
                                                                                       .append("/")
                                                                                       .append(note.getId())
                                                                                       .append("/")
                                                                                       .append(fileItem.getFileInfo().getId())
                                                                                       .toString();
          processedContent = processedContent.replace(urlToReplace, newImageUrl);

        }
      } catch (Exception exception) {
        log.error("Error while processing note images");
      }
    }
    return processedContent;
  }

  private void broadcastPageVersionCreationEvent(String pageVersionId, String draftPageId, String previousPageVersionId) {
    Map<String, String> eventData = new HashMap<>();
    if (draftPageId != null) {
      eventData.put(DRAFT_PAGE_ID_PROP_NAME, draftPageId);
    } else if (previousPageVersionId != null) {
      eventData.put("previousPageVersionId", previousPageVersionId);
    }
    if (!eventData.isEmpty()) {
      eventData.put(PAGE_VERSION_ID_PROP_NAME, pageVersionId);
      Utils.broadcast(listenerService, "note.page.version.created", this, eventData);
    }
  }

  private void processPageContent(Page page, String lang) {
    if (page != null) {
      String content = page.getContent();
      String id = page.getId();
      processPageContent(id, content, lang);
    }
  }

  private void processPageContent(String id, String content, String lang) {
    HtmlUtils.process(content,
                      new HtmlProcessorContext(NoteContentLinkPlugin.OBJECT_TYPE,
                                               id,
                                               null,
                                               getLocale(lang)));
  }

  private Space getSpaceByWiki(String wikiType, String wikiOwner) {
    if (StringUtils.isBlank(wikiType)
        || StringUtils.equalsIgnoreCase(WikiType.GROUP.name(), wikiType)) {
      return spaceService.getSpaceByGroupId(wikiOwner);
    } else {
      return null;
    }
  }

  private Locale getLocale(String lang) {
    return StringUtils.isBlank(lang) ? getDefaultLocale() : LocaleUtils.toLocale(lang);
  }

  private Locale getDefaultLocale() {
    return localeConfigService.getDefaultLocaleConfig().getLocale();
  }

  /**
   * Refuses a new parent the user can't edit, and one that is the moved note
   * itself or one of its sub-notes at any depth: the storage re-parents a note
   * without that check, which would leave a parent cycle with no path to the
   * notebook's home. The walk up the new parent's ancestors stops on an id
   * seen twice, so a tree that already holds a cycle ends it.
   *
   * @param note the note to move
   * @param destinationNote its new parent
   * @param userIdentity the user moving it
   * @throws IllegalAccessException when the user can't edit the new parent
   * @throws IllegalArgumentException when the new parent is the note itself or
   *           one of its sub-notes
   */
  private void checkMoveDestination(Page note, Page destinationNote, Identity userIdentity) throws IllegalAccessException {
    if (!canEditNote(destinationNote, userIdentity.getUserId())) {
      throw new IllegalAccessException("User does not have edit the destination note.");
    }
    Set<String> visited = new HashSet<>();
    Page ancestor = destinationNote;
    while (ancestor != null && visited.add(ancestor.getId())) {
      if (StringUtils.equals(ancestor.getId(), note.getId())) {
        throw new IllegalArgumentException("A note can't move under itself or one of its own sub-notes.");
      }
      String parentId = ancestor.getParentPageId();
      ancestor = StringUtils.isBlank(parentId) ? null : getNoteById(parentId);
    }
  }
}
