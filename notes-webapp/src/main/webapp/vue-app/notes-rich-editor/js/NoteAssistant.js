/*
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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */

/**
 * The assistant's entries Notes offers in a note's Properties, reached
 * through the assistant's own modules at run time: Notes does not depend on
 * the assistant, and offers nothing when it is absent or off.
 */

/**
 * The place of the note's Properties, as its bindings declare it: every
 * enabled binding of that place is offered together by the Properties'
 * « Ask AI », whichever add-on ships it.
 */
export const PROPERTIES_APPLICATION_ID = 'notes';
export const PROPERTIES_EXTENSION_ID = 'notes-properties';

/**
 * The place of an article's Properties, in the article editor Content builds
 * on the Notes editor: an article's own requests, which an administrator
 * changes apart from a note's, under « Articles » › Properties.
 */
export const ARTICLE_PROPERTIES_APPLICATION_ID = 'news';
export const ARTICLE_PROPERTIES_EXTENSION_ID = 'news-properties';

/**
 * What the Properties' « Ask AI » hands the assistant for each kind of
 * content it is shown for: the place its requests are read at, the type of
 * the object, and the name its id has in the prompts.
 */
export const PROPERTIES_KINDS = {
  notes: {
    applicationId: PROPERTIES_APPLICATION_ID,
    extensionId: PROPERTIES_EXTENSION_ID,
    objectType: 'notes',
    idParam: 'note_id',
  },
  news: {
    applicationId: ARTICLE_PROPERTIES_APPLICATION_ID,
    extensionId: ARTICLE_PROPERTIES_EXTENSION_ID,
    objectType: 'news',
    idParam: 'news_id',
  },
};

/**
 * The id an article has for the add-ons that attach data to it, such as its
 * forms' values: its published page's once published, `draft-<id>` for a
 * draft never published, so that a draft's values follow it once published.
 * It is Forms' canonical article id (forms `ArticleObject.js#articleObjectId`,
 * read by `ArticleFormHostPlugin`): a change there is mirrored here.
 *
 * @param {object} article the article being written, as the editor holds it
 * @returns {string} that id, empty for an article never saved
 */
export function getArticleObjectId(article) {
  if (article?.targetPageId) {
    return String(article.targetPageId);
  }
  if (!article?.id || article.id === '0') {
    return '';
  }
  return article.draftPage ? `draft-${article.id}` : String(article.id);
}

/** The bindings of the page, by place, read once whatever the forms asking them. */
const BINDINGS = new Map();

/**
 * Loads one of the assistant's shared modules. A module whose script failed
 * to load is forgotten, so that a later call loads it again instead of
 * waiting on the failed one for good.
 *
 * @param {string} moduleName the module, as `SHARED/<name>`
 * @returns {Promise<object>} the module; rejected when it cannot be loaded
 */
function loadModule(moduleName) {
  return new Promise((resolve, reject) => {
    window.require([moduleName], resolve, error => {
      window.require.undef?.(moduleName);
      reject(error);
    });
  });
}

/**
 * Reads the enabled bindings of a place, once per page.
 *
 * @param {string} applicationId the place's application
 * @param {string} extensionId the place's extension
 * @returns {Promise<Array<object>>} the bindings the user may run there;
 *          none when the assistant is off or its module cannot be loaded
 */
export function getBindings(applicationId, extensionId) {
  if (!eXo.env.portal.aiConciergeEnabled) {
    return Promise.resolve([]);
  }
  const key = `${applicationId}/${extensionId}`;
  if (!BINDINGS.has(key)) {
    const bindings = loadModule('SHARED/AiAgentCommon')
      .then(() => Vue.prototype.$aiUxBindingService?.getUxBindings(applicationId, extensionId))
      .then(result => result || [])
      .catch(() => {
        BINDINGS.delete(key);
        return [];
      });
    BINDINGS.set(key, bindings);
  }
  return BINDINGS.get(key);
}

/**
 * Tells whether the assistant may be offered in a space: everywhere outside
 * spaces, and in a space only once it is read as shared with the assistant
 * (not sovereign). Nothing on the server refuses a note's content handed to
 * the assistant in a sovereign space, so a space that cannot be read counts
 * as not shared.
 *
 * @param {number|string} spaceId the note's space, none outside spaces
 * @returns {Promise<boolean>} whether the assistant may be offered
 */
export async function isSpaceSharedWithAssistant(spaceId) {
  if (!spaceId) {
    return true;
  }
  if (!Vue.prototype.$spaceService) {
    return false;
  }
  try {
    const space = await Vue.prototype.$spaceService.getSpaceById(spaceId);
    return space?.sovereign === false;
  } catch {
    // a space that cannot be read is treated as not shared: the assistant fails closed
    return false;
  }
}

/**
 * The extension point of the add-ons that tell what a note still misses in
 * its Properties, such as Forms' empty required fields: each registers
 * `{id, missing(params)}` under `NotesPropertiesDrawer` / `properties-check`,
 * where `missing` answers a promise of lines, one per missing value, read
 * from the add-on's own server count, never guessed, or of null when the
 * add-on cannot tell, such as for a note never saved whose values it holds
 * in the page only.
 */
export const PROPERTIES_CHECK_APP = 'NotesPropertiesDrawer';
export const PROPERTIES_CHECK_TYPE = 'properties-check';

/** How long the check waits for the add-ons before it says it could not read them. */
const PROPERTIES_CHECK_TIMEOUT = 5000;

/** What a check prompt receives for a value it could not read. */
export const PROPERTIES_CHECK_UNREADABLE = '(could not be read)';

