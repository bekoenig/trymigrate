package io.github.bekoenig.trymigrate.core.internal.lint.script;

import io.github.bekoenig.trymigrate.core.internal.lint.LintPattern;
import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScriptLintValidatorTest {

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
    @DisplayName("GIVEN duplicate script linter IDs WHEN validated THEN fail")
    void validateLinters_duplicateScriptId() {
        assertThatThrownBy(() -> ScriptLintValidator.validateLinters(
                List.of(linter("test.Same"), linter("test.Same")), Set.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test.Same");
    }

    @Test
    @DisplayName("GIVEN blank script linter ID WHEN validated THEN fail")
    void validateLinters_blankId() {
        assertThatThrownBy(() -> ScriptLintValidator.validateLinters(List.of(linter(" ")), Set.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has no linter ID");
    }

    @Test
    @DisplayName("GIVEN script linter ID colliding with catalog linter ID WHEN validated THEN fail")
    void validateLinters_catalogCollision() {
        assertThatThrownBy(() -> ScriptLintValidator.validateLinters(
                List.of(linter("catalog.Existing")), Set.of("catalog.Existing")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("catalog.Existing");
    }

    @Test
    @DisplayName("GIVEN non-default objectName matching a script linter WHEN validating patterns THEN fail with UnsupportedOperationException")
    void validatePatterns_invalidObjectNameForScriptLinter() {
        LintPatterns patterns = new LintPatterns(List.of(
                new LintPattern("io\\.github\\.bekoenig\\.trymigrate\\.core\\.lint\\.script\\..*", "SOME_TABLE")));

        assertThatThrownBy(() -> ScriptLintValidator.validatePatterns(
                patterns, List.of("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter")))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("objectName")
                .hasMessageContaining("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter");
    }

    @Test
    @DisplayName("GIVEN default or explicit .* objectName matching a script linter WHEN validating patterns THEN accept")
    void validatePatterns_defaultObjectNameAccepted() {
        LintPatterns patterns = new LintPatterns(List.of(
                new LintPattern("io\\.github\\.bekoenig\\.trymigrate\\.core\\.lint\\.script\\..*", ".*")));

        assertThatCode(() -> ScriptLintValidator.validatePatterns(
                patterns, List.of("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN non-default objectName matching only catalog linters WHEN validating patterns THEN accept")
    void validatePatterns_catalogPatternAccepted() {
        LintPatterns patterns = new LintPatterns(List.of(
                new LintPattern("schemacrawler\\..*", "public\\.orders")));

        assertThatCode(() -> ScriptLintValidator.validatePatterns(
                patterns, List.of("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter")))
                .doesNotThrowAnyException();
    }

}
