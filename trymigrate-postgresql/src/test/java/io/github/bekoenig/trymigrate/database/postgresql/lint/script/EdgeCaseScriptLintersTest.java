package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EdgeCaseScriptLintersTest {

    private final BanCharFieldLinter banCharField = new BanCharFieldLinter();
    private final ConstraintWithoutUsingIndexLinter constraintWithoutUsingIndex =
            new ConstraintWithoutUsingIndexLinter();
    private final CreateIndexWithoutConcurrentlyLinter createIndex =
            new CreateIndexWithoutConcurrentlyLinter();
    private final DetachPartitionWithoutConcurrentlyLinter detachPartition =
            new DetachPartitionWithoutConcurrentlyLinter();
    private final DropIndexWithoutConcurrentlyLinter dropIndex =
            new DropIndexWithoutConcurrentlyLinter();
    private final ReindexWithoutConcurrentlyLinter reindex = new ReindexWithoutConcurrentlyLinter();
    private final VolatileDefaultLinter volatileDefault = new VolatileDefaultLinter();

    @Test
    @DisplayName("GIVEN comments and multiline index statements WHEN linting THEN detect real CONCURRENTLY usage only")
    void indexStatementsWithCommentsAndMultiline() {
        List<ScriptLint> create = createIndex.lint(
                "-- migration\nCREATE /* c */ UNIQUE /* c */ INDEX\n"
                        + "  idx_orders_status\n  ON orders (status);");

        assertThat(create).hasSize(1);
        assertThat(createIndex.lint(
                "CREATE INDEX /* CONCURRENTLY */ idx_orders_status ON orders (status);"))
                .hasSize(1);
        assertThat(createIndex.lint(
                "CREATE INDEX idx_orders_status ON orders ((lower('CONCURRENTLY')));"))
                .hasSize(1);
        assertThat(createIndex.lint(
                "CREATE INDEX CONCURRENTLY /* c */ idx_orders_status ON orders (status);"))
                .isEmpty();

        assertThat(dropIndex.lint(
                "DROP /* c */ INDEX /* c */ IF /* c */ EXISTS \"app\".\"idx_orders_status\";"))
                .hasSize(1);
        assertThat(dropIndex.lint(
                "DROP INDEX idx_orders_status; -- CONCURRENTLY")).hasSize(1);
        assertThat(dropIndex.lint(
                "DROP INDEX CONCURRENTLY /* c */ idx_orders_status;")).isEmpty();

        assertThat(reindex.lint("REINDEX /* c */ TABLE orders;")).hasSize(1);
        assertThat(reindex.lint(
                "REINDEX INDEX /* CONCURRENTLY in comment */ idx_orders_status;")).hasSize(1);
        assertThat(reindex.lint(
                "REINDEX /* c */ INDEX CONCURRENTLY idx_orders_status;")).isEmpty();
    }

    @Test
    @DisplayName("GIVEN commented and multiline ALTER TABLE WHEN detaching partitions THEN split actions correctly")
    void detachPartitionWithCommentsAndCommas() {
        String sql = "ALTER TABLE \"app\".\"orders\"\n"
                + "  DETACH /* c */ PARTITION /* c */ \"orders_2024\", -- note, with comma\n"
                + "  DETACH PARTITION orders_2025 CONCURRENTLY;";

        assertThat(detachPartition.lint(sql)).hasSize(1);
        assertThat(detachPartition.lint(
                "ALTER TABLE orders DETACH PARTITION orders_2024 /* CONCURRENTLY */;"))
                .hasSize(1);
        assertThat(detachPartition.lint(
                "ALTER TABLE orders DETACH PARTITION orders_2024 FINALIZE;"))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN comments and quoted constraint names WHEN linting USING INDEX THEN parse dialects")
    void constraintWithoutUsingIndexWithComments() {
        List<ScriptLint> findings = constraintWithoutUsingIndex.lint(
                "ALTER TABLE \"app\".\"orders\"\n"
                        + "  ADD /* c */ CONSTRAINT \"pk orders\"\n"
                        + "  PRIMARY /* c */ KEY (id);");

        assertThat(findings).hasSize(1);
        assertThat(constraintWithoutUsingIndex.lint(
                "ALTER TABLE orders ADD CONSTRAINT pk PRIMARY KEY USING /* c */ INDEX idx_orders_pk;"))
                .isEmpty();
        assertThat(constraintWithoutUsingIndex.lint(
                "ALTER TABLE orders ADD /* c */ UNIQUE (order_number);")).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN multiline or commented defaults WHEN linting volatile functions THEN ignore strings and new tables")
    void volatileDefaultWithCommentsAndLiterals() {
        List<ScriptLint> findings = volatileDefault.lint(List.of(
                "ALTER TABLE customers\n"
                        + "  ADD /* c */ COLUMN token uuid\n"
                        + "  DEFAULT /* c */ gen_random_uuid();"));

        assertThat(findings).hasSize(1);
        assertThat(volatileDefault.lint(List.of(
                "ALTER TABLE customers ADD COLUMN token uuid DEFAULT (gen_random_uuid());")))
                .hasSize(1);
        assertThat(volatileDefault.lint(List.of(
                "ALTER TABLE customers ADD COLUMN label text DEFAULT 'gen_random_uuid()';")))
                .isEmpty();
        assertThat(volatileDefault.lint(List.of(
                "CREATE TABLE customers (id bigint);",
                "ALTER TABLE customers ADD COLUMN token uuid DEFAULT gen_random_uuid();")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN comments in character type definitions WHEN linting THEN distinguish CHAR from CHARACTER VARYING")
    void charTypesWithComments() {
        assertThat(banCharField.lint(
                "CREATE TABLE customers (id bigint, code CHARACTER /* c */ VARYING(2));"))
                .isEmpty();
        assertThat(banCharField.lint(
                "CREATE TABLE customers (id bigint, code /* c */ CHAR(2));")).hasSize(1);
        assertThat(banCharField.lint(
                "ALTER TABLE customers ADD COLUMN note text DEFAULT 'char(2)';"))
                .isEmpty();
    }

}
