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

import static io.meeds.mcp.server.tool.util.McpToolPluginUtils.getInteger;
import static io.meeds.mcp.server.util.McpToolUtils.formatDate;
import static io.meeds.mcp.server.util.McpToolUtils.markdownToHtml;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.commons.utils.HTMLEntityEncoder;
import org.exoplatform.commons.utils.HTMLSanitizer;
import org.exoplatform.container.component.RequestLifeCycle;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.portal.config.UserPortalConfigService;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.core.manager.ActivityManager;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.processor.I18NActivityProcessor;
import org.exoplatform.social.core.profileproperty.ProfilePropertyService;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.social.core.utils.MentionUtils;
import org.exoplatform.upload.UploadService;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageHistory;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.model.WikiType;
import org.exoplatform.wiki.service.NoteService;
import org.exoplatform.wiki.service.PageUpdateType;
import org.exoplatform.wiki.service.WikiPageParams;
import org.exoplatform.wiki.service.WikiService;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.service.search.WikiSearchData;

import io.meeds.mcp.server.model.AcceptedItems;
import io.meeds.mcp.server.model.ActingIdentity;
import io.meeds.mcp.server.model.ToolRefusalException;
import io.meeds.mcp.server.plugin.McpToolPlugin;
import io.meeds.mcp.server.tool.model.ActivityModel;
import io.meeds.mcp.server.tool.model.UserModel;
import io.meeds.mcp.server.tool.util.ActivityToolUtils;
import io.meeds.mcp.server.tool.util.UploadToolUtils;
import io.meeds.mcp.server.tool.util.UserToolUtils;
import io.meeds.mcp.server.util.McpToolUtils;
import io.meeds.notes.mcp.model.NoteBreadcrumbModel;
import io.meeds.notes.mcp.model.NoteChangeModel;
import io.meeds.notes.mcp.model.NoteChangeNotMadeModel;
import io.meeds.notes.mcp.model.NoteChangesResultModel;
import io.meeds.notes.mcp.model.NoteModel;
import io.meeds.notes.mcp.model.NoteRecentCollectionModel;
import io.meeds.notes.mcp.model.NoteRecentModel;
import io.meeds.notes.mcp.model.NoteRootTreeModel;
import io.meeds.notes.mcp.model.NoteSearchCollectionModel;
import io.meeds.notes.mcp.model.NoteSearchHitModel;
import io.meeds.notes.mcp.model.NoteSpaceModel;
import io.meeds.notes.mcp.model.NoteTreeModel;
import io.meeds.notes.mcp.model.NoteVersionCollectionModel;
import io.meeds.notes.mcp.model.NoteVersionModel;
import io.meeds.notes.model.NoteFeaturedImage;
import io.meeds.notes.model.NotePageProperties;
import io.meeds.notes.model.NotePassageChange;
import io.meeds.notes.model.NotePassageChanges;
import io.meeds.notes.plugin.NotePermanentLinkPlugin;
import io.meeds.notes.plugin.NotePublicationPlugin;
import io.meeds.notes.util.NotePassageEditor;
import io.meeds.notes.util.PersonalNotesPath;
import io.meeds.portal.permlink.model.PermanentLinkObject;
import io.meeds.portal.permlink.service.PermanentLinkService;
import io.meeds.social.html.model.HtmlTransformerContext;
import io.meeds.social.html.utils.HtmlUtils;
import io.meeds.social.translation.service.TranslationService;

import lombok.SneakyThrows;

@Service
@Profile("mcp-server")
public class NoteMcpTool implements McpToolPlugin {

  /** The most items a list tool returns in one call. */
  static final int                MAX_LIMIT            = 100;

  /** The notes {@code get_space_note_tree} lists with {@code since} when the caller sets no limit. */
  static final int                DEFAULT_SINCE_LIMIT  = 20;

  /** The most notes {@code get_space_note_tree} lists with {@code since}. */
  static final int                MAX_SINCE_LIMIT      = 50;

  /** The characters {@code get_note} returns in a part when the caller sets no number. */
  static final int                DEFAULT_PART_CHARS   = 40_000;

  /** The most characters {@code get_note} returns in one part. */
  static final int                MAX_PART_CHARS       = 200_000;

  /**
   * The most hits {@code search_notes} pages through: Elasticsearch's default
   * {@code index.max_result_window}, which refuses a search whose from + size
   * goes beyond it.
   */
  static final int                MAX_SEARCH_WINDOW    = 10_000;

  /**
   * What both not-found hints say first, after the words found nothing
   * (EXO-98001). The assistant often runs several searches in one round, one
   * in the user's words and one with the subject's English name: when another
   * one found notes, those hits hold a title only, so the ones whose title
   * may be about the subject are read first. When none of them is, the hint's
   * one bounded retry follows. Its {@code %1$s} is the scope searched: a note
   * another search found outside the space or the favorites asked about is
   * no answer to it.
   */
  static final String             OTHER_SEARCH_FOUND_HINT        =
                                                          " If another search of this turn found notes%1$s, first read with get_note "
                                                              + "those whose title may be about the subject; if one is, answer from it "
                                                              + "and search no more.";

  /**
   * What {@code search_notes} answers when three words or more found no note,
   * its {@code %1$s} being the scope searched (EXO-97909). A note matches only
   * when it holds all the words, and each word already matches the longer
   * words it starts, so one search with fewer words, each correctly spelt and
   * in its shortest form, may still find it, in English when the words are
   * not (EXO-98001), and no more after that; unless another search of the
   * turn found a note about the subject, read first.
   */
  static final String             NO_NOTE_HOLDS_ALL_WORDS_HINT   =
                                                                 "No note%1$s holds all of these words. Each word already finds the longer "
                                                                     + "words that start with it." + OTHER_SEARCH_FOUND_HINT
                                                                     + " Otherwise, unless you already searched again, search once more%1$s "
                                                                     + "with only the one or two most distinctive words, each correctly spelt "
                                                                     + "and in its shortest form (a singular rather than a plural), in English "
                                                                     + "for words that are not, since a note may be written in English; if that "
                                                                     + "finds nothing either, say that no such note was found%1$s, and search "
                                                                     + "no more.";

  /**
   * What {@code search_notes} answers when one or two words found no note,
   * its {@code %1$s} being the scope searched (EXO-97909). Each word already
   * matches the longer words it starts, so a longer form finds nothing more,
   * while a corrected spelling, a shorter form of a word or, for words not in
   * English, the subject's English name (EXO-98001) may; unless another
   * search of the turn found a note about the subject, read first. The hint
   * allows that one retry only to a search not already retried, which the
   * stateless tool leaves to the assistant.
   */
  static final String             NO_NOTE_HOLDS_THESE_WORDS_HINT =
                                                                 "No note%1$s holds these words. Each word already finds the longer words "
                                                                     + "that start with it, so a longer form finds nothing more."
                                                                     + OTHER_SEARCH_FOUND_HINT + " Otherwise, unless you already searched again, "
                                                                     + "search once more%1$s with a corrected spelling of a word that may be "
                                                                     + "misspelt, with a shorter form of a word (a singular for a plural), or, for "
                                                                     + "words not in English, with the subject's English name, since a note may "
                                                                     + "be written in English; if that finds nothing either, say that no such note "
                                                                     + "was found%1$s, and search no more.";

  /**
   * What a hint adds when the search was restricted to a space or to the
   * favorites, its {@code %s} naming the restricting arguments: the note may
   * exist outside them, and the user asked within them.
   */
  static final String             KEEP_SCOPE_HINT                = " Do not search again without %s.";

  /**
   * What {@code search_notes} answers, with no hit, for a space_id that names
   * no space the user is a member of: only those spaces' notes are searched,
   * so nothing was searched (EXO-98020). The same words for a missing space
   * and for a space the user is not a member of, so the answer says nothing
   * of whether the space exists; and no search elsewhere, by name of the
   * argument too, since the user asked within that space, nor again in it,
   * which would answer the same.
   */
  static final String             NOT_A_SEARCHABLE_SPACE_HINT    =
                                                              "Nothing was searched: space_id is not a space whose notes the user can "
                                                                  + "search (they are not a member of it, or no such space exists). "
                                                                  + "Tell the user so. Unless they ask, do not call search_notes again, "
                                                                  + "with this space_id or without it, and do not search any other space.";

  /**
   * What {@code get_space_note_tree} and {@code create_space_note} answer for
   * a space_id, its {@code %s}, that names no space or a space the user cannot
   * access: the same words for both, so the answer tells nothing of whether a
   * space the user cannot see exists (EXO-98020).
   */
  static final String             UNREADABLE_SPACE_MESSAGE       =
                                                           "Space with id '%s' is not a space the current user can read (they "
                                                               + "cannot access it, or no such space exists).";

  /** The scope of a search restricted to a space. */
  static final String             SPACE_SCOPE                    = " in this space";

  /** The scope of a search restricted to the favorites. */
  static final String             FAVORITES_SCOPE                = " among the user's favorite notes";

  /** The scope of a search restricted to the favorites of a space. */
  static final String             SPACE_FAVORITES_SCOPE          = " among the user's favorite notes of this space";

  /**
   * The most words for which the hint suggests no search with fewer words, a
   * choice: such a search is already short.
   */
  private static final int        FEW_WORDS                      = 2;

  private static final Log        LOG              = ExoLogger.getLogger(NoteMcpTool.class);

  /**
   * The longest HTML character reference, {@code &CounterClockwiseContourIntegral;}:
   * an ampersand further back than this from a cut can't open a reference the
   * cut would split.
   */
  private static final int        MAX_ENTITY_LENGTH    = 33;

  private static final String     SPACES_PREFIX        = "/spaces/";

  /** The most changes proposed in one call; past it, the whole note is rewritten. */
  private static final int        MAX_NOTE_CHANGES           = 10;

  /** The marks of a text written in Markdown within a line: stars, code, a link. */
  private static final Pattern    INLINE_MARKDOWN            = Pattern.compile("[*`]|\\]\\(");

  private static final String     NOTE_CHANGES_COUNT         = "Propose 1 to " + MAX_NOTE_CHANGES
      + " changes in one call. Beyond that, propose the whole new content with update_note.";

  private static final String     NOTE_CHANGES_NOT_CHOSEN    =
                                                          "Nothing was written: the changes the user accepted are not known.";

  static final String             NOTE_CHANGES_NO_TRANSLATION =
                                                              "This note has no translation in '%s'. If you read its default text, call again "
                                                                  + "without 'language'; use update_note only to create that translation.";

  private static final String     NOTE_CHANGES_NONE_MADE     = "Nothing was written, no change could be made. %s";

  private static final String     NOTE_CHANGES_NOT_SAVED     =
                                                            "The save of the changes of the Note with id '%s' failed on the way: some or all of them may be saved. Read the note again before you propose them again";

  private static final String     NOTE_EDIT_DENIED     = "User isn't allowed to update the Note with id '%s'";

  private static final String     HOME_NOTE_DELETE_DENIED = "The home note of a notebook can't be deleted";

  private static final String     TARGET_OUTSIDE_SCOPE = "Note '%s' isn't in the space this call is limited to";

  private static final String     SCOPE_UNREADABLE     =
                                                   "The space this call is limited to can't be read, so it can't move a note";

  private static final String     SPACE_WIKI_TYPE  = WikiType.GROUP.toString().toLowerCase();

  private static final String     USER_WIKI_TYPE   = WikiType.USER.toString().toLowerCase();

  private static final String     SORT_BY_DATE     = "date";

  private static final String     SORT_DESC        = "desc";

