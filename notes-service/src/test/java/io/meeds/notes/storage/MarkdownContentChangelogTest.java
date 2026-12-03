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
package io.meeds.notes.storage;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;

import org.junit.Test;

import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;

/**
 * Runs the notes changelog with the platform's Liquibase against an in-memory
 * HSQLDB, then rolls back its last changeset, to pin that
 * {@code 1.0.0-exo-96501-01} adds {@code MARKDOWN_CONTENT} to the page, version
 * and draft tables only, and that its rollback removes it. The MySQL-only
 * {@code 1.0.0-exo-96501-02} is skipped by Liquibase on HSQLDB: this test does
 * not run it, and its apply and rollback need a MySQL 8 database.
 */
public class MarkdownContentChangelogTest {

  private static final String   CHANGELOG       = "db/changelog/wiki.db.changelog-1.0.0.xml";

  private static final String[] SOURCE_TABLES   = { "WIKI_PAGES", "WIKI_PAGE_VERSIONS", "WIKI_DRAFT_PAGES" };

  private static final String   TEMPLATES_TABLE = "WIKI_TEMPLATES";

  private static final String   COLUMN          = "MARKDOWN_CONTENT";

  /**
   * Applies the whole changelog, checks the column on the three tables and its
   * absence on the templates table, rolls back one changeset and checks the
   * column is gone.
   *
   * @throws Exception when the database or Liquibase fails
   */
  @Test
  public void testMarkdownContentColumnIsAddedThenRolledBack() throws Exception {
    try (Connection connection = DriverManager.getConnection("jdbc:hsqldb:mem:notesMarkdownChangelog", "sa", "")) {
      Database database = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(connection));
      Liquibase liquibase = new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database);
      liquibase.update("");
      for (String table : SOURCE_TABLES) {
        assertTrue(table + " has no " + COLUMN, hasColumn(connection, table));
      }
      assertFalse(TEMPLATES_TABLE + " must not get " + COLUMN, hasColumn(connection, TEMPLATES_TABLE));

      liquibase.rollback(1, "");
      for (String table : SOURCE_TABLES) {
        assertFalse(table + " still has " + COLUMN + " after the rollback", hasColumn(connection, table));
      }
    }
  }

  /**
   * Tells whether a table has the Markdown source column.
   *
   * @param connection the database connection
   * @param table the table name, upper case as HSQLDB stores it
   * @return true when the column exists
   * @throws Exception when the metadata cannot be read
   */
  private boolean hasColumn(Connection connection, String table) throws Exception {
    try (ResultSet columns = connection.getMetaData().getColumns(null, null, table, COLUMN)) {
      return columns.next();
    }
  }
}
