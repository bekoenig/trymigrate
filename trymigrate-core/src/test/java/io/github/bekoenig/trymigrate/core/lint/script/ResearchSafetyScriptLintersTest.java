package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ResearchSafetyScriptLintersTest {

    private final BanDuplicateColumnAssignmentsLinter duplicateColumn =
            new BanDuplicateColumnAssignmentsLinter();
    private final BanSetSchemaLinter banSetSchema = new BanSetSchemaLinter();
    private final ExplicitLockLinter explicitLock = new ExplicitLockLinter();
    private final DisableChecksLinter disableChecks = new DisableChecksLinter();
    private final BlockingMaintenanceLinter blockingMaintenance = new BlockingMaintenanceLinter();
    private final TooManyIndexColumnsLinter tooManyIndexColumns = new TooManyIndexColumnsLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE customers (id bigint, email text, email text);|true",
            "CREATE TABLE customers (id bigint, id bigint, PRIMARY KEY (id));|true",
            "CREATE TEMP TABLE scratch (id int, id int);|true",
            "CREATE GLOBAL TEMPORARY TABLE scratch (id int, id int);|true",
            "CREATE TABLE customers (id bigint, email text);|false",
            "CREATE TABLE customers (id bigint, CONSTRAINT ck_id CHECK (id > 0));|false",
            "CREATE VIEW active_customers (id, email, email) AS SELECT id, email, email FROM customers;|true",
            "CREATE VIEW active_customers (id, email) AS SELECT id, email FROM customers;|false",
            "UPDATE customers SET status = 'active', status = 'blocked' WHERE id = 42;|true",
            "UPDATE customers SET status = 'active', note = 'x' WHERE id = 42;|false",
            "UPDATE customers SET status = 'active' WHERE id = 42;|false",
            "UPDATE customers SET (status, status) = ('a', 'b') WHERE id = 42;|true",
            "UPDATE customers SET status = CASE WHEN active = TRUE THEN 'a' ELSE 'b' END, note = 'x';|false",
            "UPDATE customers SET status = 'duplicate, duplicate' WHERE id = 42;|false",
            "SELECT 'CREATE TABLE duplicate (id int, id int)';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting duplicate columns/assignments THEN report duplicates")
    void duplicateColumnAssignments(String sql, boolean expected) {
        List<ScriptLint> findings = duplicateColumn.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("Duplicate");
        }
        assertThat(duplicateColumn.getId()).isEqualTo(BanDuplicateColumnAssignmentsLinter.ID);
        assertThat(duplicateColumn.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @Test
    @DisplayName("GIVEN UPDATE duplicate assignments WHEN linting THEN include column name")
    void duplicateUpdateAssignmentMessage() {
        List<ScriptLint> findings = duplicateColumn.lint(
                "UPDATE customers SET status = 'active', status = 'blocked' WHERE id = 42;");

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("status").contains("UPDATE");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders SET SCHEMA archive;|true",
            "ALTER VIEW reporting.active_orders SET SCHEMA archive;|true",
            "ALTER SCHEMA archive RENAME TO old_archive;|false",
            "CREATE TABLE archive.orders (id bigint);|false",
            "SELECT 'ALTER TABLE orders SET SCHEMA archive';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting schema moves THEN flag SET SCHEMA")
    void banSetSchema(String sql, boolean expected) {
        List<ScriptLint> findings = banSetSchema.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("schema");
        }
        assertThat(banSetSchema.getId()).isEqualTo(BanSetSchemaLinter.ID);
        assertThat(banSetSchema.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "LOCK TABLE orders IN EXCLUSIVE MODE;|true",
            "SELECT * FROM orders FOR UPDATE;|false",
            "SELECT 'LOCK TABLE orders IN EXCLUSIVE MODE';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting explicit locks THEN flag LOCK TABLE only")
    void explicitLock(String sql, boolean expected) {
        List<ScriptLint> findings = explicitLock.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("lock");
        }
        assertThat(explicitLock.getId()).isEqualTo(ExplicitLockLinter.ID);
        assertThat(explicitLock.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SELECT 'ALTER TABLE orders ADD COLUMN status text';|false",
            "CREATE TABLE orders (check_constraint int);|false",
            "ALTER TABLE orders ADD CONSTRAINT fk_orders FOREIGN KEY (customer_id) REFERENCES customers (id);|false",
            "ALTER TABLE orders ADD COLUMN note text;|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting disabled checks THEN ignore unrelated statements")
    void disableChecks_negativeCases(String sql, boolean expected) {
        List<ScriptLint> findings = disableChecks.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(disableChecks.getId()).isEqualTo(DisableChecksLinter.ID);
        assertThat(disableChecks.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ADD COLUMN note text;|false",
            "ALTER TABLE orders ADD COLUMN force int;|false",
            "SELECT 'ALTER TABLE orders ADD COLUMN note text';|false",
            "/* ALTER TABLE orders ADD COLUMN note text */ SELECT 1;|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting blocking maintenance THEN ignore unrelated statements")
    void blockingMaintenance(String sql, boolean expected) {
        List<ScriptLint> findings = blockingMaintenance.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(blockingMaintenance.getId()).isEqualTo(BlockingMaintenanceLinter.ID);
        assertThat(blockingMaintenance.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE INDEX idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE INDEX idx_orders_expr ON orders (lower(email), status, created_at, currency);|true",
            "CREATE INDEX idx_orders_lookup ON orders (customer_id, status, created_at);|false",
            "CREATE UNIQUE INDEX ux_orders_lookup ON orders (customer_id, status, created_at, currency);|false",
            "SELECT 'CREATE INDEX idx ON orders (a, b, c, d)';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting wide indexes THEN flag non-unique indexes over 3 columns")
    void tooManyIndexColumns(String sql, boolean expected) {
        List<ScriptLint> findings = tooManyIndexColumns.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("4 key columns");
        }
        assertThat(tooManyIndexColumns.getId()).isEqualTo(TooManyIndexColumnsLinter.ID);
        assertThat(tooManyIndexColumns.getSeverity()).isEqualTo(LintSeverity.low);
    }

    @Test
    @DisplayName("GIVEN commented-out statements WHEN linting THEN ignore comments")
    void ignoreCommentedOutStatements() {
        assertThat(banSetSchema.lint("-- ALTER TABLE orders SET SCHEMA archive\nSELECT 1;")).isEmpty();
        assertThat(explicitLock.lint("-- LOCK TABLE orders WRITE\nSELECT 1;")).isEmpty();
        assertThat(disableChecks.lint(
                "-- ALTER TABLE orders ADD CONSTRAINT fk_orders FOREIGN KEY (customer_id) REFERENCES customers (id)\nSELECT 1;"))
                .isEmpty();
    }

}