  /**
   * The link of a mention: a user's profile, or a space's role. Its quotes may
   * be written {@code \"}, as a model that escapes its arguments twice does. A
   * fenced code block, whose fences start a line, matches first, as group 1, to
   * be left as it is; the attributes of a link are group 2.
   */
  private static final Pattern    MENTION_LINK         =
                                               Pattern.compile("(^ {0,3}```.*?^ {0,3}```)|<a\\b([^>]*\\bclass=\\\\*\"[^\"]*\\buser-suggester\\b[^>]*)>.*?</a>",
                                                               Pattern.CASE_INSENSITIVE | Pattern.DOTALL | Pattern.MULTILINE);

  /** The end of the address of a user's profile, its query or fragment left out of the username. */
  private static final Pattern    PROFILE_PATH         = Pattern.compile("^[^?#]*/profile/([^/?#\\s%&;]+)/?(?:[?#].*)?$");

  /** An attribute of a mention's link, its quotes escaped or not. */
  private static final Pattern    MENTION_ATTRIBUTE    = Pattern.compile("\\b(href|data-role|data-identity-id)=\\\\*\"([^\"\\\\]*)\\\\*\"",
                                                                         Pattern.CASE_INSENSITIVE);

  private static final Pattern    DATE_ONLY            = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

  private static final Pattern    WITH_OFFSET          = Pattern.compile(".*T.*(Z|[+-]\\d{2}:\\d{2})");

  private WikiService             wikiService;

  private NoteService             noteService;

  private IdentityManager         identityManager;

  private ActivityManager         activityManager;

  private I18NActivityProcessor   i18NActivityProcessor;

  private SpaceService            spaceService;

  private TranslationService      translationService;

  private ProfilePropertyService  profilePropertyService;

  private UserACL                 userAcl;

  private UserPortalConfigService portalConfigService;

  private PermanentLinkService    permanentLinkService;

  private UploadService           uploadService;

  private AttachmentService       attachmentService;

  private FileService             fileService;

  private LayoutService           layoutService;

  private ObjectProvider<NotePublicationPlugin> publicationPlugins;

  public NoteMcpTool(WikiService wikiService,
                          NoteService noteService,
                          ActivityManager activityManager,
                          IdentityManager identityManager,
                          I18NActivityProcessor i18NActivityProcessor,
                          SpaceService spaceService,
                          TranslationService translationService,
                          ProfilePropertyService profilePropertyService,
                          UserACL userAcl,
                          UserPortalConfigService portalConfigService,
                          PermanentLinkService permanentLinkService,
                          UploadService uploadService,
                          AttachmentService attachmentService,
                          FileService fileService,
                          LayoutService layoutService,
                          ObjectProvider<NotePublicationPlugin> publicationPlugins) {
    this.wikiService = wikiService;
    this.noteService = noteService;
    this.activityManager = activityManager;
    this.identityManager = identityManager;
    this.i18NActivityProcessor = i18NActivityProcessor;
    this.spaceService = spaceService;
    this.translationService = translationService;
    this.profilePropertyService = profilePropertyService;
    this.userAcl = userAcl;
    this.portalConfigService = portalConfigService;
    this.permanentLinkService = permanentLinkService;
    this.uploadService = uploadService;
    this.attachmentService = attachmentService;
    this.fileService = fileService;
    this.layoutService = layoutService;
    this.publicationPlugins = publicationPlugins;
  }

  /**
   * @return the space the current call is limited to, null when it isn't
   * @throws IllegalStateException when the call's identity can't be read
   */
  protected Long getScopeSpaceId() {
    ActingIdentity identity = McpToolUtils.getCurrentActingIdentity();
    return identity == null ? null : identity.spaceScope();
  }

  /**
   * Checks a note a call limited to a space names besides its object belongs
   * to that space, by the rule of {@link NoteSpaceScopeResolver}. A call that
   * isn't limited is not checked; one whose identity can't be read is
   * refused. The MCP server refuses such a call before the tool runs, so that
   * branch is defence in depth: it keeps the tool fail-closed should it be
   * reached another way.
   *
   * @param note the note
   * @param noteId its id, for the message
   * @throws IllegalAccessException when the call is limited to a space the
   *           note isn't in, or its identity can't be read
   */
  private void checkInScopeSpace(Page note, long noteId) throws IllegalAccessException {
    Long spaceId;
    try {
      spaceId = getScopeSpaceId();
    } catch (IllegalStateException e) {
      throw new IllegalAccessException(SCOPE_UNREADABLE);
    }
    if (spaceId != null && !spaceId.equals(NoteSpaceScopeResolver.spaceOfNote(note, spaceService))) {
      throw new IllegalAccessException(TARGET_OUTSIDE_SCOPE.formatted(noteId));
    }
  }

  /**
   * Reads a space's notes as the current user, from the notebook itself, not
   * from the search index. Without {@code since}, the whole tree: the home
   * note and every nested note, each with its created and updated dates. With
   * {@code since}, a flat list of the notes created or updated on or after it,
   * the most recently updated first, at most {@code limit}, read in batches
   * of at least 50 with each candidate's parents walked to keep only the home
   * note's tree: a space can hold thousands of notes, which the whole tree
   * would return at once. Drafts and deleted notes are never listed. The current
   * user must be able to view the space.
   *
   * @param spaceId the id of the space whose notes to read
   * @param since the start of a period, a date {@code YYYY-MM-DD} or an
   *          ISO-8601 date-time, read in the current user's time zone when it
   *          carries none; null or blank for the whole tree
   * @param limit with {@code since}, the most notes, {@value #DEFAULT_SINCE_LIMIT}
   *          when null or 0, clamped to 1 and {@value #MAX_SINCE_LIMIT}
   * @return the {@link NoteRootTreeModel} tree without {@code since}, the
   *         {@link NoteRecentCollectionModel} list with it
   * @throws ObjectNotFoundException when the space has no notes
   * @throws IllegalAccessException when the space doesn't exist or the current
   *           user can't access it, in the same words for both
   * @throws IllegalArgumentException when {@code since} is not a date
   */
  public Object getSpaceNoteTree(long spaceId,
                                 String since,
                                 Integer limit) throws ObjectNotFoundException, IllegalAccessException {
    Page rootNote = getSpaceParentPage(spaceId);
    if (StringUtils.isBlank(since)) {
      return toNoteRootTreeModel(rootNote, spaceId);
    }
    Date sinceDate = parseSince(since, userZone());
    int usedLimit = Math.clamp(getInteger(limit, DEFAULT_SINCE_LIMIT), 1, MAX_SINCE_LIMIT);
    // one more note than the limit is read, to tell whether others follow
    List<Page> notes = noteService.getRecentNotesOfWiki(rootNote.getWikiType(),
                                                       rootNote.getWikiOwner(),
                                                       Long.parseLong(rootNote.getId()),
                                                       sinceDate,
                                                       usedLimit + 1);
    NoteLinks links = new NoteLinks();
    List<NoteRecentModel> models = notes.stream()
                                        .limit(usedLimit)
                                        .map(note -> toNoteRecentModel(note, links))
                                        .toList();
    return new NoteRecentCollectionModel(spaceId, models, usedLimit, notes.size() > usedLimit);
  }

  /**
   * Reads the start of a period a tool is given.
   *
   * @param since a date {@code YYYY-MM-DD}, read as the start of that day in
   *          the zone, or an ISO-8601 date-time: one with an offset or
   *          {@code Z} is read strictly as such, one without is read in the zone
   * @param zone the time zone of the current user
   * @return the instant it designates
   * @throws IllegalArgumentException when it is neither
   */
  static Date parseSince(String since, ZoneId zone) {
    String value = since.trim();
    try {
      if (DATE_ONLY.matcher(value).matches()) {
        return Date.from(LocalDate.parse(value).atStartOfDay(zone).toInstant());
      } else if (WITH_OFFSET.matcher(value).matches()) {
        return Date.from(OffsetDateTime.parse(value).toInstant());
      } else {
        return Date.from(LocalDateTime.parse(value).atZone(zone).toInstant());
      }
    } catch (DateTimeParseException | IllegalArgumentException e) {
      throw new IllegalArgumentException("'since' must be a date YYYY-MM-DD or an ISO-8601 date-time, got '%s'".formatted(since), e);
    }
  }

  /**
   * @return the current user's time zone, the server's when their profile
   *         carries none
   */
  private static ZoneId userZone() {
    TimeZone timeZone = McpToolUtils.getUserTimeZone();
    return timeZone == null ? ZoneId.systemDefault() : timeZone.toZoneId();
  }

  /**
   * Maps a note to a flat item of the list {@code since} asks for.
   *
   * @param note the note
   * @param links the builder of the note's link
   * @return the item, with its parent's id when it has one
   */
  private NoteRecentModel toNoteRecentModel(Page note, NoteLinks links) {
    return new NoteRecentModel(Long.parseLong(note.getId()),
                               note.getTitle(),
                               links.getUrl(note),
                               formatDate(note.getCreatedDate()),
                               formatDate(note.getUpdatedDate()),
                               StringUtils.isBlank(note.getParentPageId()) ? null : Long.valueOf(note.getParentPageId()));
  }

  /**
   * Reads a note as the current user: its current content, or one version of
   * its history, whole or part by part. Without offset nor max_chars the whole
   * HTML content is returned. With either, at most max_chars characters of the
   * HTML content are returned from offset, cut where no tag, character
   * reference or surrogate pair is split, with the content's total length and
   * where the next part starts. A part of the current note also carries the
   * number of the published version it was cut from, when that version is the
   * one read: passed back as versionNumber, it pins the next parts to that
   * version even if the note is edited between two calls.
   * <p>
   * A version read returns the version's title, content, update date and last
   * updater, with the current note's summary, url, breadcrumb and can_edit. The version is
   * found in the history of {@code getVersionsHistoryOfNoteByLang}, which, on a
   * note's default language with no history yet, records the current note as
   * its first version.
   *
   * @param noteId the note id
   * @param language the translation to read, null or blank for the default
   * @param offset the first character of the HTML content to read, from 0, as
   *          next_offset gives it; null to read from the start
   * @param maxChars the most characters of the part, {@value #DEFAULT_PART_CHARS}
   *          when null, clamped to 1 and {@value #MAX_PART_CHARS}; null with a
   *          null offset to read the whole content
   * @param versionNumber the number of the version to read, from
   *          get_note_versions; null for the current note
   * @return the note, or the part of it read
   * @throws IllegalAccessException when the user can't view the note
   * @throws ObjectNotFoundException when the note, or the version, doesn't
   *           exist
   */
  public NoteModel getNote(long noteId,
                           String language,
                           Long offset,
                           Integer maxChars,
                           Long versionNumber) throws IllegalAccessException, ObjectNotFoundException {
    String lang = resolveLanguage(noteId, language);
    Page note = getNoteById(noteId, lang);
    if (versionNumber != null) {
      PageHistory version = getVersion(note, lang, noteId, versionNumber);
      note.setTitle(version.getTitle());
      note.setContent(version.getContent());
      note.setUpdatedDate(version.getUpdatedDate() != null ? version.getUpdatedDate() : version.getCreatedDate());
      note.setLastUpdater(version.getAuthor());
    }
    if (offset == null && maxChars == null) {
      return toNoteModel(note, versionNumber);
    }
    Long readVersionNumber = versionNumber != null ? versionNumber : publishedVersionNumber(note, lang);
    return toNotePart(toNoteModel(note, readVersionNumber), offset, maxChars);
  }

