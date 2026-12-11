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
package org.exoplatform.wiki.service;

import java.io.IOException;
import java.util.Date;
import java.util.List;

import io.meeds.notes.rest.model.NoteReorder;
import org.gatein.api.EntityNotFoundException;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.commons.utils.PageList;
import org.exoplatform.services.security.Identity;
import org.exoplatform.wiki.WikiException;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.NoteToExport;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageTreeEntry;
import org.exoplatform.wiki.model.PageHistory;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.PermissionType;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.search.SearchResult;
import org.exoplatform.wiki.service.search.WikiSearchData;

import io.meeds.notes.model.NoteFeaturedImage;
import io.meeds.notes.model.NotePageProperties;

/**
 * Provides functions for processing database with notes, including: adding,
 * editing, removing and searching for data.
 */
public interface NoteService {

  /**
   * Create a new note in the given notebook, under the given parent note.
   *
   * @param noteBook Notebook object.
   * @param parentNote parent note.
   * @param note the note to create.
   * @return The new note.
   * @throws WikiException if an error occured
   */
  Page createNote(Wiki noteBook, Page parentNote, Page note) throws WikiException;

  /**
   * Create a new note in the given notebook, under the given parent note.
   *
   * @param noteBook Notebook object.
   * @param parentNote parent note.
   * @param note the note to create.
   * @param broadcast broadcast the note creation event
   * @return The new note.
   * @throws WikiException if an error occured
   */
  Page createNote(Wiki noteBook, Page parentNote, Page note, boolean broadcast) throws WikiException;

  /**
   * Create a new note in the given notebook, under the given parent note.
   *
   * @param noteBook Notebook object.
   * @param parentNoteName parent note name.
   * @param note the note object to create.
   * @param userIdentity user Identity.
   * @return The new note.
   * @throws WikiException if an error occured
   * @throws IllegalAccessException if the user don't have edit rights to the
   *           parent note
   */
  Page createNote(Wiki noteBook, String parentNoteName, Page note, Identity userIdentity) throws WikiException,
                                                                                          IllegalAccessException;

  /**
   * Create a new note in the given notebook, under the given parent note.
   *
   * @param noteBook Notebook object.
   * @param parentNoteName parent note name.
   * @param note the note object to create.
   * @param userIdentity user Identity.
   * @param importMode true if the creation is without timestamp for import mode.
   * @param broadcast broadcast the note creation event if true
   * @return The new note.
   * @throws WikiException if an error occured
   * @throws IllegalAccessException if the user don't have edit rights to the
   *           parent note
   */
  Page createNote(Wiki noteBook, String parentNoteName, Page note, Identity userIdentity, boolean importMode, boolean broadcast) throws WikiException,
                                                                                          IllegalAccessException;
  /**
   * Create a new note in the given notebook, under the given parent note.
   *
   * @param noteBook Notebook object.
   * @param parentNoteName parent note name.
   * @param note the note object to create.
   * @param userIdentity user Identity.
   * @param broadcast broadcast the note creation event if true.
   * @return The new note.
   * @throws WikiException if an error occured
   * @throws IllegalAccessException if the user don't have edit rights to the
   *           parent note
   */
  Page createNote(Wiki noteBook,
                  String parentNoteName,
                  Page note,
                  Identity userIdentity,
                  boolean broadcast) throws WikiException, IllegalAccessException;

  /**
   * Deletes a note and the notes below it, and removes their drafts.
   *
   * @param noteType It can be Portal, Group, or User.
   * @param noteOwner The NoteBook owner.
   * @param noteName Id of the note.
   * @return "True" if deleting the note is successful, or "false" if not.
   * @throws WikiException if an error occured
   */
  boolean deleteNote(String noteType, String noteOwner, String noteName) throws WikiException;

  /**
   * Deletes a note and the notes below it, and removes their drafts.
   *
   * @param noteId Page technical identifier
   */
  void deleteNote(String noteId);

  /**
   * Deletes a note.
   *
   * @param noteType It can be Portal, Group, or User.
   * @param noteOwner The NoteBook owner.
   * @param noteName Name of the note.
   * @param userIdentity User identity deleting the note.
   * @return "True" if deleting the note is successful, or "false" if not.
   * @throws WikiException if an error occured
   */
  boolean deleteNote(String noteType, String noteOwner, String noteName, Identity userIdentity) throws WikiException,
                                                                                                IllegalAccessException,
                                                                                                EntityNotFoundException;

