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

import { Editor, mergeAttributes } from '@tiptap/core';
import StarterKit from '@tiptap/starter-kit';
import { Table, TableRow, TableHeader, TableCell } from '@tiptap/extension-table';
import { TaskList, TaskItem } from '@tiptap/extension-list';
import Image from '@tiptap/extension-image';
import { Placeholder } from '@tiptap/extensions';
import { NoteMarkdown } from './NoteMarkdownManager.js';

export const UPLOAD_SCHEME = 'upload:';

// the local preview of each image uploaded in this page, by upload id
const uploadPreviews = new Map();

/**
 * Keeps the local preview of an image the user uploaded, shown until the
 * note is saved and the server gives it its attachment address.
 *
 * @param {string} uploadId the upload id
 * @param {File} file the uploaded file
 * @returns {void}
 */
export function addUploadPreview(uploadId, file) {
  uploadPreviews.set(uploadId, URL.createObjectURL(file));
}

/**
 * Releases the local preview of an uploaded image, once the image has its
 * saved address and is no longer shown from it.
 *
 * @param {string} src the image's `upload:<id>` address
 * @returns {void}
 */
export function releaseUploadPreview(src) {
  const uploadId = src?.startsWith(UPLOAD_SCHEME) ? src.substring(UPLOAD_SCHEME.length) : null;
  const preview = uploadId && uploadPreviews.get(uploadId);
  if (preview) {
    URL.revokeObjectURL(preview);
    uploadPreviews.delete(uploadId);
  }
}

/**
 * Returns the address an image is shown from in the editor: its local preview
 * for an image uploaded but not saved yet, else its own address.
 *
 * @param {string} src the image's address in the Markdown source
 * @returns {string} the address to show it from
 */
export function resolveImageSource(src) {
  if (src?.startsWith(UPLOAD_SCHEME)) {
    return uploadPreviews.get(src.substring(UPLOAD_SCHEME.length)) || '';
  }
  return src;
}

// the image of the source keeps its `upload:<id>` address; only its display
// takes the local preview
const NoteImage = Image.extend({
  /**
   * Renders the image with its displayed address.
   *
   * @param {object} params the node's attributes
   * @returns {Array} the image element
   */
  renderHTML({ HTMLAttributes }) {
    return ['img', mergeAttributes(this.options.HTMLAttributes, HTMLAttributes, {
      src: resolveImageSource(HTMLAttributes.src),
    })];
  },
});

/**
 * Returns the extensions of the Markdown note editor: the formatting the
 * server renders (headings 1 to 3, emphasis, strike, code, lists, task lists,
 * quotes, links, tables, images), nothing else, and the placeholder shown
 * while the note is empty.
 *
 * @param {string} placeholder the text shown in an empty note
 * @returns {Array} the editor's extensions
 */
export function markdownExtensions(placeholder) {
  return [
    Placeholder.configure({ placeholder: placeholder || '' }),
    StarterKit.configure({
      heading: { levels: [1, 2, 3] },
      underline: false,
      // the paragraph it appends after a final list, table or image would make
      // an untouched note differ from the one loaded
      trailingNode: false,
      // the server links bare addresses too
      link: { openOnClick: false, autolink: true },
    }),
    Table.configure({ resizable: false }),
    TableRow,
    TableHeader,
    TableCell,
    TaskList,
    TaskItem.configure({ nested: true }),
    NoteImage.configure({ inline: false }),
    NoteMarkdown,
  ];
}

/**
 * Mounts an editor on an element, loaded from a Markdown source.
 *
 * @param {HTMLElement} element the element to mount on
 * @param {string} markdown the source to load
 * @param {Function} onUpdate called with the editor after each change
 * @param {string} placeholder the text shown while the note is empty
 * @returns {Editor} the editor
 */
export function createMarkdownEditor(element, markdown, onUpdate, placeholder) {
  return new Editor({
    element,
    extensions: markdownExtensions(placeholder),
    content: markdown || '',
    contentType: 'markdown',
    onUpdate: ({ editor }) => onUpdate?.(editor),
  });
}
