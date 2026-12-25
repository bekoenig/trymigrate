package io.github.bekoenig.trymigrate.core;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateExcludeLint;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressAll;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerifyLints;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateRegisterPlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateFlywayCustomizer;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLintersConfigurer;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.platform.testkit.engine.EngineTestKit;
import schemacrawler.tools.lint.LintSeverity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;
import static org.junit.platform.testkit.engine.EventConditions.event;
import static org.junit.platform.testkit.engine.EventConditions.finishedWithFailure;
import static org.junit.platform.testkit.engine.TestExecutionResultConditions.instanceOf;
import static org.junit.platform.testkit.engine.TestExecutionResultConditions.message;

class TrymigrateScriptLintTest {

    private static final String PROPERTY_BASEDIR = "trymigrate.suppress-all.basedir";

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        System.setProperty(PROPERTY_BASEDIR, tempDir.toString());
    }

    @AfterEach
    void tearDown() {
        System.clearProperty(PROPERTY_BASEDIR);
    }

    @Test
    @DisplayName("GIVEN a missing script suppression file WHEN migrated THEN fail and generate script entries")
    void missingSuppressionFileContainsScriptEntries() throws IOException {
        // WHEN
        EngineTestKit.engine("junit-jupiter")
                .selectors(selectClass(MissingSuppressionFile.class))
                .execute()
                .testEvents()
                .assertThatEvents()
                .haveExactly(1, event(finishedWithFailure(
                        instanceOf(AssertionError.class),
                        message(m -> m.contains("'suppress-all/scriptlint-missing.suppressions.yml'")
                                && m.contains("was not found on the classpath")))));

        // THEN
        Path suppressionFile =
                tempDir.resolve("trymigrate-suppress-all/suppress-all/scriptlint-missing.suppressions.yml");
        assertThat(suppressionFile).exists();
        assertThat(Files.readString(suppressionFile))
                .contains("\"2\":")
                .contains("script:")
                .contains("linterId: io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter");
    }

    @Test
    @DisplayName("GIVEN a suppression file listing script lints WHEN migrated THEN quality gate passes")
    void suppressedScriptLintPasses() {
        // WHEN / THEN
        EngineTestKit.engine("junit-jupiter")
                .selectors(selectClass(SuppressedScriptLint.class))
                .execute()
                .testEvents()
                .assertStatistics(stats -> stats.succeeded(1).failed(0));
    }

    @Test
    @DisplayName("GIVEN script lints exceeding threshold WHEN migrated THEN failure reports linter, severity, message and statement")
    void failingScriptLintMessage() {
        // WHEN / THEN
        EngineTestKit.engine("junit-jupiter")
                .selectors(selectClass(FailingScriptLint.class))
                .execute()
                .testEvents()
                .assertThatEvents()
                .haveExactly(1, event(finishedWithFailure(
                        instanceOf(AssertionError.class),
                        message(m -> m.contains("[2] io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter (high):")
                                && m.contains("DROP TABLE SCRIPT_LINT_LOG;")))));
    }

    @Test
    @DisplayName("GIVEN script linter disabled via configurer WHEN migrated THEN quality gate passes")
    void disabledScriptLinterPasses() {
        // WHEN / THEN
        EngineTestKit.engine("junit-jupiter")
                .selectors(selectClass(DisabledScriptLint.class))
                .execute()
                .testEvents()
                .assertStatistics(stats -> stats.succeeded(1).failed(0));
    }

    @Test
    @DisplayName("GIVEN non-default objectName for a script linter WHEN test starts THEN fail with UnsupportedOperationException")
    void invalidObjectNameFailsAtStart() {
        // WHEN / THEN
        EngineTestKit.engine("junit-jupiter")
                .selectors(selectClass(InvalidObjectName.class))
                .execute()
                .allEvents()
                .assertThatEvents()
                .haveExactly(1, event(finishedWithFailure(
                        instanceOf(UnsupportedOperationException.class),
                        message(m -> m.contains("objectName")))));
    }

    @Test
    @DisplayName("GIVEN duplicate script linter IDs WHEN test starts THEN fail")
    void duplicateLinterIdFailsAtStart() {
        // WHEN / THEN
        EngineTestKit.engine("junit-jupiter")
                .selectors(selectClass(DuplicateLinterId.class))
                .execute()
                .allEvents()
                .assertThatEvents()
                .haveExactly(1, event(finishedWithFailure(
                        instanceOf(IllegalStateException.class),
                        message(m -> m.contains("Duplicate script linter ID")))));
    }

    private abstract static class ScriptLintTestBase {

        @TrymigrateRegisterPlugin
        protected final TrymigrateFlywayCustomizer flywayCustomizer = configuration -> configuration
                .defaultSchema("PUBLIC")
                .dataSource("jdbc:h2:mem:scriptlint" + System.identityHashCode(this) + ";DB_CLOSE_DELAY=-1", null, null)
                .locations("classpath:db/migration/scriptlint");

    }

    @Trymigrate
    @TrymigrateVerifyLints(failOn = LintSeverity.high)
    @TrymigrateExcludeLint(linterId = "schemacrawler\\..*")
    @TrymigrateSuppressAll("suppress-all/scriptlint-missing.suppressions.yml")
    static class MissingSuppressionFile extends ScriptLintTestBase {

        @Test
        @TrymigrateWhenTarget("2")
        void migrate() {
        }

    }

    @Trymigrate
    @TrymigrateVerifyLints(failOn = LintSeverity.high)
    @TrymigrateExcludeLint(linterId = "schemacrawler\\..*")
    @TrymigrateSuppressAll("suppress-all/scriptlint.suppressions.yml")
    static class SuppressedScriptLint extends ScriptLintTestBase {

        @Test
        @TrymigrateWhenTarget("2")
        void migrate() {
        }

    }

    @Trymigrate
    @TrymigrateVerifyLints(failOn = LintSeverity.high)
    @TrymigrateExcludeLint(linterId = "schemacrawler\\..*")
    static class FailingScriptLint extends ScriptLintTestBase {

        @Test
        @TrymigrateWhenTarget("2")
        void migrate() {
        }

    }

    @Trymigrate
    @TrymigrateVerifyLints(failOn = LintSeverity.high)
    @TrymigrateExcludeLint(linterId = "schemacrawler\\..*")
    static class DisabledScriptLint extends ScriptLintTestBase {

        @TrymigrateRegisterPlugin
        private final TrymigrateScriptLintersConfigurer scriptLinters = config -> config.disable(
                "io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter");

        @Test
        @TrymigrateWhenTarget("2")
        void migrate() {
        }

    }

    @Trymigrate
    @TrymigrateVerifyLints(failOn = LintSeverity.high)
    @TrymigrateExcludeLint(linterId = "io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter", objectName = "SCRIPT_LINT_LOG")
    static class InvalidObjectName extends ScriptLintTestBase {

        @Test
        @TrymigrateWhenTarget("1")
        void migrate() {
        }

    }

    @Trymigrate
    static class DuplicateLinterId extends ScriptLintTestBase {

        @TrymigrateRegisterPlugin
        private final TrymigrateStatementLinter first = linter("duplicate.ScriptLint");

        @TrymigrateRegisterPlugin
        private final TrymigrateStatementLinter second = linter("duplicate.ScriptLint");

        private static TrymigrateStatementLinter linter(String id) {
            return new TrymigrateStatementLinter() {
                @Override
                public String getId() {
                    return id;
                }

                @Override
                public LintSeverity getSeverity() {
                    return LintSeverity.high;
                }

                @Override
                public List<ScriptLint> lint(String sql) {
                    return List.of();
                }
            };
        }

        @Test
        @TrymigrateWhenTarget("1")
        void migrate() {
        }

    }

}
