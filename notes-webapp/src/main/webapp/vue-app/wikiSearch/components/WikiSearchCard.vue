<template>
  <v-hover v-slot="{ hover }">
    <v-card
      flat
      class="hover-reveal-parent transparent pa-0">
      <v-list class="pa-0" :class="hover && 'light-grey-background-color no-border-radius' || ''">
        <v-list-item>
          <v-list-item-icon class="me-4">
            <v-icon size="32" class="icon-default-color mt-2">fas fa-clipboard</v-icon>
          </v-list-item-icon>

          <v-list-item-content>
            <div class="d-flex flex-row full-width align-center">
              <v-list-item-title class="flex-grow-1">
                <h1 class="title primary--text pt-1 mb-0 ps-0 my-auto align-center text-start text-truncate">
                  <a
                    :href="wikiUrl"
                    class="stretched-link"
                    v-sanitized-html="wikiTitle"></a>
                </h1>
              </v-list-item-title>
              <span
                :class="!isMobile && 'hover-reveal'"
                class="stretched-link-above ml-2">
                <note-favorite-action
                  :note="result"
                  @removed="$emit('refresh-favorite')" />
              </span>
            </div>

            <v-list-item-subtitle class="d-flex flex-column">
              <span class="d-flex flex-row mx-auto full-width">
                <span class="d-flex flex-row align-center" v-if="space">
                  <a
                    v-bind="attrs"
                    v-on="on"
                    :href="spaceUrl"
                    class="stretched-link-above flex-nowrap flex-shrink-0 d-flex spaceAvatar">
                    <v-avatar
                      :size="18"
                      tile
                      class="my-auto">
                      <img
                        :src="space.avatarUrl"
                        alt=""
                        class="object-fit-cover ma-auto"
                        loading="lazy">
                    </v-avatar>
                    <p class="ms-2 my-auto text-subtitle">{{ space.displayName }}</p>
                  </a>
                  <v-icon size="3" class="icon-default-color mx-3">fas fa-circle</v-icon>
                </span>
                <span class="stretched-link-above d-inline-flex align-center">
                  <exo-user-avatar
                    :profile-id="posterUsername"
                    :size="18"
                    small-font-size
                    :avatar="isMobile"
                    :popover="false" />
                </span>
                <v-icon
                  v-if="wikiUpdateDate"
                  size="3"
                  class="icon-default-color mx-3">fas fa-circle</v-icon>
                <v-icon
                  v-if="wikiUpdateDate"
                  size="12"
                  class="icon-default-color">fas fa-clock</v-icon>
                <date-format class="ms-1 my-auto" :value="wikiUpdateDate" />
              </span>
              <div
                v-if="summary"
                class="pt-2 text-wrap text-body-2 text-color text-break"
                :class="isMobile && 'text-truncate-2' || 'text-truncate-3'"
                v-sanitized-html="summary"></div>
              <div
                v-else-if="contentText"
                class="pt-2 text-wrap text-body-2 text-color text-break"
                :class="isMobile && 'text-truncate-2' || 'text-truncate-3'">
                {{ contentText }}
              </div>
              <div
                v-else-if="navigationItems.length"
                class="pt-2 text-wrap text-body-2 text-color text-break"
                :class="isMobile && 'text-truncate-2' || 'text-truncate-3'">
                <div
                  v-for="(item, index) in navigationItems"
                  :key="index"
                  class="text-truncate">
                  - {{ item }}
                </div>
              </div>
              <div
                v-else-if="!loadingNavigation && !hasMediaContent"
                class="pt-2 text-body-2 text-sub-title text-truncate">
                {{ $t('notes.search.noContent') }}
              </div>
              <search-field-matches
                :field-matches="fieldMatches"
                class="stretched-link-above" />
            </v-list-item-subtitle>
          </v-list-item-content>
        </v-list-item>
      </v-list>
    </v-card>
  </v-hover>
</template>

<script>
// The current navigation macro and the legacy children widget: the search result carries the stored
// content unmigrated, so a note book created before the macro still holds the legacy markup
const NAVIGATION_MACRO_CLASSES = ['navigation-img-wrapper', 'wiki-children-pages'];
const NAVIGATION_MACRO_SELECTOR = NAVIGATION_MACRO_CLASSES.map(name => `.${name}`).join(', ');

export default {
  props: {
    term: {
      type: String,
      default: null,
    },
    result: {
      type: Object,
      default: null,
    },
  },
  data: () => ({
    navigationItems: [],
    loadingNavigation: false,
  }),
  computed: {
    wikiUrl() {
      return this.result?.lang && this.result?.url || `${this.result?.url}?translation=original`;
    },
    excerpt() {
      return this.result?.excerpt;
    },
    wikiTitle() {
      return this.result && this.result.title || '';
    },
    posterUsername() {
      return this.result?.poster?.profile?.username;
    },
    space() {
      return this.result?.wikiOwner?.space;
    },
    summary() {
      return this.result?.summary || this.excerpt;
    },
    contentBody() {
      if (!this.result?.content) {
        return null;
      }
      // An inert document: the navigation macro's images are not fetched
      const body = new DOMParser().parseFromString(this.result.content, 'text/html').body;
      body.querySelectorAll(NAVIGATION_MACRO_SELECTOR).forEach(macro => macro.remove());
      return body;
    },
    contentText() {
      return this.contentBody?.textContent?.trim() || '';
    },
    hasMediaContent() {
      // A body without text is not empty when it holds an image, a video, an embed or a table
      return !!this.contentBody?.querySelector('img, video, audio, iframe, object, embed, table');
    },
    hasNavigationMacro() {
      const content = this.result?.content;
      return !!content && NAVIGATION_MACRO_CLASSES.some(name => content.includes(name));
    },
    notePath() {
      // The same path shape as the note page's tree: type/owner/name, the owner without its leading slash
      const owner = this.result?.noteBookOwner?.replace(/^\//, '');
      return owner && `${this.result.noteBookType}/${owner}/${this.result.pageName}` || null;
    },
    restUrl() {
      return `${eXo.env.portal.context}/${eXo.env.portal.rest}/notes`;
    },
    isMobile() {
      return this.$vuetify?.breakpoint?.smAndDown;
    },
    wikiUpdateDate() {
      return this.result?.updateDate;
    },
    fieldMatches() {
      return this.result?.fieldMatches || null;
    },
    spaceUrl() {
      if (!this.space?.id) {
        return '#';
      }
      return `${eXo.env.portal.context}/s/${this.space?.id}`;
    }
  },
  created() {
    if (!this.summary && !this.contentText && this.hasNavigationMacro && this.notePath) {
      this.retrieveNavigationItems();
    }
  },
  methods: {
    retrieveNavigationItems() {
      this.loadingNavigation = true;
      // The note is not read here: the note read endpoints migrate legacy content and save it
      return fetch(`${this.restUrl}/tree/children/notes?path=${encodeURIComponent(this.notePath)}`, {
        credentials: 'include',
      })
        .then(resp => resp?.ok && resp.json() || null)
        .then(data => this.navigationItems = (data?.jsonList || []).map(node => node.name))
        .catch(() => this.navigationItems = [])
        .finally(() => this.loadingNavigation = false);
    },
  },
};
</script>
