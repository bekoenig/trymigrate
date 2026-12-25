package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AdvancedLintersTest {
    private final DropIndexWithoutConcurrentlyLinter dropIndex = new DropIndexWithoutConcurrentlyLinter();
    private final ReindexWithoutConcurrentlyLinter reindex = new ReindexWithoutConcurrentlyLinter();
    private final SetNotNullWithoutSafePatternLinter setNotNull = new SetNotNullWithoutSafePatternLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP INDEX idx_orders_status;|true",
            "DROP INDEX IF EXISTS idx_orders_status;|true",
            "DROP INDEX CONCURRENTLY idx_orders_status;|false",
            "DROP INDEX CONCURRENTLY IF EXISTS idx_orders_status;|false",
            "DROP TABLE orders;|false",
            "REINDEX INDEX idx_orders_status;|false",
            "SELECT 'DROP INDEX idx_orders_status';|false",
            "-- DROP INDEX idx_orders_status\\nSELECT 1;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting PostgreSQL DROP INDEX THEN require CONCURRENTLY")
    void dropIndexWithoutConcurrently(String sql, boolean expected) {
        List<ScriptLint> findings = dropIndex.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(dropIndex.getId()).isEqualTo(DropIndexWithoutConcurrentlyLinter.ID);
        assertThat(dropIndex.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "REINDEX INDEX idx_orders_status;|true",
            "REINDEX TABLE orders;|true",
            "REINDEX (VERBOSE) TABLE orders;|true",
            "REINDEX DATABASE example;|true",
            "REINDEX INDEX CONCURRENTLY idx_orders_status;|false",
            "REINDEX TABLE CONCURRENTLY orders;|false",
            "SELECT 'REINDEX TABLE orders';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting PostgreSQL REINDEX THEN require CONCURRENTLY")
    void reindexWithoutConcurrently(String sql, boolean expected) {
        List<ScriptLint> findings = reindex.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(reindex.getId()).isEqualTo(ReindexWithoutConcurrentlyLinter.ID);
        assertThat(reindex.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN SET NOT NULL without safe CHECK pattern WHEN linting script THEN report finding")
    void setNotNull_direct() {
        List<ScriptLint> findings = setNotNull.lint(List.of(
                "ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;",
                "ALTER TABLE customers ALTER COLUMN last_name SET NOT NULL;"));

        assertThat(findings).hasSize(2);
        assertThat(findings.get(0).message()).contains("customers.first_name");
        assertThat(setNotNull.getId()).isEqualTo(SetNotNullWithoutSafePatternLinter.ID);
        assertThat(setNotNull.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN validated NOT NULL CHECK in same script WHEN setting NOT NULL THEN accept")
    void setNotNull_safePattern() {
        assertThat(setNotNull.lint(List.of(
                "ALTER TABLE customers ADD CONSTRAINT ck_first_name CHECK (first_name IS NOT NULL) NOT VALID;",
                "ALTER TABLE customers VALIDATE CONSTRAINT ck_first_name;",
                "ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN NOT VALID CHECK without validation WHEN setting NOT NULL THEN report")
    void setNotNull_unvalidatedCheck() {
        assertThat(setNotNull.lint(List.of(
                "ALTER TABLE customers ADD CONSTRAINT ck_first_name CHECK (first_name IS NOT NULL) NOT VALID;",
                "ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;")))
                .hasSize(1);
    }

    @Test
    @DisplayName("GIVEN validated CHECK for different column WHEN setting NOT NULL THEN report")
    void setNotNull_validatedCheckForOtherColumn() {
        assertThat(setNotNull.lint(List.of(
                "ALTER TABLE customers ADD CONSTRAINT ck_email CHECK (email IS NOT NULL) NOT VALID;",
                "ALTER TABLE customers VALIDATE CONSTRAINT ck_email;",
                "ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;")))
                .hasSize(1);
    }

    @Test
    @DisplayName("GIVEN validated CHECK with non-null expression WHEN setting NOT NULL THEN report")
    void setNotNull_validatedCheckDoesNotProveNotNull() {
        assertThat(setNotNull.lint(List.of(
                "ALTER TABLE customers ADD CONSTRAINT ck_points CHECK (loyalty_points >= 0);",
                "ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;")))
                .hasSize(1);
    }

    @Test
    @DisplayName("GIVEN CHECK added after SET NOT NULL WHEN linting script THEN report")
    void setNotNull_checkAfterSetNotNull() {
        assertThat(setNotNull.lint(List.of(
                "ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;",
                "ALTER TABLE customers ADD CONSTRAINT ck_first_name CHECK (first_name IS NOT NULL);")))
                .hasSize(1);
    }

    @Test
    @DisplayName("GIVEN table created earlier in script WHEN setting NOT NULL THEN exempt")
    void setNotNull_newTableExempt() {
        assertThat(setNotNull.lint(List.of(
                "CREATE TABLE app.new_customers (id int);",
                "ALTER TABLE new_customers ALTER COLUMN id SET NOT NULL;")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN exemptNewTables disabled WHEN setting NOT NULL on new table THEN report")
    void setNotNull_newTableExemptionCanBeDisabled() {
        SetNotNullWithoutSafePatternLinter configured = new SetNotNullWithoutSafePatternLinter();
        configured.configure(Map.of(SetNotNullWithoutSafePatternLinter.CONFIG_EXEMPT_NEW_TABLES, false));

        assertThat(configured.lint(List.of(
                "CREATE TABLE new_customers (id int);",
                "ALTER TABLE new_customers ALTER COLUMN id SET NOT NULL;")))
                .hasSize(1);
    }

    @Test
    @DisplayName("GIVEN allowed tables/columns configured WHEN setting NOT NULL THEN ignore allowlisted targets")
    void setNotNull_allowlist() {
        SetNotNullWithoutSafePatternLinter configured = new SetNotNullWithoutSafePatternLinter();
        configured.configure(Map.of(
                SetNotNullWithoutSafePatternLinter.CONFIG_ALLOWED_TABLES, List.of("public.legacy_table"),
                SetNotNullWithoutSafePatternLinter.CONFIG_ALLOWED_COLUMNS, List.of("customers.first_name")));

        assertThat(configured.lint(List.of(
                "ALTER TABLE public.legacy_table ALTER COLUMN id SET NOT NULL;",
                "ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;",
                "ALTER TABLE customers ALTER COLUMN last_name SET NOT NULL;")))
                .hasSize(1);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE with add/validate/set WHEN linting THEN process in order")
    void setNotNull_multiActionSafeNeedsSeparateValidation() {
        assertThat(setNotNull.lint(List.of(
                "ALTER TABLE customers ADD CONSTRAINT ck_first_name CHECK (first_name IS NOT NULL) NOT VALID, "
                        + "ALTER COLUMN first_name SET NOT NULL;",
                "ALTER TABLE customers VALIDATE CONSTRAINT ck_first_name;")))
                .hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE customers ADD CONSTRAINT ck CHECK (first_name IS NOT NULL);|false",
            "ALTER TABLE customers ADD CHECK (first_name IS NOT NULL);|false",
            "ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;|true",
            "SELECT 'ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting direct statements THEN detect only SET NOT NULL")
    void setNotNull_singleStatement(String sql, boolean expected) {
        assertThat(setNotNull.lint(List.of(sql))).hasSize(expected ? 1 : 0);
    }
}
