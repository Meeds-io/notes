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

import org.junit.Test;

import io.meeds.notes.plugin.PersonalNoteAclPlugin;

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

  private JsonNode read(String resource) throws Exception {
    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
      assertNotNull(resource, stream);
      return JSON_MAPPER.readTree(stream);
    }
  }

}
