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
package org.exoplatform.wiki.service;

import java.util.Date;

import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.wiki.jpa.BaseTest;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.storage.NoteDataStorage;
import org.exoplatform.wiki.utils.NoteConstants;

import io.meeds.notes.util.NoteMarkdownRenderer;

/**
 * Pins the write paths of a Markdown note over the real service and HSQLDB
 * (EXO-96501): the stored HTML is always the server's rendering of the stored
 * source, whatever content a request sends; a request with no source takes the
 * stored source of that note and language; reads in a language carry that
 * language's source; a restore takes both columns from the stored version; a
 * rich-text note takes none of these branches.
 */
public class TestMarkdownNoteService extends BaseTest {

  private static final Identity ROOT        = new Identity("root");

  private static final String   PORTAL_NAME = "classic";

  private static final String   CLIENT_HTML = "<p>client <img src=\"x\" onerror=\"alert(1)\"></p>";

  private static final String   SOURCE_V1   = "# Title\n\nTom & Jerry, a < b\n";

  private static final String   SOURCE_V2   = "# Title\n\n- [x] done\n";

  private static final String   SOURCE_FR   = "# Titre\n\n**gras**\n";

  private WikiService           wikiService;

  private NoteService           noteService;

  private NoteDataStorage       dataStorage;

  private IdentityManager       identityManager;

  private Wiki                  portalWiki;

  /**
   * Gets the services and an empty portal notebook.
   *
   * @throws Exception when the container fails
   */
  @Override
  public void setUp() throws Exception {
    super.setUp();
    wikiService = getContainer().getComponentInstanceOfType(WikiService.class);
    noteService = getContainer().getComponentInstanceOfType(NoteService.class);
    dataStorage = getContainer().getComponentInstanceOfType(NoteDataStorage.class);
    identityManager = getContainer().getComponentInstanceOfType(IdentityManager.class);
    portalWiki = getOrCreateWiki(wikiService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
    removeWikiPages(noteService, PortalConfig.PORTAL_TYPE, PORTAL_NAME);
  }

  /**
   * A new Markdown note stores the rendering of its source; the request's
   * content is discarded.
   *
   * @throws Exception when the service fails
   */
  public void testCreateDiscardsRequestContent() throws Exception {
    Page created = createMarkdownNote("mdCreate", SOURCE_V1);
    Page stored = noteService.getNoteById(created.getId());
    assertEquals(NoteConstants.MARKDOWN_SYNTAX, stored.getSyntax());
    assertEquals(SOURCE_V1, stored.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), stored.getContent());
    assertFalse(stored.getContent().contains("onerror"));
    PageVersion firstVersion = dataStorage.getPublishedVersionByPageIdAndLang(Long.valueOf(created.getId()), null);
    assertEquals(SOURCE_V1, firstVersion.getMarkdownContent());
  }