  /**
   * Renames a note.
   *
   * @param noteType It can be Portal, Group, or User.
   * @param noteOwner The NoteBook owner.
   * @param noteName Old name of the note.
   * @param newName New name of the note.
   * @param newTitle New title of the note.
   * @return "True" if renaming the note is successful, or "false" if not.
   * @throws WikiException if an error occured
   */
  boolean renameNote(String noteType, String noteOwner, String noteName, String newName, String newTitle) throws WikiException;

  /**
   * Move a note
   *
   * @param currentLocationParams The current location of the note.
   * @param newLocationParams The new location of the note.
   * @throws WikiException if an error occured
   */
  void moveNote(WikiPageParams currentLocationParams, WikiPageParams newLocationParams) throws WikiException;

  /**
   * Move a note
   *
   * @param currentLocationParams The current location of the note.
   * @param newLocationParams The new location of the note.
   * @param userIdentity The user Identity to check permissions.
   * @return "True" if moving the note is successful, or "false" if not.
   * @throws WikiException if an error occured
   * @throws IllegalAccessException if the user don't have edit rights on the
   *           note, on its new parent, or may not edit its notebook or the
   *           destination notebook
   * @throws IllegalArgumentException with message
   *           "notes.move.destination.isDescendant" if the destination is the
   *           note itself or one of its descendants
   * @throws EntityNotFoundException if the the note to move or its new parent
   *           don't exist
   */
  boolean moveNote(WikiPageParams currentLocationParams,
                   WikiPageParams newLocationParams,
                   Identity userIdentity) throws WikiException, IllegalAccessException, EntityNotFoundException;

  /**
   * Gets a note by its unique name in the noteBook.
   *
   * @param noteType It can be Portal, Group, or User.
   * @param noteOwner The NoteBook owner.
   * @param noteName Id of the note.
   * @return The note if the current user has the read permission. Otherwise, it
   *         is "null".
   * @throws WikiException if an error occured
   */
  Page getNoteOfNoteBookByName(String noteType, String noteOwner, String noteName) throws WikiException;

  /**
   * Gets a note by its unique name in the noteBook.
   *
   * @param noteType It can be Portal, Group, or User.
   * @param noteOwner The NoteBook owner.
   * @param noteName Id of the note.
   * @param userIdentity User identity getting the note.
   * @return The note if the current user has the read permission. Otherwise, it
   *         is "null".
   * @throws WikiException if an error occured
   */
  Page getNoteOfNoteBookByName(String noteType, String noteOwner, String noteName, Identity userIdentity) throws WikiException,
                                                                                                          IllegalAccessException;

  /**
   * Retrieves a note by note type, owner, name and lang.
   *
   * @param noteType note type
   * @param noteOwner note owner
   * @param noteName note name
   * @param lang note version language
   * @param userIdentity user identity id
   * @return {@link Page}
   * @throws WikiException
   * @throws IllegalAccessException
   */
  Page getNoteOfNoteBookByName(String noteType,
                               String noteOwner,
                               String noteName,
                               String lang,
                               Identity userIdentity) throws WikiException, IllegalAccessException;

  /**
   * Retrieves a note by note type, owner and name.
   *
   * @param noteType note type
   * @param noteOwner note owner
   * @param noteName note name
   * @param userIdentity user identity id
   * @return {@link Page}
   * @throws WikiException
   * @throws IllegalAccessException
   */
  Page getNoteOfNoteBookByName(String noteType,
                               String noteOwner,
                               String noteName,
                               Identity userIdentity,
                               String source) throws WikiException, IllegalAccessException;

  /**
   * Gets a note based on its unique id.
   *
   * @param id Unique id of the note.
   * @return The note.
   * @throws WikiException if an error occured
   */
  Page getNoteById(String id) throws WikiException;
  
  /**
   * Gets a draft note based on its unique id.
   *
   * @param id Unique id of the draft note.
   * @param userId user id
   * @return The note.
   * @throws WikiException if an error occured
   */
  DraftPage getDraftNoteById(String id, String userId) throws WikiException, IllegalAccessException;

  /**
   * Gets a draft note based on its unique id.
   *
   * @param id Unique id of the draft note.
   * @return The note.
   */
  DraftPage getDraftNoteById(String id);

  /**
   * Returns latest draft of given page.
   *
   * @param targetPage
   * @return latest draft of the given page
   * @throws WikiException
   */
  DraftPage getLatestDraftOfPage(Page targetPage) throws WikiException;

