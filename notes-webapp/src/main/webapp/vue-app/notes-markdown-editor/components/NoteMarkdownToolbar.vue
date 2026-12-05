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
    <v-btn-toggle
      id="noteMarkdownModeToggle"
      :value="sourceMode ? 'markdown' : 'visual'"
      :aria-label="$t('notes.markdown.editor.mode')"
      class="note-markdown-editor-mode me-3"
      mandatory
      dense
      @change="changeMode">
      <v-btn
        value="visual"
        class="note-markdown-editor-mode-visual text-none px-3"
        small>
        {{ $t('notes.markdown.editor.visual') }}
      </v-btn>
      <v-btn
        value="markdown"
        class="note-markdown-editor-mode-markdown text-none px-3"
        small>
        {{ $t('notes.markdown.editor.markdown') }}
      </v-btn>
    </v-btn-toggle>
    <template v-for="(group, index) in groups">
      <v-divider
        v-if="index"
        :key="`separator-${group.id}`"
        class="note-markdown-editor-separator mx-1"
        vertical />
      <div
        :key="group.id"
        :class="`note-markdown-editor-group-${group.id}`"
        class="d-flex align-center">
        <template v-for="action in group.actions">
          <v-menu
            v-if="action.id === 'link'"
            :key="action.id"
            v-model="linkMenu"
            :close-on-content-click="false"
            offset-y>
            <template #activator="{ on: menu, attrs }">
              <v-tooltip bottom>
                <template #activator="{ on: tooltip }">
                  <v-btn
                    v-bind="attrs"
                    :aria-label="$t(action.labelKey)"
                    :disabled="!editor"
                    class="note-markdown-editor-link"
                    icon
                    small
                    v-on="{ ...menu, ...tooltip }"
                    @click="openLink">
                    <v-icon size="14">{{ action.icon }}</v-icon>
                  </v-btn>
                </template>
                <span class="caption">{{ $t(action.labelKey) }}</span>
              </v-tooltip>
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
          <v-tooltip
            v-else
            :key="action.id"
            bottom>
            <template #activator="{ on }">
              <v-btn
                :aria-label="$t(action.labelKey)"
                :class="`note-markdown-editor-${action.id}`"
                :disabled="!editor || action.id === 'image' && uploading"
                :loading="action.id === 'image' && uploading"
                :input-value="isActive(action)"
                :icon="!action.text"
                :text="!!action.text"
                :min-width="action.text && 30"
                class="px-1"
                small
                v-on="on"
                @mousedown.prevent
                @click="run(action)">
                <span v-if="action.text" class="note-markdown-editor-heading-label">{{ action.text }}</span>
                <v-icon v-else size="14">{{ action.icon }}</v-icon>
              </v-btn>
            </template>
            <span class="caption">{{ $t(action.labelKey) }}</span>
          </v-tooltip>
        </template>
      </div>
    </template>
    <input
      ref="imageInput"
      class="d-none"
      type="file"
      accept="image/*"
      @change="selectImage">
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
    groups() {
      const chain = () => this.editor.chain().focus();
      return [
        {id: 'headings', actions: [
          {id: 'h1', text: 'H1', labelKey: 'notes.markdown.editor.heading1', active: ['heading', {level: 1}], visual: () => chain().toggleHeading({level: 1}).run()},
          {id: 'h2', text: 'H2', labelKey: 'notes.markdown.editor.heading2', active: ['heading', {level: 2}], visual: () => chain().toggleHeading({level: 2}).run()},
          {id: 'h3', text: 'H3', labelKey: 'notes.markdown.editor.heading3', active: ['heading', {level: 3}], visual: () => chain().toggleHeading({level: 3}).run()},
        ]},
        {id: 'text', actions: [
          {id: 'bold', labelKey: 'notes.markdown.editor.bold', icon: 'fas fa-bold', active: ['bold'], visual: () => chain().toggleBold().run()},
          {id: 'italic', labelKey: 'notes.markdown.editor.italic', icon: 'fas fa-italic', active: ['italic'], visual: () => chain().toggleItalic().run()},
          {id: 'strike', labelKey: 'notes.markdown.editor.strike', icon: 'fas fa-strikethrough', active: ['strike'], visual: () => chain().toggleStrike().run()},
          {id: 'code', labelKey: 'notes.markdown.editor.code', icon: 'fas fa-code', active: ['code'], visual: () => chain().toggleCode().run()},
        ]},
        {id: 'lists', actions: [
          {id: 'bullet', labelKey: 'notes.markdown.editor.bulletList', icon: 'fas fa-list-ul', active: ['bulletList'], visual: () => chain().toggleBulletList().run()},
          {id: 'ordered', labelKey: 'notes.markdown.editor.orderedList', icon: 'fas fa-list-ol', active: ['orderedList'], visual: () => chain().toggleOrderedList().run()},
          {id: 'task', labelKey: 'notes.markdown.editor.taskList', icon: 'fas fa-tasks', active: ['taskList'], visual: () => chain().toggleTaskList().run()},
        ]},
        {id: 'blocks', actions: [
          {id: 'quote', labelKey: 'notes.markdown.editor.quote', icon: 'fas fa-quote-right', active: ['blockquote'], visual: () => chain().toggleBlockquote().run()},
          {id: 'table', labelKey: 'notes.markdown.editor.table', icon: 'fas fa-table', active: ['table'], visual: () => chain().insertTable({rows: 3, cols: 3, withHeaderRow: true}).run()},
        ]},
        {id: 'insert', actions: [
          {id: 'link', labelKey: 'notes.markdown.editor.link', icon: 'fas fa-link'},
          {id: 'image', labelKey: 'notes.markdown.editor.image', icon: 'fas fa-image'},
        ]},
      ];
    },
  },
  methods: {
    /**
     * Tells whether an action's formatting applies at the selection; never in
     * the Markdown mode, whose syntax shows it.
     *
     * @param {object} action a toolbar action
     * @returns {boolean} true when the formatting applies
     */
    isActive(action) {
      // read so that a new transaction re-evaluates the states
      this.revision; // eslint-disable-line no-unused-expressions
      return !!this.editor && !this.sourceMode && !!action.active && this.editor.isActive(...action.active);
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
     * Runs an action: on the document in the visual mode, as Markdown syntax
     * written at the selection in the Markdown mode. The image picker opens
     * in both.
     *
     * @param {object} action a toolbar action
     * @returns {void}
     */
    run(action) {
      if (action.id === 'image') {
        this.$refs.imageInput.click();
      } else if (this.sourceMode) {
        this.$emit('source-action', action.id);
      } else {
        action.visual();
      }
    },
    /**
     * Switches between the visual and the Markdown modes.
     *
     * @param {string} mode the chosen mode, visual or markdown
     * @returns {void}
     */
    changeMode(mode) {
      if ((mode === 'markdown') !== this.sourceMode) {
        this.$emit('toggle-source');
      }
    },
    /**
     * Opens the link field on the link at the selection, if any.
     *
     * @returns {void}
     */
    openLink() {
      this.linkHref = !this.sourceMode && this.editor?.getAttributes('link')?.href || '';
    },
    /**
     * Sets the typed address as the selection's link, or removes the link
     * when the field is empty; in the Markdown mode, writes the link syntax.
     *
     * @returns {void}
     */
    applyLink() {
      const href = this.linkHref?.trim();
      this.linkMenu = false;
      if (this.sourceMode) {
        if (href) {
          this.$emit('source-link', href);
        }
        return;
      }
      const chain = this.editor.chain().focus().extendMarkRange('link');
      if (href) {
        chain.setLink({href}).run();
      } else {
        chain.unsetLink().run();
      }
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
