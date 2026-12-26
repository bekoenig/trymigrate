package io.github.bekoenig.trymigrate.database.db2.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EdgeCaseScriptLintersTest {

    private final ReorgPlacementLinter reorg = new ReorgPlacementLinter();
    private final RunstatsPlacementLinter runstats = new RunstatsPlacementLinter();
    private final LongVarcharLinter longVarchar = new LongVarcharLinter();
    private final SetIntegrityLinter setIntegrity = new SetIntegrityLinter();

    @Test
    @DisplayName("GIVEN comment-only or empty statements before admin command WHEN linting placement THEN accept")
    void placementIgnoresCommentsAndEmptyStatements() {
        assertThat(reorg.lint(List.of(
                "/* REORG TABLE fake */",
                "-- REORG TABLE fake\n",
                "; /* comment */ ; -- tail",
                "CALL /* c */ SYSPROC.ADMIN_CMD(\n"
                        + "  /* arg */ 'REORG TABLE EXAMPLE_ENTITY1');")))
                .isEmpty();
        assertThat(runstats.lint(List.of(
                "/* RUNSTATS ON TABLE fake */",
                "# comment",
                "; -- tail",
                "CALL SYSPROC.ADMIN_CMD('RUNSTATS ON TABLE EXAMPLE_ENTITY1');")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN comments and escaped quotes in admin commands WHEN linting placement THEN classify correctly")
    void placementClassifiesAdminCommands() {
        assertThat(reorg.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "CALL SYSPROC.ADMIN_CMD('REORG TABLE MY ''QUOTED'' TABLE');")))
                .hasSize(1);
        assertThat(reorg.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "SELECT 'CALL SYSPROC.ADMIN_CMD(''REORG TABLE EXAMPLE_ENTITY1'')';")))
                .isEmpty();
        assertThat(runstats.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "CALL SYSPROC.ADMIN_CMD('RUNSTATS ON TABLE EXAMPLE_ENTITY1');")))
                .hasSize(1);
        assertThat(runstats.lint(List.of(
                "SET CURRENT SCHEMA EXAMPLE_SCHEMA;",
                "CALL SYSPROC.ADMIN_CMD('REORG TABLE EXAMPLE_ENTITY1');")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN comments and line breaks between keywords WHEN linting DB2 rules THEN detect them")
    void commentsAndMultilineBetweenKeywords() {
        assertThat(longVarchar.lint(
                "CREATE TABLE documents (id BIGINT, body LONG /* c */ VARCHAR);"))
                .hasSize(1);
        assertThat(longVarchar.lint(
                "ALTER TABLE documents\n"
                        + "  ADD COLUMN summary\n"
                        + "  LONG\n"
                        + "  /* c */ VARGRAPHIC(1000);"))
                .hasSize(1);
        assertThat(longVarchar.lint(
                "SELECT 'LONG VARCHAR', /* LONG VARCHAR */ 'LONG VARGRAPHIC';"))
                .isEmpty();

        List<ScriptLint> integrity = setIntegrity.lint(
                "SET /* c */ INTEGRITY FOR orders ALL IMMEDIATE UNCHECKED;");
        assertThat(integrity).hasSize(1);
        assertThat(setIntegrity.lint(
                "ALTER TABLE orders\n"
                        + "  ALTER CHECK ck_total\n"
                        + "  /* c */ NOT /* c */ ENFORCED;"))
                .hasSize(1);
        assertThat(setIntegrity.lint(
                "SELECT 'SET INTEGRITY', 'NOT ENFORCED';")).isEmpty();
    }

}