  /**
   * Finds the number of the published version a current-note read returned:
   * the note's latest version in that language, when it is the one the read
   * overlaid on the note. A note read with a language it has no version in
   * holds the default content, and a version published between the read and
   * this lookup is another one: neither has a number to give.
   *
   * @param note the note as read, with its latest version id
   * @param lang the normalized language read, null for the default
   * @return the version's number, null when none matches the read
   */
  private Long publishedVersionNumber(Page note, String lang) {
    PageVersion published = noteService.getPublishedVersionByPageIdAndLang(Long.valueOf(note.getId()), lang);
    if (published == null || published.getId() == null || !published.getId().equals(note.getLatestVersionId())
        || !StringUtils.isNumeric(published.getName())) {
      return null;
    }
    return Long.valueOf(published.getName());
  }

  /**
   * Reads a note's current content, whole, as the current user.
   *
   * @param noteId the note id
   * @param lang the translation to read, as {@link #resolveLanguage(long, String)}
   *          resolved it, null for the default
   * @return the note
   * @throws IllegalAccessException when the user can't view the note
   * @throws ObjectNotFoundException when the note doesn't exist
   */
  private NoteModel readNote(long noteId, String lang) throws IllegalAccessException, ObjectNotFoundException {
    return toNoteModel(getNoteById(noteId, lang));
  }

  /**
   * Lists the language codes a note has translations for (e.g. ["en", "fr"]).
   * The default (untranslated) content is what get_note returns without a
   * language; an empty list means the note has only its default content. Read as
   * the current user, so the note's ACL is enforced. Read-only.
   */
  public List<String> getNoteTranslations(long noteId) throws IllegalAccessException, ObjectNotFoundException {
    getNoteById(noteId); // ACL check: throws if the current user can't view the note
    return availableTranslationLanguages(noteId);
  }

  /**
   * Removes ONE language's translation of a note, leaving the note's original
   * content and its other translations intact. Only a user who can edit the
   * note may remove a translation. To delete the whole note (its original
   * content and every translation) use delete_note instead.
   *
   * @param noteId the note id
   * @param language the language of the translation to remove
   * @return the note's default version, read back as the current user
   * @throws IllegalAccessException when the user can't edit the note
   * @throws ObjectNotFoundException when the note, or that translation,
   *           doesn't exist
   */
  public NoteModel removeNoteTranslation(long noteId, String language) throws IllegalAccessException, ObjectNotFoundException {
    if (StringUtils.isBlank(language)) {
      throw new IllegalArgumentException(("No translation language was provided for the note with id %s. Pass the language code "
          + "of the translation to remove (e.g. 'fr'); use get_note_translations to list the note's existing translations. To "
          + "delete the whole note (its original content and all translations) use delete_note instead.").formatted(noteId));
    }
    Page note = getNoteById(noteId);
    String username = getCurrentUserName();
    if (!noteService.canEditNote(note, username)) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    String lang = StringUtils.trim(language);
    // the default content is stored without a language and never listed as a
    // translation, so the default's own code falls through to the check below
    List<String> translations = availableTranslationLanguages(noteId);
    // the code is deleted as stored, exact match first: with both "fr" and "FR"
    // stored, "fr" deletes "fr"
    String storedLang = matchStoredLanguage(lang, translations);
    if (!translations.contains(storedLang)) {
      throw new ObjectNotFoundException(("Note with id %s has no translation for language '%s'. Existing translations: %s. "
          + "Use get_note_translations to list the note's available languages.").formatted(noteId, lang, translations));
    }
    try {
      noteService.deleteVersionsByNoteIdAndLang(Long.valueOf(noteId), storedLang);
    } catch (Exception e) {
      throw new IllegalStateException("Could not remove the note translation: " + e.getMessage());
    }
    return readNote(noteId, null);
  }

  /**
   * Lists the codes a note's translations are stored under, as a distinct list
   * in no order, without the default (stored with no language).
   *
   * @param noteId the note id
   * @return the stored translation codes
   */
  private List<String> availableTranslationLanguages(long noteId) {
    try {
      return noteService.getPageAvailableTranslationLanguages(noteId, false);
    } catch (Exception e) {
      throw new IllegalStateException("Could not read the note's translations: " + e.getMessage());
    }
  }

  /**
   * Creates a note at the root of a space's notebook, as the current user. The
   * space's notebook is created on first use. The Notes service enforces the
   * space ACL (the user must be allowed to redact or publish in the space).
   *
   * @param spaceId id of the space whose notebook receives the note
   * @param title title of the note
   * @param summary optional plain-text summary shown on note cards
   * @param htmlContent body of the note, HTML or markdown
   * @return the created note, read back as the current user
   * @throws IllegalAccessException when the space doesn't exist, or the user
   *           can't access it or add notes to it
   * @throws ObjectNotFoundException when the space's notebook has no home note
   */
  public NoteModel createSpaceNote(Long spaceId,
                                   String title,
                                   String summary,
                                   String htmlContent) throws IllegalAccessException, ObjectNotFoundException {
    if (spaceId == null) {
      throw new IllegalArgumentException("Either choose a target space identified by its id or a parent note to add a child note into.");
    }
    Page parentPage = getSpaceParentPage(spaceId);
    return createNote(parentPage, title, summary, markdownToHtml(linksToMentions(htmlContent)));
  }

  /**
   * Creates a note in the calling user's own (personal) notebook, at its root.
   * The notebook is resolved from the authenticated user only, never from the
   * tool arguments, so a caller can't target someone else's notebook; it is
   * created on first use, as the Notes REST layer does. The Notes service then
   * re-checks that the user manages that notebook (a personal notebook is only
   * managed by its owner).
   *
   * @param title title of the note
   * @param summary optional plain-text summary shown on note cards
   * @param htmlContent body of the note, HTML or markdown
   * @return the created note, read back as the current user
   * @throws IllegalAccessException when there is no authenticated user, or the
   *           user isn't allowed to add notes to that notebook
   * @throws ObjectNotFoundException when the notebook has no home note
   */
  public NoteModel createPersonalNote(String title,
                                      String summary,
                                      String htmlContent) throws IllegalAccessException, ObjectNotFoundException {
    if (StringUtils.isBlank(title)) {
      throw new IllegalArgumentException("A title is required to create a personal note. Ask the user for one rather than inventing it.");
    }
    Page parentPage = getPersonalParentPage();
    return createNote(parentPage, title, summary, markdownToHtml(linksToMentions(htmlContent)));
  }

  /**
   * Creates a note as a child of an existing note, in the same notebook (space
   * or personal) as its parent, as the current user.
   *
   * @param parentNoteId id of the note under which the new note is created
   * @param title title of the note
   * @param summary optional plain-text summary shown on note cards
   * @param htmlContent body of the note, HTML or markdown
   * @return the created note, read back as the current user
   * @throws IllegalAccessException when the user can't view the parent note or
   *           add notes to its notebook
   * @throws ObjectNotFoundException when the parent note doesn't exist
   */
  public NoteModel createChildNote(Long parentNoteId,
                                   String title,
                                   String summary,
                                   String htmlContent) throws IllegalAccessException, ObjectNotFoundException {
    if (parentNoteId == null) {
      throw new IllegalArgumentException("Either choose a target space identified by its id or a parent note to add a child note into.");
    }
    Page parentPage = getNoteById(parentNoteId);
    return createNote(parentPage, title, summary, markdownToHtml(linksToMentions(htmlContent)));
  }

  /**
   * Updates a note's title and content, or one translation's, as the current
   * user, and publishes the result as a new version.
   *
   * @param noteId the note id
   * @param title the new title, blank to keep it
   * @param htmlContent the new content, HTML or markdown, blank to keep it
   * @param language the translation to write, null or blank for the default
   * @return the version just written, read back as the current user
   * @throws IllegalAccessException when the user can't edit the note
   * @throws ObjectNotFoundException when the note doesn't exist
   */
  @SneakyThrows
  public NoteModel updateNote(long noteId,
                              String title,
                              String htmlContent,
                              String language) throws IllegalAccessException, ObjectNotFoundException {
    Page note = getNoteById(noteId);
    Identity currentUserAclIdentity = getCurrentUserAclIdentity();
    if (!noteService.canEditNote(note, currentUserAclIdentity.getUserId())) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    String lang = resolveLanguage(noteId, language);
    writeNote(note,
              title,
              StringUtils.isBlank(htmlContent) ? null : markdownToHtml(linksToMentions(htmlContent)),
              lang,
              currentUserAclIdentity);
    return readNote(noteId, lang); // the version just written, not the default
  }

  /**
   * Writes, as the current user, the changes the user accepted among the ones
   * proposed in a note, or in one of its translations. Which ones are accepted
   * comes from the server, beside the call: with no choice, nothing is written.
   *
   * @param noteId the note id
   * @param changes the changes proposed, {@value #MAX_NOTE_CHANGES} at most
   * @param language the translation to change, null or blank for the default
   * @return what became of each change
   * @throws IllegalAccessException when the user can't edit the note
   * @throws ObjectNotFoundException when the note, or the translation, doesn't
   *           exist
   */
  public NoteChangesResultModel suggestNoteChanges(long noteId,
                                                   List<NoteChangeModel> changes,
                                                   String language) throws IllegalAccessException, ObjectNotFoundException {
    AcceptedItems acceptedItems = McpToolUtils.getCurrentAcceptedItems();
    return writeNoteChanges(noteId,
                            changes,
                            language,
                            acceptedItems == null ? Set.of() : Set.copyOf(acceptedItems.toNumbers(CollectionUtils.size(changes))));
  }

  /**
   * Writes the accepted ones of the changes proposed in a note, or in one of
   * its translations, as the current user: all together, in one new version. A
   * change that can't be made surely is left out and told; when none can, no
   * version is written.
   *
   * @param noteId the note id
   * @param changes the changes proposed, {@value #MAX_NOTE_CHANGES} at most
   * @param language the translation to change, null or blank for the default
   * @param accepted the numbers of the accepted changes, from 1
   * @return what became of each change
   * @throws IllegalAccessException when the user can't edit the note
   * @throws ObjectNotFoundException when the note, or the translation, doesn't
   *           exist
   */
  @SneakyThrows
  NoteChangesResultModel writeNoteChanges(long noteId,
                                          List<NoteChangeModel> changes,
                                          String language,
                                          Set<Integer> accepted) throws IllegalAccessException, ObjectNotFoundException {
    checkNoteChanges(changes);
    if (CollectionUtils.isEmpty(accepted)
               || accepted.stream().anyMatch(number -> number == null || number < 1 || number > changes.size())) {
      // never read as « all »: a choice that got lost writes nothing
      throw new IllegalArgumentException(NOTE_CHANGES_NOT_CHOSEN);
    }
    Page note = getNoteById(noteId);
    Identity currentUserAclIdentity = getCurrentUserAclIdentity();
    if (!noteService.canEditNote(note, currentUserAclIdentity.getUserId())) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    String lang = resolveLanguage(noteId, language);
    Page version = lang == null ? note : noteService.getNoteByIdAndLang(noteId, currentUserAclIdentity, null, lang);
    if (version == null || lang != null && !StringUtils.equalsIgnoreCase(version.getLang(), lang)) {
      throw new ObjectNotFoundException(NOTE_CHANGES_NO_TRANSLATION.formatted(lang));
    }
    String title = version.getTitle();
    List<Integer> numbers = accepted.stream().sorted().toList();
    NotePassageChanges result = applyNoteChanges(version.getContent(),
                                                 numbers.stream().map(number -> changes.get(number - 1)).toList());
    List<NoteChangeNotMadeModel> notMade = result.refusals()
                                                 .entrySet()
                                                 .stream()
                                                 .map(refusal -> new NoteChangeNotMadeModel(numbers.get(refusal.getKey()),
                                                                                            result.getReason(refusal.getKey())))
                                                 .toList();
    if (notMade.size() == numbers.size()) {
      throw new ToolRefusalException(NOTE_CHANGES_NONE_MADE.formatted(notMade.stream()
                                                                            .map(change -> change.number() + ": " + change.reason())
                                                                            .collect(Collectors.joining(" "))));
    }
    try {
      writeNote(note, null, result.content(), lang, currentUserAclIdentity);
    } catch (Exception e) { // checked ones too: the text may be stored
      throw new IllegalStateException(NOTE_CHANGES_NOT_SAVED.formatted(noteId), e);
    }
    return new NoteChangesResultModel(numbers.size() - notMade.size(), changes.size() - numbers.size(), notMade, noteId, title);
  }

