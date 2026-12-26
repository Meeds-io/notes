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
package io.meeds.notes.model;

import java.io.Serializable;

/**
 * What tells whether a user has to accept the terms and conditions, the same for
 * every user and every language.
 *
 * @param noteExists whether the note of the terms and conditions exists
 * @param noteLang the language of the note itself
 * @param published whether the terms and conditions are published
 * @param latestPublishedVersionId the version of the terms and conditions a user
 *          has to have accepted
 */
public record TermsAndConditionsState(boolean noteExists,
                                      String noteLang,
                                      boolean published,
                                      String latestPublishedVersionId)
    implements Serializable {

  public static final TermsAndConditionsState NO_NOTE = new TermsAndConditionsState(false, null, false, null);

}
