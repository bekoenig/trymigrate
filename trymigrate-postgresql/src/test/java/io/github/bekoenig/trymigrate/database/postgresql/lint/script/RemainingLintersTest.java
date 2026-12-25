package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RemainingLintersTest {
    private final ExcludeConstraintLinter excludeConstraint = new ExcludeConstraintLinter();
    private final DomainConstraintLinter domainConstraint = new DomainConstraintLinter();
    private final TableStorageChangeLinter tableStorageChange = new TableStorageChangeLinter();
    private final AddColumnRewriteLinter addColumnRewrite = new AddColumnRewriteLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE bookings ADD CONSTRAINT ex_bookings_room_period EXCLUDE USING gist (room_id WITH =, booking_period WITH &&);|true",
            "ALTER TABLE bookings ADD EXCLUDE USING gist (room_id WITH =, booking_period WITH &&);|true",
            "ALTER TABLE app.bookings ADD CONSTRAINT ex_bookings EXCLUDE (room_id WITH =);|true",
            "CREATE TABLE bookings (id bigint, room_id bigint, EXCLUDE USING gist (room_id WITH =));|false",
            "ALTER TABLE bookings ADD CONSTRAINT ck_room CHECK (room_id > 0);|false",
            "ALTER TABLE bookings ADD CONSTRAINT uq_room UNIQUE (room_id);|false",
            "SELECT 'ALTER TABLE bookings ADD EXCLUDE USING gist (room_id WITH =)';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting EXCLUDE constraints THEN flag additions to existing tables")
    void excludeConstraint(String sql, boolean expected) {
        List<ScriptLint> findings = excludeConstraint.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("EXCLUDE").contains("ACCESS EXCLUSIVE");
        }
        assertThat(excludeConstraint.getId()).isEqualTo(ExcludeConstraintLinter.ID);
        assertThat(excludeConstraint.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN adding EXCLUDE THEN report each exclusion constraint")
    void excludeConstraint_multipleActions() {
        List<ScriptLint> findings = excludeConstraint.lint(
                "ALTER TABLE bookings ADD COLUMN note text, "
                        + "ADD CONSTRAINT ex_a EXCLUDE (room_id WITH =), "
                        + "ADD CONSTRAINT ex_b EXCLUDE (resource_id WITH =);");

        assertThat(findings).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE DOMAIN positive_amount AS numeric(12, 2) CHECK (VALUE > 0);|true",
            "CREATE DOMAIN email AS text CONSTRAINT ck_email CHECK (VALUE ~ '@');|true",
            "ALTER DOMAIN currency_code ADD CONSTRAINT ck_currency_code CHECK (VALUE ~ '^[A-Z]{3}$');|true",
            "ALTER DOMAIN currency_code ADD CHECK (VALUE <> '');|true",
            "CREATE DOMAIN email AS text COLLATE \"C\";|false",
            "ALTER DOMAIN currency_code DROP CONSTRAINT ck_currency_code;|false",
            "ALTER DOMAIN currency_code SET DEFAULT 'EUR';|false",
            "CREATE TABLE customers (status text CHECK (status <> ''));|false",
            "SELECT 'ALTER DOMAIN currency_code ADD CHECK (VALUE <> '''')';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting domain constraints THEN flag non-deferrable validations")
    void domainConstraint(String sql, boolean expected) {
        List<ScriptLint> findings = domainConstraint.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("NOT VALID");
        }
        assertThat(domainConstraint.getId()).isEqualTo(DomainConstraintLinter.ID);
        assertThat(domainConstraint.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE events SET UNLOGGED;|true",
            "ALTER TABLE events SET LOGGED;|true",
            "ALTER TABLE events SET ACCESS METHOD heap;|true",
            "ALTER TABLE events SET TABLESPACE fast_storage;|true",
            "ALTER TABLE app.events SET UNLOGGED;|true",
            "ALTER TABLE events SET (fillfactor = 80);|false",
            "ALTER TABLE events SET SCHEMA archive;|false",
            "CREATE UNLOGGED TABLE events (id int);|false",
            "SELECT 'ALTER TABLE events SET UNLOGGED';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting table storage changes THEN flag table rewrites")
    void tableStorageChange(String sql, boolean expected) {
        List<ScriptLint> findings = tableStorageChange.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("ACCESS EXCLUSIVE");
        }
        assertThat(tableStorageChange.getId()).isEqualTo(TableStorageChangeLinter.ID);
        assertThat(tableStorageChange.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN changing storage THEN report rewrite actions")
    void tableStorageChange_multipleActions() {
        List<ScriptLint> findings = tableStorageChange.lint(
                "ALTER TABLE events ADD COLUMN note text, SET UNLOGGED, SET TABLESPACE archive;");

        assertThat(findings).hasSize(2);
    }

    @Test
    @DisplayName("GIVEN generated STORED and identity columns on existing table WHEN linting script THEN report")
    void addColumnRewrite_existingTable() {
        List<ScriptLint> findings = addColumnRewrite.lint(List.of(
                "ALTER TABLE customers ADD COLUMN display_name text "
                        + "GENERATED ALWAYS AS (first_name || ' ' || last_name) STORED;",
                "ALTER TABLE customers ADD COLUMN surrogate_id bigint GENERATED ALWAYS AS IDENTITY;",
                "ALTER TABLE customers ADD COLUMN surrogate_id2 bigint GENERATED BY DEFAULT AS IDENTITY;"));

        assertThat(findings).hasSize(3);
        assertThat(findings.get(0).message()).contains("display_name").contains("STORED");
        assertThat(findings.get(1).message()).contains("surrogate_id").contains("IDENTITY");
        assertThat(addColumnRewrite.getId()).isEqualTo(AddColumnRewriteLinter.ID);
        assertThat(addColumnRewrite.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN multiple ADD COLUMN actions WHEN adding generated columns THEN report each")
    void addColumnRewrite_multipleActions() {
        List<ScriptLint> findings = addColumnRewrite.lint(List.of(
                "ALTER TABLE customers ADD COLUMN a int GENERATED ALWAYS AS (id + 1) STORED, "
                        + "ADD COLUMN IF NOT EXISTS b bigint GENERATED ALWAYS AS IDENTITY;"));

        assertThat(findings).hasSize(2);
    }

    @Test
    @DisplayName("GIVEN safe additions and newly created tables WHEN linting script THEN accept")
    void addColumnRewrite_safeCases() {
        assertThat(addColumnRewrite.lint(List.of(
                "CREATE TABLE new_customers (id bigint GENERATED ALWAYS AS IDENTITY);",
                "ALTER TABLE new_customers ADD COLUMN display_name text "
                        + "GENERATED ALWAYS AS (first_name || ' ' || last_name) STORED;",
                "ALTER TABLE new_customers ADD COLUMN surrogate_id bigint GENERATED ALWAYS AS IDENTITY;")))
                .isEmpty();
        assertThat(addColumnRewrite.lint(List.of(
                "CREATE TABLE app.new_orders (id bigint);",
                "ALTER TABLE new_orders ADD COLUMN surrogate_id bigint GENERATED ALWAYS AS IDENTITY;")))
                .isEmpty();
        assertThat(addColumnRewrite.lint(List.of(
                "ALTER TABLE customers ADD COLUMN score int GENERATED ALWAYS AS (a + b) VIRTUAL;",
                "ALTER TABLE customers ADD COLUMN plain text;",
                "ALTER TABLE customers ADD CONSTRAINT ck CHECK (total > 0);",
                "SELECT 'ALTER TABLE customers ADD COLUMN id bigint GENERATED ALWAYS AS IDENTITY';")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN table created after ALTER TABLE WHEN adding generated column THEN report")
    void addColumnRewrite_createAfterAlter() {
        assertThat(addColumnRewrite.lint(List.of(
                "ALTER TABLE customers ADD COLUMN surrogate_id bigint GENERATED ALWAYS AS IDENTITY;",
                "CREATE TABLE customers (id bigint);")))
                .hasSize(1);
    }
}