  /**
   * Checks that a call proposes changes, and not too many.
   *
   * @param changes the changes proposed, may be null
   * @throws IllegalArgumentException with what the model reads, when not
   */
  static void checkNoteChanges(List<NoteChangeModel> changes) {
    if (CollectionUtils.isEmpty(changes) || changes.size() > MAX_NOTE_CHANGES || changes.stream().anyMatch(Objects::isNull)) {
      throw new IllegalArgumentException(NOTE_CHANGES_COUNT);
    }
  }

  /**
   * Makes the changes a model proposed in a note's content, without saving it.
   *
   * @param content the content as stored
   * @param changes the changes, as the model wrote them
   * @return the new content, and why each other change is not made
   * @throws Exception when a text can't be sanitized
   */
  static NotePassageChanges applyNoteChanges(String content, List<NoteChangeModel> changes) throws Exception { // NOSONAR what the sanitizer declares
    return NotePassageEditor.apply(content, toPassageChanges(changes));
  }

  /**
   * @param changes the changes as the model wrote them
   * @return them in the form a note stores
   * @throws Exception when one can't be sanitized
   */
  static List<NotePassageChange> toPassageChanges(List<NoteChangeModel> changes) throws Exception { // NOSONAR what the sanitizer declares
    List<NotePassageChange> passageChanges = new ArrayList<>();
    for (NoteChangeModel change : changes) {
      passageChanges.add(new NotePassageChange(toStoredText(change.passage(), false),
                                               toStoredText(change.newText(), !hasInlineMarkdown(change.passage())),
                                               Boolean.TRUE.equals(change.newParagraph()),
                                               toStoredText(change.heading(), false)));
    }
    return passageChanges;
  }

  /**
   * Tells whether a passage holds what Markdown reads as formatting: the note
   * then shows those marks, and the new text keeps its own as typed.
   *
   * @param passage the passage as the model quoted it, may be null
   * @return true when it holds a star, a code mark or a Markdown link
   */
  private static boolean hasInlineMarkdown(String passage) {
    return passage != null && INLINE_MARKDOWN.matcher(passage).find();
  }

  /**
   * Turns a passage, or a new text, a model wrote into the form a note stores:
   * its HTML sanitized, its mentions written {@code @username} or
   * {@code @role:spaceIdentityId}.
   *
   * @param text the text as the model wrote it
   * @param markdown whether its bold, italic, code and links may be written in
   *          Markdown
   * @return the same text, to be looked for or written in a note
   * @throws Exception when it can't be sanitized
   */
  private static String toStoredText(String text, boolean markdown) throws Exception { // NOSONAR what the sanitizer declares
    if (StringUtils.isBlank(text)) {
      return "";
    }
    String html = linksToMentions(text);
    return HTMLSanitizer.sanitize(markdown ? McpToolUtils.inlineMarkdownToHtml(html) : html).replace("&#64;", "@");
  }

