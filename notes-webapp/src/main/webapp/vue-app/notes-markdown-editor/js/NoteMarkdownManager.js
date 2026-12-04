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

import { Markdown, MarkdownManager } from '@tiptap/markdown';

const NAMED_ENTITY = /&([A-Za-z][A-Za-z0-9]{1,31});/g;
// the four the editor's own parser already decodes
const CORE_ENTITIES = ['lt', 'gt', 'quot', 'amp'];
const ENTITY_LIKE = /&(?=[A-Za-z][A-Za-z0-9]*;|#[0-9]+;|#[xX][0-9a-fA-F]+;)/g;
const TAG_START = /<(?=[A-Za-z/!?])/g;
const ALWAYS_ESCAPED = /([\\`*[\]~])/g;
// an underscore between two letters or digits never starts emphasis
const UNDERSCORE = /(^|[^A-Za-z0-9])_|_(?=[^A-Za-z0-9]|$)/g;
const BLOCK_START = /^([>#])/;

/**
 * Decodes the named HTML entities of a text the editor's parser leaves as
 * they are, so that « &copy; » in a note's source shows « © » in the editor
 * as it does in the rendered note.
 *
 * @param {string} text a text of the Markdown source
 * @returns {string} the text with its named entities decoded
 */
export function decodeNamedEntities(text) {
  if (!text || text.indexOf('&') < 0) {
    return text;
  }
  return text.replace(NAMED_ENTITY, (match, name) => {
    if (CORE_ENTITIES.includes(name)) {
      return match;
    }
    const decoder = document.createElement('textarea');
    decoder.innerHTML = match;
    return decoder.value;
  });
}

/**
 * Escapes a text for the Markdown source, only where CommonMark would read
 * it otherwise: « Tom & Jerry » and « a < b » are saved as they are, so a
 * save rewrites only the lines the user edited.
 *
 * @param {string} text the text of a text node
 * @param {boolean} blockStart whether the text starts its block
 * @returns {string} the escaped text
 */
export function escapeMarkdownText(text, blockStart) {
  let escaped = text
    .replace(ALWAYS_ESCAPED, '\\$1')
    .replace(UNDERSCORE, (match, before) => `${before || ''}\\_`)
    .replace(ENTITY_LIKE, '\\&')
    .replace(TAG_START, '\\<');
  if (blockStart) {
    escaped = escaped.replace(BLOCK_START, '\\$1');
  }
  return escaped;
}

/**
 * The Markdown manager of the notes editor: the editor's own, with the text
 * escaping limited to what CommonMark needs and the named entities decoded
 * on parse.
 */
export class NoteMarkdownManager extends MarkdownManager {
  /**
   * Escapes a text node for the source, leaving code as it is.
   *
   * @param {string} text the node's text
   * @param {object} node the text node
   * @param {object} parentNode the node holding it
   * @returns {string} the Markdown of the text
   */
  encodeTextForMarkdown(text, node, parentNode) {
    const inCode = (parentNode?.type && this.codeTypes.has(parentNode.type))
      || (node.marks || []).some(mark => this.codeTypes.has(typeof mark === 'string' ? mark : mark.type));
    if (inCode) {
      return text;
    }
    const blockStart = Array.isArray(parentNode?.content) && parentNode.content[0] === node;
    return escapeMarkdownText(text, blockStart);
  }

  /**
   * Parses inline tokens, decoding the named entities of their texts first.
   *
   * @param {Array<object>} tokens the inline tokens
   * @returns {Array<object>} the editor's nodes
   */
  parseInlineTokens(tokens) {
    (tokens || []).forEach(token => {
      if (token.type === 'text' && !token.tokens) {
        token.text = decodeNamedEntities(token.text);
      }
    });
    return super.parseInlineTokens(tokens);
  }
}

/**
 * The editor's Markdown extension, built on the notes manager. It does what
 * the official extension's own creation step does, with that manager.
 */
export const NoteMarkdown = Markdown.extend({
  /**
   * Installs the notes Markdown manager on the editor and parses its initial
   * Markdown content.
   *
   * @returns {void}
   */
  onBeforeCreate() {
    this.storage.manager = new NoteMarkdownManager({
      indentation: this.options.indentation,
      marked: this.options.marked,
      markedOptions: this.options.markedOptions,
      extensions: this.editor.extensionManager.baseExtensions,
    });
    this.editor.markdown = this.storage.manager;
    this.editor.getMarkdown = () => this.storage.manager.serialize(this.editor.getJSON());
    if (this.editor.options.contentType !== 'markdown' || typeof this.editor.options.content !== 'string') {
      return;
    }
    const json = this.editor.markdown.parse(this.editor.options.content);
    if (json?.content?.length) {
      this.editor.options.content = json;
    }
  },
});
