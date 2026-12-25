package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ResearchScriptLintersTest {

    private final ConcurrentlyInTransactionLinter concurrentlyInTransaction =
            new ConcurrentlyInTransactionLinter();
    private final VacuumFullLinter vacuumFull = new VacuumFullLinter();
    private final UnloggedTableLinter unloggedTable = new UnloggedTableLinter();
    private final DetachPartitionWithoutConcurrentlyLinter detachPartition =
            new DetachPartitionWithoutConcurrentlyLinter();
    private final FloatingPointTypeLinter floatingPoint = new FloatingPointTypeLinter();
    private final EnumValueChangeLinter enumValueChange = new EnumValueChangeLinter();
    private final PreferTextFieldLinter preferText = new PreferTextFieldLinter();
    private final ReplicaIdentityLinter replicaIdentity = new ReplicaIdentityLinter();
    private final DisableAutovacuumLinter disableAutovacuum = new DisableAutovacuumLinter();
    private final RobustStatementsLinter robustStatements = new RobustStatementsLinter();

    @Test
    @DisplayName("GIVEN explicit transaction with concurrently operations WHEN linting script THEN flag each")
    void concurrentlyInTransaction() {
        List<ScriptLint> findings = concurrentlyInTransaction.lint(List.of(
                "BEGIN;",
                "CREATE INDEX CONCURRENTLY idx_orders_status ON orders (status);",
                "DROP INDEX CONCURRENTLY idx_orders_status;",
                "REINDEX INDEX CONCURRENTLY idx_orders_status;",
                "ALTER TABLE orders DETACH PARTITION orders_2024 CONCURRENTLY;",
                "COMMIT;"));

        assertThat(findings).hasSize(4);
        assertThat(findings.get(0).message()).contains("CONCURRENTLY");
        assertThat(concurrentlyInTransaction.getId()).isEqualTo(ConcurrentlyInTransactionLinter.ID);
        assertThat(concurrentlyInTransaction.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN CONCURRENTLY statements outside explicit transactions WHEN linting script THEN accept")
    void concurrentlyOutsideTransaction() {
        assertThat(concurrentlyInTransaction.lint(List.of(
                "CREATE INDEX CONCURRENTLY idx_orders_status ON orders (status);",
                "DROP INDEX CONCURRENTLY idx_orders_status;",
                "ALTER TABLE orders DETACH PARTITION orders_2024 CONCURRENTLY;")))
                .isEmpty();
        assertThat(concurrentlyInTransaction.lint(List.of(
                "BEGIN;",
                "COMMIT;",
                "CREATE INDEX CONCURRENTLY idx_orders_status ON orders (status);")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN transaction endings WHEN linting CONCURRENTLY THEN respect rollback, savepoint and chain semantics")
    void concurrentlyTransactionBoundaries() {
        assertThat(concurrentlyInTransaction.lint(List.of(
                "START TRANSACTION;",
                "CREATE INDEX CONCURRENTLY idx_orders_status ON orders (status);",
                "COMMIT;")))
                .hasSize(1);
        assertThat(concurrentlyInTransaction.lint(List.of(
                "BEGIN;",
                "ROLLBACK;",
                "CREATE INDEX CONCURRENTLY idx_orders_status ON orders (status);")))
                .isEmpty();
        assertThat(concurrentlyInTransaction.lint(List.of(
                "BEGIN;",
                "SAVEPOINT sp1;",
                "ROLLBACK TO SAVEPOINT sp1;",
                "DROP INDEX CONCURRENTLY idx_orders_status;",
                "COMMIT;")))
                .hasSize(1);
        assertThat(concurrentlyInTransaction.lint(List.of(
                "BEGIN;",
                "COMMIT AND CHAIN;",
                "DROP INDEX CONCURRENTLY idx_orders_status;",
                "COMMIT;")))
                .hasSize(1);
    }

    @Test
    @DisplayName("GIVEN procedural BEGIN and non-CONCURRENTLY index statements WHEN linting THEN ignore")
    void concurrentlyNonMatchingStatements() {
        assertThat(concurrentlyInTransaction.lint(List.of(
                "BEGIN ATOMIC SELECT 1; END;")))
                .isEmpty();
        assertThat(concurrentlyInTransaction.lint(List.of(
                "BEGIN;",
                "CREATE INDEX idx_orders_status ON orders (status);",
                "COMMIT;")))
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "VACUUM FULL orders;|true",
            "VACUUM (FULL, ANALYZE) order_items;|true",
            "VACUUM FULL;|true",
            "CLUSTER orders USING idx_orders_customer;|true",
            "CLUSTER;|true",
            "VACUUM orders;|false",
            "VACUUM (ANALYZE) orders;|false",
            "ALTER TABLE orders CLUSTER ON idx_orders_customer;|false",
            "SELECT 'VACUUM FULL orders';|false",
            "SELECT cluster FROM settings;|false",
    })
    @DisplayName("GIVEN PostgreSQL SQL WHEN linting table-rewriting maintenance THEN flag VACUUM FULL and CLUSTER")
    void vacuumFullAndCluster(String sql, boolean expected) {
        List<ScriptLint> findings = vacuumFull.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("ACCESS EXCLUSIVE");
        }
        assertThat(vacuumFull.getId()).isEqualTo(VacuumFullLinter.ID);
        assertThat(vacuumFull.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE UNLOGGED TABLE import_staging (id bigint);|true",
            "CREATE UNLOGGED TABLE IF NOT EXISTS session_cache (id text);|true",
            "CREATE TABLE session_cache (id text);|false",
            "CREATE TEMP TABLE scratch (id int);|false",
            "SELECT 'CREATE UNLOGGED TABLE import_staging (id bigint)';|false",
            "ALTER TABLE orders SET UNLOGGED;|false",
    })
    @DisplayName("GIVEN PostgreSQL SQL WHEN linting UNLOGGED tables THEN flag durable migration tables")
    void unloggedTable(String sql, boolean expected) {
        List<ScriptLint> findings = unloggedTable.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(unloggedTable.getId()).isEqualTo(UnloggedTableLinter.ID);
        assertThat(unloggedTable.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders DETACH PARTITION orders_2024;|true",
            "ALTER TABLE app.orders DETACH PARTITION app.orders_2024;|true",
            "ALTER TABLE orders DETACH PARTITION orders_2024 CONCURRENTLY;|false",
            "ALTER TABLE orders DETACH PARTITION orders_2024 FINALIZE;|false",
            "ALTER TABLE \"app\".\"orders\" DETACH PARTITION \"app\".\"orders_2024\";|true",
            "ALTER TABLE orders ATTACH PARTITION orders_2024 FOR VALUES FROM (1) TO (2);|false",
            "SELECT 'ALTER TABLE orders DETACH PARTITION orders_2024';|false",
    })
    @DisplayName("GIVEN PostgreSQL SQL WHEN linting partition detach THEN require CONCURRENTLY or FINALIZE")
    void detachPartitionWithoutConcurrently(String sql, boolean expected) {
        List<ScriptLint> findings = detachPartition.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("DETACH PARTITION");
        }
        assertThat(detachPartition.getId()).isEqualTo(DetachPartitionWithoutConcurrentlyLinter.ID);
        assertThat(detachPartition.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN detaching without CONCURRENTLY THEN report each unsafe action")
    void detachPartition_multipleActions() {
        List<ScriptLint> findings = detachPartition.lint(
                "ALTER TABLE orders DETACH PARTITION orders_2024 CONCURRENTLY, "
                        + "DETACH PARTITION orders_2025;");

        assertThat(findings).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE invoices (id bigint, amount real);|true",
            "CREATE TABLE measurements (id bigint, value double precision);|true",
            "CREATE TABLE samples (id bigint, value float);|true",
            "CREATE TABLE samples (id bigint, value float4);|true",
            "CREATE TABLE samples (id bigint, value float8);|true",
            "ALTER TABLE invoices ADD COLUMN fee real;|true",
            "ALTER TABLE invoices ALTER COLUMN amount TYPE double precision;|true",
            "CREATE TABLE invoices (id bigint, amount numeric(12, 2));|false",
            "CREATE TABLE invoices (id bigint, amount decimal(12, 2));|false",
            "ALTER TABLE invoices ALTER COLUMN amount TYPE numeric(12, 2);|false",
            "CREATE TABLE samples (id bigint, value integer);|false",
            "SELECT 1.0::real;|false",
            "SELECT 'CREATE TABLE invoices (id bigint, amount real)';|false",
    })
    @DisplayName("GIVEN PostgreSQL SQL WHEN linting floating-point columns THEN prefer numeric")
    void floatingPointType(String sql, boolean expected) {
        List<ScriptLint> findings = floatingPoint.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("approximate floating-point");
        }
        assertThat(floatingPoint.getId()).isEqualTo(FloatingPointTypeLinter.ID);
        assertThat(floatingPoint.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @Test
    @DisplayName("GIVEN multiple floating-point columns WHEN linting THEN report each column")
    void floatingPointType_multipleColumns() {
        List<ScriptLint> findings = floatingPoint.lint(
                "CREATE TABLE samples (id bigint, min_value real, max_value double precision);");

        assertThat(findings).hasSize(2);
        assertThat(findings.get(0).message()).contains("min_value").contains("real");
        assertThat(findings.get(1).message()).contains("max_value").contains("double precision");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TYPE order_status ADD VALUE 'REFUNDED';|true",
            "ALTER TYPE order_status ADD VALUE IF NOT EXISTS 'REFUNDED';|true",
            "ALTER TYPE public.order_status ADD VALUE 'PENDING' BEFORE 'PAID';|false",
            "ALTER TYPE order_status ADD VALUE 'REFUNDED' AFTER 'CANCELLED';|false",
            "ALTER TYPE order_status RENAME VALUE 'PAID' TO 'SETTLED';|true",
            "ALTER TYPE order_status RENAME TO order_state;|false",
            "ALTER TYPE \"public\".\"order_status\" ADD VALUE 'REFUNDED';|true",
            "SELECT 'ALTER TYPE order_status ADD VALUE REFUNDED';|false",
    })
    @DisplayName("GIVEN PostgreSQL enum changes WHEN linting THEN require explicit ordering and flag value renames")
    void enumValueChange(String sql, boolean expected) {
        List<ScriptLint> findings = enumValueChange.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("ALTER TYPE");
        }
        assertThat(enumValueChange.getId()).isEqualTo(EnumValueChangeLinter.ID);
        assertThat(enumValueChange.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE customers (id bigint, email varchar(255));|true",
            "ALTER TABLE customers ADD COLUMN country character varying(2);|true",
            "ALTER TABLE customers ALTER COLUMN email TYPE varchar(320);|true",
            "CREATE TABLE customers (name character varying(64) NOT NULL);|true",
            "CREATE TABLE customers (id bigint, email text);|false",
            "CREATE TABLE customers (name varchar);|false",
            "CREATE TABLE customers (name character varying);|false",
            "CREATE DOMAIN email AS varchar(255);|false",
            "CREATE TABLE \"app\".\"customers\" (\"Email\" character varying(255));|true",
            "SELECT 'CREATE TABLE t (x varchar(10))';|false",
    })
    @DisplayName("GIVEN PostgreSQL length-limited varchar columns WHEN linting THEN prefer text")
    void preferTextField(String sql, boolean expected) {
        List<ScriptLint> findings = preferText.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("length-limited varchar");
        }
        assertThat(preferText.getId()).isEqualTo(PreferTextFieldLinter.ID);
        assertThat(preferText.getSeverity()).isEqualTo(LintSeverity.low);
    }

    @Test
    @DisplayName("GIVEN multiple length-limited columns WHEN linting THEN report each column")
    void preferTextField_multipleColumns() {
        List<ScriptLint> findings = preferText.lint(
                "CREATE TABLE customers (id bigint, email varchar(255), country character varying(2));");

        assertThat(findings).hasSize(2);
        assertThat(findings.get(0).message()).contains("email");
        assertThat(findings.get(1).message()).contains("country");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders REPLICA IDENTITY FULL;|true",
            "ALTER TABLE orders REPLICA IDENTITY NOTHING;|true",
            "ALTER TABLE orders REPLICA IDENTITY USING INDEX ux_orders_number;|true",
            "ALTER TABLE orders REPLICA IDENTITY DEFAULT;|true",
            "ALTER TABLE orders ADD COLUMN note text, REPLICA IDENTITY FULL;|true",
            "ALTER TABLE orders ADD COLUMN note text;|false",
            "ALTER TABLE orders ENABLE ROW LEVEL SECURITY;|false",
            "ALTER TABLE \"app\".\"orders\" REPLICA IDENTITY FULL;|true",
            "SELECT 'ALTER TABLE orders REPLICA IDENTITY FULL';|false",
    })
    @DisplayName("GIVEN PostgreSQL replica identity changes WHEN linting THEN flag logical replication changes")
    void replicaIdentity(String sql, boolean expected) {
        List<ScriptLint> findings = replicaIdentity.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("REPLICA IDENTITY");
        }
        assertThat(replicaIdentity.getId()).isEqualTo(ReplicaIdentityLinter.ID);
        assertThat(replicaIdentity.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders SET (autovacuum_enabled = false);|true",
            "ALTER TABLE orders SET (autovacuum_enabled = off);|true",
            "ALTER TABLE orders SET (toast.autovacuum_enabled = 0);|true",
            "CREATE TABLE staging_events (id bigint) WITH (autovacuum_enabled = false);|true",
            "ALTER MATERIALIZED VIEW mv_orders SET (autovacuum_enabled=false);|true",
            "ALTER TABLE orders SET (autovacuum_enabled = true);|false",
            "ALTER TABLE orders RESET (autovacuum_enabled);|false",
            "CREATE TABLE events (id bigint);|false",
            "ALTER TABLE events SET (autovacuum_vacuum_scale_factor = 0.01);|false",
            "SELECT 'ALTER TABLE orders SET (autovacuum_enabled = false)';|false",
    })
    @DisplayName("GIVEN PostgreSQL storage options WHEN linting THEN flag disabled autovacuum")
    void disableAutovacuum(String sql, boolean expected) {
        List<ScriptLint> findings = disableAutovacuum.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("Disabling autovacuum");
        }
        assertThat(disableAutovacuum.getId()).isEqualTo(DisableAutovacuumLinter.ID);
        assertThat(disableAutovacuum.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE customers (id bigint);|true",
            "CREATE TABLE IF NOT EXISTS customers (id bigint);|false",
            "CREATE INDEX idx_orders_status ON orders (status);|true",
            "CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_orders_status ON orders (status);|false",
            "DROP TABLE legacy_orders;|true",
            "DROP TABLE IF EXISTS legacy_orders;|false",
            "ALTER TABLE customers ADD COLUMN status text;|true",
            "ALTER TABLE customers ADD COLUMN IF NOT EXISTS status text;|false",
            "ALTER TABLE customers DROP COLUMN legacy_name;|true",
            "ALTER TABLE customers DROP COLUMN IF EXISTS legacy_name;|false",
            "ALTER TABLE customers ADD CONSTRAINT ck_x CHECK (x > 0);|false",
            "ALTER TABLE customers ADD PRIMARY KEY (id);|false",
            "CREATE SEQUENCE order_numbers;|true",
            "CREATE SEQUENCE IF NOT EXISTS order_numbers;|false",
            "CREATE MATERIALIZED VIEW mv_orders AS SELECT * FROM orders;|true",
            "DROP MATERIALIZED VIEW IF EXISTS mv_orders;|false",
            "CREATE SCHEMA reporting;|true",
            "DROP INDEX idx_orders_status;|true",
            "SELECT 'CREATE TABLE customers (id bigint)';|false",
    })
    @DisplayName("GIVEN versioned PostgreSQL DDL WHEN linting THEN require idempotent IF EXISTS guards")
    void robustStatements(String sql, boolean expected) {
        List<ScriptLint> findings = robustStatements.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("not idempotent");
        }
        assertThat(robustStatements.getId()).isEqualTo(RobustStatementsLinter.ID);
        assertThat(robustStatements.getSeverity()).isEqualTo(LintSeverity.low);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN linting idempotency THEN report each unguarded action")
    void robustStatements_multipleActions() {
        List<ScriptLint> findings = robustStatements.lint(
                "ALTER TABLE customers ADD COLUMN IF NOT EXISTS status text, "
                        + "ADD COLUMN note text, DROP COLUMN legacy_name;");

        assertThat(findings).hasSize(2);
    }

    @Test
    @DisplayName("GIVEN commented PostgreSQL enum and storage statements WHEN linting THEN ignore comments")
    void newLinters_ignoreComments() {
        assertThat(enumValueChange.lint(
                "-- ALTER TYPE order_status ADD VALUE 'REFUNDED'\nSELECT 1;")).isEmpty();
        assertThat(disableAutovacuum.lint(
                "/* ALTER TABLE orders SET (autovacuum_enabled = false) */ SELECT 1;")).isEmpty();
    }

}