/** What a check prompt receives for values an add-on cannot count before the note's first save. */
export const PROPERTIES_CHECK_NOT_SAVED = '(not checked before the note is saved)';

/**
 * Tells whether a note's Properties hold a featured image, as they are on
 * screen: a saved image not marked for removal, or a new one uploaded and
 * not saved yet.
 *
 * @param {object} properties the Properties as the drawer holds them
 * @returns {boolean} whether a featured image is set
 */
export function hasFeaturedImageSet(properties) {
  const featuredImage = properties?.featuredImage;
  return !!(featuredImage?.id || featuredImage?.uploadId) && !featuredImage?.toDelete;
}

/**
 * Asks every add-on registered at the check's extension point what the note
 * still misses, at most {@link PROPERTIES_CHECK_TIMEOUT} ms.
 *
 * @param {object} params what the add-ons get: {note, pageId, spaceId}
 * @returns {Promise<object>} {lines, notCounted, failed}: every line the
 *          add-ons answered, in their order; notCounted when one of them
 *          answered that it cannot tell (null); failed when one of them
 *          failed or did not answer in time, the lines then empty
 */
export function readPropertiesMissing(params) {
  const extensions = (extensionRegistry.loadExtensions(PROPERTIES_CHECK_APP, PROPERTIES_CHECK_TYPE) || [])
    .filter(extension => typeof extension?.missing === 'function');
  if (!extensions.length) {
    return Promise.resolve({lines: [], notCounted: false, failed: false});
  }
  let timer;
  const timeout = new Promise((_resolve, reject) => {
    timer = window.setTimeout(() => reject(new Error('timeout')), PROPERTIES_CHECK_TIMEOUT);
  });
  const answers = Promise.all(extensions.map(extension => Promise.resolve().then(() => extension.missing(params))));
  return Promise.race([answers, timeout])
    .then(lists => ({
      lines: lists.flatMap(lines => (Array.isArray(lines) ? lines : [])).filter(line => line && String(line).trim()),
      notCounted: lists.some(lines => lines === null),
      failed: false,
    }))
    .catch(() => ({lines: [], notCounted: false, failed: true}))
    .finally(() => window.clearTimeout(timer));
}

/**
 * Turns what the add-ons answered into the list « Check my properties »
 * reads: one line per missing value, « (none) », or, when they could not
 * tell, « not checked before the note is saved » for a note never saved
 * whose values an add-on cannot count yet, « could not be read » for a
 * failed read or a saved note's values an add-on cannot count.
 *
 * @param {object} params what the add-ons get: {note, pageId, spaceId}
 * @returns {Promise<string>} the list, as the prompt reads it
 */
export async function readPropertiesMissingText(params) {
  const missing = await readPropertiesMissing(params);
  if (missing.failed || (missing.notCounted && params?.pageId)) {
    return PROPERTIES_CHECK_UNREADABLE;
  } else if (missing.notCounted) {
    return PROPERTIES_CHECK_NOT_SAVED;
  } else if (missing.lines.length) {
    return missing.lines.map(line => `- ${line}`).join('\n');
  } else {
    return '(none)';
  }
}

/**
 * Adds to the values the requests of a chat receive the facts « Check my
 * properties » reads from the screen, so that the assistant only judges
 * whether the summary still matches the note: the summary being typed and
 * whether a featured image is set, read each time a request is sent, so an
 * edit made while the chat stays open is seen; and the required values the
 * add-ons count as missing, as last read. They are getters on the very
 * object the chat keeps and reads at each request, never copies. The list
 * is read at once; of the reads made one after another, the first one
 * included, only the latest applies.
 *
 * @param {object} target the values the chat's requests receive
 * @param {function(): object} noteOf gives the note as the Properties
 *          drawer holds it now, its Properties as on screen
 * @param {function(): object} addOnParamsOf gives what the add-ons get now:
 *          {note, pageId, spaceId}
 * @returns {object} {refresh, ready}: refresh reads the list again, for the
 *          chat's next request; ready settles once the latest read started
 *          before it ends has answered, so the list is never the placeholder
 */
export function defineCheckParams(target, noteOf, addOnParamsOf) {
  const facts = {missing: PROPERTIES_CHECK_UNREADABLE, request: 0, latest: null};
  Object.defineProperties(target, {
    note_summary: {
      enumerable: true,
      get: () => (noteOf()?.properties?.summary || '').trim() || '(none)',
    },
    featured_image: {
      enumerable: true,
      get: () => (hasFeaturedImageSet(noteOf()?.properties) ? 'set' : 'missing'),
    },
    missing_required_fields: {
      enumerable: true,
      get: () => facts.missing,
    },
  });
  const refresh = () => {
    const request = ++facts.request;
    facts.latest = readPropertiesMissingText(addOnParamsOf()).then(text => {
      // only the latest read applies: an older one answering last is dropped
      if (request === facts.request) {
        facts.missing = text;
      }
    });
    return facts.latest;
  };
  refresh();
  // settles once the latest read answered, whatever read started meanwhile
  const ready = () => {
    const request = facts.request;
    return facts.latest.then(() => (request === facts.request ? null : ready()));
  };
  return {refresh, ready: ready()};
}

/**
 * Opens the assistant with the given options.
 *
 * @param {object} options the chat's options: its bindings, the object it
 *          is about and what « Insert » calls
 * @returns {Promise<void>} resolved once the chat is opened; rejected when
 *          the assistant's module cannot be loaded
 */
export function openAssistant(options) {
  return loadModule('SHARED/AiAgentChat')
    .then(drawer => drawer.openDrawer(options));
}
