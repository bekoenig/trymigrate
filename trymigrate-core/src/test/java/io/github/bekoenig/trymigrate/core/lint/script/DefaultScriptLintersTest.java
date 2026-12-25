package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultScriptLintersTest {

    private final DropTableOrColumnLinter dropTableOrColumn = new DropTableOrColumnLinter();
    private final DropOtherObjectLinter dropOtherObject = new DropOtherObjectLinter();
    private final TruncateLinter truncate = new TruncateLinter();
    private final DmlWithoutWhereLinter dmlWithoutWhere = new DmlWithoutWhereLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP TABLE legacy;|true",
            "drop temporary table if exists legacy;|true",
            "ALTER TABLE customer DROP COLUMN phone;|true",
            "ALTER TABLE customer DROP phone;|true",
            "ALTER TABLE customer DROP COLUMN IF EXISTS phone;|true",
            "ALTER TABLE customer DROP CONSTRAINT ck_customer;|false",
            "ALTER TABLE customer ALTER COLUMN phone DROP NOT NULL;|false",
            "ALTER TABLE customer ALTER COLUMN id DROP DEFAULT;|false",
            "ALTER TABLE customer DROP PRIMARY KEY;|false",
            "CREATE TABLE customer (phone varchar(20));|false",
            "SELECT 'DROP TABLE legacy';|false",
            "/* DROP TABLE legacy */ SELECT 1;|false",
    })
    void dropTableOrColumn(String sql, boolean expected) {
        List<ScriptLint> findings = dropTableOrColumn.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(dropTableOrColumn.getId()).isEqualTo(DropTableOrColumnLinter.ID);
        assertThat(dropTableOrColumn.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("GIVEN a line comment WHEN linting THEN ignore commented destructive statement")
    void dropTableOrColumn_lineComment() {
        assertThat(dropTableOrColumn.lint("-- DROP TABLE legacy\nSELECT 1;")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP SCHEMA legacy;|true",
            "DROP VIEW legacy_view;|true",
            "DROP MATERIALIZED VIEW legacy_view;|true",
            "DROP INDEX idx_legacy;|true",
            "DROP SEQUENCE seq_legacy;|true",
            "DROP TYPE legacy_type;|true",
            "DROP FUNCTION legacy_function();|true",
            "DROP TRIGGER trg_legacy ON customer;|true",
            "DROP POLICY order_access_policy ON orders;|true",
            "DROP DOMAIN positive_integer;|true",
            "DROP EXTENSION pgcrypto;|true",
            "DROP EVENT TRIGGER ddl_audit;|true",
            "DROP PROCEDURE archive_orders();|true",
            "DROP TABLE legacy;|false",
            "SELECT 'DROP VIEW legacy_view';|false",
    })
    void dropOtherObject(String sql, boolean expected) {
        List<ScriptLint> findings = dropOtherObject.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(dropOtherObject.getId()).isEqualTo(DropOtherObjectLinter.ID);
        assertThat(dropOtherObject.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "TRUNCATE legacy;|true",
            "TRUNCATE TABLE legacy;|true",
            "SELECT 'TRUNCATE legacy';|false",
    })
    void truncate(String sql, boolean expected) {
        List<ScriptLint> findings = truncate.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(truncate.getId()).isEqualTo(TruncateLinter.ID);
        assertThat(truncate.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "UPDATE customer SET name = 'x';|true",
            "DELETE FROM customer;|true",
            "WITH target AS (SELECT id FROM customer WHERE id > 0) UPDATE customer SET name = 'x' FROM target;|true",
            "WITH target AS (SELECT id FROM customer) DELETE FROM customer USING target;|true",
            "UPDATE customer SET name = 'x' WHERE id = 1;|false",
            "DELETE FROM customer WHERE id = 1;|false",
            "UPDATE customer SET name = (SELECT name FROM other WHERE id = 1);|true",
            "UPDATE customer SET note = 'WHERE id = 1';|true",
            "SELECT name FROM customer;|false",
            "CREATE TRIGGER trg AFTER UPDATE ON customer FOR EACH ROW EXECUTE FUNCTION f();|false",
    })
    void dmlWithoutWhere(String sql, boolean expected) {
        List<ScriptLint> findings = dmlWithoutWhere.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(dmlWithoutWhere.getId()).isEqualTo(DmlWithoutWhereLinter.ID);
        assertThat(dmlWithoutWhere.getSeverity()).isEqualTo(LintSeverity.high);
    }

}