  /**
   * Returns latest draft of given page.
   *
   * @param targetPage
   * @param username
   * @return latest draft of the given page
   * @throws WikiException
   */
  @Deprecated 
  //Use {@link getLatestDraftOfPage(Page targetPage)} instead
  DraftPage getLatestDraftOfPage(Page targetPage, String username) throws WikiException;

  /**
   * Gets a note based on its unique id.
   *
   * @param id Unique id of the note.
   * @param userIdentity user identity id getting the note
   * @return The note.
   * @throws WikiException if an error occured
   */
  Page getNoteById(String id, Identity userIdentity) throws IllegalAccessException, WikiException;

  /**
   * Gets a note based on its unique id.
   *
   * @param id Unique id of the note.
   * @param userIdentity user identity id getting the note
   * @param source the source of the note
   * @return The note.
   * @throws WikiException if an error occured
   */
  Page getNoteById(String id, Identity userIdentity, String source) throws IllegalAccessException, WikiException;

  /**
   * Get parent note of a note
   * 
   * @param note note.
   * @return The list of children notes
   * @throws WikiException if an error occured
   */
  Page getParentNoteOf(Page note) throws WikiException;

  /**
   * Get all the children notes of a note
   *
   * @param note note.
   * @param withDrafts if set to true returns the children notes and draft notes
   * @return The list of children notes
   * @throws WikiException if an error occured
   */
  List<Page> getChildrenNoteOf(Page note, boolean withDrafts, boolean withChild) throws WikiException;

  /**
   * Check if the given note page has children or not
   *
   * @param pageId note page id
   * @return true if the given note page has children and false if not
   */
  boolean hasChildren(long pageId);

  /**
   * Check if the given note page has drafts or not
   *
   * @param pageId note page id
   * @return true if the given note page has drafts and false if not
   */
  boolean hasDrafts(long pageId);

  /**
   * Get all the children notes of a note
   *
   * @param note note.
   * @param userId
   * @param withDrafts if set to true returns the children notes and draft notes
   * @return The list of children notes
   * @throws WikiException if an error occured
   */
  @Deprecated
  //Use {@link getChildrenNoteOf(Page note, boolean withDrafts, boolean withChild)} instead
  List<Page> getChildrenNoteOf(Page note, String userId, boolean withDrafts, boolean withChild) throws WikiException;

  /**
   * Gets a list of data which is used for composing the breadcrumb.
   *
   * @param noteType It can be Portal, Group, or User.
   * @param noteOwner The owner.
   * @param noteId Id of the note to which the breadcrumb points.
   * @param isDraftNote
   * @return The list of data.
   * @throws WikiException if an error occured
   */
  List<BreadcrumbData> getBreadCrumb(String noteType,
                                     String noteOwner,
                                     String noteId,
                                     boolean isDraftNote) throws WikiException, IllegalAccessException;

  /**
   * Gets a list of data which is used for composing the breadcrumb.
   *
   * @param noteType It can be Portal, Group, or User.
   * @param noteOwner The owner.
   * @param lang lang to be used to get translated titles.
   * @param userIdentity Current user identity.
   * @param isDraftNote
   * @return The list of data.
   * @throws WikiException if an error occured
   */
  List<BreadcrumbData> getBreadCrumb(String noteType,
                                     String noteOwner,
                                     String noteName,
                                     String lang,
                                     Identity userIdentity,
                                     boolean isDraftNote) throws WikiException, IllegalAccessException;

  /**
   * Checks if a note and its children are duplicated with ones in the target
   * NoteBook or not, then gets a list of duplicated notes if any.
   * 
   * @param parentNote The note to check.
   * @param targetNoteBook The target NoteBook to check.
   * @param resultList The list of duplicated notes.
   * @return The list of duplicated notes.
   * @throws WikiException if an error occured
   */
  List<Page> getDuplicateNotes(Page parentNote, Wiki targetNoteBook, List<Page> resultList) throws WikiException;

  /**
   * Checks if a note and its children are duplicated with ones in the target
   * NoteBook or not, then gets a list of duplicated notes if any.
   * 
   * @param parentNote The note to check.
   * @param targetNoteBook The target NoteBook to check.
   * @param resultList The list of duplicated notes.
   * @param userId
   * @return The list of duplicated notes.
   * @throws WikiException if an error occured
   */
  @Deprecated
  // Use {@link getDuplicateNotes(Page parentNote, Wiki targetNoteBook, List<Page> resultList)} instead
  List<Page> getDuplicateNotes(Page parentNote, Wiki targetNoteBook, List<Page> resultList, String userId) throws WikiException;

