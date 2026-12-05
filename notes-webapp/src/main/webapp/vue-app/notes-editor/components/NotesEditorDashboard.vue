<!--

 This file is part of the Meeds project (https://meeds.io/).

 Copyright (C) 2020 - 2023 Meeds Association contact@meeds.io

 This program is free software; you can redistribute it and/or
 modify it under the terms of the GNU Lesser General Public
 License as published by the Free Software Foundation; either
 version 3 of the License, or (at your option) any later version.
 This program is distributed in the hope that it will be useful,
 but WITHOUT ANY WARRANTY; without even the implied warranty of
 MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 Lesser General Public License for more details.

 You should have received a copy of the GNU Lesser General Public License
 along with this program; if not, write to the Free Software Foundation,
 Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.

-->
<template>
  <v-app class="notesEditor">
    <note-full-rich-editor
      ref="editor"
      :note="note"
      :draft-saving-status="draftSavingStatus"
      :note-id-param="noteId"
      :post-key="postKey"
      :body-placeholder="notesBodyPlaceholder"
      :title-placeholder="notesTitlePlaceholder"
      :form-title="noteFormTitle"
      :app-name="appName"
      :web-page-note="webPageNote"
      :web-page-url="webPageUrl"
      :languages="languages"
      :translations="translations"
      :selected-language="selectedLanguage"
      :lang-button-tooltip-text="langButtonTooltipText"
      :publish-button-text="$t('notes.button.publish')"
      :editor-icon="editorIcon"
      :space-group-id="`/spaces/${spaceGroupId}`"
      :target-space-id="targetSpaceId"
      fill-from-content
      :note-space-id="noteSpaceId"
      :space-resolved="noteSpaceResolved"
      :suggester-space-url="spaceGroupId"
      :save-button-icon="saveButtonIcon"
      :is-mobile="isMobile"
      :save-button-disabled="saveOrUpdateDisabled"
      :editor-body-input-ref="'notesContent'"
      :editor-title-input-ref="'noteTitle'"
      :can-redact="canRedact"
      :is-posting="postingNote"
      :markdown="markdown"
      @open-treeview="openTreeView"
      @post-note="postNote"
      @auto-save="autoSave"
      @editor-ready="editorReady"
      @update-data="updateNoteData"
      @editor-closed="editorClosed" />
    <note-treeview-drawer
      ref="noteTreeview"
      :settings="{isEditMode: true}"
      @closed="closePluginsDrawer()" />
    <div
      v-for="(extension, i) in noteEditorExtensions"
      :key="i">
      <extension-registry-component
        :component="extension"
        element="div" />
    </div>
  </v-app>
</template>
<script>
export default {
  data() {
    return {
      lang: eXo.env.portal.language,
      dateTimeFormat: {
        year: 'numeric',
        month: 'long',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      },
      originalNote: {},
      note: {
        id: '',
        title: '',
        content: '',
        parentPageId: '',
        properties: {}
      },
      actualNote: {
        id: '',
        title: '',
        content: '',
        parentPageId: '',
        properties: {}
      },
      alert: false,
      alertType: '',
      message: '',
      noteId: '',
      parentPageId: '',
      appName: 'notes',
      notesTitlePlaceholder: `${this.$t('notes.title.placeholderContentInput')}*`,
      notesBodyPlaceholder: `${this.$t('notes.body.placeholderContentInput')}`,
      spaceId: '',
      noteFormTitle: '',
      postingNote: false,
      savingDraft: false,
      initDone: false,
      initActualNoteDone: false,
      draftSavingStatus: '',
      autoSaveDelay: 1000,
      titleMaxLength: 1000,
      saveDraft: '',
      postKey: 1,
      navigationLabel: `${this.$t('notes.label.Navigation')}`,
      noteNavigationDisplayed: false,
      spaceGroupId: null,
      targetSpaceId: null,
      noteSpaceId: null,
      noteSpaceResolved: false,
      noteSpaceFromNote: false,
      oembedMinWidth: 300,
      selectedLanguage: null,
      translations: null,
      languages: [],
      allLanguages: null,
      newDraft: false,
      spaceDisplayName: null,
      noteEditorExtensions: null,
      snackbarExtensions: null,
      editor: null,
      loadedNote: null,
      draftNote: null,
      instanceReady: false,
      initialized: false,
      editorIcon: 'fas fa-clipboard',
      saveButtonIcon: 'fas fa-save',
      translationSwitch: false,
      newTranslation: false,
      wikiDraftObjectType: 'wikiDraft',
      wikiPageObjectType: 'wikiPage',
      autosaveProcessedFromEditorExtension: false,
      extensionDataUpdated: false,
      canRedact: null,
      markdownSyntax: 'markdown/1.0',
      uploadScheme: 'upload:',
      editorInitRequested: false,
      // a draft opened by its own address, kept until the Markdown editor is ready
      openedDraft: null,
      // whether the note is a Markdown note: from the address for a new note,
      // else from the note or draft read
      markdown: false,
      syntaxResolved: false
    };
  },
  computed: {
    saveOrUpdateDisabled() {
      return this.notValidTitle || this.postingNote || (this.noteNotModified
                                && !this.propertiesModified && !this.draftNote && !this.note.draftPage) || this.savingDraft;
    },
    notValidTitle() {
      return !this.webPageNote && (!this.note?.title || this.note?.title?.length < 1 || this.note?.title?.length > this.titleMaxLength);
    },
    noteNotModified() {
      return this.note?.title === this.originalNote?.title && this.$noteUtils.isSameContent(this.note?.content, this.originalNote?.content);
    },
    propertiesModified() {
      return JSON.stringify(this.note?.properties) !== JSON.stringify(this.originalNote?.properties);
    },
    featuredImageUpdated() {
      return this.note?.properties?.featuredImage?.uploadId || this.note?.properties?.featuredImage?.toDelete;
    },
    langButtonTooltipText() {
      if (this.noteId) {
        return this.$t('notes.label.button.translations.options');
      } else {
        return this.$t('notes.message.firstVersionShouldBeCreated');
      }
    },
    initCompleted() {
      return this.initDone && ((this.initActualNoteDone || this.noteId) || (this.initActualNoteDone || !this.noteId)) ;
    },
    urlParams() {
      return window.location.search && new URLSearchParams(window.location.search) || null;
    },
    webPageNote() {
      return this.urlParams?.get?.('webPageNote') === 'true';
    },
    webPageUrl() {
      return this.urlParams?.get?.('webPageUrl');
    },
    notePageUri() {
      return this.urlParams?.get?.('notePageUri') || 'dashboard/notes';
    },
    isMobile() {
      return this.$vuetify.breakpoint.width < 960;
    }
  },
  watch: {
    /**
     * Reads the note's space from the note once it is loaded, when the page's
     * address named none.
     *
     * @returns {void}
     */
    'note.wikiOwner': function () {
      this.noteSpaceFromLoadedNote();
    },
    /**
     * Same, when the note's kind of notebook is known.
     *
     * @returns {void}
     */
    'note.wikiType': function () {
      this.noteSpaceFromLoadedNote();
    },
    'note.title'() {
      if (this.note?.title !== this.actualNote.title ) {
        this.autoSave();
      }
    },
    draftNote() {
      if (!this.draftNote) {
        this.$root.$emit('close-alert-message');
      }
    },
    'note.content'() {
      if (!this.$noteUtils.isSameContent(this.note?.content, this.actualNote?.content)) {
        this.autoSave();
      }
    },
    canRedact() {
      this.initEditor();
    },
    syntaxResolved() {
      this.initEditor();
    }
  },
  created() {
    this.refreshTranslationExtensions();
    document.addEventListener('automatic-translation-extensions-updated', () => {
      this.refreshTranslationExtensions();
    });
    document.addEventListener('note-editor-extensions-data-updated', (evt) => this.processAutoSaveFromEditorExtension(evt));
    this.getAvailableLanguages();
    window.addEventListener('beforeunload', () => {
      if (!this.postingNote && this.note.draftPage && this.note.id) {
        this.saveDraftFromLocalStorage();
      }
    });
    const queryPath = window.location.search;
    const urlParams = new URLSearchParams(queryPath);
    if (urlParams.has('appName')) {
      this.appName = urlParams.get('appName');
    }
    if (urlParams.has('translation')) {
      this.selectedLanguage = urlParams.get('translation');
    }
    this.markdown = urlParams.get('syntax') === 'markdown';
    this.syntaxResolved = !urlParams.has('noteId');
    if (urlParams.has('noteId')) {
      this.noteId = urlParams.get('noteId');
      const isDraft = urlParams.has('isDraft') && urlParams.get('isDraft') === 'true';
      // a note that cannot be read opens the rich-text editor, as before
      const read = isDraft ? this.getDraftNote(this.noteId) : this.getNote(this.noteId);
      read.finally(() => this.resolveSyntax(null));
    } else {
      this.initActualNoteDone=true;
    }
    if (urlParams.has('parentNoteId')) {
      const parentNoteId = urlParams.get('parentNoteId');
      this.parentPageId = parentNoteId === 'null' ? null : parentNoteId;
      this.spaceId = urlParams.get('spaceId');
      this.spaceGroupId  = urlParams.get('spaceGroupId');
      this.spaceDisplayName  = urlParams.get('spaceName');
      this.note.parentPageId = this.parentPageId;
    }
    this.retrieveSpaceInformation(this.spaceGroupId);
    this.resolveNoteSpace(urlParams.get('spaceGroupId'));
    if (urlParams.has('owner')) {
      this.note.wikiOwner = urlParams.get('owner');
    }
    if (urlParams.has('type')) {
      this.note.wikiType = urlParams.get('type');
    }
    this.displayFormTitle(urlParams);
    this.$root.$on('show-alert', this.displayMessage);
    this.$root.$on('display-treeview-items', filter => {
      if ( urlParams.has('noteId') ) {
        this.openTreeView(urlParams.get('noteId'), 'includePages', null, filter);
      } else if (urlParams.has('parentNoteId')) {
        this.openTreeView(urlParams.get('parentNoteId'), 'includePages', null, filter);
      }
    });
    this.$root.$on('add-translation', this.addTranslation);
    this.$root.$on('lang-translation-changed', this.changeTranslation);
    this.$root.$on('delete-lang-translation', this.deleteTranslation);

    document.addEventListener('note-navigation-plugin', () => {
      this.$root.$emit('show-alert', {
        type: 'error',
        message: this.$t('notes.message.manualChild')
      });
    });
    this.$root.$on('save-draft', this.autoSave);
  },
  methods: {
    /**
     * Reads a space by its group once per editor, whoever asks it: the
     * editor's own space information and the note's Properties share the
     * same request.
     *
     * @param {string} groupId the space's group
     * @returns {Promise<object>} the space
     */
    getSpaceByGroupId(groupId) {
      if (!this.spaceRequests) {
        this.spaceRequests = new Map();
      }
      if (!this.spaceRequests.has(groupId)) {
        this.spaceRequests.set(groupId, this.$spaceService.getSpaceByGroupId(groupId));
      }
      return this.spaceRequests.get(groupId);
    },
    /**
     * Reads the space of the note being edited for its Properties, from the
     * page's address whatever opened the editor (a new note, an edit, a
     * duplicate): the space stays unknown while it is read, and when it
     * cannot be read. The note page sends an empty group for a note outside
     * spaces; an address with no group at all (a hand-made or older link)
     * leaves the space to the note itself, once loaded or once its first
     * draft is saved (noteSpaceFromNote), and unknown until then.
     *
     * @param {string} groupId the space group the address names, if any
     * @returns {void}
     */
    resolveNoteSpace(groupId) {
      this.noteSpaceId = null;
      if (groupId === '') {
        this.noteSpaceFromNote = false;
        this.noteSpaceResolved = true;
        return;
      }
      if (!groupId || groupId === 'null' || groupId === 'undefined') {
        this.noteSpaceFromNote = true;
        this.noteSpaceResolved = false;
        this.noteSpaceFromLoadedNote();
        return;
      }
      this.noteSpaceFromNote = false;
      this.noteSpaceResolved = false;
      this.getSpaceByGroupId(groupId)
        .then(space => {
          this.noteSpaceId = space?.id || null;
          this.noteSpaceResolved = !!space?.id;
        })
        .catch(() => this.noteSpaceResolved = false);
    },
    /**
     * Reads the note's space from the note itself when the page's address
     * named none: a space note's group is read as the address's would be, a
     * note of any other notebook (personal, portal) is outside spaces, and a
     * note whose notebook is not known yet leaves the space unknown.
     *
     * @returns {void}
     */
    noteSpaceFromLoadedNote() {
      if (!this.noteSpaceFromNote) {
        return;
      }
      if (this.note?.wikiType === 'group' && this.note?.wikiOwner) {
        this.noteSpaceFromNote = false;
        this.resolveNoteSpace(this.note.wikiOwner);
      } else if (this.note?.wikiType && this.note.wikiType !== 'group') {
        this.noteSpaceResolved = true;
      }
    },
    /**
     * Reads the editor's space id and whether the user may redact in it,
     * through the request the note's Properties share; an editor opened with
     * no space group may redact.
     *
     * @param {string} groupId the space group of the editor, if any
     * @returns {void}
     */
    retrieveSpaceInformation(groupId) {
      if (!groupId) {
        this.canRedact = true;
        return;
      }
      this.getSpaceByGroupId(groupId).then((space) => {
        this.targetSpaceId = space?.id;
        this.canRedact = space.canRedactOnSpace;
      }).catch(() => {
        // a space that cannot be read leaves the editor closed, as before; resolveNoteSpace keeps the note's space unknown
      });
    },
    processAutoSaveFromEditorExtension(event) {
      if (event.detail.processAutoSave) {
        this.extensionDataUpdated = true;
        this.autosaveProcessedFromEditorExtension = true;
        this.draftSavingStatus = this.$t('notes.draft.savingDraftStatus');
        clearTimeout(this.saveDraft);
        const draftNote = this.fillDraftNote();
        if (!draftNote.title) {
          draftNote.title = this.$t('notes.untitled.title');
        }
        draftNote.lang = this.selectedLanguage;
        if (this.newDraft){
          draftNote.id = null;
        }
        if (draftNote.properties) {
          draftNote.properties.draft = true;
          if (this.newTranslation && !this.featuredImageUpdated) {
            draftNote.properties.featuredImage = {};
          }
        }
        this.$notesService.saveDraftNote(draftNote, this.parentPageId).then(savedDraftNote => {
          this.toEditedNote(savedDraftNote);
          this.refreshSavedSource(draftNote.markdownContent, savedDraftNote.content);
          this.actualNote = {
            id: savedDraftNote.id,
            name: savedDraftNote.name,
            title: savedDraftNote.title,
            content: savedDraftNote.content,
            author: savedDraftNote.author,
            owner: savedDraftNote.owner,
            properties: savedDraftNote.properties
          };
          this.newDraft=false;
          savedDraftNote.parentPageId = this.parentPageId;
          this.note = savedDraftNote;
          localStorage.setItem(`draftNoteId-${this.note.id}-${this.selectedLanguage}`, JSON.stringify(savedDraftNote));
          this.newTranslation = false;
        }).then(() => {
          this.savingDraft = false;
          setTimeout(() => {
            this.draftSavingStatus = this.$t('notes.draft.savedDraftStatus');
            if (this.autosaveProcessedFromEditorExtension) {
              document.dispatchEvent(new CustomEvent('note-draft-auto-save-done', {
                detail: {
                  draftId: this.note.id
                }
              }));
            }
            this.autosaveProcessedFromEditorExtension = false;
          }, this.autoSaveDelay);
        }).catch(e => {
          console.error('Error when creating draft note: ', e);
          this.$root.$emit('show-alert', {
            type: 'error',
            message: this.$t(`notes.message.${e.message}`)
          });
        });
      } else {
        this.draftSavingStatus = this.$t('notes.draft.savedDraftStatus');
      }
    },
    editorClosed() {
      window.close();
    },
    closePluginsDrawer() {
      this.$refs.editor.closePluginsDrawer();
    },
    openTreeView(noteId, source, includeDisplay, filter) {
      this.$notesService.getNoteById(noteId, this.selectedLanguage).then(note => {
        this.$refs.noteTreeview.open(note, source, includeDisplay, filter);
      });
    },
    init() {
      this.$refs.editor.initCKEditor();
    },
    /**
     * Opens the note's editor once both its writing rights and its format are
     * known: a Markdown note opens the Markdown editor.
     *
     * @returns {void}
     */
    initEditor() {
      if (this.canRedact !== null && this.syntaxResolved && !this.editorInitRequested) {
        this.editorInitRequested = true;
        this.$nextTick(() => this.$refs.editor?.initCKEditor());
      }
    },
    /**
     * Takes the format of a note or draft read from the server, before the
     * editor opens.
     *
     * @param {object} note the note or draft read
     * @returns {void}
     */
    resolveSyntax(note) {
      if (!this.syntaxResolved) {
        this.markdown = this.isMarkdownNote(note);
        this.syntaxResolved = true;
      }
    },
    /**
     * @param {object} note a note or draft
     * @returns {boolean} whether it is a Markdown note
     */
    isMarkdownNote(note) {
      return note?.syntax === this.markdownSyntax;
    },
    /**
     * Reads a note or draft the server returned as the editor holds it: the
     * body of a Markdown note is its source.
     *
     * @param {object} note the note or draft returned
     * @returns {object} the same note, its body set to its source
     */
    toEditedNote(note) {
      if (this.markdown && note) {
        // a response without the source keeps the one edited
        note.content = note.markdownContent ?? this.note?.content ?? '';
      }
      return note;
    },
    /**
     * Adds to a note or draft sent to the server its Markdown source and
     * format, for a Markdown note: the server renders its HTML.
     *
     * @param {object} note the note or draft to send
     * @returns {object} the same note
     */
    withMarkdown(note) {
      if (this.markdown) {
        note.markdownContent = this.note.content || '';
        note.syntax = this.markdownSyntax;
      }
      return note;
    },
    /**
     * Gives the images uploaded in the editor the attachment address the
     * server saved them under, leaving the rest of the editor as the user may
     * have kept typing: a later save then sends that address, not the upload
     * the server already took.
     *
     * @param {string} sentSource the source sent
     * @param {string} savedSource the source the server saved
     * @returns {void}
     */
    refreshSavedSource(sentSource, savedSource) {
      if (!this.markdown || !sentSource?.includes(this.uploadScheme)) {
        return;
      }
      const imageTargets = source => Array.from((source || '').matchAll(/!\[[^\]]*\]\(\s*<?([^)\s>]+)/g), match => match[1]);
      const sentTargets = imageTargets(sentSource);
      const savedTargets = imageTargets(savedSource);
      const savedSources = {};
      sentTargets.forEach((target, index) => {
        if (target.startsWith(this.uploadScheme) && savedTargets[index] && savedTargets[index] !== target) {
          savedSources[target] = savedTargets[index];
        }
      });
      if (Object.keys(savedSources).length) {
        this.$refs.editor?.replaceMarkdownImages(savedSources);
      }
    },
    editorReady(editor) {
      this.editor = editor;
      if (this.markdown) {
        this.actualNote.content = editor.getData();
        const readNote = this.draftNote || this.openedDraft || this.loadedNote;
        if (readNote?.id) {
          this.fillNote(readNote);
          this.displayDraftMessage();
          this.initActualNoteDone = true;
          this.newDraft = !this.draftNote && !this.openedDraft;
        }
        this.initDone = true;
        return;
      }
      this.actualNote.content = editor.getData();
      if (this.editor) {
        if (this.draftNote?.id || this.loadedNote?.id) {
          this.fillNote(this.draftNote || this.loadedNote);
          this.displayDraftMessage();
          this.initActualNoteDone = true;
          this.newDraft = !this.draftNote;
        }
        this.initDone = true;
        this.attachRemoveMentionClickHandler();
      }
    },
    attachRemoveMentionClickHandler() {
      const container = this.editor.document?.$;
      if (!container) {
        return;
      }
      container.querySelectorAll('.atwho-inserted').forEach((el) => {
        const removeBtn = el.querySelector('.remove');
        if (removeBtn) {
          removeBtn.addEventListener('click', function (event) {
            event.preventDefault();
            const parent = this.closest('[data-atwho-at-query]');
            if (parent) {
              parent.remove();
            }
          });
        }
      });
    },
    updateNoteData(noteObject) {
      this.translationSwitch = this.note?.lang !== noteObject?.lang;
      this.note.title = noteObject.title;
      this.note.content = noteObject.content;
      this.note.properties = noteObject.properties;
    },
    postNote() {
      this.postingNote = true;
      clearTimeout(this.saveDraft);
      const properties = this.note?.properties;
      if (properties) {
        properties.draft = this.note?.draftPage;
      }
      const note = {
        id: this.note?.draftPage? this.note.targetPageId || null : this.note?.id,
        title: this.note.title,
        name: this.note.name,
        lang: this.note.lang,
        wikiType: this.note.wikiType,
        wikiOwner: this.note.wikiOwner,
        content: this.contentToSave(),
        parentPageId: this.note?.draftPage && this.note?.targetPageId === this.parentPageId ? null : this.parentPageId,
        toBePublished: false,
        appName: this.appName,
        properties: properties,
        extensionDataUpdated: this.extensionDataUpdated
      };
      this.withMarkdown(note);
      if (note.id) {
        this.updateNote(note);
      } else {
        this.createNote(note);
      }
      this.draftNote = null;
    },
    addParamToUrl(paramName, paramValue) {
      const url = new URL(window.location.href);
      url.searchParams.set(paramName, paramValue);
      history.pushState({}, null, url.toString());
    },
    updateNote(note) {
      const currentDraftId = this.note?.id;
      const queryPath = window.location.search;
      const urlParams = new URLSearchParams(queryPath);
      if (urlParams.has('pageName')) {
        note.name = urlParams.get('pageName');
      }
      return this.$notesService.updateNoteById(note).then(data => {
        this.note = this.toEditedNote(data);
        this.refreshSavedSource(note.markdownContent, this.note.content);
        if (this.note.wikiType === 'user') {
          this.note.url = `${eXo.env.portal.context}/${eXo.env.portal.portalName}/${this.notePageUri}/${this.noteId}`;
        }
        document.dispatchEvent(new CustomEvent('update-processed-image-url', {
          detail: {
            content: data.content,
          }
        }));
        this.originalNote = structuredClone(this.note);
        this.refreshSnackbarExtensions();
        const matchingSnackbarExtension = this.snackbarExtensions?.find(extension => extension.type === note.name);
        if (matchingSnackbarExtension) {
          matchingSnackbarExtension?.options?.displayMessage(this);
        } else {
          this.displayMessage({
            type: 'success',
            message: this.$t('notes.save.success.message'),
            linkText: this.$t('notes.view.label'),
            alertLink: this.redirectAfterSaveLink(data || note)
          });
        }
      }).catch(e => {
        this.$root.$emit('show-alert', {
          type: 'error',
          message: this.$t(`notes.message.${e.message}`)
        });
      }).finally(() => {
        this.enableClickOnce();
        this.removeLocalStorageCurrentDraft(currentDraftId);
        this.extensionDataUpdated = false;
      });
    },
    createNote(note) {
      note.properties = note.properties || {};
      if (!note.properties.noteId) {
        note.properties.noteId = this.note?.id;
        note.properties.draftPage = this.note?.draftPage;
      }
      const draftId = this.note?.id || null;
      this.$refs.editor?.startCreation();
      let created = false;
      return this.$notesService.createNote(note).then(data => {
        created = true;
        this.writeCreated(data.id, draftId).catch(e => console.error('Error when announcing the created note', e));
        const draftNote = JSON.parse(localStorage.getItem(`draftNoteId-${this.note.id}-${this.selectedLanguage}`));
        document.dispatchEvent(new CustomEvent('update-processed-image-url', {detail: {
          content: data.content
        }}));
        this.note = this.toEditedNote(data);
        this.refreshSavedSource(note.markdownContent, this.note.content);
        this.noteId = data.id;
        this.addParamToUrl('noteId', this.noteId);
        this.originalNote = structuredClone(this.note);
        if (this.note.wikiType === 'user') {
          this.note.url = `${eXo.env.portal.context}/${eXo.env.portal.portalName}/${this.notePageUri}/${this.noteId}`;
        }
        // delete draft note
        this.deleteDraftNote(draftNote, this.note?.url);
        this.displayMessage({
          type: 'success',
          message: this.$t('notes.save.success.message'),
          linkText: this.$t('notes.view.label'),
          alertLink: this.redirectAfterSaveLink(data || note)
        });
      }).catch(e => {
        if (!created) {
          this.$refs.editor?.abortCreation();
        }
        this.$root.$emit('show-alert', {
          type: 'error',
          message: this.$t(`notes.message.${e.message}`)
        });
      }).finally(() => this.enableClickOnce());
    },
    /**
     * Has the Properties sections write what they hold on the note just
     * created, then announces the creation to the page with the document
     * event `note-created`. A value the sections could not write never undoes
     * the note: the section shows it as not saved, and an alert names it.
     *
     * @param {string|number} noteId the page id of the note just created
     * @param {string|number} draftId the id of the draft the note was created from, or null
     * @returns {Promise} settled once the creation is announced
     */
    writeCreated(noteId, draftId) {
      const commit = this.$refs.editor?.commitCreation(noteId) || Promise.resolve([]);
      return commit
        .catch(() => [])
        .then(notSaved => {
          if (notSaved?.length) {
            this.$root.$emit('show-alert', {
              type: 'error',
              message: this.$t('notes.message.createdPropertiesNotSaved', {0: notSaved.map(item => item?.label).filter(Boolean).join(', ')})
            });
          }
          document.dispatchEvent(new CustomEvent('note-created', {detail: {
            noteId,
            draftId,
          }}));
        });
    },
    autoSave() {
      // No draft saving if init not done or in edit mode for the moment
      if (!this.initCompleted || !this.initActualNoteDone) {
        return;
      }
      // if the Note is being posted, no need to autosave anymore
      if (this.postingNote) {
        return;
      }

      // if the Note is not updated, no need to autosave anymore
      if ((this.note?.title === this.actualNote.title) && (this.note?.content === this.actualNote.content)
          && (JSON.stringify(this.note?.properties) === JSON.stringify(this.actualNote?.properties))) {
        return;
      }

      clearTimeout(this.saveDraft);
      this.saveDraft = setTimeout(() => {
        this.savingDraft = true;
        this.draftSavingStatus = this.$t('notes.draft.savingDraftStatus');
        this.$nextTick(() => {
          this.saveNoteDraft(true);
        });
      }, this.autoSaveDelay);
    },
    saveDraftFromLocalStorage() {
      const currentDraft = localStorage.getItem(`draftNoteId-${this.note?.id}-${this.selectedLanguage}`);
      if (currentDraft) {
        this.removeLocalStorageCurrentDraft(this.note?.id);
        const draftToPersist = JSON.parse(currentDraft);
        this.persistDraftNote(draftToPersist, false);
      }
    },
    getNote(id, lang) {
      if (!lang) {
        lang = this.selectedLanguage;
      }
      this.draftNote = null;
      this.loadedNote = null;
      return this.$notesService.getLatestDraftOfPage(id, lang)
        .then(latestDraft => {
          // check if page has a draft
          latestDraft = Object.keys(latestDraft).length !== 0 ? latestDraft : null;
          if (latestDraft?.id) {
            this.resolveSyntax(latestDraft);
            if (this.editor) {
              this.newDraft = false;
              this.fillNote(latestDraft);
              setTimeout(() => {
                this.displayDraftMessage();
              }, this.autoSaveDelay / 2);
              this.initActualNoteDone = true;
            }
            this.draftNote = latestDraft;
          } else {
            return this.$notesService.getNoteById(id, lang)
              .then(data => {
                this.resolveSyntax(data);
                if (this.editor) {
                  this.fillNote(data);
                  this.newDraft = true;
                  this.initActualNoteDone = true;
                } else {
                  this.loadedNote = data;
                }
              });
          }
        });
    },
    getDraftNote(id) {
      return this.$notesService.getDraftNoteById(id,this.selectedLanguage).then(data => {
        this.resolveSyntax(data);
        if (this.markdown && !this.editor) {
          this.openedDraft = data;
          return;
        }
        if (!this.markdown) {
          this.init();
        }
        this.fillNote(data);
        if (data?.id) {
          this.displayDraftMessage();
        }
        this.initActualNoteDone = true;
      });
    },
    fillNote(data) {
      this.initActualNoteDone = false;
      if (data && this.markdown) {
        // a note read: its own source, empty when it has none yet
        data.content = data.markdownContent || '';
        this.fillMarkdownNote(data);
      } else if (data) {
        data.content = this.$noteUtils.getContentToEdit(data.content);
        data.content= !data.parentPageId && (data.content===`<h1> Welcome to Space ${this.spaceDisplayName} Notes Home </h1>`) ? '' : data.content;
        this.note = data;
        this.selectedLanguage = data.lang;
        this.getNoteLanguages();
        this.originalNote = structuredClone(this.note);
        this.actualNote = {
          id: this.note.id,
          name: this.note.name,
          title: this.note.title,
          content: this.note.content,
          lang: this.note.lang,
          author: this.note.author,
          owner: this.note.owner,
          breadcrumb: this.note.breadcrumb,
          toBePublished: this.note.toBePublished,
          properties: this.note?.properties
        };
        const childContainer = '<div id="note-children-container" class="navigation-img-wrapper" contenteditable="false"><figure class="image-navigation" contenteditable="false">'
        +'<img src="/notes/images/children.png" role="presentation"/><img src="/notes/images/trash.png" id="remove-treeview" alt="remove treeview"/>'
        +'<figcaption class="note-navigation-label">Navigation</figcaption></figure></div><p></p>';
        if ((this.note.content.trim().length === 0)) {
          const noteId = !this.note.draftPage ? this.note.id : this.note.targetPageId;
          this.$notesService.getNoteById(noteId,this.selectedLanguage,'','','',true)
            .then(note => {
              if (this.selectedLanguage && !note?.lang) {
                this.updateNoteContent(data.content);
                return;
              }
              if (note?.children?.length) {
                this.updateNoteContent(childContainer);
                this.$refs.editor.setFocus();
              }
            });
        } else {
          this.updateNoteContent(data.content);
        }
      }
      this.initActualNoteDone = true;
    },
    /**
     * Fills the editor with a Markdown note or draft: its source, as it is.
     *
     * @param {object} data the note or draft, its body set to its source
     * @returns {void}
     */
    fillMarkdownNote(data) {
      this.note = data;
      this.selectedLanguage = data.lang;
      this.getNoteLanguages();
      this.originalNote = structuredClone(this.note);
      this.actualNote = {
        id: this.note.id,
        name: this.note.name,
        title: this.note.title,
        content: this.note.content,
        lang: this.note.lang,
        author: this.note.author,
        owner: this.note.owner,
        breadcrumb: this.note.breadcrumb,
        toBePublished: this.note.toBePublished,
        properties: this.note?.properties
      };
      this.updateNoteContent(data.content);
    },
    /**
     * @returns {string} the body to save: the Markdown source of a Markdown
     *          note, else CKEditor's content prepared for storage
     */
    contentToSave() {
      if (this.markdown) {
        return this.note.content;
      }
      return this.$noteUtils.getContentToSave('notesContent', this.oembedMinWidth) || this.note.content;
    },
    fillDraftNote() {
      const draftNote = {
        id: this.note.draftPage ? this.note.id : '',
        title: this.note.title,
        content: this.contentToSave(),
        name: this.note.name,
        lang: this.note.lang,
        appName: this.appName,
        wikiType: this.note.wikiType,
        wikiOwner: this.note.wikiOwner,
        parentPageId: this.parentPageId,
        draftPage: true,
        properties: this.note?.properties
      };
      this.withMarkdown(draftNote);
      if (this.note.draftPage && this.note.id) {
        draftNote.targetPageId = this.note.targetPageId;
      } else {
        draftNote.targetPageId = this.note.id ? this.note.id : '';
      }
      return draftNote;
    },
    redirectAfterSaveLink(note) {
      if (this.webPageUrl) {
        return this.webPageUrl;
      } else {
        this.draftSavingStatus = '';
        return `${note.url}?translation=${this.selectedLanguage || 'original'}`;
      }
    },
    saveNoteDraft(update) {
      const draftNote = this.fillDraftNote();
      let isContentIncludeImagesToBeProcessed = draftNote.content.includes('cke_upload_id');
      if (draftNote.content.includes(`/${this.wikiPageObjectType}/`) || draftNote.content.includes(`/${this.wikiDraftObjectType}/`)) {
        isContentIncludeImagesToBeProcessed = true;
      }
      // if draft page not created persist it only the first time else update it in browser's localStorage
      if (this.note.draftPage && this.note.id && !this.note?.lang && !this.featuredImageUpdated && !isContentIncludeImagesToBeProcessed) {
        this.note.parentPageId = this.parentPageId;
        localStorage.setItem(`draftNoteId-${this.note.id}-${this.selectedLanguage}`, JSON.stringify(draftNote));
        this.actualNote = {
          name: draftNote.name,
          title: draftNote.title,
          content: draftNote.content,
          properties: draftNote.properties
        };
        setTimeout(() => {
          this.draftSavingStatus = this.$t('notes.draft.savedDraftStatus');
          this.savingDraft = false;
        }, this.autoSaveDelay/2);
      } else {
        this.persistDraftNote(draftNote, update);
      }
      if (!(this.note.title || this.note.content) && !this.newTranslation) {
        // delete draft
        this.deleteDraftNote();
      }
    },
    persistDraftNote(draftNote,update) {
      clearTimeout(this.saveDraft);
      draftNote.lang = this.selectedLanguage;
      if (this.newDraft){
        draftNote.id = null;
      }
      if (draftNote.properties) {
        draftNote.properties.draft = true;
        if (this.newTranslation && !this.featuredImageUpdated) {
          draftNote.properties.featuredImage = {};
        }
      }
      this.$notesService.saveDraftNote(draftNote, this.parentPageId).then(savedDraftNote => {
        this.toEditedNote(savedDraftNote);
        this.refreshSavedSource(draftNote.markdownContent, savedDraftNote.content);
        document.dispatchEvent(new CustomEvent('update-processed-image-url', {detail: {
          content: savedDraftNote.content,
        }}));
        if (update){
          this.actualNote = {
            id: savedDraftNote.id,
            name: savedDraftNote.name,
            title: savedDraftNote.title,
            content: savedDraftNote.content,
            author: savedDraftNote.author,
            owner: savedDraftNote.owner,
            properties: savedDraftNote.properties
          };
          this.newDraft=false;
          savedDraftNote.parentPageId = this.parentPageId;
          this.note = savedDraftNote;
          localStorage.setItem(`draftNoteId-${this.note.id}-${this.selectedLanguage}`, JSON.stringify(savedDraftNote));
          this.newTranslation = false;
        } else {
          this.removeLocalStorageCurrentDraft(draftNote.id);
        }
      }).then(() => {
        this.savingDraft = false;
        setTimeout(() => {
          this.draftSavingStatus = this.$t('notes.draft.savedDraftStatus');
        }, this.autoSaveDelay/2);
      }).catch(e => {
        console.error('Error when creating draft note: ', e);
        this.$root.$emit('show-alert', {
          type: 'error',
          message: this.$t(`notes.message.${e.message}`)
        });
      });
    },
    displayDraftMessage() {
      if (!this.draftNote) {
        return;
      }
      let draftMessage = `${this.$t('notes.alert.warning.label.original.draft.drop')}, `;
      if (this.selectedLanguage) {
        draftMessage = `${this.$t('notes.alert.warning.label.draft.drop')}, `;
        draftMessage = draftMessage.replace('{0}', this.getLanguageName(this.note.lang));
      }
      this.displayMessage({
        type: 'warning',
        message: `
          <span class="pe-1">${draftMessage}</span>
          <span>${this.$dateUtil.formatDateObjectToDisplay(new Date(this.note.updatedDate.time), this.dateTimeFormat, this.lang)}</span>
        `,
        linkText: this.$t('notes.label.drop.draft'),
        linkCallback: () => this.dropDraft(),
      });
    },
    displayMessage(message) {
      document.dispatchEvent(new CustomEvent('alert-message-html', {detail: {
        alertMessage: message?.message,
        alertType: message?.type,
        alertLinkText: message?.linkText,
        alertLinkCallback: message?.linkCallback,
        alertLink: message.alertLink
      }}));
    },
    closeAlertMessage() {
      document.dispatchEvent(new CustomEvent('close-alert-message'));
    },
    displayFormTitle(urlParams) {
      const webPageName = urlParams.get('pageName');
      if (webPageName || this.noteId) {
        this.noteFormTitle = this.$t('notes.edit.editNotes');
      } else {
        this.noteFormTitle = this.$t('notes.composer.createNotes');
      }
    },
    dropDraft() {
      if (this.note.draftPage && this.note.id) {
        this.$notesService.deleteDraftNote(this.note)
          .then(() => {
            this.removeLocalStorageCurrentDraft(this.note?.id);
            return this.getNote(this.note.targetPageId, this.selectedLanguage);
          })
          .catch(e => console.error('Error when deleting draft note', e));
      }
    },
    deleteDraftNote(draftNote, noteUrl) {
      if (!draftNote) {
        draftNote = this.note;
      }
      if (draftNote.draftPage && draftNote?.id) {
        this.removeLocalStorageCurrentDraft(draftNote.id);
        return this.$notesService.deleteDraftNote(draftNote).then(() => {
          this.draftSavingStatus = '';
          //re-initialize data
          if (!noteUrl) {
            this.$refs.editor?.disposeCreation();
            this.note = {
              id: '',
              title: '',
              content: '',
              parentPageId: this.parentPageId,
              draftPage: true,
            };
            this.actualNote = {
              id: '',
              title: '',
              content: '',
              parentPageId: this.parentPageId,
              draftPage: true,
            };
          }
        }).then(() => {
          this.draftSavingStatus = '';
        }).catch(e => {
          console.error('Error when deleting draft note', e);
        });
      }
    },
    removeLocalStorageCurrentDraft(draftId) {
      const currentDraft = localStorage.getItem(`draftNoteId-${draftId}-${this.selectedLanguage}`);
      if (currentDraft) {
        localStorage.removeItem(`draftNoteId-${draftId}-${this.selectedLanguage}`);
      }
    },
    enableClickOnce() {
      this.postingNote = false;
      this.postKey++;
    },
    getNoteLanguages() {
      const noteId = !this.note.draftPage ? this.note.id : this.note.targetPageId;
      return this.$notesService.getNoteLanguages(noteId, true).then(data => {
        this.translations ??= [];
        this.translations = this.translations.map(translation => translation.value);
        this.translations.push(...data);
        if (this.translations.length > 0) {
          this.translations = this.allLanguages.filter(lang => this.translations.some(translation => translation === lang.value));
          this.translations.sort((a, b) => a.text.localeCompare(b.text));
          this.languages = this.allLanguages.filter(lang => !this.translations.some(translation => translation.value === lang.value));
        }
        if (this.isMobile) {
          this.translations.unshift({value: null, text: this.$t('notes.label.translation.originalVersion')});
        }
        if (!this.selectedLanguage) {
          const lang = this.translations.find(item => item.value === this.selectedLanguage);
          if (lang) {
            this.translations = this.translations.filter(item => item.value !== lang.value);
            this.translations.unshift(lang);
          }
        }
      });
    },
    getAvailableLanguages() {
      return this.$notesService.getAvailableLanguages().then(data => {
        this.languages = data || [];
        this.languages.sort((a, b) => a.text.localeCompare(b.text));
        this.allLanguages = this.languages;
        this.languages.unshift({value: '', text: this.$t('notes.label.chooseLangage')});
        if (this.translations) {
          this.languages = this.languages.filter(item1 => !this.translations.some(item2 => item2.value === item1.value));
        }
      });
    },
    getLanguageName(lang){
      const language = this.allLanguages.find(item => item.value === lang);
      return language?language.text:lang;
    },
    deleteTranslation(translation){
      const noteId = !this.note?.draftPage && this.note?.id || this.note?.targetPageId;
      return this.$notesService.deleteNoteTranslation(noteId,translation.value).then(() => {
        this.translations=this.translations.filter(item => item.value !== translation.value);
        const messageObject = {
          type: 'success',
          message: this.$t('notes.alert.success.label.translation.deleted')
        };
        this.displayMessage(messageObject);
      });
    },
    addTranslation(lang){
      this.newTranslation = true;
      if (!this.translations && this.note?.id) {
        this.getNoteLanguages(this.note.id);
      }
      this.closeAlertMessage();
      if (!this.postingNote && this.note.draftPage && this.note.id) {
        this.saveDraftFromLocalStorage();
      }
      const originNoteContent = {
        title: this.note.title,
        content: this.note.content,
        properties: structuredClone(this.note?.properties),
        lang: lang?.value
      };
      this.languages = this.languages.filter(item => item.value !== lang?.value);
      this.selectedLanguage = lang?.value;
      this.translations ??= [];
      this.translations.unshift(lang);
      if (this.webPageNote) {
        this.note.title = this.selectedLanguage && `${this.note.title}_${this.selectedLanguage}` || this.note.title;
      } else {
        this.note.title = '';
      }
      this.note.content = '';
      this.note.lang = this.selectedLanguage;
      this.newDraft = true;
      this.$refs.editor.resetEditorData();
      document.dispatchEvent(new CustomEvent('translation-added',{ detail: originNoteContent }));
    },
    updateNoteContent(content) {
      this.note.content = content;
      this.$refs.editor.setEditorData(content);
    },
    changeTranslation(lang){
      this.closeAlertMessage();
      if (!this.postingNote && this.note.draftPage && this.note.id) {
        this.saveDraftFromLocalStorage();
      }
      this.selectedLanguage = lang.value;
      if (lang.value || this.isMobile) {
        this.translations=this.translations.filter(item => item.value !== lang.value);
        this.translations.unshift(lang);
      }
      const noteId = !this.note.draftPage ? this.note.id : this.note.targetPageId;
      return this.getNote(noteId, lang.value)
        .finally(() => this.updateUrl());
    },
    updateUrl() {
      const url = new URL(window.location.href);
      const params = new URLSearchParams(url.search);
      params.delete('translation');
      if (this.selectedLanguage) {
        params.append('translation', this.selectedLanguage);
      }
      window.history.pushState('notes', '', `${url.origin}${url.pathname}?${params.toString()}`);
    },
    refreshTranslationExtensions() {
      this.noteEditorExtensions = extensionRegistry.loadExtensions('notesEditor', 'translation-extension');
    },
    refreshSnackbarExtensions() {
      if (!this.snackbarExtensions) {
        this.snackbarExtensions = extensionRegistry.loadExtensions('notesEditor', 'snackbar-extension');
      }
      return this.snackbarExtensions;
    }
  }
};
</script>
