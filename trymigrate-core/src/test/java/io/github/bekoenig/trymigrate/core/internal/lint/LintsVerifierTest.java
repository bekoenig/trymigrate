package io.github.bekoenig.trymigrate.core.internal.lint;

import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult;
import io.github.bekoenig.trymigrate.core.internal.lint.suppress.SuppressAll;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import schemacrawler.tools.lint.Lint;
import schemacrawler.tools.lint.LintSeverity;

import java.io.Serializable;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class LintsVerifierTest {

    private static final MigrationVersion V10 = MigrationVersion.fromVersion("1.0");
    private static final MigrationVersion V11 = MigrationVersion.fromVersion("1.1");

    private static Lint<? extends Serializable> lint(String linterId, LintSeverity severity) {
        Lint<String> lint = mock();
        when(lint.getSeverity()).thenReturn(severity);
        when(lint.getLinterId()).thenReturn(linterId);
        when(lint.getObjectName()).thenReturn("some_table");
        return lint;
    }

    @Test
    @DisplayName("GIVEN no threshold WHEN verifying THEN do nothing")
    void shouldDoNothingIfDisabled() {
        // GIVEN
        LintsVerifier verifier = new LintsVerifier(null);

        // WHEN / THEN
        assertThatCode(() -> verifier.verify(Map.of(V10, List.of(lint("my.linter", LintSeverity.critical))), mock()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN lints below threshold WHEN verifying THEN do nothing")
    void shouldDoNothingIfBelowThreshold() {
        // GIVEN
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high);
        Map<MigrationVersion, List<Lint<? extends Serializable>>> lints =
                Map.of(V10, List.of(lint("my.linter", LintSeverity.medium)));

        // WHEN / THEN
        assertThatCode(() -> verifier.verify(lints, LintPatterns.EMPTY)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN lints above threshold WHEN verifying THEN throw AssertionError")
    void shouldThrowIfAboveThreshold() {
        // GIVEN
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high);
        Map<MigrationVersion, List<Lint<? extends Serializable>>> lints =
                Map.of(V10, List.of(lint("my.linter", LintSeverity.critical)));

        // WHEN / THEN
        assertThatThrownBy(() -> verifier.verify(lints, LintPatterns.EMPTY))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("Some lints have exceeded the quality threshold (high)")
                .hasMessageContaining("[1.0] my.linter")
                .hasMessageContaining("TrymigrateSuppressAll");
    }

    @Test
    @DisplayName("GIVEN suppressed lints above threshold WHEN verifying THEN do nothing")
    void shouldIgnoreSuppressedLints() {
        // GIVEN
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high);
        Map<MigrationVersion, List<Lint<? extends Serializable>>> lints =
                Map.of(V10, List.of(lint("suppressed.linter", LintSeverity.critical)));

        LintPatterns patterns = new LintPatterns(List.of(new LintPattern("suppressed.linter", ".*")));

        // WHEN / THEN
        assertThatCode(() -> verifier.verify(lints, patterns)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN a suppression file entry for the origin version WHEN verifying THEN do nothing")
    void shouldIgnoreLintsOfSuppressionFile() {
        // GIVEN
        SuppressAll suppressAll = mock();
        when(suppressAll.catalogPatterns(any())).thenReturn(LintPatterns.EMPTY);
        when(suppressAll.catalogPatterns(V10))
                .thenReturn(new LintPatterns(List.of(new LintPattern("file.linter", "some_table"))));
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high, suppressAll);
        Map<MigrationVersion, List<Lint<? extends Serializable>>> lints =
                Map.of(V10, List.of(lint("file.linter", LintSeverity.critical)));

        // WHEN / THEN
        assertThatCode(() -> verifier.verify(lints, LintPatterns.EMPTY)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN a suppression file entry for another version WHEN verifying THEN throw AssertionError")
    void shouldNotIgnoreLintsOfSuppressionFileForOtherVersion() {
        // GIVEN
        SuppressAll suppressAll = mock();
        when(suppressAll.catalogPatterns(any())).thenReturn(LintPatterns.EMPTY);
        when(suppressAll.catalogPatterns(V10))
                .thenReturn(new LintPatterns(List.of(new LintPattern("file.linter", "some_table"))));
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high, suppressAll);
        Map<MigrationVersion, List<Lint<? extends Serializable>>> lints =
                Map.of(V11, List.of(lint("file.linter", LintSeverity.critical)));

        // WHEN / THEN
        assertThatThrownBy(() -> verifier.verify(lints, LintPatterns.EMPTY))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("[1.1] file.linter");
    }

    @Test
    @DisplayName("GIVEN a missing suppression file WHEN verifying THEN generate it with exceeding lints only and fail")
    void shouldGenerateMissingSuppressionFile() {
        // GIVEN
        SuppressAll suppressAll = mock();
        when(suppressAll.isGenerating()).thenReturn(true);
        when(suppressAll.resource()).thenReturn("trymigrate/test.yml");
        when(suppressAll.generate(any(), any()))
                .thenReturn(Path.of("target/trymigrate-suppress-all/trymigrate/test.yml"));
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high, suppressAll);

        Lint<? extends Serializable> exceeding = lint("exceeding.linter", LintSeverity.critical);
        Lint<? extends Serializable> below = lint("below.linter", LintSeverity.medium);
        Lint<? extends Serializable> suppressed = lint("suppressed.linter", LintSeverity.critical);
        Map<MigrationVersion, List<Lint<? extends Serializable>>> lints = Map.of(
                V10, List.of(exceeding, below, suppressed),
                V11, List.of(below));
        LintPatterns patterns = new LintPatterns(List.of(new LintPattern("suppressed.linter", ".*")));

        // WHEN / THEN
        assertThatThrownBy(() -> verifier.verify(lints, patterns))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("trymigrate/test.yml")
                .hasMessageContaining("was not found on the classpath");
        verify(suppressAll).generate(Map.of(V10, List.of(exceeding)), Map.of());
    }

    @Test
    @DisplayName("GIVEN a missing suppression file and no exceeding lints WHEN verifying THEN pass without generating")
    void shouldNotGenerateMissingSuppressionFileWithoutExceedingLints() {
        // GIVEN
        SuppressAll suppressAll = mock();
        when(suppressAll.isGenerating()).thenReturn(true);
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high, suppressAll);
        Map<MigrationVersion, List<Lint<? extends Serializable>>> lints =
                Map.of(V10, List.of(lint("below.linter", LintSeverity.medium)));

        // WHEN / THEN
        assertThatCode(() -> verifier.verify(lints, LintPatterns.EMPTY)).doesNotThrowAnyException();
        verify(suppressAll, never()).generate(any(), any());
    }

    @Test
    @DisplayName("GIVEN script lint findings above threshold WHEN verifying THEN failure shows version, linter, severity, message and statement")
    void shouldReportScriptLints() {
        // GIVEN
        SuppressAll suppressAll = mock();
        when(suppressAll.scriptPatterns(any())).thenReturn(LintPatterns.EMPTY);
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high, suppressAll);
        ScriptLintResult finding = new ScriptLintResult(
                "io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter",
                LintSeverity.high,
                "Destructive statement: DROP TABLE",
                "DROP TABLE legacy;");

        // WHEN / THEN
        assertThatThrownBy(() -> verifier.verify(Map.of(), Map.of(V10, List.of(finding)), LintPatterns.EMPTY))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(
                        "[1.0] io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter (high): Destructive statement: DROP TABLE")
                .hasMessageContaining("statement: DROP TABLE legacy;");
    }

    @Test
    @DisplayName("GIVEN script lints suppressed by annotation WHEN verifying THEN do nothing")
    void shouldIgnoreSuppressedScriptLints() {
        // GIVEN
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high);
        ScriptLintResult finding = new ScriptLintResult(
                "io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter", LintSeverity.high, "DROP TABLE", null);
        LintPatterns patterns = new LintPatterns(List.of(
                new LintPattern("io\\.github\\.bekoenig\\.trymigrate\\.core\\.lint\\.script\\..*", ".*")));

        // WHEN / THEN
        assertThatCode(() -> verifier.verify(Map.of(), Map.of(V10, List.of(finding)), patterns))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN script lints listed in suppression file WHEN verifying THEN do nothing")
    void shouldIgnoreScriptLintsOfSuppressionFile() {
        // GIVEN
        SuppressAll suppressAll = mock();
        when(suppressAll.scriptPatterns(V10)).thenReturn(new LintPatterns(List.of(
                new LintPattern("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter", ".*"))));
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high, suppressAll);
        ScriptLintResult finding = new ScriptLintResult(
                "io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter", LintSeverity.high, "DROP TABLE", "DROP TABLE legacy;");

        // WHEN / THEN
        assertThatCode(() -> verifier.verify(Map.of(), Map.of(V10, List.of(finding)), LintPatterns.EMPTY))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN script lints below threshold WHEN verifying THEN do nothing")
    void shouldIgnoreScriptLintsBelowThreshold() {
        // GIVEN
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high);
        ScriptLintResult finding = new ScriptLintResult(
                "io.github.bekoenig.trymigrate.core.lint.script.DropOtherObjectLinter", LintSeverity.medium, "DROP VIEW", "DROP VIEW v;");

        // WHEN / THEN
        assertThatCode(() -> verifier.verify(Map.of(), Map.of(V10, List.of(finding)), LintPatterns.EMPTY))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN a missing suppression file and script lints WHEN verifying THEN generate file with script lints and fail")
    void shouldGenerateMissingSuppressionFileWithScriptLints() {
        // GIVEN
        SuppressAll suppressAll = mock();
        when(suppressAll.isGenerating()).thenReturn(true);
        when(suppressAll.resource()).thenReturn("trymigrate/test.yml");
        when(suppressAll.generate(any(), any()))
                .thenReturn(Path.of("target/trymigrate-suppress-all/trymigrate/test.yml"));
        LintsVerifier verifier = new LintsVerifier(LintSeverity.high, suppressAll);
        ScriptLintResult finding = new ScriptLintResult(
                "io.github.bekoenig.trymigrate.core.lint.script.TruncateLinter", LintSeverity.high, "Destructive statement: TRUNCATE", "TRUNCATE t;");

        // WHEN / THEN
        assertThatThrownBy(() -> verifier.verify(Map.of(), Map.of(V10, List.of(finding)), LintPatterns.EMPTY))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("trymigrate/test.yml");
        verify(suppressAll).generate(Map.of(), Map.of(V10, List.of(finding)));
    }

    public static Stream<Arguments> hasOrExceedsSeverityArguments() {
        List<LintSeverity> matchingThresholds = List.of(LintSeverity.low, LintSeverity.medium);
        return Stream.of(LintSeverity.values())
                .map(x -> Arguments.of(x, matchingThresholds.contains(x)));
    }

    @ParameterizedTest
    @MethodSource("hasOrExceedsSeverityArguments")
    void hasOrExceedsSeverity(LintSeverity threshold, boolean expected) {
        // GIVEN
        Lint<? extends Serializable> lint = mock();
        when(lint.getSeverity()).thenReturn(LintSeverity.medium);

        // WHEN
        boolean result = LintsVerifier.hasOrExceedsSeverity(lint, threshold);

        // THEN
        assertThat(result).isEqualTo(expected);
    }
}
