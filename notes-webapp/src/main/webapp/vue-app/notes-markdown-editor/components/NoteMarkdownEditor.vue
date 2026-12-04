<!--
 This file is part of the Meeds project (https://meeds.io/).

 Copyright (C) 2026 Meeds Association contact@meeds.io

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
  <div id="noteMarkdownEditor" class="note-markdown-editor d-flex flex-column">
    <note-markdown-toolbar
      ref="toolbar"
      :editor="editor"
      :source-mode="sourceMode"
      :uploading="uploading"
      @toggle-source="toggleSource"
      @insert-image="insertImage" />
    <v-alert
      v-if="rawHtml"
      class="note-markdown-editor-raw-html mx-5 my-2"
      type="warning"
      dense
      text>
      {{ $t('notes.markdown.editor.rawHtmlWarning') }}
    </v-alert>
    <textarea
      v-show="sourceMode"
      id="noteMarkdownSource"
      v-model="source"
      :aria-label="$t('notes.markdown.editor.sourceLabel')"
      :placeholder="placeholder"
      class="note-markdown-editor-source notesContent px-5 py-4"
      @input="emitChange"></textarea>
    <div
      v-show="!sourceMode"
      ref="editor"
      class="note-markdown-editor-visual notesContent px-5 py-4"></div>
  </div>
</template>
<script>
import { createMarkdownEditor, addUploadPreview, UPLOAD_SCHEME } from '../js/editorFactory.js';

export default {
  props: {
    value: {
      type: String,
      default: '',
    },
    rawHtml: {
      type: Boolean,
      default: false,
    },
    placeholder: {
      type: String,
      default: null,
    },
  },
  data: () => ({
    editor: null,
    sourceMode: false,
    source: '',
    uploading: false,
    // the source the note was opened with, and its document: a save of an
    // unchanged document sends that source back untouched
    loadedMarkdown: '',
    loadedDoc: null,
  }),
  watch: {
    /**
     * A note read after the editor mounted, whose source holds raw HTML,
     * shows its source.
     *
     * @param {boolean} rawHtml whether the source holds raw HTML
     * @returns {void}
     */
    rawHtml(rawHtml) {
      if (rawHtml && !this.sourceMode) {
        this.source = this.getContent();
        this.sourceMode = true;
      }
    },
  },
  mounted() {
    this.loadedMarkdown = this.value || '';
    this.source = this.loadedMarkdown;
    this.editor = createMarkdownEditor(this.$refs.editor, this.loadedMarkdown, () => {
      this.$refs.toolbar?.refresh();
      this.emitChange();
    });
    this.loadedDoc = this.editor.state.doc;
    this.editor.on('selectionUpdate', () => this.$refs.toolbar?.refresh());
    // a source holding raw HTML opens on the text itself: the visual editor would drop the HTML
    this.sourceMode = this.rawHtml;
    this.$emit('ready', this);
  },
  beforeDestroy() {
    this.editor?.destroy();
  },
  methods: {
    /**
     * Returns the Markdown to save: the loaded source itself while the
     * document is unchanged, so an untouched note stays byte-identical.
     *
     * @returns {string} the Markdown source
     */
    getContent() {
      if (this.sourceMode) {
        return this.source;
      }
      if (this.loadedDoc && this.editor.state.doc.eq(this.loadedDoc)) {
        return this.loadedMarkdown;
      }
      return this.editor.getMarkdown();
    },
    /**
     * Loads a Markdown source, which becomes the unchanged state.
     *
     * @param {string} markdown the source to load
     * @returns {void}
     */
    setContent(markdown) {
      this.loadedMarkdown = markdown || '';
      this.source = this.loadedMarkdown;
      this.replaceDocument(this.loadedMarkdown);
      this.loadedDoc = this.editor.state.doc;
    },
    /**
     * Replaces the document with a Markdown source, outside the undo history
     * and without notifying a change.
     *
     * @param {string} markdown the source
     * @returns {void}
     */
    replaceDocument(markdown) {
      this.editor.chain()
        .setMeta('addToHistory', false)
        .setContent(markdown, {contentType: 'markdown', emitUpdate: false})
        .run();
    },
    /**
     * Puts the caret in the editor.
     *
     * @returns {void}
     */
    focus() {
      if (this.sourceMode) {
        this.$el.querySelector('#noteMarkdownSource')?.focus();
      } else {
        this.editor.commands.focus();
      }
    },
    /**
     * Tells the note editor the source changed.
     *
     * @returns {void}
     */
    emitChange() {
      this.$emit('change', this.getContent());
    },
    /**
     * Switches between the Markdown source and the visual editor. Back to the
     * visual editor, the source is parsed again; an unedited source keeps the
     * loaded state, so switching alone never changes the note.
     *
     * @returns {void}
     */
    toggleSource() {
      if (this.sourceMode) {
        this.replaceDocument(this.source);
        if (this.source === this.loadedMarkdown) {
          this.loadedDoc = this.editor.state.doc;
        }
        this.sourceMode = false;
      } else {
        this.source = this.getContent();
        this.sourceMode = true;
      }
    },
    /**
     * Gives images their saved address, in the document and in the source,
     * outside the undo history: the server attached the uploaded images.
     *
     * @param {object} savedSources the saved address of each `upload:<id>` address
     * @returns {void}
     */
    replaceImageSources(savedSources) {
      const tr = this.editor.state.tr;
      this.editor.state.doc.descendants((node, pos) => {
        const savedSource = node.type.name === 'image' && savedSources[node.attrs.src];
        if (savedSource) {
          tr.setNodeMarkup(pos, null, {...node.attrs, src: savedSource});
        }
      });
      if (tr.docChanged) {
        tr.setMeta('addToHistory', false);
        this.editor.view.dispatch(tr);
      }
      Object.entries(savedSources).forEach(([uploadSource, savedSource]) => {
        this.source = this.source.split(`(${uploadSource}`).join(`(${savedSource}`);
      });
    },
    /**
     * Uploads an image from the user's computer and inserts it at the caret
     * as `upload:<id>`: the server attaches it to the note and gives it its
     * address when the note is saved.
     *
     * @param {File} file the image
     * @returns {Promise} settled once the image is inserted, or not
     */
    insertImage(file) {
      this.uploading = true;
      return this.$uploadService.upload(file)
        .then(uploadId => {
          if (!uploadId) {
            throw new Error('upload failed');
          }
          addUploadPreview(uploadId, file);
          this.editor.chain().focus().setImage({src: `${UPLOAD_SCHEME}${uploadId}`, alt: file.name}).run();
        })
        .catch(() => document.dispatchEvent(new CustomEvent('alert-message', {detail: {
          alertType: 'error',
          alertMessage: this.$t('notes.markdown.editor.imageUploadError'),
        }})))
        .finally(() => this.uploading = false);
    },
  },
};
</script>
