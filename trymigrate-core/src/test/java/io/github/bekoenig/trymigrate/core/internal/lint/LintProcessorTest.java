package io.github.bekoenig.trymigrate.core.internal.lint;

import io.github.bekoenig.trymigrate.core.TrymigrateCatalogAttributes;
import io.github.bekoenig.trymigrate.core.internal.lint.config.RestrictedPattern;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintsReporter;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.schema.Catalog;
import schemacrawler.tools.command.lint.options.LintOptions;
import schemacrawler.tools.lint.Lint;
import schemacrawler.tools.lint.LintSeverity;
import schemacrawler.tools.lint.Lints;

import java.sql.Connection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class LintProcessorTest {

    private final LintPatterns excludedPatterns = mock();
    private final TrymigrateLintersConfigurer configurer = mock();
    private final LintsHistory history = mock();
    private final TrymigrateLintsReporter reporter = mock();
    private final LintOptions options = mock();
    private final LintsVerifier verifier = mock();

    private final LintProcessor processor = new LintProcessor(
            excludedPatterns,
            List.of(configurer),
            history,
            List.of(reporter),
            options,
            verifier
    );

    @Test
    @DisplayName("GIVEN a version WHEN checking analysis status THEN delegate to history")
    void shouldCheckIfAnalysed() {
        // GIVEN
        MigrationVersion version = MigrationVersion.fromVersion("1.0");
        when(history.isAnalysed(version)).thenReturn(true);

        // WHEN
        boolean result = processor.isAnalysed(version);

        // THEN
        assertThat(result).isTrue();
        verify(history).isAnalysed(version);
    }

    @Test
    @DisplayName("GIVEN versions and patterns WHEN verifying THEN delegate to verifier using diff")
    void shouldVerifyLints() {
        // GIVEN
        MigrationVersion last = MigrationVersion.fromVersion("1.0");
        MigrationVersion current = MigrationVersion.fromVersion("1.1");
        LintPatterns suppressed = mock();
        Lints diff = mock();
        when(history.diffLints(last, current)).thenReturn(diff);

        // WHEN
        processor.verify(last, current, suppressed);

        // THEN
        verify(verifier).verify(diff, suppressed);
    }

    @Test
    @DisplayName("GIVEN lints WHEN linting THEN process and report new lints")
    void shouldLintAndReport() throws Exception {
        // GIVEN
        Connection connection = mock();
        when(connection.isValid(anyInt())).thenReturn(true);
        Catalog catalog = mock();
        when(catalog.getAttribute(TrymigrateCatalogAttributes.MIGRATION_VERSION)).thenReturn("1.0");
        MigrationVersion version = MigrationVersion.fromVersion("1.0");
        RestrictedPattern pattern = new RestrictedPattern(".*", "");

        when(excludedPatterns.dropMatching(any())).thenAnswer(i -> i.getArgument(0));
        when(history.diffNewLints(eq(version), any())).thenAnswer(i -> i.getArgument(1));

        // WHEN
        processor.lint(connection, catalog, pattern);

        // THEN
        verify(configurer).accept(any());
        verify(reporter).report(eq(catalog), any(), eq(options));
    }

    @Test
    @DisplayName("GIVEN a lint tolerated in one version that disappears WHEN verifying each THEN do not fail")
    void shouldVerifyEachMigrationAndAllowExpiry() {
        // GIVEN
        LintsHistory realHistory = new LintsHistory();
        Lint<String> lint = mockLint("my.linter", "my_table", LintSeverity.high);

        MigrationVersion v1 = MigrationVersion.fromVersion("1");
        MigrationVersion v2 = MigrationVersion.fromVersion("2");
        realHistory.diffNewLints(v1, new Lints(List.of(lint)));
        realHistory.diffNewLints(v2, new Lints(List.of()));

        LintProcessor realProcessor = new LintProcessor(
                excludedPatterns,
                List.of(),
                realHistory,
                List.of(),
                options,
                new LintsVerifier(LintSeverity.high));

        LintPatterns allowance = new LintPatterns(List.of(new LintPattern("my.linter", "my_table")));

        // WHEN / THEN
        assertThatCode(() -> realProcessor.verifyEach(
                MigrationVersion.EMPTY, v2, LintPatterns.EMPTY, Map.of(v1, allowance)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN a tolerated lint that persists WHEN verifying each THEN throw AssertionError")
    void shouldFailIfToleratedLintPersistsToNextVersion() {
        // GIVEN
        LintsHistory realHistory = new LintsHistory();
        Lint<String> lint = mockLint("my.linter", "my_table", LintSeverity.high);

        MigrationVersion v1 = MigrationVersion.fromVersion("1");
        MigrationVersion v2 = MigrationVersion.fromVersion("2");
        realHistory.diffNewLints(v1, new Lints(List.of(lint)));
        realHistory.diffNewLints(v2, new Lints(List.of(lint)));

        LintProcessor realProcessor = new LintProcessor(
                excludedPatterns,
                List.of(),
                realHistory,
                List.of(),
                options,
                new LintsVerifier(LintSeverity.high));

        LintPatterns allowance = new LintPatterns(List.of(new LintPattern("my.linter", "my_table")));

        // WHEN / THEN
        assertThatThrownBy(() -> realProcessor.verifyEach(
                MigrationVersion.EMPTY, v2, LintPatterns.EMPTY, Map.of(v1, allowance)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("tolerated at version 1 still exists at version 2");
    }

    @Test
    @DisplayName("GIVEN a wildcard allowance WHEN verifying each THEN tolerate the lint at every version")
    void shouldApplyWildcardAllowanceToEveryMigration() {
        // GIVEN
        LintsHistory realHistory = new LintsHistory();
        Lint<String> lint = mockLint("my.linter", "my_table", LintSeverity.high);

        MigrationVersion v1 = MigrationVersion.fromVersion("1");
        MigrationVersion v2 = MigrationVersion.fromVersion("2");
        realHistory.diffNewLints(v1, new Lints(List.of(lint)));
        realHistory.diffNewLints(v2, new Lints(List.of(lint)));

        LintProcessor realProcessor = new LintProcessor(
                excludedPatterns,
                List.of(),
                realHistory,
                List.of(),
                options,
                new LintsVerifier(LintSeverity.high));

        LintPatterns allowance = new LintPatterns(List.of(new LintPattern("my.linter", "my_table")));

        // WHEN / THEN
        assertThatCode(() -> realProcessor.verifyEach(
                MigrationVersion.EMPTY, v2, allowance, Map.of()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN an untolerated lint WHEN verifying each THEN fail at that version")
    void shouldFailOnUntoleratedLintInEveryMigrationScope() {
        // GIVEN
        LintsHistory realHistory = new LintsHistory();
        Lint<String> lint = mockLint("my.linter", "my_table", LintSeverity.high);

        MigrationVersion v1 = MigrationVersion.fromVersion("1");
        realHistory.diffNewLints(v1, new Lints(List.of(lint)));

        LintProcessor realProcessor = new LintProcessor(
                excludedPatterns,
                List.of(),
                realHistory,
                List.of(),
                options,
                new LintsVerifier(LintSeverity.high));

        // WHEN / THEN
        assertThatThrownBy(() -> realProcessor.verifyEach(
                MigrationVersion.EMPTY, v1, LintPatterns.EMPTY, Map.of()))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("at version 1")
                .hasMessageContaining("my.linter");
    }

    private static Lint<String> mockLint(String linterId, String objectName, LintSeverity severity) {
        Lint<String> lint = mock();
        when(lint.getLinterId()).thenReturn(linterId);
        when(lint.getObjectName()).thenReturn(objectName);
        when(lint.getSeverity()).thenReturn(severity);
        return lint;
    }

    @Test
    @DisplayName("GIVEN a version WHEN getting lints THEN delegate to history")
    void shouldGetLints() {
        // GIVEN
        MigrationVersion version = MigrationVersion.fromVersion("1.0");
        Lints lints = mock();
        when(history.getLints(version)).thenReturn(lints);

        // WHEN
        Lints result = processor.getLints(version);

        // THEN
        assertThat(result).isSameAs(lints);
    }
}
