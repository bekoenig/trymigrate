package io.github.bekoenig.trymigrate.database.db2.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LintersTest {
    private final LongVarcharLinter longVarchar = new LongVarcharLinter();
    private final SetIntegrityLinter setIntegrity = new SetIntegrityLinter();

    @Test
    @DisplayName("GIVEN REORG as first executable statement WHEN linting THEN accept")
    void reorg_firstStatementAccepted() {
        ReorgPlacementLinter linter = new ReorgPlacementLinter();

        assertThat(linter.lint(List.of("REORG TABLE EXAMPLE_ENTITY1;"))).isEmpty();
        assertThat(linter.lint(List.of("/* comment */ -- another\nREORG TABLE EXAMPLE_ENTITY1;"))).isEmpty();
    }

    @Test
    @DisplayName("GIVEN statements before REORG WHEN linting THEN report placement violation")
    void reorg_afterOtherStatement() {
        ReorgPlacementLinter linter = new ReorgPlacementLinter();

        assertThat(linter.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "REORG TABLE EXAMPLE_ENTITY1;"))).hasSize(1);
        assertThat(linter.lint(List.of(
                "ALTER TABLE EXAMPLE_ENTITY1 ALTER COLUMN A SET NOT NULL;",
                "CALL SYSPROC.ADMIN_CMD('REORG TABLE EXAMPLE_ENTITY1');"))).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN admin command calling REORG first WHEN linting THEN accept and detect by default")
    void reorg_adminCommandAcceptedByDefault() {
        ReorgPlacementLinter linter = new ReorgPlacementLinter();

        assertThat(linter.lint(List.of("CALL SYSPROC.ADMIN_CMD('REORG TABLE EXAMPLE_ENTITY1');")))
                .isEmpty();
        assertThat(linter.lint(List.of("call sysproc.admin_cmd ( 'reorg table t' );")))
                .isEmpty();
        assertThat(linter.getId()).isEqualTo(ReorgPlacementLinter.ID);
        assertThat(linter.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN admin command detection disabled WHEN linting THEN ignore admin command")
    void reorg_adminCommandCanBeDisabled() {
        ReorgPlacementLinter linter = new ReorgPlacementLinter();
        linter.configure(Map.of(ReorgPlacementLinter.CONFIG_DETECT_ADMIN_CMD, false));

        assertThat(linter.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "CALL SYSPROC.ADMIN_CMD('REORG TABLE EXAMPLE_ENTITY1');"))).isEmpty();
        assertThat(linter.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "REORG TABLE EXAMPLE_ENTITY1;"))).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN RUNSTATS as first executable statement WHEN linting THEN accept")
    void runstats_firstStatementAccepted() {
        RunstatsPlacementLinter linter = new RunstatsPlacementLinter();

        assertThat(linter.lint(List.of("RUNSTATS ON TABLE EXAMPLE_ENTITY1;"))).isEmpty();
        assertThat(linter.lint(List.of("/* comment */ -- another\nRUNSTATS ON TABLE EXAMPLE_ENTITY1;"))).isEmpty();
        assertThat(linter.lint(List.of("CALL SYSPROC.ADMIN_CMD('RUNSTATS ON TABLE EXAMPLE_ENTITY1');")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN statements before RUNSTATS WHEN linting THEN report placement violation")
    void runstats_afterOtherStatement() {
        RunstatsPlacementLinter linter = new RunstatsPlacementLinter();

        assertThat(linter.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "RUNSTATS ON TABLE EXAMPLE_ENTITY1;"))).hasSize(1);
        assertThat(linter.lint(List.of(
                "ALTER TABLE EXAMPLE_ENTITY1 ALTER COLUMN A SET NOT NULL;",
                "CALL SYSPROC.ADMIN_CMD('RUNSTATS ON TABLE EXAMPLE_ENTITY1');"))).hasSize(1);
        assertThat(linter.getId()).isEqualTo(RunstatsPlacementLinter.ID);
        assertThat(linter.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN RUNSTATS admin command detection disabled WHEN linting THEN ignore admin command")
    void runstats_adminCommandCanBeDisabled() {
        RunstatsPlacementLinter linter = new RunstatsPlacementLinter();
        linter.configure(Map.of(RunstatsPlacementLinter.CONFIG_DETECT_ADMIN_CMD, false));

        assertThat(linter.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "CALL SYSPROC.ADMIN_CMD('RUNSTATS ON TABLE EXAMPLE_ENTITY1');"))).isEmpty();
        assertThat(linter.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "RUNSTATS ON TABLE EXAMPLE_ENTITY1;"))).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE t (c LONG VARCHAR);|true",
            "ALTER TABLE t ADD COLUMN c LONG VARGRAPHIC(100);|true",
            "CREATE TABLE t (c VARCHAR(100), d VARGRAPHIC(10));|false",
            "SELECT 'LONG VARCHAR';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting LONG types THEN detect deprecated LONG VARCHAR/VARGRAPHIC")
    void longVarchar(String sql, boolean expected) {
        List<ScriptLint> findings = longVarchar.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(longVarchar.getId()).isEqualTo(LongVarcharLinter.ID);
        assertThat(longVarchar.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET INTEGRITY FOR t ALL IMMEDIATE UNCHECKED;|true",
            "ALTER TABLE t ALTER CHECK ck NOT ENFORCED;|true",
            "ALTER TABLE t ALTER FOREIGN KEY fk NOT ENFORCED;|true",
            "ALTER TABLE t ALTER CHECK ck ENFORCED;|false",
            "SELECT 'SET INTEGRITY FOR t';|false",
            "SELECT 'NOT ENFORCED';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting SET INTEGRITY/deactivation THEN detect integrity changes")
    void setIntegrity(String sql, boolean expected) {
        List<ScriptLint> findings = setIntegrity.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(setIntegrity.getId()).isEqualTo(SetIntegrityLinter.ID);
        assertThat(setIntegrity.getSeverity()).isEqualTo(LintSeverity.high);
    }
}
