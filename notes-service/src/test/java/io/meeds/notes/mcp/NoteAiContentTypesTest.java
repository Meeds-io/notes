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
package io.meeds.notes.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.stereotype.Component;

import io.meeds.notes.plugin.PersonalNoteAclPlugin;
import io.meeds.portal.permlink.plugin.PermanentLinkPlugin;
import io.meeds.portal.plugin.AclPlugin;
import io.meeds.social.cms.plugin.ContentLinkPlugin;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The content types notes declares to the assistant as read by a tool
 * (EXO-94916): a personal note is read with {@code get_note}, by its id, and
 * never indexed. The assistant drops a declaration whose tool or parameter
 * does not exist only at run time, when the source turn finds no tool.
 */
public class NoteAiContentTypesTest {

  private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

  /**
   * The {@code personalNote} declaration names the ACL plugin's type, a tool
   * notes defines, a parameter of that tool's schema and of its method, and
   * no skill.
   */
  @Test
  public void testThePersonalNoteDeclarationNamesAnExistingToolAndParameter() throws Exception {
    JsonNode declaration = null;
    for (JsonNode contentType : read("ai-content-types.json").get("contentTypes")) {
      if (PersonalNoteAclPlugin.OBJECT_TYPE.equals(contentType.get("contentType").asString())) {
        declaration = contentType;
      }
    }
    assertNotNull(declaration);
    String toolName = declaration.get("toolName").asString();
    String idParameter = declaration.get("idParameter").asString();
    assertEquals("get_note", toolName);
    assertEquals("note_id", idParameter);
    assertFalse(declaration.has("skillName"));

    JsonNode tool = null;
    for (JsonNode definition : read("ai-tool-definitions.json").get("tools")) {
      if (toolName.equals(definition.get("name").asString())) {
        tool = definition;
      }
    }
    assertNotNull(tool);
    assertTrue(tool.get("input_schema").get("properties").has(idParameter));
    assertEquals("noteId", NoteMcpTool.class.getMethod("getNote", long.class, String.class, Long.class, Integer.class, Long.class)
                                            .getParameters()[0]
                                            .getName());
  }

  /**
   * Every content type notes declares as read by a tool has the three
   * plugins the platform needs to resolve it as a source: an ACL plugin, a
   * content link plugin, and a permanent link plugin, through which social's
   * content links compute every link's address. A type missing one resolves
   * to no source on a running server, for its owner too, while every unit
   * test of the other two passes. Only a {@code @Component} counts, since
   * nothing else is registered. Mutants: one of the three plugins deleted, or
   * its {@code @Component} removed.
   */
  @Test
  public void testEveryDeclaredTypeHasItsAclContentLinkAndPermanentLinkPlugins() throws Exception {
    Set<String> aclTypes = new HashSet<>();
    Set<String> contentLinkTypes = new HashSet<>();
    Set<String> permanentLinkTypes = new HashSet<>();
    ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AssignableTypeFilter(AclPlugin.class));
    scanner.addIncludeFilter(new AssignableTypeFilter(ContentLinkPlugin.class));
    scanner.addIncludeFilter(new AssignableTypeFilter(PermanentLinkPlugin.class));
    for (BeanDefinition definition : scanner.findCandidateComponents("io.meeds.notes")) {
      Class<?> pluginClass = Class.forName(definition.getBeanClassName());
      if (!pluginClass.isAnnotationPresent(Component.class)) {
        continue;
      }
      Object plugin = pluginClass.getDeclaredConstructor().newInstance();
      if (plugin instanceof AclPlugin aclPlugin) {
        aclTypes.add(aclPlugin.getObjectType());
      }
      if (plugin instanceof ContentLinkPlugin contentLinkPlugin) {
        contentLinkTypes.add(contentLinkPlugin.getObjectType());
      }
      if (plugin instanceof PermanentLinkPlugin permanentLinkPlugin) {
        permanentLinkTypes.add(permanentLinkPlugin.getObjectType());
      }
    }
    for (JsonNode contentType : read("ai-content-types.json").get("contentTypes")) {
      String type = contentType.get("contentType").asString();
      assertTrue("no ACL plugin for " + type, aclTypes.contains(type));
      assertTrue("no content link plugin for " + type, contentLinkTypes.contains(type));
      assertTrue("no permanent link plugin for " + type, permanentLinkTypes.contains(type));
    }
  }

  private JsonNode read(String resource) throws Exception {
    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
      assertNotNull(resource, stream);
      return JSON_MAPPER.readTree(stream);
    }
  }

}
