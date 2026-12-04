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
  <div
    id="noteMarkdownEditorToolbar"
    class="note-markdown-editor-toolbar d-flex flex-wrap align-center px-5 py-1">
    <v-chip
      id="noteMarkdownEditorChip"
      class="me-2"
      small
      label>
      MD
    </v-chip>
    <v-btn
      v-for="action in actions"
      :key="action.id"
      :title="$t(action.labelKey)"
      :aria-label="$t(action.labelKey)"
      :class="`note-markdown-editor-${action.id}`"
      :disabled="sourceMode || !editor"
      :input-value="isActive(action)"
      icon
      small
      @click="action.run()">
      <v-icon size="14">{{ action.icon }}</v-icon>
    </v-btn>
    <v-menu
      v-model="linkMenu"
      :close-on-content-click="false"
      offset-y>
      <template #activator="{ on, attrs }">
        <v-btn
          v-bind="attrs"
          :title="$t('notes.markdown.editor.link')"
          :aria-label="$t('notes.markdown.editor.link')"
          :disabled="sourceMode || !editor"
          class="note-markdown-editor-link"
          icon
          small
          v-on="on"
          @click="openLink">
          <v-icon size="14">fas fa-link</v-icon>
        </v-btn>
      </template>
      <v-card class="pa-2 d-flex align-center">
        <v-text-field
          v-model="linkHref"
          :placeholder="$t('notes.markdown.editor.linkPlaceholder')"
          class="note-markdown-editor-link-input pt-0 mt-0"
          hide-details
          dense
          autofocus
          @keydown.enter.prevent="applyLink" />
        <v-btn
          class="note-markdown-editor-link-apply ms-2"
          small
          text
          @click="applyLink">
          {{ $t('notes.markdown.editor.linkApply') }}
        </v-btn>
      </v-card>
    </v-menu>
    <v-btn
      :title="$t('notes.markdown.editor.image')"
      :aria-label="$t('notes.markdown.editor.image')"
      :disabled="sourceMode || !editor || uploading"
      :loading="uploading"
      class="note-markdown-editor-image"
      icon
      small
      @click="$refs.imageInput.click()">
      <v-icon size="14">fas fa-image</v-icon>
    </v-btn>
    <input
      ref="imageInput"
      class="d-none"
      type="file"
      accept="image/*"
      @change="selectImage">
    <v-spacer />
    <v-btn
      id="noteMarkdownSourceToggle"
      :aria-label="$t(sourceMode ? 'notes.markdown.editor.visual' : 'notes.markdown.editor.source')"
      :title="$t(sourceMode ? 'notes.markdown.editor.visual' : 'notes.markdown.editor.source')"
      class="text-none"
      text
      small
      @click="$emit('toggle-source')">
      {{ $t(sourceMode ? 'notes.markdown.editor.visual' : 'notes.markdown.editor.source') }}
    </v-btn>
  </div>
</template>
<script>
export default {
  props: {
    editor: {
      type: Object,
      default: null,
    },
    sourceMode: {
      type: Boolean,
      default: false,
    },
    uploading: {
      type: Boolean,
      default: false,
    },
  },
  data: () => ({
    linkMenu: false,
    linkHref: '',
    // bumped by the editor on each transaction, so the active states refresh
    revision: 0,
  }),
  computed: {
    actions() {
      const chain = () => this.editor.chain().focus();
      return [
        {id: 'h1', labelKey: 'notes.markdown.editor.heading1', icon: 'fas fa-heading', active: ['heading', {level: 1}], run: () => chain().toggleHeading({level: 1}).run()},
        {id: 'h2', labelKey: 'notes.markdown.editor.heading2', icon: 'fas fa-heading', active: ['heading', {level: 2}], run: () => chain().toggleHeading({level: 2}).run()},
        {id: 'h3', labelKey: 'notes.markdown.editor.heading3', icon: 'fas fa-heading', active: ['heading', {level: 3}], run: () => chain().toggleHeading({level: 3}).run()},
        {id: 'bold', labelKey: 'notes.markdown.editor.bold', icon: 'fas fa-bold', active: ['bold'], run: () => chain().toggleBold().run()},
        {id: 'italic', labelKey: 'notes.markdown.editor.italic', icon: 'fas fa-italic', active: ['italic'], run: () => chain().toggleItalic().run()},
        {id: 'strike', labelKey: 'notes.markdown.editor.strike', icon: 'fas fa-strikethrough', active: ['strike'], run: () => chain().toggleStrike().run()},
        {id: 'code', labelKey: 'notes.markdown.editor.code', icon: 'fas fa-code', active: ['code'], run: () => chain().toggleCode().run()},
        {id: 'bullet', labelKey: 'notes.markdown.editor.bulletList', icon: 'fas fa-list-ul', active: ['bulletList'], run: () => chain().toggleBulletList().run()},
        {id: 'ordered', labelKey: 'notes.markdown.editor.orderedList', icon: 'fas fa-list-ol', active: ['orderedList'], run: () => chain().toggleOrderedList().run()},
        {id: 'task', labelKey: 'notes.markdown.editor.taskList', icon: 'fas fa-tasks', active: ['taskList'], run: () => chain().toggleTaskList().run()},
        {id: 'quote', labelKey: 'notes.markdown.editor.quote', icon: 'fas fa-quote-right', active: ['blockquote'], run: () => chain().toggleBlockquote().run()},
        {id: 'table', labelKey: 'notes.markdown.editor.table', icon: 'fas fa-table', active: ['table'], run: () => chain().insertTable({rows: 3, cols: 3, withHeaderRow: true}).run()},
      ];
    },
  },
  methods: {
    /**
     * Tells whether an action's formatting applies at the selection.
     *
     * @param {object} action a toolbar action
     * @returns {boolean} true when the formatting applies
     */
    isActive(action) {
      // read so that a new transaction re-evaluates the states
      this.revision; // eslint-disable-line no-unused-expressions
      return !!this.editor && !this.sourceMode && this.editor.isActive(...action.active);
    },
    /**
     * Refreshes the active states, after a change of the document or selection.
     *
     * @returns {void}
     */
    refresh() {
      this.revision++;
    },
    /**
     * Opens the link field on the link at the selection, if any.
     *
     * @returns {void}
     */
    openLink() {
      this.linkHref = this.editor?.getAttributes('link')?.href || '';
    },
    /**
     * Sets the typed address as the selection's link, or removes the link
     * when the field is empty.
     *
     * @returns {void}
     */
    applyLink() {
      const href = this.linkHref?.trim();
      const chain = this.editor.chain().focus().extendMarkRange('link');
      if (href) {
        chain.setLink({href}).run();
      } else {
        chain.unsetLink().run();
      }
      this.linkMenu = false;
    },
    /**
     * Hands the picked image to the editor, then clears the picker so that
     * the same file can be picked again.
     *
     * @param {Event} event the picker's change
     * @returns {void}
     */
    selectImage(event) {
      const file = event.target.files?.[0];
      event.target.value = '';
      if (file) {
        this.$emit('insert-image', file);
      }
    },
  },
};
</script>
