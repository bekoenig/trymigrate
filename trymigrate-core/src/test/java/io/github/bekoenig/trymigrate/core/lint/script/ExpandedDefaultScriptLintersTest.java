package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExpandedDefaultScriptLintersTest {

    private final DropCascadeLinter dropCascade = new DropCascadeLinter();
    private final AlterTableRenameLinter alterTableRename = new AlterTableRenameLinter();
    private final AddColumnNotNullWithoutDefaultLinter addColumnNotNull = new AddColumnNotNullWithoutDefaultLinter();
    private final TransactionControlLinter transactionControl = new TransactionControlLinter();
    private final GrantAllOrPublicLinter grantAllOrPublic = new GrantAllOrPublicLinter();
    private final SecurityDefinerWithoutSearchPathLinter securityDefiner =
            new SecurityDefinerWithoutSearchPathLinter();
    private final DynamicSqlLinter dynamicSql = new DynamicSqlLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP TABLE legacy CASCADE;|true",
            "DROP SCHEMA legacy CASCADE;|true",
            "ALTER TABLE customer DROP COLUMN phone CASCADE;|true",
            "DROP TABLE legacy;|false",
            "ALTER TABLE customer DROP COLUMN phone;|false",
            "CREATE TABLE t (id int REFERENCES other(id) ON DELETE CASCADE);|false",
            "SELECT 'DROP TABLE legacy CASCADE';|false",
            "-- DROP TABLE legacy CASCADE\\nSELECT 1;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting DROP ... CASCADE THEN detect only destructive cascades")
    void dropCascade(String sql, boolean expected) {
        List<ScriptLint> findings = dropCascade.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(dropCascade.getId()).isEqualTo(DropCascadeLinter.ID);
        assertThat(dropCascade.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE customer RENAME TO customer_old;|true",
            "ALTER TABLE customer RENAME COLUMN a TO b;|true",
            "ALTER TABLE \"My Table\" RENAME TO other;|true",
            "ALTER TABLE app.customer RENAME TO other;|true",
            "ALTER TABLE IF EXISTS customer RENAME TO other;|true",
            "ALTER INDEX idx_customer RENAME TO idx_new;|false",
            "ALTER TABLE customer ADD COLUMN rename text;|false",
            "SELECT 'ALTER TABLE customer RENAME TO other';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting ALTER TABLE ... RENAME THEN detect table renames only")
    void alterTableRename(String sql, boolean expected) {
        List<ScriptLint> findings = alterTableRename.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(alterTableRename.getId()).isEqualTo(AlterTableRenameLinter.ID);
        assertThat(alterTableRename.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @Test
    @DisplayName("GIVEN ADD COLUMN NOT NULL without default WHEN linting script THEN report finding")
    void addColumnNotNullWithoutDefault() {
        List<ScriptLint> findings = addColumnNotNull.lint(List.of(
                "ALTER TABLE customer ADD COLUMN phone varchar(20) NOT NULL;",
                "ALTER TABLE customer ADD email varchar(320) NOT NULL DEFAULT '';",
                "ALTER TABLE customer ADD COLUMN nickname varchar(20);",
                "ALTER TABLE customer ADD CONSTRAINT ck CHECK (phone IS NOT NULL);"));

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("phone").contains("NOT NULL");
        assertThat(addColumnNotNull.getId()).isEqualTo(AddColumnNotNullWithoutDefaultLinter.ID);
        assertThat(addColumnNotNull.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN multiple add actions in one ALTER TABLE WHEN linting THEN report each unsafe column")
    void addColumnNotNullWithoutDefault_multipleActions() {
        List<ScriptLint> findings = addColumnNotNull.lint(List.of(
                "ALTER TABLE customer ADD COLUMN a int NOT NULL, ADD COLUMN b int NOT NULL DEFAULT 0, "
                        + "ADD COLUMN c int GENERATED ALWAYS AS (a + b) STORED NOT NULL;"));

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("a");
    }

    @Test
    @DisplayName("GIVEN table created earlier in script WHEN adding NOT NULL column THEN exempt")
    void addColumnNotNullWithoutDefault_newlyCreatedTableExempt() {
        assertThat(addColumnNotNull.lint(List.of(
                "CREATE TABLE new_table (id int NOT NULL);",
                "ALTER TABLE new_table ADD COLUMN extra int NOT NULL;")))
                .isEmpty();
        assertThat(addColumnNotNull.lint(List.of(
                "CREATE TABLE app.new_table (id int NOT NULL);",
                "ALTER TABLE new_table ADD COLUMN extra int NOT NULL;")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN table created after ALTER TABLE WHEN linting THEN still report")
    void addColumnNotNullWithoutDefault_createAfterAlter() {
        List<ScriptLint> findings = addColumnNotNull.lint(List.of(
                "ALTER TABLE existing ADD COLUMN extra int NOT NULL;",
                "CREATE TABLE existing (id int);"));

        assertThat(findings).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "BEGIN;|true",
            "START TRANSACTION;|true",
            "COMMIT;|true",
            "END;|true",
            "ROLLBACK;|true",
            "ABORT;|true",
            "SAVEPOINT sp1;|true",
            "RELEASE SAVEPOINT sp1;|true",
            "SET TRANSACTION READ WRITE;|true",
            "SELECT 'COMMIT';|false",
            "CREATE FUNCTION f() RETURNS trigger AS $$ BEGIN RETURN NEW; END; $$ LANGUAGE plpgsql;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting transaction control THEN detect transaction statements")
    void transactionControl(String sql, boolean expected) {
        List<ScriptLint> findings = transactionControl.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(transactionControl.getId()).isEqualTo(TransactionControlLinter.ID);
        assertThat(transactionControl.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "GRANT ALL ON TABLE orders TO app;|true",
            "GRANT ALL PRIVILEGES ON orders TO PUBLIC;|true",
            "GRANT SELECT ON orders TO PUBLIC;|true",
            "GRANT SELECT ON orders TO app;|false",
            "REVOKE ALL ON orders FROM PUBLIC;|false",
            "SELECT 'GRANT ALL ON orders TO PUBLIC';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting grants THEN detect GRANT ALL and grants to PUBLIC")
    void grantAllOrPublic(String sql, boolean expected) {
        List<ScriptLint> findings = grantAllOrPublic.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(grantAllOrPublic.getId()).isEqualTo(GrantAllOrPublicLinter.ID);
        assertThat(grantAllOrPublic.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql SECURITY DEFINER AS 'SELECT 1';|true",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql SECURITY DEFINER SET search_path = public AS $$ SELECT 1 $$;|false",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql SECURITY DEFINER SET search_path TO pg_catalog, public AS $$ SELECT 1 $$;|false",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql SET search_path = public AS $$ SELECT 1 $$;|false",
            "CREATE TABLE t (security int, definer int);|false",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql AS $$ SELECT 'SECURITY DEFINER' $$;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting SECURITY DEFINER THEN require a fixed search_path")
    void securityDefiner(String sql, boolean expected) {
        List<ScriptLint> findings = securityDefiner.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(securityDefiner.getId()).isEqualTo(SecurityDefinerWithoutSearchPathLinter.ID);
        assertThat(securityDefiner.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DO $$ BEGIN PERFORM 1; END $$;|true",
            "EXECUTE IMMEDIATE 'DROP TABLE t';|true",
            "EXECUTE stmt;|true",
            "PREPARE p AS SELECT 1;|true",
            "SELECT 'DO $$ BEGIN PERFORM 1; END $$';|false",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql AS $$ SELECT 1 $$;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting dynamic SQL THEN detect DO blocks and dynamic execution")
    void dynamicSql(String sql, boolean expected) {
        List<ScriptLint> findings = dynamicSql.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(dynamicSql.getId()).isEqualTo(DynamicSqlLinter.ID);
        assertThat(dynamicSql.getSeverity()).isEqualTo(LintSeverity.medium);
    }

}