  /**
   * Writes a note's title and content, or one translation's, as a new version,
   * and drops the draft it had in that language.
   *
   * @param note the note, as just read in its default language
   * @param title the new title, blank to keep it
   * @param content the new content as stored, null to keep it
   * @param lang the translation to write, null for the default
   * @param currentUserAclIdentity the user who writes it
   * @throws Exception when it can't be saved
   */
  private void writeNote(Page note, // NOSONAR what the note service declares
                         String title,
                         String content,
                         String lang,
                         Identity currentUserAclIdentity) throws Exception {
    long noteId = Long.parseLong(note.getId());
    if (lang == null) {
      if (StringUtils.isNotBlank(title)) {
        note.setTitle(title);
      }
      if (content != null) {
        note.setContent(content);
      }
      note = noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE, currentUserAclIdentity);
    } else {
      // persist the DEFAULT page first with its own title/content unchanged, as
      // NotesRestService#updateNoteById does, then build the version below
      note = noteService.updateNote(note, PageUpdateType.EDIT_PAGE_CONTENT_AND_TITLE, currentUserAclIdentity);
      // on THAT language's own state: title, content, cover and summary are all
      // per-language, so starting from the default would revert what a previous
      // call translated. A brand-new translation inherits the default's.
      Page langNote = noteService.getNoteByIdAndLang(Long.valueOf(noteId), currentUserAclIdentity, null, lang);
      if (langNote != null && StringUtils.equalsIgnoreCase(langNote.getLang(), lang)) {
        note.setTitle(langNote.getTitle());
        note.setContent(langNote.getContent());
        if (langNote.getProperties() != null) {
          note.setProperties(langNote.getProperties());
        }
      } else {
        Page defaultNote = noteService.getNoteByIdAndLang(Long.valueOf(noteId), currentUserAclIdentity, null, null);
        if (defaultNote != null && defaultNote.getProperties() != null) {
          note.setProperties(defaultNote.getProperties());
        }
      }
      note.setLang(lang);
      if (StringUtils.isNotBlank(title)) {
        note.setTitle(title);
      }
      if (content != null) {
        note.setContent(content);
      }
    }
    noteService.createVersionOfNote(note, currentUserAclIdentity.getUserId(), true);
    WikiPageParams noteParams = new WikiPageParams(note.getWikiType(), note.getWikiOwner(), note.getName());
    noteService.removeDraftOfNote(noteParams, lang);
  }

  @SneakyThrows
  public ActivityModel publishNote(long noteId) throws IllegalAccessException, ObjectNotFoundException {
    Page note = getNoteById(noteId);
    Identity currentUserAclIdentity = getCurrentUserAclIdentity();
    if (!noteService.canEditNote(note, currentUserAclIdentity.getUserId())) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    String activityId = publishNoteUsingPlugins(note, currentUserAclIdentity);
    if (activityId == null) {
      note.setToBePublished(true);
      noteService.updateNote(note, PageUpdateType.PUBLISH, currentUserAclIdentity);
      activityId = getNoteById(noteId).getActivityId();
    }
    return toActivityModel(activityId);
  }

  /**
   * Deletes a note the current user may edit, with every note below it,
   * through the deletion the Notes app runs: each deleted page reaches the
   * page listeners (the search index, the add-ons that keep data on a note)
   * and the note's deletion is broadcast. A notebook's Home is never
   * deleted.
   *
   * @param noteId the id of the note to delete
   * @throws IllegalAccessException when the current user may not edit the
   *           note
   * @throws ObjectNotFoundException when no note has this id
   * @throws IllegalArgumentException when the note is a notebook's Home
   */
  @SneakyThrows
  public void deleteNote(long noteId) throws IllegalAccessException, ObjectNotFoundException {
    Page note = getNoteById(noteId);
    Identity currentUserAclIdentity = getCurrentUserAclIdentity();
    if (!noteService.canEditNote(note, currentUserAclIdentity.getUserId())) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    if (!noteService.deleteNote(note.getWikiType(), note.getWikiOwner(), note.getName(), currentUserAclIdentity)) {
      throw new IllegalArgumentException(HOME_NOTE_DELETE_DENIED);
    }
  }

  /**
   * Moves a note under another note, both editable by the current user. In a
   * call limited to a space, the new parent must belong to that space: the
   * space scope checks the moved note only, and the new parent would
   * otherwise carry the note to another space's notebook or a personal one.
   * The note service refuses a new parent the user can't edit, and one that
   * is the note itself or one of its sub-notes.
   *
   * @param noteId the note to move
   * @param targetParentNoteId the note that becomes its parent
   * @throws IllegalAccessException when the current user can't edit either
   *           note, or, in a call limited to a space, the new parent belongs
   *           to another space or none, or the call's identity can't be read
   * @throws ObjectNotFoundException when either note doesn't exist
   * @throws IllegalArgumentException when the new parent is the note itself
   *           or one of its sub-notes
   */
  public void moveNote(long noteId,
                       long targetParentNoteId) throws IllegalAccessException, ObjectNotFoundException {
    Identity currentUserAclIdentity = getCurrentUserAclIdentity();
    Page note = getNoteById(noteId);
    if (!noteService.canEditNote(note, currentUserAclIdentity.getUserId())) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    // the destination notebook is checked by the move itself
    Page targetNote = getNoteById(targetParentNoteId);
    checkInScopeSpace(targetNote, targetParentNoteId);
    WikiPageParams currentLocationParams = new WikiPageParams(note.getWikiType(), note.getWikiOwner(), note.getName());
    WikiPageParams newLocationParams = new WikiPageParams(targetNote.getWikiType(),
                                                          targetNote.getWikiOwner(),
                                                          targetNote.getName());
    noteService.moveNote(currentLocationParams, newLocationParams, currentUserAclIdentity);
  }

  /**
   * Full-text search over the notes the current user can read. A blank query
   * lists the most recently updated notes first; a non-blank query is passed
   * as typed and keeps the relevance order. Each hit is compact, without the
   * note's content: get_note reads it. One more hit than the limit is asked
   * for, to tell whether another page follows. Paging stops at the first
   * {@value #MAX_SEARCH_WINDOW} hits, the most the search engine pages
   * through: the offset is clamped so that the page ends within them, and no
   * next page is offered past them.
   *
   * @param query the words to search for, blank to list the latest notes
   * @param spaceId the space whose notebook to search, null to search
   *          everywhere
   * @param offset the hits to skip, 0 when null, clamped to 0 and
   *          {@value #MAX_SEARCH_WINDOW} minus the limit and one
   * @param limit the most hits, {@value McpToolPlugin#DEFAULT_LIMIT} when null
   *          or 0, clamped to 1 and {@value #MAX_LIMIT}
   * @param isFavorites true to search the current user's favorite notes only
   * @return the page of hits, with whether more follow and where; a first
   *         page of words on which the search engine found no hit carries a
   *         hint to say so in the scope searched, rather than search again
   *         (EXO-97909); a space_id naming no space the user is a member of
   *         searches nothing and says so (EXO-98020), its searched field
   *         false
   */
  @SneakyThrows
  public NoteSearchCollectionModel searchNotes(String query,
                                               Long spaceId,
                                               Integer offset,
                                               Integer limit,
                                               Boolean isFavorites) {
    Identity currentIdentity = ConversationState.getCurrent().getIdentity();
    // The query is passed as typed: the connector makes each word a wildcard term,
    // which Elasticsearch normalises to lower case at query time.
    WikiSearchData data = new WikiSearchData(query, currentIdentity.getUserId());
    if (StringUtils.isBlank(query)) {
      // No term means no relevance: list the most recently updated notes first.
      data.setSortField(SORT_BY_DATE);
      data.setSortDirection(SORT_DESC);
    }
    int usedLimit = clampLimit(limit);
    // one more hit than the limit is asked for, so the last offset leaves room for it
    int maxOffset = MAX_SEARCH_WINDOW - usedLimit - 1;
    int usedOffset = Math.clamp(getInteger(offset, DEFAULT_OFFSET), 0, maxOffset);
    data.setOffset(usedOffset);
    data.setLimit(usedLimit + 1);
    data.setNotesTreeFilter(false);
    data.setFavorites(isFavorites != null && isFavorites.booleanValue());
    if (spaceId != null && spaceId > 0) {
      if (!isSearchableSpace(spaceId, currentIdentity.getUserId())) {
        return new NoteSearchCollectionModel(List.of(), usedLimit, false, null, NOT_A_SEARCHABLE_SPACE_HINT, false);
      }
      data.setSpaceIds(List.of(String.valueOf(spaceId)));
    }
    List<SearchResult> results = noteService.search(data).getAll();
    int nextOffset = usedOffset + usedLimit;
    boolean hasMore = results.size() > usedLimit && nextOffset <= maxOffset;
    NoteLinks links = new NoteLinks();
    Map<String, NoteSpaceModel> spaces = new HashMap<>();
    List<NoteSearchHitModel> notes = results.stream()
                                            .limit(usedLimit)
                                            .map(SearchResult::getId)
                                            .map(this::getSearchHitNote)
                                            .filter(Objects::nonNull)
                                            .map(note -> toNoteSearchHitModel(note, links, spaces))
                                            .toList();
    return new NoteSearchCollectionModel(notes,
                                         usedLimit,
                                         hasMore,
                                         hasMore ? nextOffset : null,
                                         notFoundHint(query, usedOffset, results.isEmpty(), data),
                                         null);
  }

  /**
   * Says what to do after a search by words on which the search engine found
   * no hit on its first page, so that the assistant says so instead of
   * searching again (EXO-97909): three words or more may be searched once
   * more with fewer words, one or two words once more with a corrected
   * spelling or a shorter form, both in English for words that are not, and
   * within the space or the favorites the search was restricted to; the notes
   * another search of the turn found are read first when their title may be
   * about the subject (EXO-98001). The hint is decided on the engine's hits,
   * before the ones the user cannot read are dropped: a page emptied by that
   * filter says nothing about the words.
   *
   * @param query the words searched for
   * @param offset the hits skipped
   * @param noHit whether the search engine returned no hit
   * @param data the search, holding its space and favorites restriction
   * @return {@link #NO_NOTE_HOLDS_ALL_WORDS_HINT} or
   *         {@link #NO_NOTE_HOLDS_THESE_WORDS_HINT} in the scope searched, with
   *         {@link #KEEP_SCOPE_HINT} for any restriction, for a first page of
   *         words with no hit; null for a blank query, a later page, or a page
   *         with a hit
   */
  private static String notFoundHint(String query, int offset, boolean noHit, WikiSearchData data) {
    if (StringUtils.isBlank(query) || offset > 0 || !noHit) {
      return null;
    }
    boolean inSpace = CollectionUtils.isNotEmpty(data.getSpaceIds());
    boolean inFavorites = data.isFavorites();
    String scope = searchScope(inSpace, inFavorites);
    String hint = String.format(StringUtils.split(query.strip()).length > FEW_WORDS ? NO_NOTE_HOLDS_ALL_WORDS_HINT
                                                                                    : NO_NOTE_HOLDS_THESE_WORDS_HINT,
                                scope);
    if (!inSpace && !inFavorites) {
      return hint;
    }
    String restriction = "is_favorites";
    if (inSpace) {
      restriction = inFavorites ? "space_id or is_favorites" : "space_id";
    }
    return hint + String.format(KEEP_SCOPE_HINT, restriction);
  }

  /**
   * Tells whether a space's notes are among those a search covers: the search
   * engine looks only in the spaces the user is a member of
   * ({@code WikiElasticSearchServiceConnector#getUserSpaceIds}), and drops any
   * other space it is restricted to, so such a space is searched for nothing.
   *
   * @param spaceId the id of the space the search is restricted to
   * @param username the user searching
   * @return whether the space exists and the user is a member of it
   */
  private boolean isSearchableSpace(long spaceId, String username) {
    Space space = spaceService.getSpaceById(spaceId);
    return space != null && spaceService.isMember(space, username);
  }

  /**
   * Names where a search looked, for its not-found hint.
   *
   * @param inSpace whether the search was restricted to a space
   * @param inFavorites whether the search was restricted to the favorites
   * @return {@link #SPACE_SCOPE}, {@link #FAVORITES_SCOPE},
   *         {@link #SPACE_FAVORITES_SCOPE}, or empty for an unrestricted search
   */
  private static String searchScope(boolean inSpace, boolean inFavorites) {
    if (inSpace && inFavorites) {
      return SPACE_FAVORITES_SCOPE;
    }
    if (inSpace) {
      return SPACE_SCOPE;
    }
    return inFavorites ? FAVORITES_SCOPE : "";
  }

  /**
   * Lists a page of the version history of a note, newest first: each
   * version's number, id, title, date and author, without its content, which
   * get_note reads with the version's number. The history is sorted by version
   * number here, since the service returns it in no stated order, so the pages
   * neither skip nor repeat a version. Read as the current user, so the note's
   * ACL is enforced. Read-only.
   *
   * @param noteId the note id
   * @param language the translation whose history to list, null or blank for
   *          the default
   * @param offset the versions to skip, 0 when null
   * @param limit the most versions, {@value McpToolPlugin#DEFAULT_LIMIT} when
   *          null or 0, clamped to 1 and {@value #MAX_LIMIT}
   * @return the page of versions, with whether more follow and where
   * @throws IllegalAccessException when the user can't view the note
   * @throws ObjectNotFoundException when the note doesn't exist
   */
  public NoteVersionCollectionModel getNoteVersions(long noteId,
                                                    String language,
                                                    Integer offset,
                                                    Integer limit) throws IllegalAccessException, ObjectNotFoundException {
    String lang = resolveLanguage(noteId, language);
    Page note = getNoteById(noteId, lang);
    List<PageHistory> history = newestFirst(versionsHistory(note, lang));
    int size = history.size();
    int usedOffset = Math.clamp(getInteger(offset, DEFAULT_OFFSET), 0, size);
    int usedLimit = clampLimit(limit);
    int end = Math.min(size, usedOffset + usedLimit);
    boolean hasMore = end < size;
    List<NoteVersionModel> versions = history.subList(usedOffset, end)
                                             .stream()
                                             .map(this::toNoteVersionModel)
                                             .toList();
    return new NoteVersionCollectionModel(versions, usedLimit, hasMore, hasMore ? end : null);
  }

  /**
   * Sorts a version history by version number, highest first, a version
   * without a number last.
   *
   * @param history the history, in any order, or null
   * @return a sorted copy, empty when the history is null
   */
  private static List<PageHistory> newestFirst(List<PageHistory> history) {
    return history == null ? List.of() :
                           history.stream()
                                  .sorted(Comparator.comparing(PageHistory::getVersionNumber,
                                                               Comparator.nullsLast(Comparator.reverseOrder())))
                                  .toList();
  }

  /**
   * Restores a note to a previous version identified by its version_number (from
   * get_note_versions), creating a new current version from it. Only a user who
   * can edit the note may restore it.
   */
  public NoteModel restoreNoteVersion(long noteId,
                                      long versionNumber,
                                      String language) throws IllegalAccessException, ObjectNotFoundException {
    String lang = resolveLanguage(noteId, language);
    Page note = getNoteById(noteId, lang);
    if (!noteService.canEditNote(note, getCurrentUserName())) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    PageHistory target = getVersion(note, lang, noteId, versionNumber);
    // the version the restore publishes is built from this object, as in NotePage.vue#restoreVersion
    note.setTitle(target.getTitle());
    note.setContent(target.getContent());
    try {
      noteService.restoreVersionOfNote(String.valueOf(target.getVersionNumber()), note, getCurrentUserName());
    } catch (Exception e) {
      throw new IllegalStateException("Could not restore the note version: " + e.getMessage());
    }
    return readNote(noteId, lang);
  }

  /**
   * Finds a version of a note's history by its number.
   *
   * @param note the note
   * @param lang the normalized language whose history to search, null for the
   *          default
   * @param noteId the note id, for the message
   * @param versionNumber the version number
   * @return the version
   * @throws ObjectNotFoundException when the history has no such version
   */
  private PageHistory getVersion(Page note, String lang, long noteId, long versionNumber) throws ObjectNotFoundException {
    List<PageHistory> history = versionsHistory(note, lang);
    return (history == null ? List.<PageHistory> of() : history).stream()
                                                                .filter(version -> version.getVersionNumber() != null
                                                                    && version.getVersionNumber() == versionNumber)
                                                                .findFirst()
                                                                .orElseThrow(() -> new ObjectNotFoundException(("Note with id %s has no version number %s. "
                                                                    + "Use get_note_versions to list the available versions.").formatted(noteId,
                                                                                                                                         versionNumber)));
  }

  /**
   * Lists a note's version history in a language, as the current user.
   *
   * @param note the note
   * @param lang the language as {@link #resolveLanguage(long, String)}
   *          resolved it, null for the default
   * @return the history, in the service's order
   */
  private List<PageHistory> versionsHistory(Page note, String lang) {
    try {
      return noteService.getVersionsHistoryOfNoteByLang(note, getCurrentUserName(), lang);
    } catch (Exception e) {
      throw new IllegalStateException("Could not read the note version history: " + e.getMessage());
    }
  }

  /**
   * Sets a note's cover ("featured") image from exactly one of a public http(s)
   * URL, base64 bytes, an ACL-checked reference to an existing platform
   * attachment, or one of the user's uploads sent through an upload link.
   * Every source is capped at {@link UploadToolUtils#DEFAULT_MAX_BYTES} and
   * must hold a png, jpeg, gif or webp image. Only a user who can edit the
   * note may set it. The image is wired into the note metadata so it actually
   * renders on the note; it is staged in the platform's upload service for
   * the metadata to read, and released on every path.
   *
   * @param noteId the note
   * @param imageUrl a public http(s) URL serving the image
   * @param imageBase64 the image bytes, base64-encoded
   * @param attachmentObjectType the type of the object holding an attached
   *          image
   * @param attachmentObjectId the id of the object holding an attached image
   * @param altText the image's alternative text
   * @param language the translation to target, blank for the default note
   * @param uploadId the id start_upload returned, once its curl command sent
   *          the image: one of the user's own uploads, consumed once read,
   *          whether the cover is set or not
   * @return the note
   * @throws IllegalAccessException when the user can't edit the note, or read
   *           the attachment
   * @throws ObjectNotFoundException when the note, the attachment or the
   *           upload doesn't exist
   */
  public NoteModel setNoteCover(long noteId,
                                String imageUrl,
                                String imageBase64,
                                String attachmentObjectType,
                                String attachmentObjectId,
                                String altText,
                                String language,
                                String uploadId) throws IllegalAccessException, ObjectNotFoundException {
    String lang = resolveLanguage(noteId, language);
    Page note = getNoteById(noteId, lang);
    String username = getCurrentUserName();
    if (!noteService.canEditNote(note, username)) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    UploadToolUtils.ImageSource imageSource = new UploadToolUtils.ImageSource(imageUrl,
                                                                             imageBase64,
                                                                             attachmentObjectType,
                                                                             attachmentObjectId,
                                                                             uploadId);
    UploadToolUtils.FetchedContent image = UploadToolUtils.resolveImage(attachmentService,
                                                                       fileService,
                                                                       uploadService,
                                                                       getCurrentUserAclIdentity(),
                                                                       imageSource,
                                                                       UploadToolUtils.DEFAULT_MAX_BYTES);
    String imageUploadId = UploadToolUtils.materialize(uploadService, image.bytes(), image.fileName(), image.mimeType());
    try {
      LanguageProperties resolved = resolveProperties(noteId, note, lang);
      NotePageProperties properties = resolved.properties();
      NoteFeaturedImage featuredImage = new NoteFeaturedImage();
      // saveNoteMetadata writes every uploaded cover to a new file
      featuredImage.setUploadId(imageUploadId);
      featuredImage.setMimeType(image.mimeType());
      featuredImage.setFileName(image.fileName());
      featuredImage.setAltText(altText);
      properties.setNoteId(noteId);
      properties.setDraft(false);
      properties.setFeaturedImage(featuredImage);
      noteService.saveNoteMetadata(properties, lang, currentUserIdentityId(username));
      // createVersionOfNote re-saves the note's own properties under its own
      // language, so both must be the ones just written or it reverts them
      note.setProperties(properties);
      note.setLang(lang);
      noteService.createVersionOfNote(note, username, true);
    } catch (Exception e) {
      throw new IllegalStateException("Could not set the note cover image: " + e.getMessage());
    } finally {
      // the cover's file is written from it synchronously, which removes it; a path that doesn't reach it releases it here
      UploadToolUtils.release(uploadService, imageUploadId);
    }
    return readNote(noteId, lang);
  }

  /**
   * Sets (or replaces) a note's summary — the short excerpt shown on note cards.
   * Only a user who can edit the note may set it; the note's cover image is
   * preserved.
   */
  public NoteModel setNoteSummary(long noteId, String summary, String language) throws IllegalAccessException,
                                                                               ObjectNotFoundException {
    String lang = resolveLanguage(noteId, language);
    Page note = getNoteById(noteId, lang);
    String username = getCurrentUserName();
    if (!noteService.canEditNote(note, username)) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    try {
      NotePageProperties properties = resolveProperties(noteId, note, lang).properties();
      properties.setNoteId(noteId);
      properties.setDraft(false);
      properties.setSummary(summary);
      // leave the existing cover untouched (its id stays in the saved metadata)
      properties.setFeaturedImage(null);
      noteService.saveNoteMetadata(properties, lang, currentUserIdentityId(username));
      note.setProperties(properties); // see setNoteCover
      note.setLang(lang);
      noteService.createVersionOfNote(note, username, true);
    } catch (Exception e) {
      throw new IllegalStateException("Could not set the note summary: " + e.getMessage());
    }
    return readNote(noteId, lang);
  }

  /**
   * Removes a note's cover ("featured") image. Only a user who can edit the note
   * may remove it.
   */
  public NoteModel removeNoteCover(long noteId, String language) throws IllegalAccessException, ObjectNotFoundException {
    String lang = resolveLanguage(noteId, language);
    Page note = getNoteById(noteId, lang);
    String username = getCurrentUserName();
    if (!noteService.canEditNote(note, username)) {
      throw new IllegalAccessException(NOTE_EDIT_DENIED.formatted(noteId));
    }
    LanguageProperties resolved = resolveProperties(noteId, note, lang);
    NotePageProperties properties = resolved.properties();
    NoteFeaturedImage existing = properties.getFeaturedImage();
    if (existing == null || existing.getId() == null || existing.getId() <= 0) {
      throw new ObjectNotFoundException("Note with id %s has no cover image to remove.".formatted(noteId));
    }
    // removeNoteFeaturedImage deletes the file unguarded when isDraft=false and
    // cleans only <pageId>-<lang>, so removing a cover this language does not
    // own would take the image off the default note and leave a dangling id.
    if (resolved.coverOwnership() == CoverOwnership.UNDETERMINED) {
      throw new IllegalStateException(("The default version of the note with id %s could not be read, so it is not known "
          + "whether the cover shown in language '%s' is that translation's own or the default note's. Nothing was changed; "
          + "try again.").formatted(noteId, lang));
    }
    if (!resolved.ownsCoverFile()) {
      // not pointing at the no-language removal: it would leave every other
      // translation sharing this id pointing at a deleted file
      throw new IllegalArgumentException(("Note with id %s has no cover image of its own in language '%s': it shows the "
          + "default note's, which other translations may show too. Give '%s' its own cover with set_note_cover to replace "
          + "it, or remove the note's cover for every language from the note itself.").formatted(noteId, lang, lang));
    }
    try {
      noteService.removeNoteFeaturedImage(noteId, existing.getId(), lang, false, currentUserIdentityId(username));
      // saveNoteMetadata treats a null featuredImage as "leave it alone"; a
      // stale id-only image here would re-add the cover just deleted
      properties.setFeaturedImage(null);
      note.setProperties(properties);
      note.setLang(lang);
      noteService.createVersionOfNote(note, username, true);
    } catch (Exception e) {
      throw new IllegalStateException("Could not remove the note cover image: " + e.getMessage());
    }
    return readNote(noteId, lang);
  }

  /**
   * The metadata a language write starts from, plus whether the cover FILE it
   * names is that language's own. SHARED_WITH_DEFAULT: the default note points
   * at the same file. UNDETERMINED: the default's metadata could not be read.
   * Writing or deleting the file must treat both as "not ours".
   */
  private record LanguageProperties(NotePageProperties properties, CoverOwnership coverOwnership) {
    private boolean ownsCoverFile() {
      return coverOwnership == CoverOwnership.OWN;
    }
  }

  private enum CoverOwnership {
    OWN, SHARED_WITH_DEFAULT, UNDETERMINED
  }

  /**
   * Resolves the metadata to write for a language: that language's own state
   * when it has one, the default's otherwise. Takes an already-normalized
   * language — resolving with a raw code while judging ownership with a
   * normalized one would let the two disagree.
   */
  private LanguageProperties resolveProperties(long noteId, Page note, String lang) {
    if (lang == null) {
      // the default version owns whatever cover it names
      return new LanguageProperties(note.getProperties() != null ? note.getProperties() : new NotePageProperties(),
                                    CoverOwnership.OWN); // the default owns what it names
    }
    Identity identity = getCurrentUserAclIdentity();
    NotePageProperties loaded = note.getProperties() != null ? note.getProperties() : new NotePageProperties();
    NotePageProperties defaultProperties = null;
    NotePageProperties resolved = null;
    // caught separately so the verdict can fail CLOSED: without the default's
    // metadata, ownership is unknowable and its callers delete or overwrite the
    // file. A null page or null properties is as blind as a throw -- getNoteById
    // returns null for a missing page rather than throwing -- so neither counts
    // as read.
    boolean defaultRead = false;
    try {
      Page defaultNote = noteService.getNoteByIdAndLang(Long.valueOf(noteId), identity, null, null);
      defaultProperties = defaultNote == null ? null : defaultNote.getProperties();
      defaultRead = defaultProperties != null;
    } catch (Exception e) {
      LOG.warn("Could not read the default version of note {} while resolving the metadata of language '{}'."
          + " Treating its cover as shared with the default, so it is neither replaced nor deleted.", noteId, lang, e);
    }
    try {
      Page langNote = noteService.getNoteByIdAndLang(Long.valueOf(noteId), identity, null, lang);
      // the lang comes from the published version found, so this is
      // "that language has a version of its own"
      if (langNote != null && langNote.getProperties() != null && StringUtils.equalsIgnoreCase(langNote.getLang(), lang)) {
        resolved = langNote.getProperties();
      }
    } catch (Exception e) {
      LOG.warn("Could not read note {} in language '{}'; falling back to the metadata already loaded.", noteId, lang, e);
    }
    if (resolved == null) {
      resolved = defaultProperties != null ? defaultProperties : loaded;
    }
    CoverOwnership ownership;
    if (!defaultRead) {
      ownership = CoverOwnership.UNDETERMINED;
    } else {
      ownership = sharesCoverFile(resolved, defaultProperties) ? CoverOwnership.SHARED_WITH_DEFAULT : CoverOwnership.OWN;
    }
    return new LanguageProperties(resolved, ownership);
  }

  /**
   * A translation created by update_note carries the default's cover id into its
   * own metadata item, so "does this language have a version" is NOT the
   * question — the file id is. Mirrors NoteServiceImpl#isOriginalFeaturedImage.
   */
  private boolean sharesCoverFile(NotePageProperties properties, NotePageProperties defaultProperties) {
    Long coverId = coverFileId(properties);
    return coverId != null && coverId.equals(coverFileId(defaultProperties));
  }

  private Long coverFileId(NotePageProperties properties) {
    NoteFeaturedImage image = properties == null ? null : properties.getFeaturedImage();
    return image == null || image.getId() == null || image.getId() <= 0 ? null : image.getId();
  }

  private long currentUserIdentityId(String username) {
    return Long.parseLong(identityManager.getOrCreateUserIdentity(username).getId());
  }

  /**
   * Maps a version of a note to the model get_note_versions lists, without its
   * content.
   *
   * @param version the version
   * @return the version model
   */
  private NoteVersionModel toNoteVersionModel(PageHistory version) {
    return new NoteVersionModel(version.getVersionNumber(),
                                version.getId(),
                                version.getTitle(),
                                formatDate(version.getUpdatedDate() != null ? version.getUpdatedDate() : version.getCreatedDate()),
                                toUserModel(version.getAuthor()));
  }

  /**
   * Creates a note under the given parent, in the parent's notebook, authored
   * and owned by the current user. The Notes service enforces the notebook's
   * ACL with the current user's identity.
   *
   * @param parentPage parent note; its notebook receives the new note
   * @param title title of the note
   * @param summary optional plain-text summary
   * @param htmlContent HTML body of the note
   * @return the created note, read back as the current user
   * @throws IllegalAccessException when the user can't add notes to the
   *           parent's notebook
   * @throws ObjectNotFoundException when the created note can't be read back
   */
  private NoteModel createNote(Page parentPage, String title, String summary, String htmlContent) throws IllegalAccessException,
                                                                                                  ObjectNotFoundException {
    Identity currentUserAclIdentity = getCurrentUserAclIdentity();
    Wiki wiki = wikiService.getWikiByTypeAndOwner(parentPage.getWikiType(), parentPage.getWikiOwner());
    String currentUser = currentUserAclIdentity.getUserId();
    Page note = new Page(UUID.randomUUID().toString());
    note.setAuthor(currentUser);
    note.setOwner(currentUser);
    note.setLastUpdater(currentUser);
    note.setSyntax(wikiService.getDefaultWikiSyntaxId());
    note.setTitle(title);
    note.setContent(htmlContent);
    note.setWikiId(wiki.getId());
    note.setWikiOwner(wiki.getOwner());
    note.setWikiType(wiki.getType());
    NotePageProperties properties = new NotePageProperties();
    properties.setSummary(summary);
    note.setProperties(properties);
    Page createdNote = noteService.createNote(wiki,
                                              parentPage.getName(),
                                              note,
                                              currentUserAclIdentity,
                                              false,
                                              true);
    return readNote(Long.parseLong(createdNote.getId()), null);
  }

  /**
   * Turns the links of mentions back into the mentions: a note read whole,
   * then written back, still names the users and the roles it named, even when
   * the quotes of a link come back escaped. A link that tells neither is left
   * as it is, and so is a fenced code block.
   *
   * @param htmlContent the content to write
   * @return the same content, its mention links written {@code @username} or
   *         {@code @role:spaceIdentityId}
   */
  private static String linksToMentions(String htmlContent) {
    if (!StringUtils.contains(htmlContent, "user-suggester")) {
      return htmlContent;
    }
    Matcher link = MENTION_LINK.matcher(htmlContent);
    StringBuilder content = new StringBuilder();
    while (link.find()) {
      String mention = link.group(2) == null ? null : toMention(link.group(2));
      if (mention != null) {
        // a mention ends at a space or at a tag: any other character would be read as part of the name
        boolean ended = link.end() == htmlContent.length() || htmlContent.charAt(link.end()) == '<'
            || Character.isWhitespace(htmlContent.charAt(link.end()));
        link.appendReplacement(content, Matcher.quoteReplacement(ended ? mention : mention + " "));
      }
    }
    return link.appendTail(content).toString();
  }

  /**
   * @param linkAttributes the attributes of a mention's link
   * @return the mention it was made of, null when it doesn't tell
   */
  private static String toMention(String linkAttributes) {
    Map<String, String> attributes = new HashMap<>();
    Matcher attribute = MENTION_ATTRIBUTE.matcher(linkAttributes);
    while (attribute.find()) {
      attributes.put(attribute.group(1).toLowerCase(Locale.ROOT), attribute.group(2));
    }
    String role = attributes.get("data-role");
    if (StringUtils.isNotBlank(role)) {
      String identityId = attributes.get("data-identity-id");
      return StringUtils.isNumeric(identityId) ? "@" + role + ":" + identityId : null;
    }
    Matcher profile = PROFILE_PATH.matcher(StringUtils.defaultString(attributes.get("href")));
    return profile.find() ? "@" + profile.group(1) : null;
  }

  /**
   * Sanitizes a note's content for its reader. A user's mention is left as
   * {@code @username}, the form a write takes: a model that copies the link of
   * a profile, full of quotes, may escape them wrongly and lose the mention. A
   * role's mention becomes its link, since {@code @role:spaceIdentityId} names
   * nothing a reader knows.
   *
   * @param htmlContent the stored content
   * @param locale the locale of the role labels
   * @return the content to read, as escaped text when sanitizing it fails
   */
  private String sanitizeAndSubstituteRoles(String htmlContent, Locale locale) {
    ConversationState conversationState = ConversationState.getCurrent();
    if (conversationState == null) {
      throw new IllegalStateException("No current user to sanitize a note content for");
    }
    try {
      String transformedContent = HtmlUtils.transform(htmlContent,
                                                      new HtmlTransformerContext(conversationState.getIdentity(), locale));
      String sanitizedBody = HTMLSanitizer.sanitize(transformedContent);
      sanitizedBody = sanitizedBody.replace("&#64;", "@");
      return MentionUtils.substituteRoles(identityManager, sanitizedBody, locale);
    } catch (Exception e) {
      // Fails closed when sanitizing or substituting mentions fails: the stored
      // body is returned as escaped text, never as markup
      LOG.warn("Error while sanitizing a note content, its escaped text is returned", e);
      return htmlContent == null ? null : HTMLEntityEncoder.getInstance().encodeHTML(htmlContent);
    }
  }

  /**
   * Maps a note to the model the note tools return, its whole content
   * sanitized.
   *
   * @param note the note
   * @return the note model
   */
  private NoteModel toNoteModel(Page note) {
    return toNoteModel(note, null);
  }

  /**
   * Maps a note to the model the note tools return, its whole content
   * sanitized.
   *
   * @param note the note, holding the version's title and content when one is
   *          read
   * @param versionNumber the number of the version read, null for the current
   *          note
   * @return the note model
   */
  @SneakyThrows
  private NoteModel toNoteModel(Page note, Long versionNumber) {
    NoteLinks links = new NoteLinks();
    Locale currentUserLocale = getCurrentUserLocale();
    String htmlContent = sanitizeAndSubstituteRoles(note.getContent(), currentUserLocale);
    note.setContent(htmlContent);
    String currentUserName = getCurrentUserName();
    boolean canEdit = noteService.canEditNote(note, currentUserName);
    String summary = note.getProperties() != null ? note.getProperties().getSummary() : null;
    return new NoteModel(Long.parseLong(note.getId()),
                         note.getTitle(),
                         summary,
                         htmlContent,
                         links.getUrl(note),
                         formatDate(note.getCreatedDate()),
                         formatDate(note.getUpdatedDate()),
                         note.isHasChild(),
                         canEdit,
                         toUserModel(note.getAuthor()),
                         toUserModel(note.getLastUpdater()),
                         toNoteBreadcrumb(note, links),
                         versionNumber,
                         null,
                         null,
                         null,
                         null);
  }

  /**
   * Cuts a part of a note's HTML content. The part starts at the offset, moved
   * back to the start of the tag, character reference or surrogate pair it
   * falls in, and ends at most maxChars characters further, moved back the
   * same way, so that no tag is split and the parts, read one after the other
   * from next_offset, join into the whole content. A part that can't end
   * before its first tag, reference or pair ends there, so a single tag
   * longer than maxChars is returned whole rather than reading nothing.
   *
   * @param model the note, with its whole HTML content
   * @param offset the first character, 0 when null
   * @param maxChars the most characters, {@value #DEFAULT_PART_CHARS} when null,
   *          clamped to 1 and {@value #MAX_PART_CHARS}
   * @return the note holding the part, its bounds, the whole content's length
   *         and where the next part starts
   */
  private NoteModel toNotePart(NoteModel model, Long offset, Integer maxChars) {
    String html = StringUtils.defaultString(model.htmlContent());
    int total = html.length();
    int size = Math.clamp(maxChars == null ? DEFAULT_PART_CHARS : maxChars, 1, MAX_PART_CHARS);
    int start = safeBoundary(html, Math.clamp(offset == null ? 0 : offset, 0, total));
    int end = safeBoundary(html, (int) Math.min((long) start + size, total));
    if (end <= start && start < total) {
      end = boundaryAfter(html, start);
    }
    return new NoteModel(model.noteId(),
                         model.title(),
                         model.summary(),
                         html.substring(start, end),
                         model.url(),
                         model.createdDate(),
                         model.updatedDate(),
                         model.hasChildNotes(),
                         model.canEdit(),
                         model.author(),
                         model.lastUpdater(),
                         model.breadcrumb(),
                         model.versionNumber(),
                         start,
                         end,
                         total,
                         end < total ? end : null);
  }

  /**
   * Moves a cut position of an HTML text back to where it splits nothing: to
   * the start of the tag or comment it falls in, of the character reference
   * it falls in, or of the surrogate pair it falls in. A quoted attribute value
   * holding a {@code >} doesn't end its tag.
   *
   * @param html the HTML text
   * @param position the cut position
   * @return the position, or the start of what it would split, between 0 and
   *         the text's length
   */
  static int safeBoundary(String html, int position) {
    if (position <= 0) {
      return 0;
    } else if (position >= html.length()) {
      return html.length();
    }
    int index = 0;
    while (index < position) {
      if (html.charAt(index) == '<') {
        int tagEnd = tagEnd(html, index);
        if (tagEnd > position) {
          return index;
        }
        index = tagEnd;
      } else {
        index++;
      }
    }
    for (int i = position - 1; i >= Math.max(0, position - MAX_ENTITY_LENGTH); i--) {
      char c = html.charAt(i);
      if (c == '&') {
        return i;
      } else if (c == ';' || c == '>' || Character.isWhitespace(c)) {
        break;
      }
    }
    return Character.isHighSurrogate(html.charAt(position - 1)) ? position - 1 : position;
  }

  /**
   * Finds the end of the tag, comment, character reference or surrogate pair
   * that starts at a position of an HTML text, or the next character.
   *
   * @param html the HTML text
   * @param start the position
   * @return the position after what starts there
   */
  static int boundaryAfter(String html, int start) {
    char c = html.charAt(start);
    if (c == '<') {
      return tagEnd(html, start);
    } else if (c == '&') {
      int semicolon = html.indexOf(';', start);
      return semicolon > start && semicolon - start < MAX_ENTITY_LENGTH ? semicolon + 1 : start + 1;
    } else if (Character.isHighSurrogate(c) && start + 1 < html.length()) {
      return start + 2;
    } else {
      return start + 1;
    }
  }

  /**
   * Finds the end of the tag or comment that starts at a position of an HTML
   * text. A {@code >} inside a quoted attribute value doesn't end the tag.
   *
   * @param html the HTML text
   * @param tagStart the position of the tag's {@code <}
   * @return the position after the tag's {@code >}, or the text's length
   *         when the tag isn't closed
   */
  private static int tagEnd(String html, int tagStart) {
    if (html.startsWith("<!--", tagStart)) {
      int close = html.indexOf("-->", tagStart + 4);
      return close < 0 ? html.length() : close + 3;
    }
    char quote = 0;
    for (int i = tagStart + 1; i < html.length(); i++) {
      char c = html.charAt(i);
      if (quote != 0) {
        if (c == quote) {
          quote = 0;
        }
      } else if (c == '"' || c == '\'') {
        quote = c;
      } else if (c == '>') {
        return i + 1;
      }
    }
    return html.length();
  }

  /**
   * Clamps the limit a list tool is called with.
   *
   * @param limit the requested limit
   * @return {@value McpToolPlugin#DEFAULT_LIMIT} when null or 0, otherwise the
   *         limit between 1 and {@value #MAX_LIMIT}
   */
  private static int clampLimit(Integer limit) {
    return Math.clamp(getInteger(limit, DEFAULT_LIMIT), 1, MAX_LIMIT);
  }

  /**
   * Maps a note found by a search to a compact hit, without its content.
   *
   * @param note the note
   * @param links the links of the notes the call returns
   * @param spaces the spaces already resolved in the call, by group id
   * @return the hit
   */
  private NoteSearchHitModel toNoteSearchHitModel(Page note, NoteLinks links, Map<String, NoteSpaceModel> spaces) {
    String summary = note.getProperties() != null ? note.getProperties().getSummary() : null;
    return new NoteSearchHitModel(Long.parseLong(note.getId()),
                                  note.getTitle(),
                                  summary,
                                  links.getUrl(note),
                                  formatDate(note.getUpdatedDate()),
                                  toNoteSpaceModel(note, spaces));
  }

  /**
   * Resolves the space whose notebook holds a note.
   *
   * @param note the note
   * @param spaces the spaces already resolved in the call, by group id
   * @return the space, null for a note outside a space notebook
   */
  private NoteSpaceModel toNoteSpaceModel(Page note, Map<String, NoteSpaceModel> spaces) {
    String groupId = note.getWikiOwner();
    if (!StringUtils.equalsIgnoreCase(SPACE_WIKI_TYPE, note.getWikiType()) || groupId == null
        || !groupId.startsWith(SPACES_PREFIX)) {
      return null;
    }
    return spaces.computeIfAbsent(groupId, id -> {
      Space space = spaceService.getSpaceByGroupId(id);
      return space == null ? null : new NoteSpaceModel(space.getSpaceId(), space.getDisplayName());
    });
  }

  /**
   * Builds the tree model of a space's home note, with its own dates and every
   * nested note under it.
   *
   * @param rootNote the space's home note
   * @param spaceId the space's id
   * @return the home note with its created and updated dates and its child notes
   */
  private NoteRootTreeModel toNoteRootTreeModel(Page rootNote, long spaceId) {
    NoteLinks links = new NoteLinks();
    NoteRootTreeModel rootTreeModel = new NoteRootTreeModel(Long.parseLong(rootNote.getId()),
                                                            rootNote.getTitle(),
                                                            links.getUrl(rootNote),
                                                            formatDate(rootNote.getCreatedDate()),
                                                            formatDate(rootNote.getUpdatedDate()),
                                                            null,
                                                            spaceId);
    addChildren(rootNote, rootTreeModel, links);
    return rootTreeModel;
  }

  /**
   * Builds the tree model of one note: its id, title, link, created and updated
   * dates, and its child notes.
   *
   * @param note the note to model
   * @param links the builder of the note's link
   * @return the note's tree node
   */
  @SneakyThrows
  private NoteTreeModel toNoteTreeModel(Page note, NoteLinks links) {
    NoteTreeModel noteTreeModel = new NoteTreeModel(Long.parseLong(note.getId()),
                                                    note.getTitle(),
                                                    links.getUrl(note),
                                                    formatDate(note.getCreatedDate()),
                                                    formatDate(note.getUpdatedDate()),
                                                    null);
    addChildren(note, noteTreeModel, links);
    return noteTreeModel;
  }

  private List<NoteBreadcrumbModel> toNoteBreadcrumb(Page note, NoteLinks links) {
    List<NoteBreadcrumbModel> breadcrumb = new ArrayList<>();
    addNoteBreadcrumb(breadcrumb, note, links);
    return breadcrumb;
  }

  private void addNoteBreadcrumb(List<NoteBreadcrumbModel> breadcrumb, Page note, NoteLinks links) {
    breadcrumb.add(0,
                   new NoteBreadcrumbModel(Long.parseLong(note.getId()),
                                           note.getTitle(),
                                           links.getUrl(note)));
    if (StringUtils.isNotBlank(note.getParentPageId())) {
      Page parentNote = noteService.getNoteById(note.getParentPageId());
      addNoteBreadcrumb(breadcrumb, parentNote, links);
    }
  }

  private void addChildren(Page note, NoteTreeModel noteTreeModel, NoteLinks links) {
    Collection<Page> childNotes = noteService.getChildrenNoteOf(note, false, false);
    if (CollectionUtils.isNotEmpty(childNotes)) {
      childNotes.stream().map(child -> toNoteTreeModel(child, links)).forEach(noteTreeModel::addChildNote);
    }
  }

  /**
   * Resolves the home note of a space's notebook, creating the notebook on
   * first use, after checking that the current user can access the space.
   *
   * @param spaceId id of the space
   * @return the home note of the space's notebook
   * @throws ObjectNotFoundException when the space's notebook has no home note
   * @throws IllegalAccessException with {@link #UNREADABLE_SPACE_MESSAGE} when
   *           the space doesn't exist or the current user can't access it, the
   *           same for both so as to tell nothing of whether it exists
   */
  private Page getSpaceParentPage(long spaceId) throws ObjectNotFoundException, IllegalAccessException {
    String currentUsername = getCurrentUserName();
    Space space = spaceService.getSpaceById(spaceId);
    if (space == null || !spaceService.canViewSpace(space, currentUsername)) {
      throw new IllegalAccessException(UNREADABLE_SPACE_MESSAGE.formatted(spaceId));
    }
    Wiki wiki = wikiService.getWikiByTypeAndOwner(SPACE_WIKI_TYPE, space.getGroupId());
    if (wiki == null) {
      wiki = wikiService.createWiki(SPACE_WIKI_TYPE, space.getGroupId());
      RequestLifeCycle.restartTransaction();
    }
    Page rootNote = noteService.getNoteById(wiki.getWikiHome().getId());
    if (rootNote == null) {
      throw new ObjectNotFoundException("Space with id %s doesn't have notes yet".formatted(spaceId));
    }
    return rootNote;
  }

  /**
   * Resolves the home note of the current user's personal notebook, creating
   * the notebook on first use. A personal notebook is a wiki of type "user"
   * whose owner is the username; the owner is taken from the authenticated user
   * only, never from a caller-supplied value.
   *
   * @return the home note of the current user's personal notebook
   * @throws IllegalAccessException when there is no authenticated user
   * @throws ObjectNotFoundException when the notebook has no home note
   */
  private Page getPersonalParentPage() throws IllegalAccessException, ObjectNotFoundException {
    String currentUsername = getCurrentUserName();
    if (StringUtils.isBlank(currentUsername)) {
      throw new IllegalAccessException("A personal note can only be created by an authenticated user.");
    }
    Wiki wiki = wikiService.getWikiByTypeAndOwner(USER_WIKI_TYPE, currentUsername);
    if (wiki == null) {
      wiki = wikiService.createWiki(USER_WIKI_TYPE, currentUsername);
      RequestLifeCycle.restartTransaction();
    }
    Page rootNote = wiki.getWikiHome() == null ? null : noteService.getNoteById(wiki.getWikiHome().getId());
    if (rootNote == null) {
      throw new ObjectNotFoundException("The personal notebook of user '%s' has no home note yet".formatted(currentUsername));
    }
    return rootNote;
  }

  /**
   * The index follows a note's deletion and its rights asynchronously: a hit
   * whose note is deleted, gone, or no longer viewable by the current user is
   * left out instead of failing the whole search (EXO-96629).
   *
   * @param noteId the id of the note a search hit names
   * @return the note, or null when it is deleted, gone or not viewable
   */
  @SneakyThrows
  private Page getSearchHitNote(long noteId) {
    try {
      return getNoteById(noteId);
    } catch (ObjectNotFoundException | IllegalAccessException e) {
      return null;
    }
  }

  private Page getNoteById(long noteId) throws IllegalAccessException, ObjectNotFoundException {
    return getNoteById(noteId, null);
  }

  /**
   * Resolves, once per call, the language a note call reads or writes, to be
   * used for the note read, its history, its metadata and its write alike. A
   * blank language is null, the default version, with no lookup. Otherwise the
   * trimmed code is matched against the codes the note's translations are
   * stored under ({@code Locale.toString()}: "fr", "es_ES"), because the version
   * queries compare {@code p.lang = :lang} exactly, case-sensitive on PostgreSQL
   * and HSQLDB: a wrong-case "FR" would otherwise read the default and write a
   * second translation next to "fr".
   *
   * @param noteId the note id, whose stored translation codes are listed
   * @param language the language as the caller gave it
   * @return the stored code it matches, the trimmed code when none does (a new
   *         translation), null for the default version
   */
  private String resolveLanguage(long noteId, String language) {
    String lang = StringUtils.trimToNull(language);
    return lang == null ? null : matchStoredLanguage(lang, availableTranslationLanguages(noteId));
  }

  /**
   * Matches a trimmed language code to the note's stored translation codes:
   * the code itself when it is stored, else the stored code equal to it
   * ignoring case, else the code in the platform's locale form (a new
   * translation). The stored codes come as a distinct list in no order, so a
   * case-insensitive match is taken in sorted order to stay the same from one
   * call to the next.
   *
   * @param lang the trimmed, non-blank code
   * @param storedLanguages the note's stored translation codes; null is
   *          handled defensively, though
   *          {@code NoteService#getPageAvailableTranslationLanguages} always
   *          returns a list
   * @return the matched stored code, or {@code lang} in the platform's locale
   *         form
   */
  static String matchStoredLanguage(String lang, List<String> storedLanguages) {
    if (storedLanguages != null && storedLanguages.contains(lang)) {
      return lang;
    }
    return CollectionUtils.emptyIfNull(storedLanguages)
                          .stream()
                          .filter(stored -> StringUtils.equalsIgnoreCase(stored, lang))
                          .sorted()
                          .findFirst()
                          .orElse(toLocaleForm(lang));
  }

  /**
   * Writes a language code in the form the platform names its locales in: the
   * language in lower case, and its country, when given, in upper case after
   * an underscore ({@code fr}, {@code pt_BR}), so that a new translation asked
   * for as {@code FR} or {@code pt-br} is stored as the Notes editor's
   * language list names it.
   *
   * @param lang the trimmed, non-blank code
   * @return the code in the platform's locale form
   */
  static String toLocaleForm(String lang) {
    String[] parts = lang.split("[_-]", 2);
    String language = parts[0].toLowerCase(Locale.ROOT);
    return parts.length == 1 || parts[1].isBlank() ? language : language + "_" + parts[1].toUpperCase(Locale.ROOT);
  }

  /**
   * Reads a note in a language, as the current user. A null language means
   * the note's own default version, never the caller's UI locale: resolving it
   * from the profile locale made getNoteByIdAndLang overlay whatever
   * translation that user reads in, so every write started from one.
   *
   * @param noteId the note id
   * @param lang the language as {@link #resolveLanguage(long, String)}
   *          resolved it, null for the default
   * @return the note
   * @throws IllegalAccessException when the user can't view the note
   * @throws ObjectNotFoundException when the note doesn't exist
   */
  private Page getNoteById(long noteId, String lang) throws IllegalAccessException, ObjectNotFoundException {
    Page note = noteService.getNoteByIdAndLang(Long.valueOf(noteId),
                                               getCurrentUserAclIdentity(),
                                               null,
                                               lang);
    if (note == null || note.isDeleted()) {
      throw new ObjectNotFoundException("Note with id %s doesn't exists".formatted(noteId));
    } else if (!noteService.canViewNote(note, getCurrentUserName())) {
      throw new IllegalAccessException("User can't access the note with id %s".formatted(noteId));
    }
    return note;
  }

  private UserModel toUserModel(String username) {
    if (StringUtils.isBlank(username)) {
      return null;
    }
    return UserToolUtils.toUserModel(identityManager,
                                     profilePropertyService,
                                     userAcl,
                                     translationService,
                                     portalConfigService,
                                     username,
                                     getCurrentUserName(),
                                     getCurrentUserLocale(),
                                     true);
  }

  /**
   * Links the notes one tool call returns. A space note is linked through its
   * permanent link. A personal note has no permanent link
   * ({@code NotePermanentLinkPlugin} only resolves space notes), so it is linked
   * the way the Notes application opens it: under the navigation node hosting
   * the Notes application in a portal site of the current user (the personal
   * workspace, e.g. {@code /portal/myworkspace/dashboard/notes/<id>}). That
   * path depends on the caller, not on the note, so an instance resolves it at
   * most once, however many notes and breadcrumb levels the call links: one
   * instance serves one tool call. Any other notebook type, or a personal note
   * when no site of the user hosts a notes node, gets no URL: the field is then
   * omitted from the model instead of failing the call.
   */
  private class NoteLinks {

    private boolean personalNotesPathResolved;

    private String  personalNotesPath;

    /**
     * Builds the absolute URL of a note.
     *
     * @param note the note to link to
     * @return the note's absolute URL, or null when it can't be resolved
     */
    @SneakyThrows
    String getUrl(Page note) {
      if (StringUtils.equalsIgnoreCase(SPACE_WIKI_TYPE, note.getWikiType())) {
        return CommonsUtils.getCurrentDomain() +
            permanentLinkService.getLink(new PermanentLinkObject(NotePermanentLinkPlugin.OBJECT_TYPE, note.getId()));
      } else if (StringUtils.equalsIgnoreCase(USER_WIKI_TYPE, note.getWikiType())) {
        String notesPath = getPersonalNotesPath();
        return notesPath == null ? null : CommonsUtils.getCurrentDomain() + notesPath + "/" + note.getId();
      } else {
        return null;
      }
    }

    private String getPersonalNotesPath() {
      if (!personalNotesPathResolved) {
        personalNotesPath = NoteMcpTool.this.getPersonalNotesPath(getCurrentUserName());
        personalNotesPathResolved = true;
      }
      return personalNotesPath;
    }
  }

  /**
   * Finds the path of the page hosting the Notes application for a personal
   * notebook: the first displayed portal site, in display order, whose
   * navigation, as seen by the user, holds a {@code notes} node. Outside a
   * space the Notes application shows the viewer's personal notebook, so that
   * node opens any of the user's personal notes by id.
   *
   * @param username the user the navigation is loaded for
   * @return the page path, e.g. {@code /portal/myworkspace/dashboard/notes},
   *         or null when no site of the user hosts a notes node
   */
  private String getPersonalNotesPath(String username) {
    return PersonalNotesPath.find(layoutService, portalConfigService, username);
  }

  private String publishNoteUsingPlugins(Page note, Identity identity) throws Exception { // NOSONAR
    for (NotePublicationPlugin publicationPlugin : publicationPlugins.orderedStream().toList()) {
      String activityId = publicationPlugin.publishNote(note, identity);
      if (activityId != null) {
        return activityId;
      }
    }
    return null;
  }

  private ActivityModel toActivityModel(String activityId) {
    return ActivityToolUtils.toActivityModel(activityManager,
                                             spaceService,
                                             identityManager,
                                             userAcl,
                                             permanentLinkService,
                                             profilePropertyService,
                                             translationService,
                                             i18NActivityProcessor,
                                             portalConfigService,
                                             activityId,
                                             getCurrentUserAclIdentity(),
                                             getCurrentUserLocale());
  }

}