  /**
   * Remove the all Drafts of a note
   *
   * @param param Note location params.
   * @throws WikiException if an error occured
   */
  void removeDraftOfNote(WikiPageParams param) throws WikiException;

  /**
   * Remove the Drafts of a note by language
   *
   * @param param Note location params.
   * @param lang draft lang.
   * @throws Exception if an error occured
   */
  void removeDraftOfNote(WikiPageParams param, String lang) throws Exception;

  /**
   * Remove the Drafts of a note
   *
   * @param page Note page.
   * @throws WikiException if an error occured
   */
  void removeDraftOfNote(Page page) throws WikiException;

  /**
   * Remove the Drafts of a note by username
   *
   * @param page Note page.
   * @param username username.
   * @throws WikiException if an error occured
   */
  @Deprecated
  // Use {@link removeDraftOfNote(Page page)} instead
  void removeDraftOfNote(Page page, String username) throws WikiException;

  /**
   * Removes a draft page by its name.
   *
   * @param draftName Name of the draft page.
   * @throws WikiException if an error occured
   */
  void removeDraft(String draftName) throws WikiException;

  /**
   * Removes a draft page by its technical id.
   *
   * @param draftId Technical Id of the draft page.
   * @throws WikiException if an error occured
   * @throws Exception 
   */
  void removeDraftById(String draftId) throws Exception;

  /**
   * Gets all the Histories of the given note
   *
   * @param note The note
   * @return All the histories of the note
   */
  List<PageHistory> getVersionsHistoryOfNote(Page note);

  /**
   * Retrieves the history version of given note by language
   *
   * @param note the target note id
   * @param userName user name
   * @param lang content language
   * @return {@link List} of {@link PageHistory}
   */
  List<PageHistory> getVersionsHistoryOfNoteByLang(Page note, String userName, String lang) throws WikiException;

  /**
   * Creates a version of a note. This method only tag the current note data as a
   * new version, it does not update the note data
   *
   * @param note The note
   * @param userName the author name
   * @param broadcast broadcast version update event
   * @throws WikiException if an error occured
   */
  void createVersionOfNote(Page note, String userName, boolean broadcast) throws WikiException;

  /**
   * Creates a version of a note. This method only tag the current note data as
   * a new version, it does not update the note data
   * 
   * @param note The note
   * @param userName the author name
   * @throws WikiException if an error occured
   */
  void createVersionOfNote(Page note, String userName) throws WikiException;

  /**
   * Restores a version of a note
   * 
   * @param versionName The name of the version to restore
   * @param note The note
   * @param userName the other name
   * @throws WikiException if an error occured
   */
  void restoreVersionOfNote(String versionName, Page note, String userName) throws WikiException;

  /**
   * Update the given note.
   * 
   * @param note Updated note
   * @throws WikiException if an error occured
   * @return updated note
   */
  Page updateNote(Page note) throws WikiException;

  /**
   * Update the given note. This does not automatically create a new version. If
   * a new version must be created it should be explicitly done by calling
   * createVersionOfNote(). The second parameter is the type of update done
   * (title only, content only, both, move, ...).
   *
   * @param note Updated note
   * @param type Type of update
   * @param userIdentity user Identity
   * @return The updated note
   * @throws WikiException if an error occure
   * @throws IllegalAccessException if the user don't have edit rights on the
   *           note
   * @throws EntityNotFoundException if the the note to update don't exist
   */
  Page updateNote(Page note, PageUpdateType type, Identity userIdentity) throws Exception;

  /**
   * Update the given note. This does not automatically create a new version. If
   * a new version must be created it should be explicitly done by calling
   * createVersionOfNote(). The second parameter is the type of update done
   * (title only, content only, both, move, ...).
   *
   * @param note Updated note
   * @param type Type of update
   * @param userIdentity user Identity
   * @param broadcast broadcast the update note event if true
   * @return The updated note
   * @throws WikiException if an error occure
   * @throws IllegalAccessException if the user don't have edit rights on the
   *           note
   * @throws EntityNotFoundException if the the note to update don't exist
   */
  Page updateNote(Page note, PageUpdateType type, Identity userIdentity, boolean broadcast) throws Exception;

  /**
   * Update the given note. This does not automatically create a new version. If
   * a new version must be created it should be explicitly done by calling
   * createVersionOfNote(). The second parameter is the type of update done
   * (title only, content only, both, move, ...).
   * 
   * @param note Updated note
   * @param type Type of update
   * @return The updated note
   * @throws WikiException
   */
  Page updateNote(Page note, PageUpdateType type) throws WikiException;

