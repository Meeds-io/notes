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
package org.exoplatform.wiki.utils;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.commons.lang3.LocaleUtils;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.suigeneris.jrcs.diff.DifferentiationFailedException;

import org.exoplatform.commons.api.notification.NotificationContext;
import org.exoplatform.commons.api.notification.model.PluginKey;
import org.exoplatform.commons.diff.DiffResult;
import org.exoplatform.commons.diff.DiffService;
import org.exoplatform.commons.notification.impl.NotificationContextImpl;
import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.commons.utils.PageList;
import org.exoplatform.container.ExoContainer;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.container.PortalContainer;
import org.exoplatform.portal.application.PortalRequestContext;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.config.model.Application;
import org.exoplatform.portal.config.model.ApplicationState;
import org.exoplatform.portal.config.model.Container;
import org.exoplatform.portal.config.model.ModelObject;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.portal.config.model.TransientApplicationState;
import org.exoplatform.portal.mop.SiteKey;
import org.exoplatform.portal.mop.SiteType;
import org.exoplatform.portal.mop.navigation.NavigationContext;
import org.exoplatform.portal.mop.navigation.NodeContext;
import org.exoplatform.portal.mop.navigation.NodeModel;
import org.exoplatform.portal.mop.navigation.NodeState;
import org.exoplatform.portal.mop.navigation.Scope;
import org.exoplatform.portal.mop.page.PageKey;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.portal.mop.service.NavigationService;
import org.exoplatform.portal.webui.util.Util;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.services.organization.OrganizationService;
import org.exoplatform.services.organization.User;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.IdentityConstants;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.identity.provider.SpaceIdentityProvider;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.social.core.storage.api.IdentityStorage;
import org.exoplatform.social.core.utils.MentionUtils;
import org.exoplatform.social.notification.LinkProviderUtils;
import org.exoplatform.web.application.RequestContext;
import org.exoplatform.web.url.navigation.NavigationResource;
import org.exoplatform.web.url.navigation.NodeURL;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageHistory;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.model.WikiType;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.WikiContext;
import org.exoplatform.wiki.service.WikiPageParams;
import org.exoplatform.wiki.service.WikiService;
import org.exoplatform.wiki.service.impl.WikiPageHistory;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.service.search.WikiSearchData;

import io.meeds.notes.notifications.plugin.MentionInNoteNotificationPlugin;
import io.meeds.notes.service.NotePageViewService;
import io.meeds.social.cms.service.CMSService;

public class Utils {

  private static final Log                                       LOG                              =
                                                                     ExoLogger.getLogger(Utils.class);

  public static final String                                     SLASH                            = "SLASH";

  public static final String                                     DOT                              = "DOT";

  public static final String                                     SPACE                            = "space";

  public static final String                                     PAGE                             = "page";

  public static final String                                     NOTE_LINK                        =
                                                                           "class=\"noteLink\" href=\"//-";

  public static final String                                     ANONYM_IDENTITY                  = "__anonim";

  private static final Log                                       log_                             =
                                                                      ExoLogger.getLogger(Utils.class);

  public static final String                                     COMPARE_REVISION                 = "CompareRevision";

  public static final String                                     VER_NAME                         = "verName";

  final private static String                                    MIMETYPE_TEXTHTML                = "text/html";

  private static final Map<String, Map<String, WikiPageHistory>> editPageLogs                     = new HashMap<>();

  public static final String                                     WIKI_RESOUCE_BUNDLE_NAME         =
                                                                                          "locale.wiki.service.WikiService";

  private static final String                                    ILLEGAL_SEARCH_CHARACTERS        = "\\!^()+{}[]:-\"";

  private static final String                                    ILLEGAL_NAME_CHARACTERS          = "*|\":[]/',^<>";

  public static final String                                     SPLIT_TEXT_OF_DRAFT_FOR_NEW_PAGE = "_A_A_";

  public static final String                                     NOTES_METADATA_OBJECT_TYPE       = "notes";

  public static final String                                     WIKI_APP_ID                      = "ks-wiki:spaces";

  public static final String                                     PAGE_ID_KEY                      = "page_id";

  public static final String                                     PAGE_TYPE_KEY                    = "page_type";

  public static final String                                     PAGE_OWNER_KEY                   = "page_owner";

  public static final Pattern                                    MENTION_PATTERN                  =
                                                                                 Pattern.compile("@([^\\s]+)|@([^\\s]+)$");

  /** The reason given to a request whose content language does not parse */
  public static final String                                     UNREADABLE_LANG_MESSAGE          =
                                                                                         "The language must be a locale such as fr, pt-BR or es_ES";

  /**
   * That reason as the JSON body the JAX-RS endpoints answer it with. A Spring
   * endpoint throws a {@code ResponseStatusException(BAD_REQUEST, UNREADABLE_LANG_MESSAGE)}
   * instead, whose reason reaches the error body as its {@code message} through
   * portal's {@code PortalErrorAttributes} and
   * {@code spring.web.error.include-message=always}.
   */
  public static final String                                     UNREADABLE_LANG_BODY             =
                                                                                      "{\"message\":\"" + UNREADABLE_LANG_MESSAGE + "\"}";

