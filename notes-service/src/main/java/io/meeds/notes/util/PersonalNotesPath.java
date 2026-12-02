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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import org.exoplatform.portal.config.UserPortalConfigService;
import org.exoplatform.portal.config.model.PortalConfig;
import org.exoplatform.portal.mop.SiteFilter;
import org.exoplatform.portal.mop.SiteType;
import org.exoplatform.portal.mop.service.LayoutService;
import org.exoplatform.portal.mop.user.UserNode;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;

/**
 * The path of the page that opens a user's personal notes: the node hosting
 * the Notes application in a portal site of that user (the personal
 * workspace, e.g. {@code /portal/myworkspace/dashboard/notes}). Outside a
 * space the Notes application shows the viewer's own notebook, so that node
 * followed by a note id opens any of the user's personal notes.
 */
public final class PersonalNotesPath {

  private static final Log        LOG             = ExoLogger.getLogger(PersonalNotesPath.class);

  private static final String     NOTES_NODE_NAME = "notes";

  private static final String     PORTAL_URI      = "/portal/";

  private static final SiteFilter PORTAL_SITES    = new SiteFilter(SiteType.PORTAL, null, null, true, true, true, true, 0, 0);

  /** Static helpers only. */
  private PersonalNotesPath() {
  }

  /**
   * Finds the path of the page hosting the Notes application for a personal
   * notebook: the first displayed portal site, in display order, whose
   * navigation, as seen by the user, holds a {@code notes} node.
   *
   * @param layoutService the portal sites
   * @param portalConfigService the sites' navigations, as a user sees them
   * @param username the user the navigation is loaded for
   * @return the page path, e.g. {@code /portal/myworkspace/dashboard/notes},
   *         or null when no site of the user hosts a notes node
   */
  public static String find(LayoutService layoutService, UserPortalConfigService portalConfigService, String username) {
    if (StringUtils.isBlank(username)) {
      return null;
    }
    List<PortalConfig> sites = layoutService.getSites(PORTAL_SITES);
    if (sites == null) {
      return null;
    }
    for (PortalConfig site : sites) {
      try {
        UserNode rootNode = portalConfigService.getSiteRootNode(PortalConfig.PORTAL_TYPE, site.getName(), username, false);
        UserNode notesNode = findNotesNode(rootNode);
        if (notesNode != null) {
          return PORTAL_URI + site.getName() + "/" + notesNode.getURI();
        }
      } catch (Exception e) {
        LOG.debug("Can't read the navigation of site {} to link a personal note", site.getName(), e);
      }
    }
    return null;
  }

  /**
   * Searches a navigation tree, breadth first, for the node named
   * {@code notes}.
   *
   * @param rootNode the root node of a site navigation, possibly null
   * @return the shallowest node named {@code notes}, or null
   */
  private static UserNode findNotesNode(UserNode rootNode) {
    if (rootNode == null || rootNode.getChildren() == null) {
      return null;
    }
    Deque<UserNode> nodesToVisit = new ArrayDeque<>(rootNode.getChildren());
    while (!nodesToVisit.isEmpty()) {
      UserNode node = nodesToVisit.poll();
      if (NOTES_NODE_NAME.equals(node.getName())) {
        return node;
      }
      if (node.getChildren() != null) {
        nodesToVisit.addAll(node.getChildren());
      }
    }
    return null;
  }

}