  /**
   * Get previous names of a note
   * 
   * @param note The note
   * @return List of all the previous names of the note
   * @throws WikiException if an error occured
   */
  List<String> getPreviousNamesOfNote(Page note) throws WikiException;

  /**
   * Retrieve the all notes contained in noteBook
   * 
   * @param noteType the notebook Type It can be Portal, Group, or User.
   * @param noteOwner the notebook owner
   * @return List of pages
   */
  List<Page> getNotesOfWiki(String noteType, String noteOwner);

  /**
   * Reads where every page of a notebook sits, without its content: the
   * id, parent id, name and owner of each page that is not deleted, in page
   * id order, with no conversion to {@link Page}. A caller that walks a whole
   * notebook (a listing, a subtree) reads it once instead of loading every
   * page.
   * <p>
   * No permission is checked: like {@link #getNotesOfWiki(String, String)},
   * it is a storage read for trusted callers. The caller checks each page it
   * serves, through the {@code notes} ACL plugin or
   * {@link #canViewNote(Page, String)}.
   *
   * @param noteType the notebook type: portal, group or user
   * @param noteOwner the notebook owner
   * @return one entry per page that is not deleted
   */
  List<PageTreeEntry> getPageTreeOfWiki(String noteType, String noteOwner);

  /**
   * Reads, from the database, the notes of a notebook's tree that are not deleted
   * and were created or updated on or after a date, the most recently updated
   * first. They are read in batches of at least 50, each candidate's parents
   * walked to keep only the home note's tree. Drafts are not notes of the
   * notebook and are not listed.
   * <p>
   * No permission is checked: like {@link #getNotesOfWiki(String, String)},
   * it is a storage read for trusted callers, who check what they serve.
   *
   * @param noteType the notebook type: portal, group or user
   * @param noteOwner the notebook owner
   * @param homeNoteId the id of the notebook's home note: only it and the
   *          notes below it are listed, as in the notes tree, not the other
   *          parentless pages the notebook may hold
   * @param since the earliest creation or update date, inclusive
   * @param limit the most notes to return
   * @return the notes, by updated date descending
   */
  List<Page> getRecentNotesOfWiki(String noteType, String noteOwner, long homeNoteId, Date since, int limit);

  /**
   * Check if the given note is existing
   * 
   * @param noteBookType the notebook Type It can be Portal, Group, or User.
   * @param noteBookOwner the notebook owner
   * @param noteId the note id
   * @return true if the note is existing
   */
  boolean isExisting(String noteBookType, String noteBookOwner, String noteId) throws WikiException;

  /**
   * Update draft note for an existing page
   *
   * @param draftNoteToUpdate The draft note to be updated
   * @param targetNote The target note of the draft
   * @param revision The revision which is used for creating the draft page. If
   *          "null", this will be the last revision.
   * @param currentTimeMillis
   * @param userName The author name
   * @return Updated draft
   * @throws WikiException
   */
  DraftPage updateDraftForExistPage(DraftPage draftNoteToUpdate,
                                    Page targetNote,
                                    String revision,
                                    long currentTimeMillis,
                                    String userName) throws WikiException;

  /**
   * Update draft note for a new page
   *
   * @param draftNoteToUpdate the draft note to be updated
   * @param currentTimeMillis
   * @param userIdentityId user identity id
   * @return Updated draft
   * @throws WikiException
   */
  DraftPage updateDraftForNewPage(DraftPage draftNoteToUpdate, long currentTimeMillis, long userIdentityId) throws WikiException;

  /**
   * Creates a draft for an existing page
   *
   * @param draftNoteToSave The draft note to be created
   * @param targetNote The target note of the draft
   * @param revision The revision which is used for creating the draft page. If
   *          "null", this will be the last revision.
   * @param currentTimeMillis
   * @param username The author name
   * @return Created draft
   * @throws WikiException
   */
  DraftPage createDraftForExistPage(DraftPage draftNoteToSave,
                                    Page targetNote,
                                    String revision,
                                    long currentTimeMillis,
                                    String username) throws WikiException;

  /**
   * Creates a draft for a new page
   *
   * @param draftNoteToSave The draft note to be created
   * @param currentTimeMillis
   * @param userIdentityId user identity id
   * @return Created draft
   * @throws WikiException
   */
  DraftPage createDraftForNewPage(DraftPage draftNoteToSave, long currentTimeMillis, long userIdentityId) throws WikiException;

