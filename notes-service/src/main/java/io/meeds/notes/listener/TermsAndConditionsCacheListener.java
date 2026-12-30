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
package io.meeds.notes.listener;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import org.exoplatform.services.listener.Event;
import org.exoplatform.services.listener.ListenerBase;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.wiki.model.Page;
import org.exoplatform.wiki.service.impl.NoteServiceImpl;

import io.meeds.notes.service.TermsAndConditionsService;

import jakarta.annotation.PostConstruct;

/**
 * Forgets the state of the terms and conditions when a note of their notebook is
 * created, changed or deleted. It runs in the thread that stores the change,
 * after it is stored.
 */
@Component
public class TermsAndConditionsCacheListener implements ListenerBase<Object, Page> {

  @Autowired
  private ListenerService           listenerService;

  @Autowired
  private TermsAndConditionsService termsAndConditionsService;

  @PostConstruct
  public void init() {
    listenerService.addListener("note.posted", this);
    listenerService.addListener("note.updated", this);
    listenerService.addListener(NoteServiceImpl.NOTE_DELETED, this);
  }

  @Override
  public void onEvent(Event<Object, Page> event) {
    Page note = event.getData();
    if (note != null && TermsAndConditionsService.TC_NOTE_TYPE.equals(note.getWikiType())) {
      termsAndConditionsService.clearTermsAndConditionsState();
    }
  }

}
