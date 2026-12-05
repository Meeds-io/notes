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
  <v-menu
    v-model="menu"
    content-class="notes-add-page-menu-content"
    offset-y
    bottom
    left>
    <template #activator="{ on, attrs }">
      <v-btn
        :id="buttonId"
        ref="button"
        v-bind="attrs"
        :aria-label="$t('notes.label.addPage')"
        :title="$t('notes.label.addPage')"
        :class="buttonClass"
        icon
        v-on="on">
        <v-icon
          :size="iconSize"
          class="clickable add-note-click">
          fas fa-plus
        </v-icon>
      </v-btn>
    </template>
    <v-list
      ref="list"
      dense>
      <v-list-item
        :href="href"
        class="notes-add-rich-text-note"
        target="_blank">
        <v-list-item-title>{{ $t('notes.label.addRichTextNote') }}</v-list-item-title>
      </v-list-item>
      <v-list-item
        :href="`${href}&syntax=markdown`"
        class="notes-add-markdown-note"
        target="_blank">
        <v-list-item-title>{{ $t('notes.label.addMarkdownNote') }}</v-list-item-title>
      </v-list-item>
    </v-list>
  </v-menu>
</template>
<script>
export default {
  props: {
    // the address of the rich-text editor for a new note under this one
    href: {
      type: String,
      default: null,
    },
    // the hook of the menu mounted once in the page header; none elsewhere
    buttonId: {
      type: String,
      default: null,
    },
    iconSize: {
      type: [Number, String],
      default: 20,
    },
    buttonClass: {
      type: String,
      default: 'pa-0',
    },
  },
  data: () => ({
    menu: false,
  }),
  watch: {
    /**
     * Listens to the document while the menu is open: the platform's menu
     * closes on an outside click only inside the page's first application,
     * and Escape only with the focus in the menu.
     *
     * @param {boolean} menu whether the menu is open
     * @returns {void}
     */
    menu(menu) {
      if (menu) {
        document.addEventListener('mousedown', this.closeOnOutsideClick, true);
        document.addEventListener('keydown', this.closeOnEscape, true);
      } else {
        this.stopListening();
      }
    },
  },
  beforeDestroy() {
    this.stopListening();
  },
  methods: {
    /**
     * Closes the menu on a press outside it and outside its button.
     *
     * @param {MouseEvent} event the press
     * @returns {void}
     */
    closeOnOutsideClick(event) {
      const button = this.$refs.button?.$el;
      const list = this.$refs.list?.$el;
      if (button?.contains(event.target) || list?.contains(event.target)) {
        return;
      }
      this.menu = false;
    },
    /**
     * Closes the menu on Escape and gives the focus back to its button.
     *
     * @param {KeyboardEvent} event the key
     * @returns {void}
     */
    closeOnEscape(event) {
      if (event.key !== 'Escape') {
        return;
      }
      event.stopPropagation();
      this.menu = false;
      this.$nextTick(() => this.$refs.button?.$el?.focus());
    },
    /**
     * Stops listening to the document.
     *
     * @returns {void}
     */
    stopListening() {
      document.removeEventListener('mousedown', this.closeOnOutsideClick, true);
      document.removeEventListener('keydown', this.closeOnEscape, true);
    },
  },
};
</script>