  /**
   * Return the list of children of the note to export
   *
   * @param note The Note to export
   * @return the list of children of the note to export
   * @throws WikiException
   */
  List<NoteToExport> getChildrenNoteOf(NoteToExport note) throws WikiException;

  /**
   * Return the list of children of the note to export
   *
   * @param note The Note to export
   * @param userId the current user Id
   * @return the list of children of the note to export
   * @throws WikiException
   */
  @Deprecated
  // Use {@link getChildrenNoteOf(NoteToExport note)} instead
  List<NoteToExport> getChildrenNoteOf(NoteToExport note, String userId) throws WikiException;

  /**
   * Return the Parent of the note to export
   *
   * @param note The Note to export
   * @return the parent of the note to export
   * @throws WikiException
   */
  NoteToExport getParentNoteOf(NoteToExport note) throws WikiException;

  /**
   * Import Notes from a zip file location
   *
   * @param zipLocation the zip file location path
   * @param parent The parent page where notes will be impoprted
   * @param conflict import strategy ( can be
   *          "overwrite","replaceAll","duplicate" or "duplicate")
   * @param userIdentity current user Identity
   * @throws WikiException if an error occured
   * @throws IllegalAccessException if the user don't have edit rights on the
   *           note
   * @throws IOException if can't read zip file
   */
  void importNotes(String zipLocation, Page parent, String conflict, Identity userIdentity) throws WikiException,
                                                                                            IllegalAccessException,
                                                                                            IOException, Exception;

  /**
   * Import Notes from a list of files
   *
   * @param files the list of files
   * @param parent The parent page where notes will be imported
   * @param conflict import strategy ( can be
   *          "overwrite","replaceAll","duplicate" or "duplicate")
   * @param userIdentity current user Identity
   * @throws WikiException if an error occured
   * @throws IllegalAccessException if the user don't have edit rights on the
   *           note
   * @throws IOException if can't read files
   */
  void importNotes(List<String> files, Page parent, String conflict, Identity userIdentity) throws WikiException,
                                                                                            IllegalAccessException,
                                                                                            IOException, Exception;

  /**
   * Searches in all wiki pages.
   *
   * @param data The data to search.
   * @return Search results.
   * @throws WikiException if an error occured if an error occured
   */
  PageList<SearchResult> search(WikiSearchData data) throws WikiException;

  /**
   * Gets a wiki page regardless of the current user's permission.
   *
   * @param wikiType It can be Portal, Group, or User.
   * @param wikiOwner The Wiki owner.
   * @param pageId Id of the wiki page.
   * @return The wiki page.
   * @throws WikiException if an error occured if an error occured
   */
  Page getNoteByRootPermission(String wikiType, String wikiOwner, String pageId) throws WikiException;
  
  /**
   * Checks if the given user has the permission on a page
   * 
   * @param page the wiki page object
   * @param permissionType permission Type
   * @param identity User {@link Identity}
   * @return true if user has permissions
   */
  default boolean hasPermissionOnPage(Page page, PermissionType permissionType, Identity identity) {
    return hasPermissionOnPage(page, permissionType, identity == null ? null : identity.getUserId());
  }

  /**
   * Checks if the given user has the permission on a page
   * 
   * @param page the wiki page object
   * @param permissionType permission Type
   * @param username User login
   * @return true if user has permissions
   */
  boolean hasPermissionOnPage(Page page, PermissionType permissionType, String username);

  /**
   * Retrieves note page by its id and content lang
   * 
   * @param pageId page id
   * @param userIdentity user identity id
   * @param source source
   * @param lang content language
   * @return {@link Page}
   * @throws WikiException
   * @throws IllegalAccessException
   */
  Page getNoteByIdAndLang(Long pageId, Identity userIdentity, String source, String lang) throws WikiException,
                                                                                          IllegalAccessException;

  /**
   * Retrieves note page by its id and content lang
   * 
   * @param pageId page id
   * @param lang content language
   * @return {@link Page}
   */
  Page getNoteByIdAndLang(Long pageId, String lang);

  /**
   * Retrieves published note version page by its page id and content lang
   *
   * @param pageId page id
   * @param lang content language
   * @return {@link PageVersion}
   */
  PageVersion getPublishedVersionByPageIdAndLang(Long pageId, String lang);

