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

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.exoplatform.commons.file.model.FileItem;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.attachment.AttachmentService;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.spi.SpaceService;
import org.exoplatform.upload.UploadResource;
import org.exoplatform.upload.UploadService;
import org.exoplatform.wiki.jpa.BaseTest;
import org.exoplatform.wiki.model.DraftPage;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.model.PageVersion;
import org.exoplatform.wiki.model.Wiki;
import org.exoplatform.wiki.service.plugin.WikiDraftPageAttachmentPlugin;
import org.exoplatform.wiki.service.plugin.WikiPageAttachmentPlugin;
import org.exoplatform.wiki.storage.NoteDataStorage;
import org.exoplatform.wiki.utils.NoteConstants;

import io.meeds.notes.model.NotePageProperties;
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

  private Object                originalUploadService;

  private static final String   ATTACHMENTS = "/portal/rest/v1/social/attachments/";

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
    originalUploadService = uploadServiceField().get(noteService);
  }

  /**
   * Puts the container's upload service back into the note service.
   *
   * @throws Exception when the field cannot be written
   */
  @Override
  public void tearDown() throws Exception {
    uploadServiceField().set(noteService, originalUploadService);
    super.tearDown();
  }

  /**
   * An image uploaded in the editor of an existing note is attached once; its
   * target becomes the attachment URL in the source and the HTML; saving the
   * stored source again attaches nothing more.
   *
   * @throws Exception when the service fails
   */
  public void testUploadOnUpdateIsAttachedOnce() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    bindMockedUploadService();
    Page created = createMarkdownNote("mdUpload", SOURCE_V1);
    Page toSave = noteService.getNoteById(created.getId());
    toSave.setMarkdownContent("![cat](upload:u1)\n");
    noteService.updateNote(toSave, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);

    List<String> fileIds = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, created.getId());
    assertEquals(1, fileIds.size());
    String url = ATTACHMENTS + WikiPageAttachmentPlugin.OBJECT_TYPE + "/" + created.getId() + "/" + fileIds.get(0);
    Page stored = noteService.getNoteById(created.getId());
    assertEquals("![cat](" + url + ")\n", stored.getMarkdownContent());
    assertTrue(stored.getContent().contains("<img src=\"" + url + "\""));

    for (int i = 0; i < 2; i++) {
      Page again = noteService.getNoteById(created.getId());
      noteService.updateNote(again, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);
    }
    assertEquals(fileIds, attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, created.getId()));
    assertEquals("![cat](" + url + ")\n", noteService.getNoteById(created.getId()).getMarkdownContent());
  }

  /**
   * A note created from a draft whose image was uploaded points, in source
   * and HTML, at the note's own attachment, moved from the draft; saving it
   * twice keeps exactly one attachment.
   *
   * @throws Exception when the service fails
   */
  public void testNoteFromDraftPointsAtItsOwnAttachment() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    bindMockedUploadService();
    DraftPage draft = new DraftPage();
    draft.setTitle("mdDraftImage");
    draft.setSyntax(NoteConstants.MARKDOWN_SYNTAX);
    draft.setMarkdownContent("![cat](upload:u2)\n");
    draft.setAttachmentObjectType(WikiDraftPageAttachmentPlugin.OBJECT_TYPE);
    draft = noteService.createDraftForNewPage(draft, new Date().getTime(), identityId(ROOT));
    List<String> draftFileIds = attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, draft.getId());
    assertEquals(1, draftFileIds.size());
    String draftUrl = ATTACHMENTS + WikiDraftPageAttachmentPlugin.OBJECT_TYPE + "/" + draft.getId() + "/" + draftFileIds.get(0);
    assertEquals("![cat](" + draftUrl + ")\n", noteService.getDraftNoteById(draft.getId()).getMarkdownContent());

    Page note = new Page("mdFromDraft", "mdFromDraft");
    note.setSyntax(NoteConstants.MARKDOWN_SYNTAX);
    note.setMarkdownContent(noteService.getDraftNoteById(draft.getId()).getMarkdownContent());
    note.setProperties(new NotePageProperties(Long.parseLong(draft.getId()), null, null, false, false, true));
    Page created = noteService.createNote(portalWiki, "Home", note, ROOT);

    String noteUrl = ATTACHMENTS + WikiPageAttachmentPlugin.OBJECT_TYPE + "/" + created.getId() + "/" + draftFileIds.get(0);
    for (int i = 0; i < 2; i++) {
      Page again = noteService.getNoteById(created.getId());
      noteService.updateNote(again, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);
    }
    Page stored = noteService.getNoteById(created.getId());
    assertEquals("![cat](" + noteUrl + ")\n", stored.getMarkdownContent());
    assertTrue(stored.getContent().contains("<img src=\"" + noteUrl + "\""));
    assertEquals(draftFileIds, attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, created.getId()));
    assertTrue(attachmentService.getAttachmentFileIds(WikiDraftPageAttachmentPlugin.OBJECT_TYPE, draft.getId()).isEmpty());
  }

  /**
   * An image attached to another note is copied to this one and its target
   * rewritten to the copy.
   *
   * @throws Exception when the service fails
   */
  public void testCopiedImageIsAttachedAsACopy() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    Page sourceNote = createMarkdownNote("mdImageSource", SOURCE_V1);
    String fileId = attachImage(WikiPageAttachmentPlugin.OBJECT_TYPE, sourceNote.getId());
    Page target = noteService.getNoteById(createMarkdownNote("mdImageTarget", SOURCE_V1).getId());
    target.setMarkdownContent("![copy](" + ATTACHMENTS + "wikiPage/" + sourceNote.getId() + "/" + fileId + ")\n");
    noteService.updateNote(target, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);

    List<String> targetFileIds = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, target.getId());
    assertEquals(1, targetFileIds.size());
    assertFalse(fileId.equals(targetFileIds.get(0)));
    assertEquals("![copy](" + ATTACHMENTS + "wikiPage/" + target.getId() + "/" + targetFileIds.get(0) + ")\n",
                 noteService.getNoteById(target.getId()).getMarkdownContent());
  }

  /**
   * An upload id whose upload is gone stays in the source, renders no image,
   * and throws nothing.
   *
   * @throws Exception when the service fails
   */
  public void testGoneUploadStaysInPlace() throws Exception {
    UploadService uploadService = mock(UploadService.class);
    when(uploadService.getUploadResource(eq("gone"))).thenReturn(null);
    uploadServiceField().set(noteService, uploadService);
    Page target = noteService.getNoteById(createMarkdownNote("mdGoneUpload", SOURCE_V1).getId());
    target.setMarkdownContent("![x](upload:gone)\n");
    noteService.updateNote(target, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);
    Page stored = noteService.getNoteById(target.getId());
    assertEquals("![x](upload:gone)\n", stored.getMarkdownContent());
    assertFalse(stored.getContent().contains("<img"));
  }

  /**
   * A translation saved with a newly uploaded image gets it attached to the
   * note, its version pointing at the attachment.
   *
   * @throws Exception when the service fails
   */
  public void testTranslationUploadIsAttached() throws Exception {
    AttachmentService attachmentService = registerNoteAttachmentPlugins();
    bindMockedUploadService();
    Page created = createMarkdownNote("mdTranslationUpload", SOURCE_V1);
    Page translation = noteService.getNoteById(created.getId());
    translation.setLang("fr");
    translation.setMarkdownContent("![chat](upload:u3)\n");
    noteService.createVersionOfNote(translation, ROOT.getUserId());

    List<String> fileIds = attachmentService.getAttachmentFileIds(WikiPageAttachmentPlugin.OBJECT_TYPE, created.getId());
    assertEquals(1, fileIds.size());
    String url = ATTACHMENTS + WikiPageAttachmentPlugin.OBJECT_TYPE + "/" + created.getId() + "/" + fileIds.get(0);
    PageVersion published = dataStorage.getPublishedVersionByPageIdAndLang(Long.valueOf(created.getId()), "fr");
    assertEquals("![chat](" + url + ")\n", published.getMarkdownContent());
    assertTrue(published.getContent().contains("<img src=\"" + url + "\""));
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
   * An unchecked task stays unchecked from the created note through a draft
   * and an edit of other text to the saved note and its view, beside a
   * checked one.
   *
   * @throws Exception when the service fails
   */
  public void testUncheckedTaskStaysUnchecked() throws Exception {
    String source = "- [x] done item\n- [ ] open item\n";
    String edited = source + "\nMore text.\n";
    Page target = noteService.getNoteById(createMarkdownNote("mdTasks", source).getId());
    long now = new Date().getTime();
    DraftPage draft = new DraftPage();
    draft.setTitle("mdTasks");
    DraftPage created = noteService.createDraftForExistPage(draft, target, null, now, ROOT.getUserId());
    DraftPage loaded = noteService.getDraftNoteById(created.getId());
    assertEquals(source, loaded.getMarkdownContent());

    loaded.setMarkdownContent(edited);
    noteService.updateDraftForExistPage(loaded, target, null, now, ROOT.getUserId());
    Page toSave = noteService.getNoteById(target.getId());
    toSave.setMarkdownContent(noteService.getDraftNoteById(created.getId()).getMarkdownContent());
    toSave.setContent(CLIENT_HTML);
    noteService.updateNote(toSave, PageUpdateType.EDIT_PAGE_CONTENT, ROOT);

    Page stored = noteService.getNoteById(target.getId());
    assertEquals(edited, stored.getMarkdownContent());
    String html = stored.getContent();
    assertTrue(html.contains("note-task-marker note-task-checked\">☑</span> done item"));
    assertTrue(html.contains("note-task-marker note-task-unchecked\">☐</span> open item"));
    assertEquals(1, html.split("note-task-checked", -1).length - 1);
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
   * A summary change on a Markdown translation, as the MCP set_note_summary
   * tool makes it (the note read in that language, its properties set, a
   * version created), versions that translation's own source, byte-identical.
   * set_note_cover and remove_note_cover write the version through the same
   * calls.
   *
   * @throws Exception when the service fails
   */
  public void testPropertiesChangeOnTranslationKeepsItsSource() throws Exception {
    Page created = createMarkdownNote("mdTranslationSummary", SOURCE_V1);
    Page translation = noteService.getNoteById(created.getId());
    translation.setLang("fr");
    translation.setMarkdownContent(SOURCE_FR);
    noteService.createVersionOfNote(translation, ROOT.getUserId());

    Page read = noteService.getNoteByIdAndLang(Long.valueOf(created.getId()), ROOT, null, "fr");
    NotePageProperties properties = new NotePageProperties();
    properties.setNoteId(Long.parseLong(created.getId()));
    properties.setSummary("un résumé");
    read.setProperties(properties);
    read.setLang("fr");
    noteService.createVersionOfNote(read, ROOT.getUserId(), true);

    PageVersion published = dataStorage.getPublishedVersionByPageIdAndLang(Long.valueOf(created.getId()), "fr");
    assertEquals(SOURCE_FR, published.getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_FR), published.getContent());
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
    long userIdentityId = identityId(ROOT);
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
   * Registers the note attachment plugins the webapp's configuration
   * registers, which the test container lacks.
   *
   * @return the attachment service
   */
  private AttachmentService registerNoteAttachmentPlugins() {
    AttachmentService attachmentService = getContainer().getComponentInstanceOfType(AttachmentService.class);
    SpaceService spaceService = getContainer().getComponentInstanceOfType(SpaceService.class);
    attachmentService.addPlugin(new WikiPageAttachmentPlugin(noteService, spaceService));
    attachmentService.addPlugin(new WikiDraftPageAttachmentPlugin(noteService, spaceService));
    return attachmentService;
  }

  /**
   * Binds an upload service whose every upload is a complete PNG.
   *
   * @throws Exception when the field cannot be written
   */
  private void bindMockedUploadService() throws Exception {
    UploadService uploadService = mock(UploadService.class);
    UploadResource uploadResource = mock(UploadResource.class);
    when(uploadResource.getUploadedSize()).thenReturn(12548d);
    when(uploadResource.getStatus()).thenReturn(UploadResource.UPLOADED_STATUS);
    when(uploadResource.getStoreLocation()).thenReturn(getClass().getResource("/images/John.png").getPath());
    when(uploadService.getUploadResource(anyString())).thenReturn(uploadResource);
    uploadServiceField().set(noteService, uploadService);
  }

  /**
   * Returns the note service's upload service field, made accessible.
   *
   * @return the field
   * @throws Exception when the field does not exist
   */
  private Field uploadServiceField() throws Exception {
    Field field = noteService.getClass().getDeclaredField("uploadService");
    field.setAccessible(true);
    return field;
  }

  /**
   * Attaches a stored image file to an object, as root.
   *
   * @param objectType the attachment object type
   * @param objectId the object id
   * @return the file id
   * @throws Exception when the file or the attachment fails
   */
  private String attachImage(String objectType, String objectId) throws Exception {
    byte[] content = new byte[] { 1, 2, 3 };
    FileItem fileItem = getContainer().getComponentInstanceOfType(FileService.class)
                                      .writeFile(new FileItem(null,
                                                              "image.png",
                                                              "image/png",
                                                              "attachment",
                                                              content.length,
                                                              new Date(),
                                                              ROOT.getUserId(),
                                                              false,
                                                              new ByteArrayInputStream(content)));
    String fileId = String.valueOf(fileItem.getFileInfo().getId());
    getContainer().getComponentInstanceOfType(AttachmentService.class)
                  .createAttachment(fileId, objectType, objectId, null, identityId(ROOT), Collections.emptyMap());
    return fileId;
  }

  /**
   * Returns a user's social identity id.
   *
   * @param identity the user
   * @return the identity id
   */
  private long identityId(Identity identity) {
    return Long.parseLong(identityManager.getOrCreateUserIdentity(identity.getUserId()).getId());
  }

  /**
   * An import in update mode never changes a Markdown note's content, which
   * changes through its source only: a tree holding a note of the same name
   * with other HTML creates no version, and a new title versions the stored
   * source, byte-identical (EXO-96501).
   *
   * @throws Exception when the service fails
   */
  public void testImportUpdateNeverVersionsTheHtmlOfAMarkdownNote() throws Exception {
    Page created = createMarkdownNote("mdImport", SOURCE_V1);
    Long noteId = Long.valueOf(created.getId());
    String version = dataStorage.getPublishedVersionByPageIdAndLang(noteId, null).getName();

    noteService.importNotes(List.of(writeImportFile(created.getName(), "mdImport", "<p>another rendering</p>")), portalWiki.getWikiHome(), "update", ROOT);

    assertEquals(version, dataStorage.getPublishedVersionByPageIdAndLang(noteId, null).getName());
    assertEquals(SOURCE_V1, noteService.getNoteById(created.getId()).getMarkdownContent());
    assertEquals(NoteMarkdownRenderer.render(SOURCE_V1), noteService.getNoteById(created.getId()).getContent());

    noteService.importNotes(List.of(writeImportFile(created.getName(), "New title", "<p>another rendering</p>")), portalWiki.getWikiHome(), "update", ROOT);

    assertEquals("New title", noteService.getNoteById(created.getId()).getTitle());

    PageVersion latest = dataStorage.getPublishedVersionByPageIdAndLang(noteId, null);
    assertFalse(version.equals(latest.getName()));
    assertEquals(SOURCE_V1, latest.getMarkdownContent());
    assertEquals(SOURCE_V1, noteService.getNoteById(created.getId()).getMarkdownContent());
  }

  /**
   * A Markdown note read from an export is imported as a rich-text note
   * holding its exported HTML, as a new note and over a stored Markdown note:
   * the export carries no source, and a Markdown note rendered from none
   * would be saved empty (EXO-96501).
   *
   * @throws Exception when the service fails
   */
  public void testImportOfAnExportedMarkdownNoteKeepsItsHtmlAsRichText() throws Exception {
    noteService.importNotes(List.of(writeImportFile(Map.of("name", "mdExported",
                                                           "title", "mdExported",
                                                           "content", "<p>exported rendering</p>",
                                                           "syntax", NoteConstants.MARKDOWN_SYNTAX))),
                            portalWiki.getWikiHome(),
                            "update",
                            ROOT);

    Page imported = noteService.getNoteOfNoteBookByName(portalWiki.getType(), portalWiki.getOwner(), "mdExported");
    assertFalse(noteService.isMarkdown(imported));
    assertNull(imported.getMarkdownContent());
    assertTrue(imported.getContent().contains("exported rendering"));

    Page stored = createMarkdownNote("mdOverwritten", SOURCE_V1);
    noteService.importNotes(List.of(writeImportFile(Map.of("name", stored.getName(),
                                                           "title", "mdOverwritten",
                                                           "content", "<p>exported rendering</p>",
                                                           "syntax", NoteConstants.MARKDOWN_SYNTAX))),
                            portalWiki.getWikiHome(),
                            "overwrite",
                            ROOT);

    // the overwrite deletes the stored note and creates the imported one, under a name of its own
    Page overwritten = noteService.getChildrenNoteOf(portalWiki.getWikiHome(), false, false)
                                  .stream()
                                  .filter(child -> "mdOverwritten".equals(child.getTitle()) && !child.getId().equals(stored.getId()))
                                  .findFirst()
                                  .orElse(null);
    assertNotNull(overwritten);
    assertFalse(noteService.isMarkdown(overwritten));
    assertTrue(overwritten.getContent().contains("exported rendering"));
  }

  /**
   * Writes an export file holding one note, given as its exported fields.
   *
   * @param exportedNote the note's fields, as an export writes them
   * @return the file's path
   * @throws Exception when the file cannot be written
   */
  private String writeImportFile(Map<String, Object> exportedNote) throws Exception {
    File file = File.createTempFile("notesExport_md", ".json");
    file.deleteOnExit();
    new ObjectMapper().writeValue(file, Map.of("version", 1, "exportDate", 0, "notes", List.of(exportedNote)));
    return file.getPath();
  }

  /**
   * Writes an export file holding one note, as an import reads it.
   *
   * @param name the imported note's name: the stored note's, for an update
   * @param title the imported note's title
   * @param content the imported note's HTML
   * @return the file's path
   * @throws Exception when the file cannot be written
   */
  private String writeImportFile(String name, String title, String content) throws Exception {
    File file = File.createTempFile("notesExport_md", ".json");
    file.deleteOnExit();
    Page imported = new Page(name, title);
    imported.setContent(content);
    new ObjectMapper().writeValue(file,
                                  Map.of("version", 1, "exportDate", 0, "notes", List.of(Map.of("name", imported.getName(), "title", imported.getTitle(), "content", imported.getContent()))));
    return file.getPath();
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
