<!--

 This file is part of the Meeds project (https://meeds.io/).

 Copyright (C) 2020 - 2026 Meeds Association contact@meeds.io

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
  <v-app
    class="transparent"
    role="main"
    flat>
    <div>
      <div
        v-if="isAvailableNote"
        class="notes-application notes-application-content application-body overflow-hidden"
        :class="treeViewExpended && 'ps-3'"
        ref="content">
        <div class="notes-application-header">
          <v-row
            no-gutters
            class="mb-5 align-center">
            <v-col
              xl="6"
              lg="6"
              md="6"
              sm="6"
              cols="4">
              <div
                v-if="!hideElementsForSavingPDF"
                class="notes-treeview d-flex flex-grow-1 overflow-hidden"
                style="min-width: 0;">
                <v-btn
                  v-if="!treeViewExpended || isMobile"
                  icon
                  v-bind="attrs"
                  v-on="on"
                  class="pa-0 me-2 flex-shrink-0"
                  :title="$t('notes.tooltip.open.tree')"
                  :aria-label="$t('notes.tooltip.open.tree')"
                  @click.stop.prevent="openSidebarTreeView">
                  <i
                    class="icon-sidebar icon-default-color"
                    aria-hidden="true"></i>
                </v-btn>
                <note-breadcrumb
                  class="my-auto flex-shrink-1 overflow-hidden"
                  style="min-width: 0;"
                  :note-breadcrumb="notebreadcrumb"
                  :actual-note-id="note.id"
                  @open-note="openNoteFromBreadcrumb" />
              </div>
            </v-col>
            <v-col
              id="note-actions-menu"
              xl="6"
              lg="6"
              md="6"
              sm="6"
              cols="8">
              <div
                v-if="loadData && !hideElementsForSavingPDF"
                class="notes-header-icons text-right d-flex flex-nowrap justify-end">
                <div
                  v-if="categoriesCount"
                  class="d-flex align-center flex-shrink-1 overflow-hidden"
                  style="min-width: 0;">
                  <category-chip
                    v-for="category in displayedCategories"
                    :key="category.id"
                    :category="category"
                    :max-width="60"
                    chip-class="ms-2 flex-shrink-1"
                    small
                    @select="openContentListDrawer" />
                  <v-btn
                    v-if="remainingCategoriesCount > 0"
                    :title="$t('categories.remainingCount', {0: remainingCategoriesCount})"
                    :aria-label="$t('notes.categories.remainingCount.ariaLabel', {0: remainingCategoriesCount})"
                    class="flex-shrink-0 px-0 ms-2"
                    height="24"
                    width="24"
                    icon
                    @click="openCategoriesListDrawer">
                    <span class="primary--text text-subtitle-font-size" aria-hidden="true">
                      {{ $t('categories.remainingCount', {0: remainingCategoriesCount}) }}
                    </span>
                  </v-btn>
                </div>
                <categories-list-drawer
                  v-if="categoriesListDrawerOpened"
                  ref="categoriesListDrawer"
                  @select="openContentListDrawer" />
                <content-list-drawer ref="contentListDrawer" />
                <category-input-drawer
                  :key="note.id"
                  ref="categoriesDrawer"
                  :value="note.categoryIds"
                  @input="updateCategories" />
                <div
                  class="d-inline-flex flex-shrink-0">
                  <v-tooltip bottom v-if="!hasDraft && isManager">
                    <template #activator="{ on }">
                      <v-btn
                        v-on="on"
                        :aria-label="$t('notes.label.addPage')"
                        class="pa-0 mt-0"
                        :href="addNoteLink"
                        target="_blank"
                        icon>
                        <v-icon
                          size="20"
                          class="clickable add-note-click">
                          fas fa-plus
                        </v-icon>
                      </v-btn>
                    </template>
                    <span class="caption">{{ $t('notes.label.addPage') }}</span>
                  </v-tooltip>
                </div>
                <div
                  class="d-inline-flex flex-shrink-0 ms-2">
                  <v-tooltip bottom v-if="isManager">
                    <template #activator="{ on }">
                      <v-btn
                        icon
                        v-on="on"
                        :aria-label="$t('notes.label.editPage')"
                        class="pa-0 mt-0"
                        :href="editNoteLink"
                        target="_blank">
                        <v-icon
                          size="20"
                          class="clickable edit-note-click">
                          fas fa-edit
                        </v-icon>
                      </v-btn>
                    </template>
                    <span class="caption">{{ $t('notes.label.editPage') }}</span>
                  </v-tooltip>
                </div>
                <extension-registry-components
                  :params="params"
                  name="NotesDetails"
                  type="notes-toolbar"
                  parent-element="div"
                  element="div"
                  class="d-flex flex-shrink-0" />
                <note-favorite-action
                  :icon-size="20"
                  :note="note"
                  :activity-id="note.activityId"
                  class="flex-shrink-0 ms-2" />
                <div
                  class="d-inline-flex flex-shrink-0 ms-2">
                  <v-tooltip bottom>
                    <template #activator="{ on, attrs }">
                      <v-btn
                        id="noteActionsMenuButton"
                        v-on="on"
                        @click="$root.$emit('display-action-menu')"
                        v-bind="attrs"
                        :aria-label="$t('notes.label.noteActions')"
                        :aria-expanded="actionsMenuOpened ? 'true' : 'false'"
                        aria-haspopup="menu"
                        class="pa-0 mt-0"
                        icon>
                        <v-icon
                          size="20"
                          class="clickable">
                          fas fa-ellipsis-v
                        </v-icon>
                      </v-btn>
                    </template>
                    <span class="caption">{{ $t('notes.label.openMenu') }}</span>
                  </v-tooltip>
                </div>
              </div>
            </v-col>
          </v-row>
          <v-card flat class="d-sm-grid">
            <v-img
              v-if="hasFeaturedImage"
              :key="`featured-image-${note.id}-${note.lang || 'default'}`"
              :alt="featuredImageAltText"
              :src="featuredImageLink"
              :max-height="featuredImageMaxHeight"
              contain
              class="mb-5"
              width="100%" />
          </v-card>
          <div class="notes-title">
            <p
              ref="noteTitle"
              class="title text-color text-break"
              tabindex="-1">
              <span>
                {{ noteTitleToDisplay }}
              </span>
              <span>
                <notes-translation-menu
                  :note="note"
                  :translations="translations"
                  :selected-translation="selectedTranslation"
                  @change-translation="changeTranslation" />
              </span>
              <extension-registry-components
                name="NotesDetailTitle"
                type="notes-overview-extensions"
                element-class="ms-3"
                parent-element="span"
                element="span" />
            </p>
          </div>
          <p
            v-if="hasSummary"
            class="note-summary text-break text-sub-title mt-4 mb-0">
            {{ noteSummary }}
          </p>
          <extension-registry-components
            v-if="hasAssociatedEvent && mdAndDown"
            :params="noteDetailsExtensionsParams"
            :key="extensionKey"
            name="ContentDetails"
            type="content-event-detail"
            parent-element="div"
            element="div"
            class="mx-1" />
        </div>
        <div class="d-flex align-start note-content mt-8 my-4" v-if="!hasEmptyContent && !isHomeNoteDefaultContent">
          <div
            class="text-color flex-grow-1 min-width-0">
            <note-content-view
              :key="note.id"
              :content="noteContent"
              :note-id="note.id"
              :note-book-type="noteBookType"
              :note-book-owner="noteBookOwner" />
          </div>
          <extension-registry-components
            v-if="hasAssociatedEvent && !mdAndDown"
            :params="noteDetailsExtensionsParams"
            :key="extensionKey"
            name="ContentDetails"
            type="content-event-detail"
            parent-element="div"
            element="div"
            class="position-sticky d-flex flex-shrink-0 me-1 ms-auto" />
        </div>
        <div class="mt-12" v-else-if="noteChildren && !hasChildren || hasDraft && hasEmptyContent">
          <div class="d-flex flex-column justify-center text-center">
            <v-icon size="60" class="secondary--text">
              fa-clipboard
            </v-icon>
            <div v-if="isManager" class="mt-5">
              <p class="notes-welcome-patragraph">
                <span>{{ $t('notes.label.no-content-no-redactor.content.first') }}</span>
                <v-tooltip bottom>
                  <template #activator="{ on }">
                    <v-btn
                      class="pa-0"
                      icon
                      v-on="on"
                      :aria-label="$t('notes.label.editPage')"
                      :href="editNoteLink"
                      target="_blank">
                      <v-icon
                        size="16"
                        class="clickable edit-note-click">
                        mdi-square-edit-outline
                      </v-icon>
                    </v-btn>
                  </template>
                  <span class="caption">{{ $t('notes.label.editPage') }}</span>
                </v-tooltip>
                <span v-if="!hasDraft">{{ $t('notes.label.no-content.no-redactor.content.last') }}</span>
                <v-tooltip bottom v-if="!hasDraft">
                  <template #activator="{ on }">
                    <v-btn
                      class="pa-0"
                      v-on="on"
                      :aria-label="$t('notes.label.addPage')"
                      :href="addNoteLink"
                      target="_blank"
                      icon>
                      <v-icon
                        size="16"
                        class="clickable add-note-click">
                        fas fa-plus
                      </v-icon>
                    </v-btn>
                  </template>
                  <span class="caption">{{ $t('notes.label.addPage') }}</span>
                </v-tooltip>
              </p>
            </div>
            <div v-else-if="note.id" class="mt-5">
              <h4 class="notes-welcome-title font-weight-bold text-color">
                {{ $t('notes.label.no-content-redactor-title').replace('{0}', spaceDisplayName) }}
              </h4>
              <p class="notes-welcome-patragraph">
                <span>{{ $t('notes.label.no-content.redactor.content.first') }}</span>
                <a :href="spaceMembersUrl" class="text-decoration-underline">{{ $t('notes.label.no-content-manager') }}</a>
                <span>{{ $t('notes.label.or') }}</span>
                <a :href="spaceMembersUrl" class="text-decoration-underline">{{ $t('notes.label.no-content-redactor') }}</a>
                <span>{{ $t('notes.label.no-content.redactor.content.last') }}</span>
              </p>
            </div>
          </div>
        </div>
        <div v-else>
          <v-treeview
            v-if="noteChildren?.length"
            ref="noteTreeview"
            :items="noteChildren"
            class="ps-1 notes-custom-treeview"
            item-key="noteId"
            expand-icon=""
            dense>
            <template #prepend="{ item, open }">
              <note-treeview-item-prepend
                :item="item"
                :open="open"
                @click="fetchChildren(item, $refs.noteTreeview)" />
            </template>
            <template #label="{ item }">
              <note-content-table-item
                :note="item"
                @open-note="openNoteChild" />
            </template>
          </v-treeview>
        </div>
        <extension-registry-components
          :params="extensionParams"
          name="NotesDetailsFooter"
          type="notes-attachment-list"
          element-class="ms-3" />
      </div>
      <div v-else class="note-not-found-wrapper text-center mt-6">
        <v-img
          :src="noteNotFountImage"
          class="mx-auto"
          max-height="150"
          max-width="250"
          contain
          eager />
        <p class="title mt-3 text-light-color">{{ $t('notes.label.noteNotFound') }}</p>
        <a
          class="btn btn-primary"
          :href="defaultPath">
          {{ $t('notes.label.noteNotFound.button') }}
        </a>
      </div>
    </div>
    <exo-confirm-dialog
      ref="DeleteNoteDialog"
      :message="confirmMessage"
      :title="hasDraft ? $t('popup.confirmation.delete.draft') : $t('popup.confirmation.delete')"
      :ok-label="$t('notes.button.delete')"
      :cancel-label="$t('notes.button.cancel')"
      persistent
      @ok="deleteNote()"
      @dialog-opened="$emit('confirmDialogOpened')"
      @dialog-closed="$emit('confirmDialogClosed')" />
    <notes-actions-menu
      v-if="!isMobile"
      :note="note" />
    <notes-mobile-action-menu
      v-else
      ref="notesMobileActionMenu"
      :note="note" />
    <note-treeview-drawer
      ref="notesBreadcrumb" />
    <version-history-drawer
      :versions="noteVersionsArray"
      :can-manage="this.note.canManage"
      :disable-restore-version="translationDisplayed"
      :show-load-more="hasMoreVersions"
      @open-version="displayVersion($event)"
      @restore-version="restoreVersion($event)"
      @load-more="loadMoreVersions"
      ref="noteVersionsHistoryDrawer" />
    <note-import-drawer
      ref="noteImportDrawer" />
    <note-featured-image-drawer
      ref="featuredImageDrawer"
      :note="note"
      :has-featured-image="hasFeaturedImage" />
    <note-editor-metadata-drawer
      ref="metadataDrawer"
      :has-featured-image="storedHasFeaturedImage"
      @metadata-updated="saveMetadata" />
    <note-publication-target-drawer />
    <note-publication-drawer
      ref="publicationDrawer"
      :has-featured-image="storedHasFeaturedImage"
      :is-publishing="isPublishing"
      :params="{
        spaceId: spaceId,
        allowedTargets: publishTargets,
        canPublish: canPublish,
        canSchedule: canScheduleNotePublication
      }"
      :edit-mode="published"
      @publish="publishNote" />
  </v-app>