  /**
   * Retrieves list of available translations languages of a page
   *
   * @param pageId page id
   * @param withDrafts if set to true returns languages draft notes
   * @return {@link List} of {@link String}
   */
  List<String> getPageAvailableTranslationLanguages(Long pageId, boolean withDrafts) throws WikiException;

  /**
   * Retrieves the available translations languages of a page for a user. A
   * note the user cannot view is answered like a missing one, and the
   * languages of the drafts of the note are returned only when they are
   * requested and the user can edit the note.
   *
   * @param pageId page id
   * @param identity identity of the user requesting the languages
   * @param withDrafts if set to true returns also languages of draft notes,
   *          for a user who can edit the note
   * @return {@link List} of {@link String}
   * @throws ObjectNotFoundException when the note does not exist or the user
   *           cannot view it
   * @throws WikiException when an error occurs while reading the languages
   */
  List<String> getPageAvailableTranslationLanguages(Long pageId,
                                                    Identity identity,
                                                    boolean withDrafts) throws ObjectNotFoundException, WikiException;

  /**
   * Retrieves list of available translations languages of a page
   *
   * @param pageId page id
   * @param userId owner username
   * @param withDrafts if set to true returns languages draft notes
   * @return {@link List} of {@link String}
   *             
   */
  @Deprecated
  // Use {@link #getPageAvailableTranslationLanguages(Long, Identity, boolean)} instead
  List<String> getPageAvailableTranslationLanguages(Long pageId, String userId, boolean withDrafts) throws WikiException;

  /**
   * Retrieves latest draft of a specific page by target page id and content
   * language
   *
   * @param targetPageId target page id
   * @param lang content language
   * @return {@link DraftPage}
   */
  DraftPage getLatestDraftPageByTargetPageAndLang(Long targetPageId, String lang);

  /**
   * Retrieves latest draft of a specific page by target page id and content
   * language and owner username
   *
   * @param targetPageId target page id
   * @param username owner username
   * @param lang content language
   * @return {@link DraftPage}
   */
  @Deprecated
  // Use {@link getLatestDraftPageByTargetPageAndLang(Long targetPageId, String lang)} instead
  DraftPage getLatestDraftPageByUserAndTargetPageAndLang(Long targetPageId, String username, String lang);

  /**
   * Deletes a list of versions of note by language. Performs no permission
   * check: a deletion on a user's behalf goes through
   * {@link #deleteTranslation(Long, String, Identity)}.
   *
   * @param noteId Id of the note.
   * @param lang language.
   * @param broadcast: broadcast delete event or not
   * @throws WikiException if an error occurred
   */
  void deleteVersionsByNoteIdAndLang(Long noteId, String lang, boolean broadcast) throws Exception;

  /**
   * Deletes a list of versions of note by language. Performs no permission
   * check: a deletion on a user's behalf goes through
   * {@link #deleteTranslation(Long, String, Identity)}.
   *
   * @param noteId Id of the note.
   * @param lang language.
   * @throws WikiException if an error occurred
   */
  void deleteVersionsByNoteIdAndLang(Long noteId, String lang) throws Exception;

  /**
   * Deletes a list of versions of note by language. Performs no permission
   * check: a deletion on a user's behalf goes through
   * {@link #deleteTranslation(Long, String, Identity)}.
   *
   * @param noteId Id of the note.
   * @param lang language.
   * @param username owner username
   * @throws WikiException if an error occured
   */
  @Deprecated
  // Use {@link deleteVersionsByNoteIdAndLang(Long noteId, String lang)} instead
  void deleteVersionsByNoteIdAndLang(Long noteId, String username, String lang) throws Exception;

  /**
   * Deletes the versions, metadata and drafts of a note in a language, for a
   * user who may edit the note.
   *
   * @param noteId Id of the note.
   * @param lang language of the translation to delete.
   * @param userIdentity identity of the user deleting the translation.
   * @throws ObjectNotFoundException when the note does not exist or the user
   *           cannot view it
   * @throws IllegalAccessException when the user can view the note but cannot
   *           edit it
   * @throws Exception if an error occurred
   */
  void deleteTranslation(Long noteId, String lang, Identity userIdentity) throws Exception;


  /**
   * Remove all children drafts of a parent page without existing target
   *
   * @param parentPageId Note parent page id
   */
  void removeOrphanDraftPagesByParentPage(long parentPageId);

  /**
   * Saves Note featured Image
   *
   * @param note target note page
   * @param featuredImage Note featured image
   * @return saved featured image ID
   */
  Long saveNoteFeaturedImage(Page note, NoteFeaturedImage featuredImage) throws Exception;