  /**
   * An update stores the rendering of the new source, never the request's
   * content.
   *
   * @throws Exception when the service fails
   */
  public void testUpdateRendersSourceAndDiscardsContent() throws Exception {
    Page created = createMarkdownNote("mdUpdate", SOURCE_V1);
    Page toSave = noteService.getNoteById(created.getId());
    toSave.setMarkdownContent(SOURCE_V2);
    toSave.setContent(CLIENT_HTML);
    noteService.updateNote(toSave, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);
    Page stored = noteService.getNoteById(created.getId());
    assertEquals(SOURCE_V2, stored.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V2), stored.getContent());
  }

  /**
   * An update with no source keeps the stored source, and still discards the
   * request's content.
   *
   * @throws Exception when the service fails
   */
  public void testUpdateWithoutSourceKeepsStoredSource() throws Exception {
    Page created = createMarkdownNote("mdNoSource", SOURCE_V1);
    Page toSave = noteService.getNoteById(created.getId());
    toSave.setMarkdownContent(null);
    toSave.setContent(CLIENT_HTML);
    toSave.setTitle("Renamed");
    noteService.updateNote(toSave, PageUpdateType.EDIT_PAGE_TITLE, ROOT);
    Page stored = noteService.getNoteById(created.getId());
    assertEquals(SOURCE_V1, stored.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), stored.getContent());
  }

  /**
   * An update cannot turn a Markdown note into a rich-text one: the stored
   * format wins over the request's syntax.
   *
   * @throws Exception when the service fails
   */
  public void testUpdateKeepsMarkdownFormat() throws Exception {
    Page created = createMarkdownNote("mdFormat", SOURCE_V1);
    Page toSave = noteService.getNoteById(created.getId());
    toSave.setSyntax("xhtml/1.0");
    toSave.setContent(CLIENT_HTML);
    noteService.updateNote(toSave, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);
    Page stored = noteService.getNoteById(created.getId());
    assertEquals(NoteConstants.MARKDOWN_SYNTAX, stored.getSyntax());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), stored.getContent());
  }

  /**
   * A rich-text note stores the content it is given and no source, on create,
   * update and version.
   *
   * @throws Exception when the service fails
   */
  public void testRichTextTakesNoMarkdownBranch() throws Exception {
    Page note = new Page("richNote", "richNote");
    note.setContent("<p>rich</p>");
    note.setMarkdownContent(SOURCE_V1);
    Page created = noteService.createNote(portalWiki, "Home", note, ROOT);
    Page stored = noteService.getNoteById(created.getId());
    assertNull(stored.getMarkdownContent());
    assertEquals("<p>rich</p>", stored.getContent());

    stored.setContent("<p>rich 2</p>");
    stored.setMarkdownContent(SOURCE_V2);
    noteService.updateNote(stored, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);
    noteService.createVersionOfNote(stored, ROOT.getUserId());
    Page updated = noteService.getNoteById(created.getId());
    assertNull(updated.getMarkdownContent());
    assertEquals("<p>rich 2</p>", updated.getContent());
    assertNull(dataStorage.getPublishedVersionByPageIdAndLang(Long.valueOf(created.getId()), null).getMarkdownContent());
  }

  /**
   * A translation version stores its own source; a later version of it with
   * no source, a title change, versions that translation's source, not the
   * default one; reads in that language carry it.
   *
   * @throws Exception when the service fails
   */
  public void testTranslationVersionsItsOwnSource() throws Exception {
    Page created = createMarkdownNote("mdTranslated", SOURCE_V1);
    for (String lang : new String[] { "fr", "es_ES" }) {
      Page translation = noteService.getNoteById(created.getId());
      translation.setLang(lang);
      translation.setMarkdownContent(SOURCE_FR);
      translation.setContent(CLIENT_HTML);
      noteService.createVersionOfNote(translation, ROOT.getUserId());

      Page titleOnly = noteService.getNoteById(created.getId());
      titleOnly.setLang(lang);
      titleOnly.setTitle("Titre " + lang);
      titleOnly.setMarkdownContent(null);
      noteService.createVersionOfNote(titleOnly, ROOT.getUserId());

      PageVersion published = dataStorage.getPublishedVersionByPageIdAndLang(Long.valueOf(created.getId()), lang);
      assertEquals(lang, SOURCE_FR, published.getMarkdownContent());
      assertEquals(lang, NoteMarkdownRenderer.render(SOURCE_FR), published.getContent());
      assertEquals(lang, SOURCE_FR, noteService.getNoteByIdAndLang(Long.valueOf(created.getId()), lang).getMarkdownContent());
      assertEquals(lang,
                   SOURCE_FR,
                   noteService.getNoteByIdAndLang(Long.valueOf(created.getId()), ROOT, "", lang).getMarkdownContent());
    }
    assertEquals(SOURCE_V1, noteService.getNoteById(created.getId()).getMarkdownContent());
  }

  /**
   * A blank language reads the default source, as a null one does.
   *
   * @throws Exception when the service fails
   */
  public void testBlankLanguageReadsDefaultSource() throws Exception {
    Page created = createMarkdownNote("mdBlankLang", SOURCE_V1);
    Page version = noteService.getNoteById(created.getId());
    version.setLang(" ");
    version.setMarkdownContent(null);
    version.setContent(CLIENT_HTML);
    noteService.createVersionOfNote(version, ROOT.getUserId());
    assertEquals(SOURCE_V1, version.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), version.getContent());
  }

  /**
   * A restore takes the source and the HTML of the stored version, whatever
   * the caller's note holds.
   *
   * @throws Exception when the service fails
   */
  public void testRestoreTakesStoredVersion() throws Exception {
    Page created = createMarkdownNote("mdRestore", SOURCE_V1);
    Page toSave = noteService.getNoteById(created.getId());
    toSave.setMarkdownContent(SOURCE_V2);
    noteService.updateNote(toSave, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);
    noteService.createVersionOfNote(toSave, ROOT.getUserId());

    Page request = noteService.getNoteById(created.getId());
    request.setContent(CLIENT_HTML);
    request.setMarkdownContent("client source");
    noteService.restoreVersionOfNote("1", request, ROOT.getUserId());

    Page restored = noteService.getNoteById(created.getId());
    assertEquals(SOURCE_V1, restored.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), restored.getContent());
    PageVersion latest = dataStorage.getPublishedVersionByPageIdAndLang(Long.valueOf(created.getId()), null);
    assertEquals(SOURCE_V1, latest.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), latest.getContent());
  }

  /**
   * A draft of a new Markdown note stores the rendering of its source; an
   * update with no source keeps the draft's stored source.
   *
   * @throws Exception when the service fails
   */
  public void testDraftOfNewNote() throws Exception {
    DraftPage draft = new DraftPage();
    draft.setTitle("Markdown draft");
    draft.setSyntax(NoteConstants.MARKDOWN_SYNTAX);
    draft.setMarkdownContent(SOURCE_V1);
    draft.setContent(CLIENT_HTML);
    long userIdentityId = Long.parseLong(identityManager.getOrCreateUserIdentity(ROOT.getUserId()).getId());
    DraftPage created = noteService.createDraftForNewPage(draft, new Date().getTime(), userIdentityId);
    DraftPage stored = noteService.getDraftNoteById(created.getId());
    assertEquals(SOURCE_V1, stored.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), stored.getContent());

    stored.setMarkdownContent(null);
    stored.setContent(CLIENT_HTML);
    stored.setSyntax(null);
    noteService.updateDraftForNewPage(stored, new Date().getTime(), userIdentityId);
    DraftPage updated = noteService.getDraftNoteById(created.getId());
    assertEquals(NoteConstants.MARKDOWN_SYNTAX, updated.getSyntax());
    assertEquals(SOURCE_V1, updated.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), updated.getContent());

    updated.setMarkdownContent(SOURCE_V2);
    noteService.updateDraftForNewPage(updated, new Date().getTime(), userIdentityId);
    assertEquals(SOURCE_V2, noteService.getDraftNoteById(created.getId()).getMarkdownContent());
  }

  /**
   * A draft of an existing Markdown note is Markdown whatever the request's
   * syntax; with no source it starts from the note's source in the draft's
   * language; an update stores the rendering of its new source.
   *
   * @throws Exception when the service fails
   */
  public void testDraftOfExistingNote() throws Exception {
    Page target = noteService.getNoteById(createMarkdownNote("mdDraftTarget", SOURCE_V1).getId());
    DraftPage draft = new DraftPage();
    draft.setTitle("Draft of target");
    draft.setContent(CLIENT_HTML);
    long now = new Date().getTime();
    DraftPage created = noteService.createDraftForExistPage(draft, target, null, now, ROOT.getUserId());
    DraftPage stored = noteService.getDraftNoteById(created.getId());
    assertEquals(NoteConstants.MARKDOWN_SYNTAX, stored.getSyntax());
    assertEquals(SOURCE_V1, stored.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), stored.getContent());

    stored.setMarkdownContent(SOURCE_V2);
    stored.setContent(CLIENT_HTML);
    noteService.updateDraftForExistPage(stored, target, null, now, ROOT.getUserId());
    DraftPage updated = noteService.getDraftNoteById(created.getId());
    assertEquals(SOURCE_V2, updated.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V2), updated.getContent());
  }

  /**
   * A request claiming Markdown on a draft of a rich-text note keeps the
   * note's format.
   *
   * @throws Exception when the service fails
   */
  public void testDraftOfRichTextNoteStaysRichText() throws Exception {
    Page note = new Page("richTarget", "richTarget");
    note.setContent("<p>rich</p>");
    Page target = noteService.getNoteById(noteService.createNote(portalWiki, "Home", note, ROOT).getId());
    DraftPage draft = new DraftPage();
    draft.setTitle("Draft");
    draft.setContent("<p>draft</p>");
    draft.setSyntax(NoteConstants.MARKDOWN_SYNTAX);
    draft.setMarkdownContent(SOURCE_V1);
    DraftPage created = noteService.createDraftForExistPage(draft, target, null, new Date().getTime(), ROOT.getUserId());
    DraftPage stored = noteService.getDraftNoteById(created.getId());
    assertEquals(target.getSyntax(), stored.getSyntax());
    assertNull(stored.getMarkdownContent());
    assertEquals("<p>draft</p>", stored.getContent());
  }

  /**
   * Creates a Markdown note under the notebook's home, sending hostile
   * content beside the source.
   *
   * @param name the note name and title
   * @param source the Markdown source
   * @return the created note
   * @throws Exception when the service fails
   */
  private Page createMarkdownNote(String name, String source) throws Exception {
    Page note = new Page(name, name);
    note.setSyntax(NoteConstants.MARKDOWN_SYNTAX);
    note.setMarkdownContent(source);
    note.setContent(CLIENT_HTML);
    return noteService.createNote(portalWiki, "Home", note, ROOT);
  }
}