</template>
<script>

import {notesConstants} from '../../../javascript/eXo/wiki/notesConstants.js';
import JSPDF from 'jspdf';

export default {
  props: {
    treeViewExpended: {
      type: Boolean,
      default: true
    },
  },
  data() {
    return {
      actionsMenuOpened: false,
      versionsPageSize: null,
      note: {},
      lastUpdatedTime: '',
      lang: eXo.env.portal.language,
      dateTimeFormat: {
        year: 'numeric',
        month: 'long',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      },
      dateTimeFormatZip: {
        year: 'numeric',
        month: 'numeric',
        day: 'numeric',
      },
      confirmMessage: '',
      spaceDisplayName: eXo.env.portal.spaceDisplayName,
      spaceId: eXo.env.portal.spaceId,
      noteBookType: eXo.env.portal.spaceName ? 'group' : 'user',
      noteBookOwner: eXo.env.portal.spaceGroup ? `/spaces/${eXo.env.portal.spaceGroup}` : eXo.env.portal.profileOwner,
      noteNotFountImage: '/notes/skin/images/notes_not_found.png',
      emptyNoteWithManager: '/notes/images/no-content-with-manager.png',
      emptyNoteNoManager: '/notes/images/no-content-no-manager.png',
      defaultPath: 'Home',
      existingNote: true,
      currentPath: window.location.pathname,
      currentNoteBreadcrumb: [],
      loadData: false,
      openTreeView: false,
      hideElementsForSavingPDF: false,
      pdfNoteId: null,
      noteVersions: [],
      actualVersion: {},
      noteContent: '',
      displayLastVersion: true,
      noteChildren: null,
      isDraft: false,
      noteTitle: '',
      noteSummary: '',
      storedProperties: null,
      spaceMembersUrl: `${eXo.env.portal.context}/g/:spaces:${eXo.env.portal.spaceGroup}/${eXo.env.portal.spaceUrl}/members`,
      childNodes: [],
      exportStatus: '',
      exportId: 0,
      exportCancelled: false,
      exportStart: 0,
      iframelyOriginRegex: /^https?:\/\/if-cdn\.com$/,
      selectedTranslation: { value: null, text: this.$t('notes.label.translation.originalVersion') },
      translations: [],
      languages: [],
      slectedLanguage: null,
      translationsMenu: false,
      originalVersion: { value: '', text: this.$t('notes.label.translation.originalVersion') },
      illustrationBaseUrl: `${eXo.env.portal.context}/${eXo.env.portal.rest}/notes/illustration/`,
      featuredImageMaxHeight: 400,
      initialized: false,
      isPublishing: false,
      publishTargets: [],
      canPublish: false,
      canSchedule: false,
      published: false,
      ascending: false,
      sortMenu: false,
      sortField: 'lastUpdated',
      publicationSettings: {},
      extensionKey: 0,
      categories: [],
      categoriesListDrawerOpened: false
    };
  },
  provide() {
    return {
      openNoteChild: this.openNoteChild,
      fetchChildren: this.fetchChildren,
      getNoteLanguages: this.getNoteLanguages,
    };
  },
  computed: {
    displayedCategories() {
      return this.categories?.slice(0, 2) || [];
    },
    categoriesCount() {
      return this.categories?.length || 0;
    },
    remainingCategoriesCount() {
      return this.categoriesCount - 2;
    },
    extensionParams() {
      return {
        entityId: this.entityId,
        entityType: this.entityType,
      };
    },
    publicationParameters() {
      return this.publicationSettings?.savedSettings?.parameters;
    },
    hasAssociatedEvent() {
      return !!this.publicationParameters?.eventId;
    },
    noteDetailsExtensionsParams() {
      return {
        eventId: this.publicationParameters?.eventId,
        customBreakPointThreshold: this.treeViewExpended && 350 || 0
      };
    },
    mdAndDown () {
      return this.$vuetify.breakpoint.width < this.$vuetify.breakpoint.thresholds.md;
    },
    noteHomeTitle() {
      return this.spaceId ? this.$t('notes.label.noteHome') : this.$t('notes.label.myNotes');
    },
    entityId() {
      return this.note?.draftPage && this.note?.id || this.note.latestVersionId;
    },
    entityType() {
      return this.note.draftPage && 'WIKI_DRAFT_PAGES' || 'WIKI_PAGE_VERSIONS';
    },
    params() {
      return {
        note: this.note,
      };
    },
    hasSummary() {
      return this.note?.properties?.summary?.length;
    },
    langParam() {
      return this.note?.lang && `&lang=${this.note?.lang}` || '';
    },
    noteFeatureImageUpdatedDate() {
      return this.note?.properties?.featuredImage?.lastUpdated || 0;
    },
    storedHasFeaturedImage() {
      return this.storedProperties ? !!this.storedProperties.featuredImage?.id : this.hasFeaturedImage;
    },
    hasFeaturedImage() {
      return !!this.note?.properties?.featuredImage?.id;
    },
    featuredImageAltText() {
      return this.note?.properties?.featuredImage?.altText;
    },
    featuredImageLink() {
      // Twice the displayed height, for HiDPI. The server never upscales.
      const size = 2 * this.featuredImageMaxHeight;
      return `${this.illustrationBaseUrl}${this.note?.id}?v=${this.noteFeatureImageUpdatedDate}&isDraft=${this.isDraft}${this.langParam}&size=0x${size}`;
    },
    noteVersionsArray() {
      return this.noteVersions.slice(0, this.versionsPageSize);
    },
    allNoteVersionsCount() {
      return this.noteVersions.length;
    },
    hasMoreVersions() {
      return this.allNoteVersionsCount > this.versionsPageSize;
    },
    isHomeNoteDefaultContent() {
      return !this.note.parentPageId && ( this.noteContent===`<h1> Welcome to Space ${this.spaceDisplayName} Notes Home </h1>` || this.noteContent === '');
    },
    isMobile() {
      return this.$root.isMobile;
    },
    isAvailableNote() {
      return this.existingNote;
    },
    notebreadcrumb() {
      return this.currentNoteBreadcrumb;
    },
    hasDraft(){
      return !!this.note?.draftPage;
    },
    addNoteLink() {
      return `${eXo.env.portal.context}/${eXo.env.portal.portalName}/notes-editor?spaceId=${eXo.env.portal.spaceId}&parentNoteId=${this.note.id}&spaceGroupId=${eXo.env.portal?.spaceGroup}&notePageUri=${encodeURIComponent(eXo.env.portal.selectedNodeUri)}`;
    },
    editNoteLink() {
      const translation = this.selectedTranslation.value ? `&translation=${this.selectedTranslation.value}` : '';
      return `${eXo.env.portal.context}/${eXo.env.portal.portalName}/notes-editor?noteId=${this.note.id}${translation}&spaceGroupId=${eXo.env.portal?.spaceGroup}&isDraft=${this.isDraft}&parentNoteId=${this.parentPageId}&notePageUri=${encodeURIComponent(eXo.env.portal.selectedNodeUri)}`;
    },
    hasEmptyContent(){
      return !this.note?.content;
    },
    hasChildren(){
      return this.noteChildren?.length;
    },
    isManager(){
      return this.note?.canManage;
    },
    notesPageName() {
      if (this.currentPath.endsWith(eXo.env.portal.selectedNodeUri)||this.currentPath.endsWith(`${eXo.env.portal.selectedNodeUri}/`)){
        return 'homeNote';
      } else {
        const noteId = this.currentPath.split(`${eXo.env.portal.selectedNodeUri}/`)[1];
        if (noteId) {
          return noteId;
        } else {
          return 'homeNote';
        }

      }
    },
    noteId() {
      const pathParams = this.currentPath.split('/');
      const noteId = this.isDraft ? this.currentPath.split('/')[pathParams.length - 2] : this.currentPath.split('/')[pathParams.length - 1];
      if (!isNaN(noteId)) {
        return noteId;
      } else {
        return 0;
      }
    },
    appName() {
      const uris = eXo.env.portal.selectedNodeUri.split('/');
      return uris[uris.length - 1];
    },
    canScheduleNotePublication() {
      return this.note?.canManage || this.canSchedule;
    },
    targetLang() {
      return this.selectedTranslation?.value || this.lang;
    },
    translationDisplayed() {
      return !!this.selectedTranslation?.value;
    },
    parentPageId() {
      return this.note?.parentPageId;
    },
    noteTitleToDisplay() {
      return this.note.title === 'Home' ? this.noteHomeTitle : this.note.title;
    }
  },
  watch: {
    'note.id': 'loadPublicationSettings',
    noteDetailsExtensionsParams() {
      if (this.noteDetailsExtensionsParams?.eventId) {
        this.extensionKey++;
      }
    },
    note() {
      this.refreshCategories();
      if (!this.note.draftPage) {
        this.getNoteVersionByNoteId(this.note.id);
      }
      if ( this.note && this.note.breadcrumb && this.note.breadcrumb.length ) {
        this.note.breadcrumb[0].title = this.getHomeTitle(this.note.breadcrumb[0].title);
        this.currentNoteBreadcrumb = this.note.breadcrumb;
      }
      this.noteTitle = !this.note.parentPageId && this.note.title==='Home' ? this.noteHomeTitle : this.note.title;
      this.noteContent = this.note.content;
      this.noteSummary = this.note?.properties?.summary;
      if (this.hasEmptyContent || this.isHomeNoteDefaultContent) {
        this.retrieveNoteTreeById();
      }
    },
    actualVersion() {
      if (!this.isDraft && this.actualVersion) {
        this.noteContent = this.actualVersion.content;
        this.displayLastVersion = false;
      }
    },
    exportStatus(){
      if (this.exportStatus.status==='ZIP_CREATED'){
        this.stopGetStatus();
        // the archive is fetched once: a poll answered later is ignored
        const exportId = this.exportId;
        this.exportId = 0;
        this.getExportedZip(exportId);
        this.exportStatus = {status: '', action: {}};
      }
      if (this.exportStatus.status==='FAILED'){
        this.stopGetStatus();
        this.endExport(true);
      }
    },
    initialized() {
      if (this.initialized) {
        Vue.prototype.$utils.includeExtensions('NotesExtension');
        const urlHash = window.location.hash;
        if (urlHash) {
          const elementId = urlHash.substring(1);
          const targetElement = document.getElementById(elementId);
          if (targetElement) {
            targetElement.scrollIntoView({ behavior: 'smooth' });
          }
        }
      }
    },
    noteTitle() {
      const companyName = eXo.env.portal.companyName || '';
      const siteLabel = eXo.env.portal.spaceDisplayName || eXo.env.portal.siteLabel;
      let title = this.noteTitle;
      if (this.note && !this.note.parentPageId && this.note.title === 'Home') {
        title = 'Notes';
      }
      const parts = [title, siteLabel, companyName].filter(p => !!p);
      window.document.title = parts.join(' - ');
    }
  },
  created() {
    this.getAvailableLanguages();
    const queryPath = window.location.search;
    const urlParams = new URLSearchParams(queryPath);
    if (urlParams.has('translation')) {
      this.updateSelectedTranslation({value: urlParams.get('translation')});
    }
    if (this.currentPath.endsWith('draft')) {
      this.isDraft = true;
    }
    this.$root.$on('open-note-by-name', (noteName, isDraft) => {
      if (!isDraft) {
        this.noteId = noteName;
        this.getNoteByName(noteName,'tree',true);
      } else {
        this.getDraftNote(noteName);
      }
    });
    this.$root.$on('action-menu-state-changed', opened => this.actionsMenuOpened = opened);
    this.$root.$on('confirmDeleteNote', () => {
      this.confirmDeleteNote();
    });
    this.$root.$on('show-alert', this.displayMessage);
    this.$root.$on('delete-note', () => {
      this.confirmDeleteNote();
    });
    this.$root.$on('move-page', (note, newParentNote) => {
      this.moveNote(note, newParentNote);
    });
    this.$root.$on('export-notes', (notesSelected,importAll,homeNoteId) => {
      this.exportNotes(notesSelected,importAll,homeNoteId);
    });
    this.$root.$on('cancel-export-notes', () => {
      this.cancelExportNotes();
    });
    this.$root.$on('import-notes', (uploadId,overrideMode) => {
      this.importNotes(uploadId,overrideMode);
    });
    window.addEventListener('popstate', this.handlePopstate);
    this.$root.$on('reorder-notes', this.handleReorder);
    this.$root.$on('update-note-title', this.updateNoteTitle);
    this.$root.$on('update-note-content', this.updateNoteContent);
    this.$root.$on('update-note-summary', this.updateNoteSummary);
    this.$root.$on('update-selected-translation', this.updateSelectedTranslation);
    window.addEventListener('message', (event) => {
      if (this.iframelyOriginRegex.test(event.origin)) {
        const data = JSON.parse(event.data);
        if (data.method === 'open-href') {
          this.openLink(data.href, true, true);
        }
      }
    });

    this.$root.$on('open-note-treeview', this.openNoteTreeView);
    this.$root.$on('note-export-pdf', this.createPDF);
    this.$root.$on('open-note-history', this.openNoteVersionsHistoryDrawer);
    this.$root.$on('open-note-properties', () => this.$refs.metadataDrawer.open(this.storedProperties ? {...this.note, properties: this.storedProperties} : this.note));
    this.$root.$on('open-note-treeview-export', this.openNoteTreeView);
    this.$root.$on('open-note-import-drawer', this.openImportDrawer);
    this.$root.$on('open-publish-drawer', this.openPublishDrawer);
    this.$root.$on('duplicate-note', this.duplicateNote);
    this.$root.$on('manage-note-categories', this.openCategoriesDrawer);
    document.addEventListener('note-published', this.handleNotePublished);
    document.addEventListener('publication-extensions-updated', this.loadPublicationSettings);
  },
  mounted() {
    this.handleChangePages();
  },
  beforeDestroy() {
    window.removeEventListener('popstate', this.handlePopstate);
    document.removeEventListener('note-published', this.handleNotePublished);
  },
  methods: {
    loadPublicationSettings() {
      const extension = extensionRegistry.loadExtensions('Publication', 'note-publication-settings')?.[0];
      if (!extension) {
        return null;
      }
      this.publicationSettings = structuredClone(extension?.getSettings() || {});
    },
    publishNote(publicationSettings, note, extensionsCallback) {
      const scheduleSettings = publicationSettings?.scheduleSettings;
      const noteArticle = structuredClone(note || this.note);
      noteArticle.schedulePostDate = scheduleSettings?.postDate;
      noteArticle.scheduleUnpublishDate = scheduleSettings?.unpublishDate;
      noteArticle.activityPosted = publicationSettings?.post;
      noteArticle.categories = publicationSettings?.selectedCategoryIds;
      noteArticle.published = publicationSettings?.publish;
      noteArticle.targets = publicationSettings?.selectedTargets;
      noteArticle.audience = publicationSettings?.selectedAudience;
      noteArticle.isHomeDefaultContent = this.isHomeNoteDefaultContent;
      noteArticle.hasChildren = this.hasChildren;
      this.isPublishing = true;
      if (note) {
        this.$notesService.updateNoteById(note).then(() => {
          this.reloadStoredProperties(note.id);
          document.dispatchEvent(new CustomEvent('publish-note', {
            detail: {
              editPublication: false,
              article: noteArticle,
              scheduleSettings: null,
              extensionsCallback
            }
          }));
        });
      } else {
        document.dispatchEvent(new CustomEvent('publish-note', {
          detail: {
            editPublication: true,
            article: noteArticle,
            scheduleSettings: scheduleSettings,
            extensionsCallback
          }
        }));
      }
    },
    openPublishDrawer(publicationParams) {
      const savedSettings = publicationParams?.savedSettings;
      this.published = !!savedSettings;
      this.publishTargets = publicationParams.targets;
      this.canPublish = publicationParams?.canPublish;
      this.canSchedule = publicationParams?.canSchedule;
      this.note = Object.assign(this.note, savedSettings);
      this.note.categories = this.note.categoryIds;
      // A first publish opens, like the Properties drawer, from the note's stored
      // properties: it saves them, so the displayed version's snapshot must not
      // reach it. An existing publication keeps this.note, which the merge above
      // gave the article's properties, and where its edit save reads the toggles.
      const publicationNote = this.storedProperties && !savedSettings ? {...this.note, properties: structuredClone(this.storedProperties)} : this.note;
      setTimeout(() => {
        this.$refs.publicationDrawer.open(publicationNote);
      },200);
    },
    closeMobileActionMenu() {
      setTimeout(() => {
        this.$refs.notesMobileActionMenu?.close();
      }, 200);
    },
    openNoteTreeView(note, action) {
      this.$refs.notesBreadcrumb.open(note, action);
      this.closeMobileActionMenu();
    },
    openImportDrawer() {
      this.$refs.noteImportDrawer.open();
      this.closeMobileActionMenu();
    },
    async refreshCategories() {
      if (this.note?.categoryIds?.length) {
        const categories = await Promise.all(this.note.categoryIds.map(id => this.$categoryService.getCategory(id).catch(() => null)));
        this.categories = categories.filter(category => category);
      } else {
        this.categories = [];
      }
    },
    openCategoriesDrawer() {
      this.$refs?.categoriesDrawer?.openDrawer();
      this.closeMobileActionMenu();
    },
    async openCategoriesListDrawer() {
      this.categoriesListDrawerOpened = true;
      await this.$nextTick();
      this.$refs.categoriesListDrawer.open(this.categories);
    },
    openContentListDrawer(category) {
      this.$refs.contentListDrawer.open(category.id);
    },
    updateCategories(categoryIds) {
      const objectType = this.note.activityId ? 'activity' : 'notes';
      const objectId = this.note.activityId ? this.note.activityId : this.note.id;
      return this.$categoryLinkService.updateCategories({
        objectType,
        objectId,
        spaceId: this.note.spaceId,
        oldCategories: this.note.categoryIds || [],
        newCategories: categoryIds || [],
        dropExisting: true,
      }).then(() => {
        this.note = {...this.note, categoryIds};
        this.$root.$emit('show-alert', {type: 'success', message: this.$t('notes.menu.label.manageCategories.success')});
      }).catch(async (e) => {
        console.error('Error while updating the note categories', e);
        // Keep what has really been saved as the reference state, so that a retry is not refused again
        this.note = {...this.note, categoryIds: this.$categoryLinkService.getCategoryIdsAfterFailure(this.note.categoryIds || [], e)};
        const message = await this.$categoryLinkService.getUpdateErrorMessage(e, this.$t.bind(this));
        this.$root.$emit('show-alert', {type: 'error', message: message || this.$t('notes.menu.label.manageCategories.error')});
      });
    },
    updateNoteTitle(title) {
      this.noteTitle = title;
    },
    updateNoteContent(content) {
      this.noteContent = content;
    },
    updateNoteSummary(summary) {
      this.noteSummary = summary;
    },
    updateSelectedTranslation(translation) {
      if (!this.initialized) {
        return;
      }
      this.selectedTranslation = translation;
    },
    getNoteLink(noteId) {
      const baseUrl = window.location.href;
      return `${baseUrl.substring(0, baseUrl.lastIndexOf('/') + 1)}${noteId}`;
    },
    loadMoreVersions() {
      this.versionsPageSize += this.versionsPageSize;
    },
    handlePopstate(event) {
      this.currentPath = window.location.pathname;
      this.isDraft = this.currentPath.endsWith('/draft');
      if (event?.state?.translation) {
        this.updateSelectedTranslation(event?.state?.translation);
      }
      this.handleChangePages();
    },
    handleReorder(requestData) {
      if (requestData.sourceParentId !== requestData.targetParentId && requestData.pageId === this.note.id && !!requestData.pageName) {
        this.getNoteByName(requestData.pageName,'tree',true);
      }
    },
    handleChangePages() {
      if (this.noteId) {
        if (this.isDraft) {
          this.getDraftNote(this.noteId);
        } else {
          this.getNoteById(this.noteId,'',true);
        }
      } else {
        this.getNoteByName(this.notesPageName,'',true);
      }
    },
    openNoteFromBreadcrumb(noteName) {
      // the breadcrumb link that had the focus is re-rendered with the opened note: the focus goes to its title
      return this.getNoteByName(noteName, 'breadCrumb', true)
        .then(() => this.$refs.noteTitle?.focus());
    },
    getHomeTitle(title) {
      return title === 'Home' && this.noteHomeTitle || title;
    },
    openLink(href, newTab, external) {
      if (/^\s*(javascript|data|vbscript|file):/i.test(href)) {
        return;
      }
      const link = document.createElement('a');
      link.href = href;
      if (newTab) {
        link.target = '_blank';
      }
      if (external) {
        link.rel = 'noopener noreferrer nofollow';
      }
      link.style.display = 'none';
      document.body.appendChild(link);
      link.click();
      link.remove();
    },
    deleteNote() {
      if (this.hasDraft) {
        this.$notesService.deleteDraftNote(this.note).then(() => {
          this.getNoteByName(this.notebreadcrumb[this.notebreadcrumb.length - 2].id);
        }).catch(e => {
          console.error('Error when deleting draft note', e);
        });
      } else {
        this.$notesService.deleteNotes(this.note).then(() => {
          this.getNoteByName(this.notebreadcrumb[this.notebreadcrumb.length - 2].id);
        }).catch(e => {
          console.error('Error when deleting note', e);
        });
      }
    },
    moveNote(note, newParentNote){
      note.parentPageId=newParentNote.id;
      this.$notesService.moveNotes(note, newParentNote).then(() => {
        this.getNoteByName(note.name);
        this.$root.$emit('note-moved');
        this.$root.$emit('close-note-tree-drawer');
        this.$root.$emit('show-alert', {type: 'success',message: this.$t('notes.alert.success.label.noteMoved')});
      }).catch(e => {
        console.error('Error when move note page', e);
        this.$root.$emit('show-alert', {
          type: 'error',
          message: this.$t(`notes.message.${e.message}`)
        });
      });
    },
    exportNotes(notesSelected, exportAll, homeNoteId) {
      if (exportAll) {
        notesSelected = homeNoteId;
      }
      // only the latest start is followed: an export under way is cancelled, a start not yet answered once it is
      this.stopGetStatus();
      if (this.exportId) {
        this.$notesService.cancelExportNotes(this.exportId).catch(e => console.error('Error when cancelling a notes export', e));
      }
      const exportStart = ++this.exportStart;
      this.exportId = 0;
      this.exportCancelled = false;
      // The server draws the export's id: the status is polled once it answered it
      return this.$notesService.exportNotes(notesSelected, exportAll).then(exportId => {
        if (exportStart !== this.exportStart) {
          this.$notesService.cancelExportNotes(exportId).catch(e => console.error('Error when cancelling a notes export', e));
          return;
        }
        this.exportId = exportId;
        if (this.exportCancelled) {
          // cancelled before the server answered its id
          this.cancelExportNotes();
        } else {
          this.getExportStatus();
        }
      }).catch(e => {
        console.error('Error when exporting notes', e);
        if (exportStart === this.exportStart) {
          this.endExport(!this.exportCancelled);
        }
      });
    },
    endExport(showError) {
      // ends the export drawer's progress, which only an export status closes
      this.exportId = 0;
      this.exportStatus = {status: '', action: {}};
      this.$refs.notesBreadcrumb.setExportStaus(this.exportStatus);
      if (showError) {
        this.$root.$emit('show-alert', {
          type: 'error',
          message: this.$t('notes.message.export.error')
        });
      }
    },
    cancelExportNotes() {
      this.stopGetStatus();
      if (!this.exportId) {
        // its start is not answered yet: it is cancelled once its id is
        this.exportCancelled = true;
        return;
      }
      const exportId = this.exportId;
      this.exportId = 0;
      this.$notesService.cancelExportNotes(exportId).then(() => {
        this.$root.$emit('show-alert', {type: 'success', message: this.$t('notes.alert.success.label.export.canceled')});
      }).catch(e => {
        this.$root.$emit('show-alert', {
          type: 'error',
          message: this.$t(`notes.message.${e.message}`)
        });
      });
    },
    getExportedZip(exportId) {
      const date = this.$dateUtil.formatDateObjectToDisplay(Date.now(), this.dateTimeFormatZip, this.lang);
      this.$notesService.getExportedZip(exportId).then((transfer) => {
        return transfer.blob();
      }).then((bytes) => {
        const elm = document.createElement('a');
        elm.href = URL.createObjectURL(bytes);
        elm.setAttribute('download', `${date}_notes_${this.spaceDisplayName}.zip`);
        elm.click();
        this.$root.$emit('show-alert', {type: 'success', message: this.$t('notes.alert.success.label.exported')});
      }).catch(e => {
        console.error('Error when export note page', e);
        this.$root.$emit('show-alert', {
          type: 'error',
          message: this.$t(`notes.message.${e.message}`)
        });
      });
    },
    getExportStatus() {
      const exportId = this.exportId;
      const intervalId = window.setInterval(() =>{
        return this.$notesService.getExportStatus(exportId).then(data => {
          // an answer for an export since cancelled or ended is ignored
          if (this.exportId !== exportId) {
            return;
          }
          this.exportStatus = data;
          this.$refs.notesBreadcrumb.setExportStaus(this.exportStatus);
        }).catch(() => {
          // a failed poll stops its own export's polling, never that of an export started since
          clearInterval(intervalId);
          // the user has no export of that id any more
          if (this.exportId === exportId) {
            this.endExport(true);
          }
        });
      }, 500);
      this.intervalId = intervalId;
    },
    stopGetStatus(){
      clearInterval(this.intervalId);
    },
    getNoteById(noteId, source, viewNote) {
      return this.$notesService.getNoteById(noteId,this.targetLang, source, this.noteBookType, this.noteBookOwner).then(data => {
        this.storeProperties(data?.properties);
        this.note = data || {};
        this.isDraft = data.draftPage;
        this.loadData = true;
        this.currentNoteBreadcrumb = this.note.breadcrumb;
        this.getNoteLanguages(noteId);
        this.selectedTranslation = this.note.lang ? { value: this.targetLang } : this.originalVersion;
        this.updateURL();
        if (viewNote){
          this.viewNoteStatistics(this.note);
        }
        return this.$nextTick();
      }).catch(e => {
        console.error('Error when getting note', e);
        this.existingNote = false;
      }).finally(() => {
        this.$root.$applicationLoaded();
        this.refreshTreeView();
        this.initialized = true;
      });
    },
    importNotes(uploadId,overrideMode){
      this.$notesService.importZipNotes(this.note.id,uploadId,overrideMode).then(() => {
        this.$root.$emit('close-note-tree-drawer');
        this.$root.$emit('show-alert', {type: 'success',message: this.$t('notes.alert.success.label.notes.imported')});
      }).catch(e => {
        console.error('Error when import notese', e);
        this.$root.$emit('show-alert', {
          type: 'error',
          message: this.$t(`notes.message.${e.message}`)
        });
      });
    },
    getNoteByName(noteName, source, viewNote) {
      return this.$notesService.getNote(this.noteBookType, this.noteBookOwner, noteName, source, this.targetLang).then(data => {
        this.storeProperties(data?.properties);
        this.note = data || {};
        this.isDraft = data.draftPage;
        this.loadData = true;
        this.currentNoteBreadcrumb = this.note.breadcrumb;
        this.getNoteLanguages(this.note.id);
        const translation = this.note.lang ? { value: this.targetLang } : this.originalVersion;
        this.updateSelectedTranslation(translation);
        this.updateURL();
        if (viewNote){
          this.viewNoteStatistics(this.note);
        }
        return this.$nextTick();
      }).catch(e => {
        console.error('Error when getting note', e);
        this.existingNote = false;
      }).finally(() => {
        this.$root.$applicationLoaded();
        this.refreshTreeView();
        this.initialized = true;
      });
    },
    getDraftNote(noteId) {
      return this.$notesService.getDraftNoteById(noteId,this.selectedTranslation.value).then(data => {
        this.storeProperties(data?.properties);
        this.note = {};
        this.note = data || {};
        this.isDraft = true;
        this.loadData = true;
        this.currentNoteBreadcrumb = this.note.breadcrumb;
        this.updateURL();
        return this.$nextTick();
      }).catch(e => {
        console.error('Error when getting note', e);
        this.existingNote = false;
      }).finally(() => {
        this.$root.$applicationLoaded();
        this.refreshTreeView();
        this.initialized = true;
      });
    },
    confirmDeleteNote: function () {
      let parentsBreadcrumb = '';
      for (let index = 0; index < this.notebreadcrumb.length - 1; index++) {
        parentsBreadcrumb = parentsBreadcrumb.concat(this.notebreadcrumb[index].title);
        if (index < this.notebreadcrumb.length - 2) {
          parentsBreadcrumb = parentsBreadcrumb.concat('>');
        }
      }
      this.confirmMessage = `${this.note.draftPage ? this.$t('popup.msg.confirmation.DeleteDraftInfo1', { 0: `<b>${this.note && this.note.title}</b>` }) :
        this.$t('popup.msg.confirmation.DeleteInfo1', { 0: `<b>${this.note && this.note.title}</b>` })}`
          + `<p>${this.$t('popup.msg.confirmation.DeleteInfo2')}</p>`
          + `<li>${this.$t('popup.msg.confirmation.DeleteInfo4')}</li>`
          + `<li>${this.note.draftPage ? this.$t('popup.msg.confirmation.DeleteDraftInfo5', {
            0: `<b>${parentsBreadcrumb}</b>`
          }) : this.$t('popup.msg.confirmation.DeleteInfo5', {
            0: `<b>${parentsBreadcrumb}</b>`
          })}</li>`;
      this.$refs.DeleteNoteDialog.open();
    },
    createPDF(note) {
      this.closeMobileActionMenu();
      const pending = this.pdfNoteId !== null;
      this.pdfNoteId = note.id;
      if (pending) {
        return;
      }
      document.dispatchEvent(new CustomEvent('displayTopBarLoading'));
      new Promise((resolve, reject) => window.require(['SHARED/html2canvas'], resolve, error => {
        window.require.undef('SHARED/html2canvas');
        reject(error);
      }))
        .then(() => {
          if (this.note?.id === this.pdfNoteId) {
            this.exportPDF(this.note);
          }
        })
        .catch(e => this.displayExportError(e))
        .finally(() => {
          this.pdfNoteId = null;
          document.dispatchEvent(new CustomEvent('hideTopBarLoading'));
        });
    },
    exportPDF(note) {
      this.hideElementsForSavingPDF = true;
      this.closeMobileActionMenu();
      window.setTimeout(() => {
        const title = `${this.noteTitle}`;
        if (note.title !== title) {
          this.noteTitle = note.title;
        }
        const self = this;
        this.$nextTick(() => {
          const element = this.$refs.content;
          this.hideElementsForSavingPDF = false;
          window.html2canvas(element, {
            useCORS: true
          }).then(function (canvas) {
            if (note.title !== title) {
              self.noteTitle = title;
            }
            const pdf = new JSPDF('p', 'mm', 'a4');
            const ctx = canvas.getContext('2d');
            const a4w = 170;
            const a4h = 257;
            const imgHeight = Math.floor(a4h * canvas.width / a4w);
            let renderedHeight = 0;

            while (renderedHeight < canvas.height) {
              const page = document.createElement('canvas');
              page.width = canvas.width;
              page.height = Math.min(imgHeight, canvas.height - renderedHeight);

              page.getContext('2d').putImageData(ctx.getImageData(0, renderedHeight, canvas.width, Math.min(imgHeight, canvas.height - renderedHeight)), 0, 0);
              pdf.addImage(page.toDataURL('image/jpeg', 1.0), 'JPEG', 10, 10, a4w, Math.min(a4h, a4w * page.height / page.width));
              renderedHeight += imgHeight;
              if (renderedHeight < canvas.height) {
                pdf.addPage();
              }
            }
            const filename = `${note.title}.pdf`;
            pdf.save(filename);
          }).catch(e => this.displayExportError(e));
        });
      }, 400);
    },
    displayExportError(error) {
      this.displayMessage({
        type: 'error',
        message: this.$t('notes.message.export.error')
      });
      console.error('Error when exporting note: ', error);
    },
    displayMessage(message) {
      this.$root.$emit('alert-message', message?.message, message?.type || 'success');
    },
    getNoteVersionByNoteId(noteId) {
      this.noteVersionsArray = [];
      this.noteVersions = [];
      return this.$notesService.getNoteVersionsByNoteId(noteId, this.selectedTranslation?.value).then(data => {
        this.noteVersions = data && data.reverse() || [];
        if (this.noteVersions.length) {
          this.displayVersion(this.noteVersions[0]);
          this.$root.$emit('version-restored', this.noteVersions[0]);
        }
      });
    },
    storeProperties(properties) {
      // the note's own stored metadata, which a version snapshot may be behind
      this.storedProperties = properties ? structuredClone(properties) : null;
    },
    propertiesLang() {
      return this.note?.lang || this.selectedTranslation?.value || '';
    },
    reloadStoredProperties(noteId) {
      // After a save that wrote the properties, the stored state is what the server
      // holds, not the request: an uploaded cover gets its file id there, and a
      // removed one is gone. The save's response may echo the request instead.
      // read in the language the next Properties save writes to, the original
      // version included, and drop an answer for a language switched meanwhile
      const lang = this.propertiesLang();
      return this.$notesService.getNoteById(noteId, lang, '', this.noteBookType, this.noteBookOwner).then(data => {
        if (String(this.note?.id) !== String(noteId) || this.propertiesLang() !== lang) {
          return;
        }
        this.storeProperties(data?.properties);
        if (this.actualVersion) {
          this.displayVersion(this.actualVersion);
        }
      }).catch(e => console.error('Error when reloading the note properties', e));
    },
    displayVersion(version) {
      const latest = version?.versionNumber != null && version.versionNumber === this.noteVersions[0]?.versionNumber;
      this.actualVersion = version;
      this.actualVersion.current = true;
      this.note.content = version?.content;
      this.note.title = version?.title;
      if (latest && this.storedProperties) {
        // The newest version, opened on load or from the history, is the note as
        // stored: its summary, cover and flags come from the note's own
        // properties, never from the version snapshot, which a Properties save
        // does not update and which would be written back.
        this.note.properties = structuredClone(this.storedProperties);
        this.noteSummary = this.note.properties.summary;
        this.noteTitle = version?.title;
        return;
      }
      // The summary and featured image (cover) are metadata stored per
      // note/translation, not per content version, so a version's properties may
      // not carry them. Preserve the note's current metadata (already resolved for
      // the active language) when the version doesn't provide it, otherwise
      // switching translation would wipe the per-language cover and summary.
      this.note.properties = {
        ...version?.properties,
        featuredImage: version?.properties?.featuredImage?.id
          ? version.properties.featuredImage
          : this.note?.properties?.featuredImage,
        summary: version?.properties?.summary ?? this.note?.properties?.summary,
      };
      this.noteSummary = this.note.properties.summary;
      this.noteTitle = version?.title;
    },
    restoreVersion(version) {
      const note = {
        id: this.note.id,
        name: version.name,
        title: version.title,
        content: version.content,
        updatedDate: version.updatedDate,
        owner: version.author,
        properties: version.properties
      };
      this.note.content = version.content;
      this.note.title = version.title;
      // A version carries properties only when metadata was stored for it; the
      // server then copies them to the note, otherwise it keeps the note's own.
      if (version.properties) {
        this.noteSummary = version.properties.summary;
        this.note.properties = version.properties;
      }
      this.$notesService.restoreNoteVersion(note,version.versionNumber)
        .then(() => {
          if (version.properties) {
            this.storeProperties(version.properties);
          }
        })
        .catch(e => {
          console.error('Error when restore note version', e);
          this.$root.$emit('version-restore-error');
        })
        .finally(() => {
          this.getNoteVersionByNoteId(this.note.id);
        });
    },
    openNoteVersionsHistoryDrawer() {
      if (!this.isDraft) {
        if ( this.note.canManage ) {
          this.versionsPageSize = Math.round((window.innerHeight-79)/80);
        } else {
          this.versionsPageSize = Math.round((window.innerHeight-79)/60);
        }
        this.$refs.noteVersionsHistoryDrawer.open();
      }
      this.closeMobileActionMenu();
    },
    fetchChildren(item, treeview) {
      if (item.isOpen) {
        treeview.updateOpen(item.noteId, false);
        item.isOpen = false;
        return;
      }
      item.isLoading = true;
      return this.$notesService.getNoteTreeLevel(item.path).then(data => {
        item.children = data?.jsonList;
        treeview.updateOpen(item.noteId, true);
        item.isOpen = true;
        item.isLoading = false;
      });
    },
    retrieveNoteTreeById() {
      this.note.wikiOwner = this.spaceId ? this.note.wikiOwner.substring(1) : this.note.wikiOwner;
      this.$notesService.getNoteTree(this.note.wikiType, this.note.wikiOwner, this.note.name, 'children').then(data => {
        if (data?.jsonList?.length) {
          this.noteChildren = data?.jsonList;
        }
        else {
          this.noteChildren = [];
        }
      });
    },
    openNoteChild(item) {
      const noteName = item.path.split('%2F').pop();
      this.$root.$emit('open-note-by-name', noteName);
      document.dispatchEvent(new CustomEvent('note-navigation-updated', {detail: item}));
    },
    updateNote(noteParam) {
      const note = {
        id: noteParam.id,
        title: noteParam.title,
        name: noteParam.name,
        wikiType: noteParam.wikiType,
        wikiOwner: noteParam.wikiOwner,
        content: '',
        parentPageId: null,
      };
      if (note.id) {
        this.$notesService.updateNoteById(note).catch(e => {
          console.error('Error when update note page', e);
        });
      }
    },
    updateURL(){
      const urlHash = window.location.hash;
      const charsToRemove = notesConstants.PORTAL_BASE_URL.length-notesConstants.PORTAL_BASE_URL.lastIndexOf(`/${this.appName}`);
      let translation = '';
      if (this.selectedTranslation.value) {
        translation = `?translation=${this.selectedTranslation.value}`;
      }
      const draftSuffix = this.isDraft ? '/draft' : '';
      notesConstants.PORTAL_BASE_URL = `${notesConstants.PORTAL_BASE_URL.slice(0,-charsToRemove)}/${this.appName}/${this.note.id}${draftSuffix}${translation}${urlHash}`;
      window.history.pushState({'translation': this.selectedTranslation}, window.document.title, notesConstants.PORTAL_BASE_URL);
    },
    getNoteLanguages(noteId){
      this.translations = [];
      return this.$notesService.getNoteLanguages(noteId).then(data => {
        this.translations =  data || [];
        if (this.translations.length>0) {
          this.translations = this.languages.filter(item1 => this.translations.some(item2 => item2 === item1.value));
          this.translations.sort((a, b) => a.text.localeCompare(b.text));
        }
        this.translations.unshift(this.originalVersion);
      });
    },
    getAvailableLanguages(){
      return this.$notesService.getAvailableLanguages().then(data => {
        this.languages = data || [];
      });
    },
    changeTranslation(translation){
      this.selectedTranslation = translation;
      return this.$notesService.getNoteById(this.note.id,this.selectedTranslation.value).then(data => {
        const note = data || {};
        if (note) {
          this.note.content = note.content;
          this.note.metadatas = note.metadatas;
          this.note.lang = note.lang;
          this.noteContent = note.content;
          this.note.title = note.title;
          this.note.latestVersionId = note.latestVersionId;
          this.noteTitle = !this.note.parentPageId && this.note.title==='Home' ? this.noteHomeTitle : this.note.title;
          this.note.properties = note?.properties;
          this.storeProperties(note?.properties);
          this.noteSummary = note?.properties?.summary;
        }
        this.updateURL();
        this.getNoteVersionByNoteId(this.note.id);
        this.viewNoteStatistics();
        return this.$nextTick();
      }).catch(e => {
        console.error('Error when getting note', e);
      });
    },
    saveMetadata(properties) {
      if (!properties) {
        return;
      }
      const lang = this.propertiesLang();
      this.$notesService.saveNoteMetadata(properties, lang).then(savedProperties => {
        this.note.properties = savedProperties;
        this.storeProperties(savedProperties);
        this.noteSummary = savedProperties?.summary;
        this.$root.$emit('show-alert', {type: 'success', message: this.$t('notes.alert.success.label.propertiesUpdated')});
      }).catch(e => {
        console.error('Error when saving note metadata', e);
        this.$root.$emit('show-alert', {type: 'error', message: this.$t('notes.alert.error.label.propertiesUpdate')});
      });
    },
    viewNoteStatistics() {
      if (this.isDraft) {
        return;
      }
      this.$notesService.markNoteAsViewed(this.note.id || this.noteId, this.selectedTranslation?.value);
    },
    refreshTreeView() {
      if (this.initialized) {
        this.$root.$emit('refresh-treeView-items', this.note);
      }
    },
    handleNotePublished(event) {
      const {editPublication, isPublishSchedule, link} = event.detail;
      this.isPublishing = false;
      this.$refs.publicationDrawer.close();
      // the publication wrote the note's properties, its hide flags included
      this.reloadStoredProperties(this.note.id);
      document.dispatchEvent(new CustomEvent('alert-message-html', {detail: {
        alertType: 'success',
        alertMessage: isPublishSchedule && this.$t('notes.schedule.success.message')
              || editPublication && this.$t('notes.publication.settings.update.success')
              || this.$t('notes.publication.success.message'),
        alertLink: link,
        alertLinkText: this.$t('notes.view.label')
      }}));
    },
    duplicateNote() {
      const properties = this.note?.properties;
      if (properties) {
        properties.draft = this.note?.draftPage;
      }
      const note = {
        title: `${this.$t('notes.menu.label.copyOf')} ${this.note.title}`,
        name: `${this.$t('notes.menu.label.copyOf')} ${this.note.name}`,
        lang: this.note.lang,
        wikiType: this.note.wikiType,
        wikiOwner: this.note.wikiOwner,
        content: this.note.content,
        parentPageId: this.note?.draftPage && this.note?.targetPageId === this.parentPageId ? null : this.parentPageId,
        toBePublished: false,
        appName: this.appName,
        properties: properties,
        extensionDataUpdated: false
      };
      const translation = this.selectedTranslation.value ? `&translation=${this.selectedTranslation.value}` : '';
      this.$notesService.createNote(note).then(duplicated => {
        this.openLink(`${eXo.env.portal.context}/${eXo.env.portal.portalName}/notes-editor?noteId=${duplicated.id}${translation}&spaceGroupId=${eXo.env.portal?.spaceGroup}&notePageUri=${encodeURIComponent(eXo.env.portal.selectedNodeUri)}`, true);
      }).catch(e => {
        this.$root.$emit('show-alert', {
          type: 'error',
          message: this.$t(`notes.message.${e.message}`)
        });
      });
    },
    openSidebarTreeView() {
      if (this.isMobile) {
        this.$root.$emit('open-note-tree-view-drawer', this.note);
      } else {
        this.$root.$emit('sidebar-tree-view-expend', true);
      }
    },
  }
};
</script>