  /**
   * Get Note featured Image by its given id, for a user. A missing or deleted
   * note, and a note the user cannot view, are answered the same way. The
   * cover of a published note is also served to a user who can read or edit
   * the article the note is, as the Content addon decides it when it is
   * installed (an anonymous user reads, never edits, an article published to
   * all), but never the cover of one of its older versions. The cover of a
   * draft is served to whoever can view the draft.
   *
   * @param noteId Note id
   * @param lang note version language
   * @param isDraft is target not a draft
   * @param thumbnailSize featured image thumbnail size
   * @param userIdentityId user identity id, 0 when anonymous
   * @param versionNumber note version number
   * @return {@link NoteFeaturedImage}, or null when the note has no cover
   * @throws ObjectNotFoundException when the note does not exist, is deleted,
   *           or the user cannot view it
   */
  NoteFeaturedImage getNoteFeaturedImageInfo(Long noteId, String lang, boolean isDraft, String thumbnailSize, long userIdentityId, Long versionNumber) throws Exception;

  /**
   * Save note metadata properties. Performs no permission check - internal
   * callers only; use the {@link Identity}-taking overload for a
   * user-initiated write
   *
   * @param pageProperties note metadata properties to save
   * @param lang target version language
   * @param userIdentityId user identity id
   * @return {@link NotePageProperties}
   */
  NotePageProperties saveNoteMetadata(NotePageProperties pageProperties, String lang, Long userIdentityId) throws Exception;

  /**
   * Save note metadata properties on behalf of an authenticated user, after
   * checking the user has edit permissions on the note (or its draft)
   *
   * @param pageProperties note metadata properties to save
   * @param lang target version language
   * @param userIdentity current user's identity
   * @return {@link NotePageProperties}
   * @throws IllegalAccessException if the user has no edit permission on the note
   */
  NotePageProperties saveNoteMetadata(NotePageProperties pageProperties, String lang, Identity userIdentity) throws Exception;

  /**
   * Removes note featured image and its related metadata property
   *
   * @param noteId target note id
   * @param featuredImageId featured image id
   * @param lang target version language
   * @param isDraft is the target note a draft
   * @param userIdentityId user identity id
   * @throws Exception
   */
  void removeNoteFeaturedImage(Long noteId, Long featuredImageId, String lang, boolean isDraft, Long userIdentityId) throws Exception;

  /**
   * Gets page version by its given id
   *
   * @param versionId page version id
   * @return {@link PageVersion}
   */
  PageVersion getPageVersionById(Long versionId);

  /**
   * {@inheritDoc}
   */
  DraftPage getDraftOfPageByLang(WikiPageParams param, String lang) throws WikiException;

  /**
   * Gets draft pages of a given wiki
   *
   * @param wikiOwner wiki owner
   * @param wikiType wiki type
   * @param wikiHome wiki home page
   * @return {@link List} of {@link DraftPage}
   */
  List<DraftPage> getDraftsOfWiki(String wikiOwner, String wikiType, String wikiHome);

  /**
   * Mark note as viewed by user
   *
   * @param note target note
   */
  void markNoteAsViewed(Page note, Identity userIdentity);

  /**
   * @param pageId
   * @param username
   * @return
   */
  default boolean canEditNote(String pageId, String username) {
    return canEditNote(getNoteById(pageId), username);
  }

  /**
   * @param page
   * @param username
   * @return
   */
  boolean canEditNote(Page page, String username);

  /**
   * @param pageId
   * @param username
   * @return
   */
  default boolean canViewNote(String pageId, String username) {
    return canViewNote(getNoteById(pageId), username);
  }

  /**
   * @param page
   * @param username
   * @return
   */
  boolean canViewNote(Page page, String username);

  /**
   * @param noteReorder the payload object encapsulating the reordering details.
   *          When its source parent differs from its target parent, the note
   *          moves under the target parent.
   * @param userIdentity user Identity
   * @throws IllegalAccessException if the user may not edit the note or its
   *           notebook, the target parent it moves under or the destination
   *           notebook, or its target id list, or its source id list when the
   *           note changes parent, holds notes of a notebook the user may not
   *           edit
   * @throws IllegalArgumentException with message
   *           "notes.move.destination.isDescendant" if the new parent is the
   *           note itself or one of its descendants
   */
  default void updateNotesPosition(NoteReorder noteReorder, Identity userIdentity) throws IllegalAccessException {
    throw new UnsupportedOperationException();
  }
}
