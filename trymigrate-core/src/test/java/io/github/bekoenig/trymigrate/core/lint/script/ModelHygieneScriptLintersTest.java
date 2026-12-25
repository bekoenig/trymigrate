package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ModelHygieneScriptLintersTest {

    private final DmlTautologicalWhereLinter tautologicalWhere = new DmlTautologicalWhereLinter();
    private final IdentifierTooLongLinter identifierTooLong = new IdentifierTooLongLinter();
    private final MissingSchemaQualificationLinter missingSchemaQualification =
            new MissingSchemaQualificationLinter();
    private final CreateTableAsLinter createTableAs = new CreateTableAsLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DELETE FROM customers WHERE TRUE;|true",
            "DELETE FROM customers WHERE 1 = 1;|true",
            "UPDATE orders SET status = 'archived' WHERE 1 = 1 OR id = 42;|true",
            "UPDATE orders SET status = 'archived' WHERE 1 = 1 AND id = 42;|false",
            "UPDATE payments SET processed = true WHERE NOT FALSE;|true",
            "DELETE FROM customers WHERE NULL IS NULL;|true",
            "DELETE FROM customers WHERE NULL IS NOT NULL;|false",
            "DELETE FROM customers WHERE id = 1;|false",
            "DELETE FROM customers WHERE archived_at IS NULL;|false",
            "DELETE FROM customers;|false",
            "UPDATE orders SET note = (SELECT note FROM other WHERE 1 = 1) WHERE id = 1;|false",
            "SELECT 1 WHERE TRUE;|false",
            "DELETE FROM customers WHERE status = 'TRUE';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting tautological WHERE THEN detect unbounded DML")
    void tautologicalWhere(String sql, boolean expected) {
        List<ScriptLint> findings = tautologicalWhere.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("always-true WHERE");
        }
        assertThat(tautologicalWhere.getId()).isEqualTo(DmlTautologicalWhereLinter.ID);
        assertThat(tautologicalWhere.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN tautological WHERE variants WHEN linting THEN evaluate boolean expressions")
    void tautologicalWhere_booleanExpressions() {
        assertThat(tautologicalWhere.lint("DELETE FROM customers WHERE (TRUE);")).hasSize(1);
        assertThat(tautologicalWhere.lint("DELETE FROM customers WHERE 2 > 1;")).hasSize(1);
        assertThat(tautologicalWhere.lint("DELETE FROM customers WHERE 1 < 1;")).isEmpty();
        assertThat(tautologicalWhere.lint("DELETE FROM customers WHERE 1 <> 1;")).isEmpty();
        assertThat(tautologicalWhere.lint(
                "DELETE FROM customers WHERE TRUE ORDER BY id LIMIT 10;")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE customer_order_fulfillment_adjustment_history_with_extra_suffix_v2 (id bigint);|true",
            "ALTER TABLE orders ADD COLUMN international_shipping_delivery_confirmation_code_with_extra_suffix text;|true",
            "CREATE INDEX idx_order_items_fulfillment_adjustment_history_with_extra_suffix_v2 ON order_items (order_id);|true",
            "DROP TABLE customer_order_fulfillment_adjustment_history_with_extra_suffix_v2;|true",
            "CREATE TABLE \"customer_order_fulfillment_adjustment_history_with_extra_suffix_v2\" (id bigint);|true",
            "CREATE TABLE customer_order_fulfillment_adjustment_history_with_extra_suffix (id bigint);|false",
            "SELECT customer_order_fulfillment_adjustment_history_with_extra_suffix_v2 FROM t;|false",
            "COMMENT ON TABLE t IS 'customer_order_fulfillment_adjustment_history_with_extra_suffix_v2';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting identifier lengths THEN flag names over 63 bytes")
    void identifierTooLong(String sql, boolean expected) {
        List<ScriptLint> findings = identifierTooLong.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings).isNotEmpty();
            assertThat(findings.get(0).message())
                    .contains("maximum supported length is 63 bytes");
        }
        assertThat(identifierTooLong.getId()).isEqualTo(IdentifierTooLongLinter.ID);
        assertThat(identifierTooLong.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @Test
    @DisplayName("GIVEN configured maxLength WHEN linting identifiers THEN use configured byte limit")
    void identifierTooLong_configured() {
        IdentifierTooLongLinter configured = new IdentifierTooLongLinter();
        configured.configure(Map.of(IdentifierTooLongLinter.CONFIG_MAX_LENGTH, "10"));

        assertThat(configured.lint("CREATE TABLE orders (id int);")).isEmpty();
        assertThat(configured.lint("CREATE TABLE order_items (id int);")).hasSize(1);
        assertThat(configured.lint("CREATE TABLE \"a b c d e f\" (id int);")).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN multibyte identifier WHEN linting lengths THEN count UTF-8 bytes")
    void identifierTooLong_utf8Bytes() {
        String identifier = "\u00e4".repeat(32);
        assertThat(identifier.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(64);

        List<ScriptLint> findings = identifierTooLong.lint(
                "CREATE TABLE \"" + identifier + "\" (id int);");

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("64 bytes");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE orders (id bigint);|true",
            "ALTER TABLE orders ADD COLUMN status text;|true",
            "DROP TABLE orders;|true",
            "CREATE INDEX idx_orders_customer ON orders (customer_id);|true",
            "CREATE UNIQUE INDEX CONCURRENTLY idx_orders_number ON orders (order_number);|true",
            "CREATE INDEX idx_orders_customer ON app.orders USING btree (customer_id);|false",
            "CREATE VIEW active_orders AS SELECT * FROM orders WHERE active;|true",
            "CREATE MATERIALIZED VIEW mv_orders AS SELECT * FROM orders;|true",
            "CREATE SEQUENCE order_numbers START 1;|true",
            "ALTER SEQUENCE order_numbers RESTART;|true",
            "DROP SEQUENCE order_numbers;|true",
            "CREATE TABLE app.orders (id bigint);|false",
            "CREATE TABLE \"app\".\"orders\" (id bigint);|false",
            "ALTER TABLE [dbo].[orders] ADD status varchar(20);|false",
            "CREATE INDEX [ix_orders] ON [dbo].[orders] (id);|false",
            "CREATE TEMP TABLE scratch (id bigint);|false",
            "CREATE TEMPORARY TABLE scratch (id bigint);|false",
            "DROP TEMPORARY TABLE scratch;|false",
            "DROP GLOBAL TEMPORARY TABLE scratch;|false",
            "CREATE TABLE #orders (id bigint);|false",
            "CREATE TABLE ##orders (id bigint);|false",
            "SELECT * FROM orders;|false",
            "CREATE OR REPLACE VIEW app.active_orders AS SELECT * FROM app.orders;|false",
    })
    @DisplayName("GIVEN DDL SQL WHEN linting schema qualification THEN require explicit schemas for persistent objects")
    void missingSchemaQualification(String sql, boolean expected) {
        List<ScriptLint> findings = missingSchemaQualification.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("Unqualified");
        }
        assertThat(missingSchemaQualification.getId()).isEqualTo(MissingSchemaQualificationLinter.ID);
        assertThat(missingSchemaQualification.getSeverity()).isEqualTo(LintSeverity.low);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE archived_orders AS SELECT * FROM orders WHERE archived;|true",
            "CREATE TEMP TABLE order_totals AS SELECT customer_id, sum(total) FROM orders GROUP BY customer_id;|true",
            "CREATE TABLE IF NOT EXISTS order_copy AS (SELECT * FROM orders) WITH NO DATA;|true",
            "CREATE TABLE app.archived_orders AS SELECT * FROM app.orders;|true",
            "CREATE TABLE orders (id bigint, status text);|false",
            "CREATE TABLE orders (LIKE other INCLUDING ALL);|false",
            "CREATE TABLE orders (id int) PARTITION BY RANGE (id);|false",
            "CREATE VIEW orders_view AS SELECT * FROM orders;|false",
            "SELECT 'CREATE TABLE archived_orders AS SELECT * FROM orders';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting CREATE TABLE AS THEN flag implicit table definitions")
    void createTableAs(String sql, boolean expected) {
        List<ScriptLint> findings = createTableAs.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("CREATE TABLE ... AS");
        }
        assertThat(createTableAs.getId()).isEqualTo(CreateTableAsLinter.ID);
        assertThat(createTableAs.getSeverity()).isEqualTo(LintSeverity.medium);
    }

}
