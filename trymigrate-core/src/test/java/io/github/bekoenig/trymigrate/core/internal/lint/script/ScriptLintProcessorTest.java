package io.github.bekoenig.trymigrate.core.internal.lint.script;

import io.github.bekoenig.trymigrate.core.internal.lint.LintPattern;
import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult;
import io.github.bekoenig.trymigrate.core.internal.lint.suppress.SuppressAll;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScriptLintProcessorTest {

    @Test
    @DisplayName("GIVEN statement and script linters WHEN linting a migration THEN call statement linter per statement and script linter only aggregate")
    void lint_statementAndScriptLinter() {
        // GIVEN
        TrackingStatementLinter statementLinter = new TrackingStatementLinter();
        TrackingScriptLinter scriptLinter = new TrackingScriptLinter();
        ScriptLintProcessor processor = new ScriptLintProcessor(
                List.of(statementLinter, scriptLinter), LintPatterns.EMPTY);
        MigrationVersion version = MigrationVersion.fromVersion("1.0");

        // WHEN
        processor.lint(version, List.of("CREATE TABLE a (id INT);", "DROP TABLE a;"));

        // THEN
        assertThat(statementLinter.statements).containsExactly("CREATE TABLE a (id INT);", "DROP TABLE a;");
        assertThat(scriptLinter.aggregateCalls).isEqualTo(1);
        assertThat(scriptLinter.singleCalls).isZero();
        assertThat(scriptLinter.statements).containsExactly("CREATE TABLE a (id INT);", "DROP TABLE a;");
        assertThat(processor.lintsByOrigin(MigrationVersion.EMPTY, version))
                .containsEntry(version, List.of(
                        new io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult(
                                TrackingStatementLinter.ID, LintSeverity.high, "statement",
                                "CREATE TABLE a (id INT);"),
                        new io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult(
                                TrackingStatementLinter.ID, LintSeverity.high, "statement", "DROP TABLE a;"),
                        new io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult(
                                TrackingScriptLinter.ID, LintSeverity.medium, "script", null)));
    }

    @Test
    @DisplayName("GIVEN excluded script linter pattern WHEN linting THEN skip matching linter")
    void lint_excluded() {
        // GIVEN
        TrackingScriptLinter scriptLinter = new TrackingScriptLinter();
        ScriptLintProcessor processor = new ScriptLintProcessor(
                List.of(new TrackingStatementLinter(), scriptLinter),
                new LintPatterns(List.of(new LintPattern(TrackingScriptLinter.ID, ".*"))));
        MigrationVersion version = MigrationVersion.fromVersion("1.0");

        // WHEN
        processor.lint(version, List.of("DROP TABLE a;"));

        // THEN
        assertThat(scriptLinter.aggregateCalls).isZero();
        Map<MigrationVersion, List<ScriptLintResult>> result =
                processor.lintsByOrigin(MigrationVersion.EMPTY, version);
        assertThat(result.get(version))
                .extracting(ScriptLintResult::linterId)
                .containsExactly(TrackingStatementLinter.ID);
    }

    @Test
    @DisplayName("GIVEN excluded crashed script linter WHEN linting THEN do not invoke it")
    void lint_excluded_crashingLinterNotInvoked() {
        // GIVEN
        TrymigrateScriptLinter crashing = new TrymigrateScriptLinter() {
            @Override
            public String getId() {
                return "test.Crashing";
            }

            @Override
            public LintSeverity getSeverity() {
                return LintSeverity.high;
            }

            @Override
            public List<ScriptLint> lint(List<String> statements) {
                throw new IllegalStateException("linter crashed");
            }
        };
        ScriptLintProcessor processor = new ScriptLintProcessor(
                List.of(crashing),
                new LintPatterns(List.of(new LintPattern("test.Crashing", ".*"))));

        // WHEN / THEN
        assertThatCode(() -> processor.lint(MigrationVersion.fromVersion("1.0"), List.of("DROP TABLE a;")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN suppressed script linter for test method WHEN linting THEN skip matching linter")
    void lint_suppressed() {
        // GIVEN
        TrackingScriptLinter scriptLinter = new TrackingScriptLinter();
        ScriptLintProcessor processor = new ScriptLintProcessor(
                List.of(new TrackingStatementLinter(), scriptLinter), LintPatterns.EMPTY);
        MigrationVersion version = MigrationVersion.fromVersion("1.0");
        LintPatterns suppressedPatterns = new LintPatterns(List.of(
                new LintPattern(TrackingScriptLinter.ID, ".*")));

        // WHEN
        processor.lint(version, List.of("DROP TABLE a;"), suppressedPatterns);

        // THEN
        assertThat(scriptLinter.aggregateCalls).isZero();
        assertThat(processor.lintsByOrigin(MigrationVersion.EMPTY, version).get(version))
                .extracting(ScriptLintResult::linterId)
                .containsExactly(TrackingStatementLinter.ID);
    }

    @Test
    @DisplayName("GIVEN existing suppression file entry WHEN linting THEN skip matching script linter for that version")
    void lint_suppressedBySuppressionFile() {
        // GIVEN
        TrackingScriptLinter scriptLinter = new TrackingScriptLinter(
                "io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter");
        ScriptLintProcessor processor = new ScriptLintProcessor(
                List.of(new ScriptLintersBuilder.ConfiguredScriptLinter(scriptLinter, LintSeverity.high)),
                List.of(scriptLinter.getId()),
                LintPatterns.EMPTY,
                SuppressAll.of("suppress-all/valid.yml"));
        MigrationVersion v10 = MigrationVersion.fromVersion("1.0");
        MigrationVersion v11 = MigrationVersion.fromVersion("1.1");

        // WHEN
        processor.lint(v10, List.of("DROP TABLE a;"));

        // THEN
        assertThat(scriptLinter.aggregateCalls).isZero();
        assertThat(processor.lintsByOrigin(MigrationVersion.EMPTY, v10)).isEmpty();

        // WHEN
        processor.lint(v11, List.of("DROP TABLE b;"));

        // THEN
        assertThat(scriptLinter.aggregateCalls).isEqualTo(1);
        assertThat(processor.lintsByOrigin(v10, v11).get(v11))
                .extracting(ScriptLintResult::linterId)
                .containsExactly(scriptLinter.getId());
    }

    @Test
    @DisplayName("GIVEN missing suppression file WHEN linting THEN still invoke linter to generate file content")
    void lint_missingSuppressionFileStillInvokesLinter() {
        // GIVEN
        TrackingScriptLinter scriptLinter = new TrackingScriptLinter(
                "io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter");
        ScriptLintProcessor processor = new ScriptLintProcessor(
                List.of(new ScriptLintersBuilder.ConfiguredScriptLinter(scriptLinter, LintSeverity.high)),
                List.of(scriptLinter.getId()),
                LintPatterns.EMPTY,
                SuppressAll.of("suppress-all/does-not-exist.yml"));

        // WHEN
        processor.lint(MigrationVersion.fromVersion("1.0"), List.of("DROP TABLE a;"));

        // THEN
        assertThat(scriptLinter.aggregateCalls).isEqualTo(1);
    }

    @Test
    @DisplayName("GIVEN lints in multiple versions WHEN asking by origin range THEN return only newer versions up to target")
    void lintsByOrigin_range() {
        // GIVEN
        ScriptLintProcessor processor = new ScriptLintProcessor(
                List.of(new TrackingStatementLinter()), LintPatterns.EMPTY);
        MigrationVersion v10 = MigrationVersion.fromVersion("1.0");
        MigrationVersion v11 = MigrationVersion.fromVersion("1.1");
        MigrationVersion v12 = MigrationVersion.fromVersion("1.2");
        processor.lint(v10, List.of("CREATE TABLE a (id INT);"));
        processor.lint(v11, List.of("DROP TABLE a;"));
        processor.lint(v12, List.of("DROP TABLE b;"));

        // WHEN
        Map<MigrationVersion, List<io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult>> result =
                processor.lintsByOrigin(v10, v12);

        // THEN
        assertThat(result).containsOnlyKeys(v11, v12);
    }

    @Test
    @DisplayName("GIVEN linter returning null findings WHEN linting THEN fail with linter id")
    void lint_nullFindings() {
        // GIVEN
        TrymigrateStatementLinter linter = new TrymigrateStatementLinter() {
            @Override
            public String getId() {
                return "test.Null";
            }

            @Override
            public LintSeverity getSeverity() {
                return LintSeverity.high;
            }

            @Override
            public List<ScriptLint> lint(String sql) {
                return null;
            }
        };
        ScriptLintProcessor processor = new ScriptLintProcessor(List.of(linter), LintPatterns.EMPTY);

        // WHEN / THEN
        assertThatThrownBy(() -> processor.lint(MigrationVersion.fromVersion("1.0"), List.of("SELECT 1;")))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("test.Null");
    }

    private static final class TrackingStatementLinter implements TrymigrateStatementLinter {

        private static final String ID = "test.Statement";
        private final List<String> statements = new ArrayList<>();

        @Override
        public String getId() {
            return ID;
        }

        @Override
        public LintSeverity getSeverity() {
            return LintSeverity.high;
        }

        @Override
        public List<ScriptLint> lint(String sql) {
            statements.add(sql);
            return List.of(new ScriptLint("statement"));
        }
    }

    private static final class TrackingScriptLinter implements TrymigrateScriptLinter {

        private static final String ID = "test.Script";
        private final String id;
        private int aggregateCalls;
        private int singleCalls;
        private List<String> statements = List.of();

        private TrackingScriptLinter() {
            this(ID);
        }

        private TrackingScriptLinter(String id) {
            this.id = id;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public LintSeverity getSeverity() {
            return LintSeverity.medium;
        }

        @Override
        public List<ScriptLint> lint(List<String> statements) {
            aggregateCalls++;
            this.statements = List.copyOf(statements);
            return List.of(new ScriptLint("script"));
        }

        @Override
        public List<ScriptLint> lint(String sql) {
            singleCalls++;
            return TrymigrateScriptLinter.super.lint(sql);
        }
    }

}