  private static final String                                    TEMP_DIRECTORY_PATH              = "java.io.tmpdir";

  private static final String                                    NOTES_APPLICATION_CONTENT_ID     = "notes/Notes";

  private static final String                                    DEFAULT_NOTES_NODE_URI           = "notes";

  private static final long                                      NOTES_NODE_URI_CACHE_TTL_MS       = 2 * 60 * 1000L;

  private static final Map<SiteKey, NotesNodeUriCacheEntry>      notesNodeUriCache                = new ConcurrentHashMap<>();

  private static final Map<String, NodeExistenceCacheEntry>      navigationNodeExistenceCache     = new ConcurrentHashMap<>();

  public static String normalizeUploadedFilename(String name) {
    name = name.replace("%22", "\"");  // Fix the bug in Chrome which a double quotes is encoded to %22
    name = name.replace("\\\"", "\"");  // Fix the bug in Firefox which a double quotes is escaped to \\"

    name = Utils.escapeIllegalCharacterInName(name);
    return name;
  }

  public static String escapeIllegalCharacterInQuery(String query) {
    String ret = query;
    if (ret != null) {
      for (char c : ILLEGAL_SEARCH_CHARACTERS.toCharArray()) {
        ret = ret.replace(c + "", "\\" + c);
      }
      ret = ret.replace("'", "''");
    }
    return ret;
  }
  
  public static String escapeIllegalCharacterInName(String name) {
    if (name == null) return null;
    else if (".".equals(name)) return "_";
    else {
      int first = name.indexOf('.');
      int last = name.lastIndexOf('.');
      //if only 1 dot character
      if (first != -1 && first == last && ( first == 0 || last == name.length() - 1)) {
        name = name.replace('.', '_');
      } 
      for (char c : ILLEGAL_NAME_CHARACTERS.toCharArray())
        name = name.replace(c, '_');
      return name;
    }
  }
  
  public static String getPortalName() {
    return PortalContainer.getCurrentPortalContainerName();
  }
  
  /**
   * Get resource bundle from given resource file
   *
   * @param key key
   * @param cl ClassLoader to load resource file
   * @return The value of key in resource bundle
   */
  public static String getWikiResourceBundle(String key, ClassLoader cl) {
    Locale locale = PortalRequestContext.getCurrentInstance().getLocale();
    ResourceBundle resourceBundle = ResourceBundle.getBundle(WIKI_RESOUCE_BUNDLE_NAME, locale,cl);
    return resourceBundle.getString(key);
  }

  /**
   * Log the edit page action of user
   * 
   * @param pageParams The page that has been editing
   * @param username The name of user that editing wiki page
   * @param updateTime The time that this page is edited
   * @param draftName The name of draft for this edit
   * @param isNewPage Is the wiki page a draft or not
   */
  public static void logEditPageTime(WikiPageParams pageParams, String username, long updateTime, String draftName, boolean isNewPage) {
    String pageId = pageParams.getPageName();
    Map<String, WikiPageHistory> logByPage = editPageLogs.get(pageId);
    if (logByPage == null) {
      logByPage = new HashMap<String, WikiPageHistory>();
      editPageLogs.put(pageId, logByPage);
    }
    WikiPageHistory logByUsername = logByPage.get(username);
    if (logByUsername == null) {
      logByUsername = new WikiPageHistory(pageParams, username, draftName, isNewPage);
      logByPage.put(username, logByUsername);
    }
    logByUsername.setEditTime(updateTime);
  }
  
  /**
   * removes the log of user editing page.
   * @param pageParams wiki page params
   * @param user current userName
   */
  public static void removeLogEditPage(WikiPageParams pageParams, String user) {
    String pageId = pageParams.getPageName();
    Map<String, WikiPageHistory> logByPage = editPageLogs.get(pageId);
    if (logByPage != null) {
      logByPage.remove(user);
    }
  }

