/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2026 Meeds Association contact@meeds.io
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

import java.io.File;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.Test;

import io.meeds.mcp.server.model.SimpleToolDefinition;
import io.meeds.mcp.server.model.ToolDefinitionUpgrade;
import io.meeds.mcp.server.util.McpToolUtils;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins the description the notes tree and search tools ship, and the
 * {@code ai-tool-definition-upgrades.json} that lets an instance which booted
 * once, and persisted the earlier text, take it.
 */
public class NoteToolDefinitionUpgradesTest {

  /** The digest of {@code get_space_note_tree} as shipped before EXO-97238. */
  private static final String BASE_TREE_DIGEST   = "5af2ce9a0e3de5e1374b762d2eb0fdf2558f5d48a83188676f6c85e632dc6602";

  /** The digest of {@code search_notes} as shipped before EXO-97238. */
  private static final String BASE_SEARCH_DIGEST = "90a060a4ff32bdfbbd064be870a7eba521bfb2f7cc6671156720dcc8f4b86628";

  /**
   * The tree tool says it returns the dates of each note, that it reads the
   * notebook so that a note published or saved a moment ago is in it, and
   * that it is the way to list a period's notes.
   * Mutants: the {@code created_date} or {@code updated_date} mention, or the
   * sentence on the notes search may not find yet, or the one on the period,
   * or the one on {@code since}, dropped from the description.
   *
   * @throws Exception when the shipped definitions can't be read
   */
  @Test
  public void treeToolDescriptionTellsItsDatesAndThePeriodUse() throws Exception {
    String description = tools().get("get_space_note_tree").getDescription();

    assertTrue(description, description.contains("ids, created_date and updated_date"));
    assertTrue(description, description.contains("including one published to the stream or saved a moment ago, "
        + "which search_notes may not find yet"));
    assertTrue(description, description.contains("use it to list a space's notes created or updated in a period"));
    assertTrue(description, description.contains("pass since, the period's start, to list the notes created or updated "
        + "since then, most recently updated first"));
  }

  /**
   * The tree tool's input schema offers the optional {@code since} string and
   * {@code limit} integer, and requires only {@code space_id}.
   * Mutants: {@code since} or {@code limit} dropped or typed otherwise, made
   * required, which would break the call that reads the whole tree.
   *
   * @throws Exception when the shipped definitions can't be read
   */
  @Test
  public void treeToolOffersAnOptionalSinceAndLimit() throws Exception {
    JsonNode schema = definition("get_space_note_tree").path("input_schema");

    assertEquals("string", schema.path("properties").path("since").path("type").asString());
    assertEquals("integer", schema.path("properties").path("limit").path("type").asString());
    assertEquals(1, schema.path("required").size());
    assertEquals("space_id", schema.path("required").get(0).asString());
  }

  /**
   * The search tool warns that a note published to the stream or saved a
   * moment ago may be missing from its results, and sends the period's notes
   * of a space to {@code get_space_note_tree}.
   * Mutants: the warning dropped, the pointer to the tree tool dropped, or
   * the old claim alone (the empty query lists the latest notes) restored.
   *
   * @throws Exception when the shipped definitions can't be read
   */
  @Test
  public void searchToolDescriptionPointsPeriodsToTheTree() throws Exception {
    String query = definition("search_notes").path("input_schema")
                                             .path("properties")
                                             .path("query")
                                             .path("description")
                                             .asString();

    assertTrue(query, query.contains("a note published to the stream or saved a moment ago may be missing from the results"));
    assertTrue(query, query.contains("to list a space's notes of a period (created or updated today, this week, ...), "
        + "use get_space_note_tree"));
  }

  /**
   * For each of the two reworded tools, the upgrade file lists the digest of
   * the definition shipped before, so a persisted copy is replaced, and never
   * the digest of the definition shipped now, which would make the next
   * change of it look like an administrator's edit.
   * Mutants: a tool's entry dropped, its base digest dropped or mistyped, the
   * current digest listed, a tool name misspelled.
   *
   * @throws Exception when the shipped files can't be read
   */
  @Test
  public void upgradeFileListsTheBaseDigestAndNeverTheCurrentOne() throws Exception {
    Map<String, SimpleToolDefinition> tools = tools();
    Map<String, Set<String>> replaced = McpToolUtils.parseToolDefinitionUpgrades(resource("ai-tool-definition-upgrades.json"))
                                                     .stream()
                                                     .collect(Collectors.toMap(ToolDefinitionUpgrade::name,
                                                                               upgrade -> Set.copyOf(upgrade.replacedDefinitions())));

    assertEquals(Set.of("get_space_note_tree", "search_notes"), replaced.keySet());
    assertTrue(replaced.get("get_space_note_tree").contains(BASE_TREE_DIGEST));
    assertTrue(replaced.get("search_notes").contains(BASE_SEARCH_DIGEST));
    replaced.forEach((name, digests) -> {
      SimpleToolDefinition tool = tools.get(name);
      assertNotNull(name, tool);
      String current = McpToolUtils.definitionDigest(tool.getDescription(), tool.getInputSchema());
      assertFalse(name + " lists its current digest", digests.contains(current));
      digests.forEach(digest -> assertTrue(digest, digest.matches("[0-9a-f]{64}")));
    });
  }

  /**
   * @param name a shipped tool's name
   * @return its entry of the shipped definitions file
   * @throws Exception when the file can't be read
   */
  private static JsonNode definition(String name) throws Exception {
    JsonNode all = JsonMapper.builder().build().readTree(new File(resource("ai-tool-definitions.json").toURI()));
    for (JsonNode tool : all.path("tools")) {
      if (name.equals(tool.path("name").asString())) {
        return tool;
      }
    }
    throw new IllegalStateException("No tool " + name);
  }

  /**
   * @return every shipped notes tool, by name
   * @throws Exception when the file can't be read
   */
  private static Map<String, SimpleToolDefinition> tools() throws Exception {
    List<SimpleToolDefinition> tools = McpToolUtils.parseToolDefinitions(resource("ai-tool-definitions.json"));
    return tools.stream().collect(Collectors.toMap(SimpleToolDefinition::getName, tool -> tool));
  }

  /**
   * @param name a file of the notes service's resources
   * @return its URL, in the module's own classes folder
   * @throws Exception when the folder can't be resolved
   */
  private static URL resource(String name) throws Exception {
    URL classes = NoteMcpTool.class.getProtectionDomain().getCodeSource().getLocation();
    return new File(new File(classes.toURI()), name).toURI().toURL();
  }

}
