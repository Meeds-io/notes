/**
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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 */
package io.meeds.notes.util;

import java.util.ArrayList;
import java.util.List;

import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;

/**
 * Walks a parsed Markdown document once and records what the note renderer
 * needs: the images whose target is still an editor upload ({@code upload:}),
 * and whether the source holds raw HTML.
 */
public class NoteMarkdownNodeVisitor extends AbstractVisitor {

  /** The URL scheme the Markdown editor writes for an image not saved yet. */
  public static final String UPLOAD_SCHEME = "upload:";

  private final List<Image>  uploadImages  = new ArrayList<>();

  private boolean            rawHtml;

  /**
   * Records an image whose target is an editor upload.
   *
   * @param image the image node
   */
  @Override
  public void visit(Image image) {
    if (image.getDestination() != null && image.getDestination().startsWith(UPLOAD_SCHEME)) {
      uploadImages.add(image);
    }
    visitChildren(image);
  }

  /**
   * Records raw inline HTML.
   *
   * @param htmlInline the raw inline HTML node
   */
  @Override
  public void visit(HtmlInline htmlInline) {
    rawHtml = true;
  }

  /**
   * Records a raw HTML block.
   *
   * @param htmlBlock the raw HTML block node
   */
  @Override
  public void visit(HtmlBlock htmlBlock) {
    rawHtml = true;
  }

  /**
   * Returns the images whose target is an editor upload.
   *
   * @return the upload images, in document order
   */
  public List<Image> getUploadImages() {
    return uploadImages;
  }

  /**
   * Tells whether the document holds raw HTML.
   *
   * @return true when an inline or block HTML node was seen
   */
  public boolean hasRawHtml() {
    return rawHtml;
  }
}
