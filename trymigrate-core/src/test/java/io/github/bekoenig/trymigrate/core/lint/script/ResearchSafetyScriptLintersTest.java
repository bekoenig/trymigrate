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
            "CREATE MEMORY TABLE scratch (id int, id int);|true",
            "CREATE GLOBAL TEMPORARY TABLE scratch (id int, id int);|true",
            "CREATE TABLE [dbo].[customers] ([id] bigint, [id] bigint);|true",
            "CREATE TABLE customers (id bigint, email text);|false",
            "CREATE TABLE customers (id bigint, CONSTRAINT ck_id CHECK (id > 0));|false",
            "CREATE VIEW active_customers (id, email, email) AS SELECT id, email, email FROM customers;|true",
            "CREATE VIEW active_customers (id, email) AS SELECT id, email FROM customers;|false",
            "UPDATE customers SET status = 'active', status = 'blocked' WHERE id = 42;|true",
            "UPDATE [dbo].[customers] SET [status] = 'active', [status] = 'blocked' WHERE [id] = 42;|true",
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
            "ALTER MATERIALIZED VIEW \"app\".\"mv_orders\" SET SCHEMA archive;|true",
            "ALTER SCHEMA archive TRANSFER dbo.orders;|true",
            "ALTER TABLE orders SET (fillfactor = 80);|false",
            "ALTER SCHEMA archive RENAME TO old_archive;|false",
            "CREATE TABLE archive.orders (id bigint);|false",
            "SELECT 'ALTER TABLE orders SET SCHEMA archive';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting schema moves THEN flag SET SCHEMA and TRANSFER")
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
            "LOCK TABLE orders IN ACCESS EXCLUSIVE MODE;|true",
            "LOCK TABLES orders WRITE, order_items READ;|true",
            "LOCK INSTANCE FOR BACKUP;|true",
            "FLUSH TABLES orders WITH READ LOCK;|true",
            "FLUSH TABLES orders FOR EXPORT;|true",
            "UNLOCK TABLES;|false",
            "FLUSH TABLES orders;|false",
            "SELECT * FROM orders FOR UPDATE;|false",
            "SELECT 'LOCK TABLE orders IN EXCLUSIVE MODE';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting explicit locks THEN flag cross-statement locks")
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
            "SET FOREIGN_KEY_CHECKS = 0;|true",
            "SET SESSION UNIQUE_CHECKS = 0;|true",
            "SET GLOBAL FOREIGN_KEY_CHECKS = OFF;|true",
            "SET @@session.foreign_key_checks = false;|true",
            "SET FOREIGN_KEY_CHECKS = 1;|false",
            "SET UNIQUE_CHECKS = ON;|false",
            "SET session_replication_role = 'replica';|true",
            "SET LOCAL session_replication_role TO 'replica';|true",
            "SET session_replication_role = 'origin';|false",
            "SET REFERENTIAL_INTEGRITY FALSE;|true",
            "SET DATABASE REFERENTIAL INTEGRITY FALSE;|true",
            "SET REFERENTIAL_INTEGRITY TRUE;|false",
            "SET DATABASE REFERENTIAL INTEGRITY TRUE;|false",
            "ALTER TABLE orders NOCHECK CONSTRAINT ALL;|true",
            "ALTER TABLE [dbo].[orders] NOCHECK CONSTRAINT [fk_orders_customer];|true",
            "ALTER TABLE orders WITH NOCHECK ADD CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES customers (id);|true",
            "ALTER TABLE orders WITH CHECK ADD CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES customers (id);|false",
            "ALTER TABLE orders CHECK CONSTRAINT ALL;|false",
            "ALTER TABLE orders DISABLE CONSTRAINT fk_orders_customer;|true",
            "ALTER TABLE orders ENABLE CONSTRAINT fk_orders_customer;|false",
            "SELECT 'SET FOREIGN_KEY_CHECKS = 0';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting disabled integrity checks THEN detect dialect forms")
    void disableChecks(String sql, boolean expected) {
        List<ScriptLint> findings = disableChecks.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).matches("(?is).*(checks|constraint).*");
        }
        assertThat(disableChecks.getId()).isEqualTo(DisableChecksLinter.ID);
        assertThat(disableChecks.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "OPTIMIZE TABLE orders;|true",
            "OPTIMIZE NO_WRITE_TO_BINLOG TABLE orders;|true",
            "REPAIR TABLE orders;|true",
            "ALTER TABLE orders FORCE;|true",
            "ALTER TABLE `app`.`orders` ENGINE = InnoDB, ALGORITHM = COPY;|true",
            "ALTER TABLE orders ENGINE = InnoDB, LOCK = SHARED;|true",
            "ALTER TABLE orders ENGINE = InnoDB, LOCK = EXCLUSIVE;|true",
            "ALTER TABLE orders ADD COLUMN force int;|false",
            "ALTER TABLE orders ENGINE = InnoDB, ALGORITHM = INPLACE, LOCK = NONE;|false",
            "ALTER TABLE orders SHRINK SPACE;|true",
            "ALTER TABLE orders SHRINK SPACE CASCADE;|true",
            "ALTER TABLE orders MOVE TABLESPACE fast_storage;|true",
            "ALTER TABLE orders ADD COLUMN move int;|false",
            "ALTER INDEX idx_orders_status ON orders REBUILD;|true",
            "ALTER INDEX idx_orders_status ON orders REBUILD WITH (ONLINE = ON);|false",
            "ALTER INDEX idx_orders_status REBUILD;|true",
            "ALTER INDEX idx_orders_status REBUILD ONLINE;|false",
            "ALTER INDEX idx_orders_status ON orders REORGANIZE;|false",
            "DBCC DBREINDEX ('orders');|true",
            "DBCC INDEXDEFRAG (orders, idx_orders_status);|true",
            "DBCC CHECKDB;|false",
            "SELECT 'OPTIMIZE TABLE orders';|false",
            "/* OPTIMIZE TABLE orders */ SELECT 1;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting blocking maintenance THEN detect offline/rewrite operations")
    void blockingMaintenance(String sql, boolean expected) {
        List<ScriptLint> findings = blockingMaintenance.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).matches("(?is).*(block|copies|rewrites).*");
        }
        assertThat(blockingMaintenance.getId()).isEqualTo(BlockingMaintenanceLinter.ID);
        assertThat(blockingMaintenance.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE INDEX idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE CLUSTERED INDEX idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE NONCLUSTERED INDEX idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE UNIQUE CLUSTERED INDEX ux_orders_lookup ON orders (customer_id, status, created_at, currency);|false",
            "CREATE BITMAP INDEX bmx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE INDEX idx_orders_lookup USING BTREE ON orders (customer_id, status, created_at, currency);|true",
            "CREATE INDEX idx_orders_lookup ON orders USING btree (customer_id, status, created_at, currency);|true",
            "CREATE SPATIAL INDEX spx_orders_geom ON orders (geom, shape, area, boundary);|false",
            "CREATE FULLTEXT INDEX ftx_orders_notes ON orders (note, title, body, summary);|false",
            "CREATE INDEX idx_orders_expr ON orders (lower(email), status, created_at, currency);|true",
            "CREATE INDEX idx_orders_lookup ON orders (customer_id, status, created_at);|false",
            "CREATE UNIQUE INDEX ux_orders_lookup ON orders (customer_id, status, created_at, currency);|false",
            "ALTER TABLE orders ADD INDEX idx_orders_lookup (customer_id, status, created_at, currency);|true",
            "ALTER TABLE orders ADD INDEX idx_orders_lookup USING BTREE (customer_id, status, created_at, currency);|true",
            "ALTER TABLE orders ADD KEY idx_orders_lookup (customer_id, status, created_at, currency);|true",
            "ALTER TABLE orders ADD INDEX idx_orders_lookup (customer_id, status, created_at);|false",
            "ALTER TABLE orders ADD UNIQUE INDEX ux_orders_lookup (customer_id, status, created_at, currency);|false",
            "SELECT 'CREATE INDEX idx ON orders (a, b, c, d)';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting wide indexes THEN flag non-unique indexes over 3 columns")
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
    @DisplayName("GIVEN commented-out dialect statements WHEN linting THEN ignore comments")
    void ignoreCommentedOutStatements() {
        assertThat(banSetSchema.lint("-- ALTER TABLE orders SET SCHEMA archive\nSELECT 1;")).isEmpty();
        assertThat(explicitLock.lint("# LOCK TABLES orders WRITE\nSELECT 1;")).isEmpty();
        assertThat(disableChecks.lint("-- SET FOREIGN_KEY_CHECKS = 0\nSELECT 1;")).isEmpty();
    }

}
