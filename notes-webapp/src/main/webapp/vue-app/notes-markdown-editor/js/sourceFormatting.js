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

// The toolbar's actions in the Markdown mode: each returns the edit that
// writes its syntax at the selection, as { from, to, text, selectStart,
// selectEnd }: replace [from, to) of the source with text, then select
// [selectStart, selectEnd). A second click on the same action removes it.

const INLINE_MARKERS = {
  bold: '**',
  italic: '*',
  strike: '~~',
  code: '`',
};

const HEADING_PREFIX = /^#{1,6} /;
const BULLET_PREFIX = /^[-*+] (?!\[[ xX]\] )/;
const ORDERED_PREFIX = /^\d+\. /;
const TASK_PREFIX = /^[-*+] \[[ xX]\] /;
const QUOTE_PREFIX = /^> ?/;

const LINE_ACTIONS = {
  h1: {prefix: () => '# ', test: line => /^# /.test(line), strip: HEADING_PREFIX},
  h2: {prefix: () => '## ', test: line => /^## /.test(line), strip: HEADING_PREFIX},
  h3: {prefix: () => '### ', test: line => /^### /.test(line), strip: HEADING_PREFIX},
  bullet: {prefix: () => '- ', test: line => BULLET_PREFIX.test(line), strip: [TASK_PREFIX, BULLET_PREFIX, ORDERED_PREFIX]},
  ordered: {prefix: index => `${index + 1}. `, test: line => ORDERED_PREFIX.test(line), strip: [TASK_PREFIX, BULLET_PREFIX, ORDERED_PREFIX]},
  task: {prefix: () => '- [ ] ', test: line => TASK_PREFIX.test(line), strip: [TASK_PREFIX, BULLET_PREFIX, ORDERED_PREFIX]},
  quote: {prefix: () => '> ', test: line => QUOTE_PREFIX.test(line), strip: QUOTE_PREFIX},
};

// empty header cells, as the visual mode's table: no untranslated label is saved in the note
const TABLE_SKELETON = '|  |  |  |\n| --- | --- | --- |\n|  |  |  |\n|  |  |  |';

/**
 * Returns the edit an action makes on the source at a selection.
 *
 * @param {string} source the Markdown source
 * @param {number} start the selection's start
 * @param {number} end the selection's end
 * @param {string} action the toolbar action's id
 * @returns {object} the edit, or null for an unknown action
 */
export function sourceEdit(source, start, end, action) {
  if (INLINE_MARKERS[action]) {
    return wrapEdit(source, start, end, INLINE_MARKERS[action]);
  }
  if (LINE_ACTIONS[action]) {
    return linesEdit(source, start, end, LINE_ACTIONS[action]);
  }
  if (action === 'table') {
    return blockEdit(source, start, end, TABLE_SKELETON);
  }
  return null;
}

/**
 * Returns the edit that writes a link on the selection, its text being the
 * selected one, or the address when nothing is selected.
 *
 * @param {string} source the Markdown source
 * @param {number} start the selection's start
 * @param {number} end the selection's end
 * @param {string} href the link's address
 * @returns {object} the edit
 */
export function linkEdit(source, start, end, href) {
  const label = source.substring(start, end) || href;
  const text = `[${label}](${href})`;
  return {from: start, to: end, text, selectStart: start + 1, selectEnd: start + 1 + label.length};
}

/**
 * Returns the edit that inserts an image at the caret, on its own line.
 *
 * @param {string} source the Markdown source
 * @param {number} start the selection's start
 * @param {number} end the selection's end
 * @param {string} src the image's address
 * @param {string} alt the image's alternative text
 * @returns {object} the edit
 */
export function imageEdit(source, start, end, src, alt) {
  return blockEdit(source, start, end, `![${(alt || '').replace(/[[\]]/g, '')}](${src})`);
}

/**
 * Wraps the selection in an inline marker, or removes the marker that already
 * wraps it.
 *
 * @param {string} source the Markdown source
 * @param {number} start the selection's start
 * @param {number} end the selection's end
 * @param {string} marker the marker
 * @returns {object} the edit
 */
function wrapEdit(source, start, end, marker) {
  const size = marker.length;
  const selected = source.substring(start, end);
  if (selected.length >= 2 * size && selected.startsWith(marker) && selected.endsWith(marker)) {
    const inner = selected.substring(size, selected.length - size);
    return {from: start, to: end, text: inner, selectStart: start, selectEnd: start + inner.length};
  }
  if (start >= size && source.substring(start - size, start) === marker && source.substring(end, end + size) === marker) {
    return {from: start - size, to: end + size, text: selected, selectStart: start - size, selectEnd: end - size};
  }
  return {from: start, to: end, text: `${marker}${selected}${marker}`, selectStart: start + size, selectEnd: end + size};
}

/**
 * Gives every line of the selection a block prefix, or removes it when every
 * line already has it.
 *
 * @param {string} source the Markdown source
 * @param {number} start the selection's start
 * @param {number} end the selection's end
 * @param {object} lineAction the prefix, its test and the prefixes it replaces
 * @returns {object} the edit
 */
function linesEdit(source, start, end, lineAction) {
  const from = source.lastIndexOf('\n', start - 1) + 1;
  const lineEnd = source.indexOf('\n', end > start && source[end - 1] === '\n' ? end - 1 : end);
  const to = lineEnd < 0 ? source.length : lineEnd;
  const lines = source.substring(from, to).split('\n');
  const strips = [].concat(lineAction.strip);
  const unprefixed = line => strips.reduce((text, pattern) => text.replace(pattern, ''), line);
  const remove = lines.every(line => !line.trim() || lineAction.test(line));
  let index = 0;
  const text = lines.map(line => {
    if (remove || !line.trim() && lines.length > 1) {
      return remove ? unprefixed(line) : line;
    }
    return `${lineAction.prefix(index++)}${unprefixed(line)}`;
  }).join('\n');
  if (lines.length === 1) {
    const caret = from + text.length;
    return {from, to, text, selectStart: caret, selectEnd: caret};
  }
  return {from, to, text, selectStart: from, selectEnd: from + text.length};
}

/**
 * Inserts a block on its own lines at the caret, separated from the text
 * around it by a blank line.
 *
 * @param {string} source the Markdown source
 * @param {number} start the selection's start
 * @param {number} end the selection's end
 * @param {string} block the block's Markdown
 * @returns {object} the edit, which selects the block
 */
function blockEdit(source, start, end, block) {
  const before = source.substring(0, start);
  const after = source.substring(end);
  let lead = '';
  if (before && !before.endsWith('\n\n')) {
    lead = before.endsWith('\n') ? '\n' : '\n\n';
  }
  let trail = '';
  if (after && !after.startsWith('\n\n')) {
    trail = after.startsWith('\n') ? '\n' : '\n\n';
  }
  const text = `${lead}${block}${trail}`;
  return {from: start, to: end, text, selectStart: start + lead.length, selectEnd: start + lead.length + block.length};
}