  /**
   * get user identity.
   * @param userId current userName
   *
   * @return the full name of the user
   */
  public static String getIdentityUser( String userId) {
    IdentityManager identityManager = ExoContainerContext.getService(IdentityManager.class);
    Identity userIdentity =  identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, userId, false);
   return userIdentity.getProfile().getFullName();
  }

  /**
   * Get the permalink of current wiki page <br>
   *
   * With the current page param:
   * <ul>
   *   <li>type = "group"</li>
   *   <li>owner = "spaces/test_space"</li>
   *   <li>pageId = "test_page"</li>
   * </ul>
   * <br>
   *
   *  The permalink will be:
   * <ul>
   *   <li>http://int.exoplatform.org/portal/intranet/wiki/group/spaces/test_space/test_page</li>
   * </ul>
   * <br>
   *
   * @param params the wiki oage parms
   * @param hasDowmainUrl if page has domain url
   * @return The permalink of current wiki page
   * @throws Exception if error occured
   */
  public static String getPermanlink(WikiPageParams params, boolean hasDowmainUrl) throws Exception {
    WikiService wikiService = (WikiService) PortalContainer.getComponent(WikiService.class);
    
    // get wiki webapp name
    String wikiWebappUri = wikiService.getWikiWebappUri();
    
    // Create permalink
    StringBuilder sb = new StringBuilder(wikiWebappUri);
    sb.append("/");
    if (!params.getType().equalsIgnoreCase(WikiType.PORTAL.toString())) {
      sb.append(params.getType().toLowerCase());
      sb.append("/");
      sb.append(org.exoplatform.wiki.utils.Utils.validateWikiOwner(params.getType(), params.getOwner()));
      sb.append("/");
    }
    
    if (params.getPageName() != null) {
      sb.append(params.getPageName());
    }
    
    if (hasDowmainUrl) {
      return getDomainUrl() + fillPortalName(sb.toString());
    }
    return fillPortalName(sb.toString());
  }

  private static String getDomainUrl() {
    PortalRequestContext portalRequestContext = Util.getPortalRequestContext();
    StringBuilder domainUrl = new StringBuilder();
    domainUrl.append(portalRequestContext.getRequest().getScheme());
    domainUrl.append("://");
    domainUrl.append(portalRequestContext.getRequest().getServerName());
    int port = portalRequestContext.getRequest().getServerPort();
    if (port != 80) {
      domainUrl.append(":");
      domainUrl.append(port);
    }
    return domainUrl.toString();
  }
  
  private static String fillPortalName(String url) {
    RequestContext ctx = RequestContext.getCurrentInstance();
    NodeURL nodeURL =  ctx.createURL(NodeURL.TYPE);
    NavigationResource resource = new NavigationResource(SiteType.PORTAL, Util.getPortalRequestContext().getPortalOwner(), url);
    return nodeURL.setResource(resource).toString(); 
  }

  /**
   * Get the editting log of wiki page
   * 
   * @param pageId The id of wiki page to get log
   * @return The editting log of wiki pgae
   */
  public static Map<String, WikiPageHistory> getLogOfPage(String pageId) {
    Map<String, WikiPageHistory> logByPage = editPageLogs.get(pageId);
    if (logByPage == null) {
      logByPage = new HashMap<String, WikiPageHistory>();
    }
    return logByPage;
  }
  
  /**
   * Validate {@code wikiOwner} depending on {@code wikiType}. <br>
   * If wikiType is {@link PortalConfig#GROUP_TYPE}, {@code wikiOwner} is checked to removed slashes at the begin and the end point of it.
   * @param wikiType the wiki type
   * @param wikiOwner the wiki owner
   * @return wikiOwner after validated.
   */ 
  public static String validateWikiOwner(String wikiType, String wikiOwner){
    if (PortalConfig.GROUP_TYPE.equalsIgnoreCase(wikiType) && StringUtils.isNotEmpty(wikiOwner)) {
      if(wikiOwner.startsWith("/")){
        wikiOwner = wikiOwner.substring(1,wikiOwner.length());
      }
      if(wikiOwner.endsWith("/")){
        wikiOwner = wikiOwner.substring(0,wikiOwner.length()-1);
      }
    }
    return wikiOwner;
  }
  
  public static String getDefaultRestBaseURI() {
    StringBuilder sb = new StringBuilder();
    sb.append("/");
    sb.append(PortalContainer.getCurrentPortalContainerName());
    sb.append("/");
    sb.append(PortalContainer.getCurrentRestContextName());
    return sb.toString();
  }
  
  public static String getDocumentURL(WikiContext wikiContext) {
    if (wikiContext.getPortalURL() == null && wikiContext.getPortletURI() == null) {
      return wikiContext.getPageName();
    }
    StringBuilder sb = new StringBuilder();
    sb.append(wikiContext.getPortalURL());
    sb.append(wikiContext.getPortletURI());
    sb.append("/");
    if (!PortalConfig.PORTAL_TYPE.equalsIgnoreCase(wikiContext.getType())) {
      sb.append(wikiContext.getType().toLowerCase());
      sb.append("/");
      sb.append(Utils.validateWikiOwner(wikiContext.getType(), wikiContext.getOwner()));
      sb.append("/");
    }
    sb.append(wikiContext.getPageName());
    return sb.toString();
  }
  
  public static String getCurrentUser() {
    ConversationState conversationState = ConversationState.getCurrent();
    if (conversationState != null) {
      return ConversationState.getCurrent().getIdentity().getUserId();
    }
    return null; 
  }

  /**
   * @param lang a content language received in a request
   * @return true when the language is null or parses as a {@link Locale}
   */
  public static boolean isReadableLang(String lang) {
    try {
      LocaleUtils.toLocale(lang);
      return true;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }
  
  public static boolean isDescendantPage(Page page, Page parentPage) throws WikiException {
    NoteService noteService = ExoContainerContext.getCurrentContainer().getComponentInstanceOfType(NoteService.class);
    // if page and parentPage are the same page, it is considered as a descendant
    if(page.getWikiType().equals(parentPage.getWikiType()) && page.getWikiOwner().equals(parentPage.getWikiOwner())
            && page.getName().equals(parentPage.getName())) {
      return true;
    }
    Page parentOfPage = noteService.getParentNoteOf(page);
    // we reach the Wiki root
    if(parentOfPage == null) {
      return false;
    }
    // if the parent of the given page is the same than the parentPage, page is a descendant of parentPage
    if(parentOfPage.getWikiType().equals(parentPage.getWikiType()) && parentOfPage.getWikiOwner().equals(parentPage.getWikiOwner())
            && parentOfPage.getName().equals(parentPage.getName())) {
      return true;
    } else {
      // otherwise we continue to go up in the page tree
      return isDescendantPage(parentOfPage, parentPage);
    }
  }
  
  public static Object getObjectFromParams(WikiPageParams param) throws WikiException {
    NoteService noteService = ExoContainerContext.getCurrentContainer().getComponentInstanceOfType(NoteService.class);
    WikiService wikiService = ExoContainerContext.getCurrentContainer().getComponentInstanceOfType(WikiService.class);
    String wikiType = param.getType();
    String wikiOwner = param.getOwner();
    String wikiPageId = param.getPageName();

    if (wikiOwner != null && wikiPageId != null) {
      if (!wikiPageId.equals(NoteConstants.NOTE_HOME_NAME)) {
        // Object is a page
        return noteService.getNoteByRootPermission(wikiType, wikiOwner, wikiPageId);
      } else {
        // Object is a Home page
        Wiki wiki = wikiService.getWikiByTypeAndOwner(wikiType, wikiOwner);
        if(wiki != null) {
          return wiki.getWikiHome();
        } else {
          return null;
        }
      }
    } else if (wikiOwner != null) {
      // Object is a wiki
      Wiki wiki =  wikiService.getWikiByTypeAndOwner(wikiType.toUpperCase(), wikiOwner);
      return wiki;
    } else if (wikiType != null) {
      // Object is a space
      return wikiType;
    } else {
      return null;
    }
  }
  
  public static Deque<WikiPageParams> getStackParams(Page page) throws WikiException {
    WikiService wikiService = ExoContainerContext.getCurrentContainer().getComponentInstanceOfType(WikiService.class);
    NoteService noteService = ExoContainerContext.getCurrentContainer().getComponentInstanceOfType(NoteService.class);
    Deque<WikiPageParams> stack = new ArrayDeque<>();
    Wiki wiki = wikiService.getWikiByTypeAndOwner(page.getWikiType(), page.getWikiOwner());
    if (wiki != null) {
      while (page != null) {
        stack.push(new WikiPageParams(wiki.getType(), wiki.getOwner(), page.getName()));
        page = noteService.getParentNoteOf(page);
      }      
    }
    return stack;
  }
  
  
  public static WikiPageParams getWikiPageParams(Page page) {
    WikiService wikiService = ExoContainerContext.getCurrentContainer().getComponentInstanceOfType(WikiService.class);
    try {
      Wiki wiki = wikiService.getWikiByTypeAndOwner(page.getWikiType(), page.getWikiOwner());
      String wikiType = wiki.getType();
      WikiPageParams params = new WikiPageParams(wikiType, wiki.getOwner(), page.getName());
      return params;
    } catch(Exception e) {
      log_.error("Cannot build wiki page params from wiki page " + page.getWikiType() + ":" + page.getWikiOwner()
              + ":" + page.getName() + " - Cause : " + e.getMessage(), e);
      return null;
    }
  }
  
  public static String getWikiOnChangeContent(Page page)
          throws WikiException, DifferentiationFailedException {
    ExoContainer container = ExoContainerContext.getCurrentContainer();
    NoteService wikiService = container.getComponentInstanceOfType(NoteService.class);
    DiffService diffService = container.getComponentInstanceOfType(DiffService.class);
    
    // Get differences
    String currentVersionContent = page.getContent() != null ? new String(page.getContent()) : StringUtils.EMPTY;
    List<PageHistory> versions = wikiService.getVersionsHistoryOfNote(page);
    String previousVersionContent = StringUtils.EMPTY;
    if(versions != null && !versions.isEmpty()) {
      PageHistory previousVersion = versions.get(0);
      previousVersionContent = previousVersion.getContent();
    }
    DiffResult diffResult = diffService.getDifferencesAsHTML(previousVersionContent,
                                                             currentVersionContent,
                                                             false);
    
    if (diffResult.getChanges() == 0) {
      diffResult.setDiffHTML("No changes, new revision is created.");
    } 

    StringBuilder sbt = new StringBuilder();
    sbt.append("<html>")
        .append("  <body>")
            .append(insertStyle(diffResult.getDiffHTML()))
            .append("  </body>")
            .append("</html>");
    return sbt.toString();
  }
  
  private static boolean isEnabledUser(String userName) throws WikiException {
    OrganizationService orgService = ExoContainerContext.getService(OrganizationService.class);
    try {
      return orgService.getUserHandler().findUserByName(userName) != null;
    } catch (Exception e) {
      throw new WikiException("Cannot check if user " + userName + " is enabled", e);
    }
  }
  
  public static String getEmailUser(String userName) throws WikiException {
    OrganizationService organizationService = ExoContainerContext.getCurrentContainer()
            .getComponentInstanceOfType(OrganizationService.class);
    User user;
    try {
      user = organizationService.getUserHandler().findUserByName(userName);
      String email = user.getEmail();
      return email;
    } catch (Exception e) {
      throw new WikiException("Cannot get email of user " + userName, e);
    }
  }

  private static String insertStyle(String rawHTML) {
    String result = rawHTML;
    result = result.replaceAll("class=\"diffaddword\"", "style=\"background: #b5ffbf;\"");
    result = result.replaceAll("<span class=\"diffremoveword\">",
                               "<span style=\" background: #ffd8da;text-decoration: line-through;\">");
    result = result.replaceAll("<pre class=\"diffremoveword\">",
                               "<pre style=\" background: #ffd8da;\">");
    return result;
  }
  
  /*
   * get URL to public on social activity
   */
  public static String getURL(String url, String verName){
    StringBuffer strBuffer = new StringBuffer();
    strBuffer.append(url).append("?").append(WikiContext.ACTION).append("=").append(COMPARE_REVISION).append("&").append(VER_NAME).append("=").append(verName);
    return strBuffer.toString();
  }
  
  public static long countSearchResult(WikiSearchData data) throws Exception {
    data.setOffset(0);
    data.setLimit(Integer.MAX_VALUE);
    NoteService noteService = (NoteService) PortalContainer.getComponent(NoteService.class);
    PageList<SearchResult> results = noteService.search(data);
    return results.getAll().size();

  }

  /**
   * gets rest context name
   * @return rest context name
   */
  public static String getRestContextName() {
    return PortalContainer.getCurrentRestContextName();
  }

  public static String getPageUrl(Page page) {
    try {
      SpaceService spaceService = CommonsUtils.getService(SpaceService.class);
      Space space = spaceService.getSpaceByGroupId(page.getWikiOwner());
      if (space != null) {
        StringBuilder spaceUrl = new StringBuilder("/portal/s/");
        spaceUrl.append(space.getId());
        spaceUrl.append("/");
        spaceUrl.append(getNotesNodeUri(SiteKey.group(space.getGroupId())));
        spaceUrl.append("/");
        if (!StringUtils.isEmpty(page.getId())) {
          spaceUrl.append(page.getId());
        }
        return spaceUrl.toString();
      }
      return "";
    } catch (Exception e) {
      return "";
    }
  }

  /**
   * Resolves the URI of the navigation node that hosts the Notes application
   * for the given site, so that links generated for a note ({@link #getPageUrl(Page)}
   * and permanent links) still resolve when the Notes application has been added
   * to a navigation node other than the default "notes" one (e.g. a node added
   * manually from the site navigation editor).
   * <p>
   * The default node URI ("notes") is kept whenever it exists, to preserve the
   * historical behavior of spaces provisioned with the standard Notes node. It is
   * only replaced by another node's URI when no "notes" node exists in the site
   * navigation, but a node hosting the Notes application does.
   *
   * @param siteKey the site (space or portal) navigation to resolve
   * @return the node URI to use to build a link to a note in that site
   */
  private static String getNotesNodeUri(SiteKey siteKey) {
    NotesNodeUriCacheEntry cacheEntry = notesNodeUriCache.get(siteKey);
    if (cacheEntry != null && cacheEntry.expirationTime > System.currentTimeMillis()) {
      return cacheEntry.nodeUri;
    }
    String nodeUri = resolveNotesNodeUri(siteKey);
    notesNodeUriCache.put(siteKey, new NotesNodeUriCacheEntry(nodeUri, System.currentTimeMillis() + NOTES_NODE_URI_CACHE_TTL_MS));
    return nodeUri;
  }

  private static String resolveNotesNodeUri(SiteKey siteKey) {
    try {
      NavigationService navigationService = CommonsUtils.getService(NavigationService.class);
      LayoutService layoutService = CommonsUtils.getService(LayoutService.class);
      NavigationContext navigationContext = navigationService.loadNavigation(siteKey);
      if (navigationContext == null) {
        return DEFAULT_NOTES_NODE_URI;
      }
      NodeContext rootNode = navigationService.loadNode(NodeModel.SELF_MODEL, navigationContext, Scope.ALL, null);
      if (rootNode == null) {
        return DEFAULT_NOTES_NODE_URI;
      }
      String alternateNodeUri = null;
      boolean defaultNodeExists = false;
      Deque<NodeContext> nodesToVisit = new ArrayDeque<>(rootNode.getNodes());
      while (!nodesToVisit.isEmpty()) {
        NodeContext node = nodesToVisit.poll();
        if (DEFAULT_NOTES_NODE_URI.equals(node.getName())) {
          defaultNodeExists = true;
        }
        if (alternateNodeUri == null && hostsNotesApplication(node.getState(), layoutService)) {
          alternateNodeUri = node.getName();
        }
        nodesToVisit.addAll(node.getNodes());
      }
      if (defaultNodeExists || alternateNodeUri == null) {
        return DEFAULT_NOTES_NODE_URI;
      }
      return alternateNodeUri;
    } catch (Exception e) {
      LOG.warn("Error resolving the navigation node hosting the Notes application for site {}, falling back to '{}'",
               siteKey,
               DEFAULT_NOTES_NODE_URI,
               e);
      return DEFAULT_NOTES_NODE_URI;
    }
  }

  /**
   * Checks whether the navigation of the given site contains a node with the
   * given name, at any depth. The result is cached with the same TTL as the
   * notes node URI resolution.
   *
   * @param siteKey the site navigation to inspect
   * @param nodeName the navigation node name to look for
   * @return true when a node with that name exists in the site navigation
   */
  public static boolean siteNavigationContainsNode(SiteKey siteKey, String nodeName) {
    String cacheKey = siteKey.getTypeName() + "::" + siteKey.getName() + "::" + nodeName;
    NodeExistenceCacheEntry cacheEntry = navigationNodeExistenceCache.get(cacheKey);
    if (cacheEntry != null && cacheEntry.expirationTime > System.currentTimeMillis()) {
      return cacheEntry.exists;
    }
    boolean exists = resolveNavigationNodeExistence(siteKey, nodeName);
    navigationNodeExistenceCache.put(cacheKey,
                                     new NodeExistenceCacheEntry(exists,
                                                                 System.currentTimeMillis() + NOTES_NODE_URI_CACHE_TTL_MS));
    return exists;
  }

  private static boolean resolveNavigationNodeExistence(SiteKey siteKey, String nodeName) {
    try {
      NavigationService navigationService = CommonsUtils.getService(NavigationService.class);
      NavigationContext navigationContext = navigationService.loadNavigation(siteKey);
      if (navigationContext == null) {
        return false;
      }
      NodeContext rootNode = navigationService.loadNode(NodeModel.SELF_MODEL, navigationContext, Scope.ALL, null);
      if (rootNode == null) {
        return false;
      }
      Deque<NodeContext> nodesToVisit = new ArrayDeque<>(rootNode.getNodes());
      while (!nodesToVisit.isEmpty()) {
        NodeContext node = nodesToVisit.poll();
        if (nodeName.equals(node.getName())) {
          return true;
        }
        nodesToVisit.addAll(node.getNodes());
      }
      return false;
    } catch (Exception e) {
      LOG.warn("Error checking existence of navigation node '{}' in site {}", nodeName, siteKey, e);
      return false;
    }
  }

  private static boolean hostsNotesApplication(NodeState nodeState, LayoutService layoutService) {
    PageKey pageRef = nodeState == null ? null : nodeState.getPageRef();
    if (pageRef == null) {
      return false;
    }
    org.exoplatform.portal.config.model.Page pageModel = layoutService.getPage(pageRef);
    return pageModel != null && containsNotesApplication(pageModel);
  }

  private static boolean containsNotesApplication(Container container) {
    if (container.getChildren() == null) {
      return false;
    }
    for (ModelObject child : container.getChildren()) {
      if (child instanceof Application) {
        ApplicationState state = ((Application) child).getState();
        if (state instanceof TransientApplicationState
            && NOTES_APPLICATION_CONTENT_ID.equalsIgnoreCase(((TransientApplicationState) state).getContentId())) {
          return true;
        }
      } else if (child instanceof Container && containsNotesApplication((Container) child)) {
        return true;
      }
    }
    return false;
  }

  private static class NotesNodeUriCacheEntry {
    private final String nodeUri;

    private final long   expirationTime;

    NotesNodeUriCacheEntry(String nodeUri, long expirationTime) {
      this.nodeUri = nodeUri;
      this.expirationTime = expirationTime;
    }
  }

  private static class NodeExistenceCacheEntry {
    private final boolean exists;

    private final long    expirationTime;

    NodeExistenceCacheEntry(boolean exists, long expirationTime) {
      this.exists = exists;
      this.expirationTime = expirationTime;
    }
  }

  /**
   * Resolves a file name carried by a note content to a file of the temporary
   * folder. Only a plain file name whose real path stays in that folder and is
   * one of the registered files is resolved: nothing else is ever opened.
   *
   * @param fileName file name found in a note content
   * @param registeredFiles real paths of the files that the running import or
   *          export wrote
   * @return the registered file, else null
   */
  public static File getRegisteredTempFile(String fileName, Set<Path> registeredFiles) {
    return getRegisteredFile(fileName, System.getProperty(TEMP_DIRECTORY_PATH), registeredFiles);
  }

  /**
   * Same as {@link #getRegisteredTempFile(String, Set)}, for a file of the given
   * folder
   *
   * @param fileName file name found in a note content
   * @param folderPath path of the folder holding the file
   * @param registeredFiles real paths of the files of the running import or
   *          export
   * @return the registered file, else null
   */
  public static File getRegisteredFile(String fileName, String folderPath, Set<Path> registeredFiles) {
    Path file = registeredFiles == null ? null : getFolderFile(fileName, folderPath);
    return file != null && registeredFiles.contains(file) ? file.toFile() : null;
  }

  /**
   * Resolves a file name carried by a note content to an existing regular file
   * of the temporary folder: the name must be a plain file name and the real
   * path of the file must stay in that folder.
   *
   * @param fileName file name found in a note content
   * @return the real path of the file, else null
   */
  public static Path getTempFolderFile(String fileName) {
    return getFolderFile(fileName, System.getProperty(TEMP_DIRECTORY_PATH));
  }

  private static Path getFolderFile(String fileName, String folderPath) {
    if (isPlainFileName(fileName)) {
      try {
        Path folder = Paths.get(folderPath).toRealPath();
        Path file = folder.resolve(fileName).toRealPath();
        if (file.startsWith(folder) && Files.isRegularFile(file)) {
          return file;
        }
      } catch (IOException | InvalidPathException e) {
        LOG.debug("A note content file name does not name an existing file of the folder");
        return null;
      }
    }
    LOG.debug("A note content file name does not name a file of the folder");
    return null;
  }

  private static boolean isPlainFileName(String fileName) {
    return StringUtils.isNotBlank(fileName)
           && !StringUtils.containsAny(fileName, '/', '\\')
           && !".".equals(fileName)
           && !"..".equals(fileName);
  }

  public static List<String> unzip(String zipFilePath, String folderPath) throws IOException {
    Path destDirPath = Paths.get(folderPath).toAbsolutePath().normalize();
    if (!Files.exists(destDirPath)) {
      Files.createDirectories(destDirPath);
    }

    List<String> extractedFiles = new ArrayList<>();

    try (ZipInputStream zipIn = new ZipInputStream(new FileInputStream(zipFilePath))) {
      ZipEntry entry;

      while ((entry = zipIn.getNextEntry()) != null) {
        Path entryPath = Paths.get(entry.getName()).normalize();
        Path targetPath = destDirPath.resolve(entryPath).normalize();

        if (!targetPath.toAbsolutePath().startsWith(destDirPath)) {
          throw new IOException("Potential Zip Slip detected: " + entry.getName());
        }

        if (entry.isDirectory()) {
          Files.createDirectories(targetPath);
        } else {
          Path parentDir = targetPath.getParent();
          if (parentDir != null && !Files.exists(parentDir)) {
            Files.createDirectories(parentDir);
          }

          extractFile(zipIn, targetPath.toFile());
          extractedFiles.add(targetPath.toString());
        }

        zipIn.closeEntry();
      }
    }
    return extractedFiles;
  }

  private static void extractFile(ZipInputStream zipIn, File targetFile) throws IOException {
    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(targetFile))) {
      byte[] buffer = new byte[1024];
      int len;
      while ((len = zipIn.read(buffer)) > 0) {
        bos.write(buffer, 0, len);
      }
    }
  }

  public static void extractFile(ZipInputStream zipIn, String filePath) throws IOException {
    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(filePath));) {
      byte[] bytesIn = new byte[4096];
      int read = 0;
      while ((read = zipIn.read(bytesIn)) != -1) {
        bos.write(bytesIn, 0, read);
      }
    }
  }

  public static String html2text(String html) {
    if (StringUtils.isBlank(html)) {
      return html;
    }
    Document doc = Jsoup.parse(html);
    return doc.text();
  }

  public static <S, D> void broadcast(ListenerService listenerService, String eventName, S source, D data) {
    try {
      listenerService.broadcast(eventName, source, data);
    } catch (Exception e) {
      LOG.warn("Error while broadcasting event: {}. Wheres, the operation will continue to proceed", eventName, e);
    }
  }
  
  public static boolean canManageNotes(String authenticatedUser, Space space, Page page) {
    SpaceService spaceService = CommonsUtils.getService(SpaceService.class);
    CMSService cmsService = CommonsUtils.getService(CMSService.class);
    if (space != null) {
      return spaceService.canRedactOnSpace(space, authenticatedUser);
    } else if (StringUtils.equals(page.getOwner(), IdentityConstants.SYSTEM)) {
      return cmsService.hasEditPermission(getIdentity(authenticatedUser), NotePageViewService.CMS_CONTENT_TYPE, page.getName());
    } else {
      return StringUtils.equals(page.getOwner(), authenticatedUser);
    }
  }
  
  public static org.exoplatform.services.security.Identity getIdentity(String username) {
    if (StringUtils.isBlank(username)) {
      return null;
    } else {
      return ExoContainerContext.getService(UserACL.class).getUserIdentity(username);
    }
  }

  public static Set<String> processMentions(String content, Space space) {
    Set<String> mentions = new HashSet<>();
    mentions.addAll(MentionUtils.getMentionedUsernames(content));

    if (space != null) {
      IdentityStorage identityStorage = CommonsUtils.getService(IdentityStorage.class);
      String spaceIdentityId = identityStorage.findIdentityId(SpaceIdentityProvider.NAME, space.getPrettyName());
      Set<String> mentionedRoles = MentionUtils.getMentionedRoles(content, spaceIdentityId);
      mentionedRoles.forEach(role -> {
        if (StringUtils.equals("member", role) && space.getMembers() != null) {
          mentions.addAll(Arrays.asList(space.getMembers()));
        } else if (StringUtils.equals("manager", role) && space.getManagers() != null) {
          mentions.addAll(Arrays.asList(space.getManagers()));
        } else if (StringUtils.equals("redactor", role) && space.getRedactors() != null) {
          mentions.addAll(Arrays.asList(space.getRedactors()));
        } else if (StringUtils.equals("publisher", role) && space.getPublishers() != null) {
          mentions.addAll(Arrays.asList(space.getPublishers()));
        }
      });
    }

    return mentions.stream().map(remoteId -> {
      IdentityStorage identityStorage = CommonsUtils.getService(IdentityStorage.class);

      Identity identity = identityStorage.findIdentity(OrganizationIdentityProvider.NAME, remoteId);
      return identity == null ? null : identity.getId();
    }).filter(Objects::nonNull).collect(Collectors.toSet());
  }

  public static void sendMentionInNoteNotification(Page note, Page originalNote, String currentUser) {
    if (note.getAuthor() == null) {
      return;
    }
    SpaceService spaceService = CommonsUtils.getService(SpaceService.class);
    IdentityManager identityManager = CommonsUtils.getService(IdentityManager.class);
    Space space = spaceService.getSpaceByGroupId(note.getWikiOwner());
    if (space == null) {
      // A personal or a site note belongs to no space: the mention
      // notification, addressed to a space's members, is not sent for it
      return;
    }
    org.exoplatform.social.core.identity.model.Identity identity = identityManager.getOrCreateUserIdentity(note.getAuthor());
    String authorAvatarUrl = LinkProviderUtils.getUserAvatarUrl(identity.getProfile());
    String authorProfileUrl = identity.getProfile().getUrl();
    Set<String> mentionedIds = Utils.processMentions(note.getContent(), space);
    if (originalNote != null) {
      Set<String> previousMentionedIds = Utils.processMentions(originalNote.getContent(), space);
      mentionedIds = mentionedIds.stream().filter(id -> !previousMentionedIds.contains(id)).collect(Collectors.toSet());
    }
    NotificationContext mentionNotificationCtx =
            NotificationContextImpl.cloneInstance()
                    .append(MentionInNoteNotificationPlugin.CURRENT_USER,
                            currentUser)
                    .append(MentionInNoteNotificationPlugin.NOTE_AUTHOR,
                            note.getAuthor())
                    .append(MentionInNoteNotificationPlugin.SPACE_ID,
                            space.getId())
                    .append(MentionInNoteNotificationPlugin.NOTE_URL,
                            note.getUrl())
                    .append(MentionInNoteNotificationPlugin.NOTE_TITLE,
                            note.getTitle())
                    .append(MentionInNoteNotificationPlugin.AUTHOR_AVATAR_URL,
                            authorAvatarUrl)
                    .append(MentionInNoteNotificationPlugin.AUTHOR_PROFILE_URL,
                            authorProfileUrl)
                    .append(MentionInNoteNotificationPlugin.ACTIVITY_LINK,
                            note.getUrl())
                    .append(MentionInNoteNotificationPlugin.MENTIONED_IDS,
                            mentionedIds);
    mentionNotificationCtx.getNotificationExecutor()
            .with(mentionNotificationCtx.makeCommand(PluginKey.key(MentionInNoteNotificationPlugin.ID)))
            .execute(mentionNotificationCtx);
  }

  public static List<String> getContentImagesIds(String content, String objectType, String objectId) {
    String existingIdRegex = String.format("src=\"/portal/rest/v1/social/attachments/%s/%s/([^\"]+)\"", objectType, objectId);
    Pattern existingPattern = Pattern.compile(existingIdRegex);
    Matcher existingMatcher = existingPattern.matcher(content);

    List<String> existingFileIds = new ArrayList<>();
    while (existingMatcher.find()) {
      String fileId = existingMatcher.group(1);
      existingFileIds.add(fileId);
    }
    return existingFileIds;
  }

}
