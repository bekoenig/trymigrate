package io.github.bekoenig.trymigrate.testkit;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScriptLinterContractsTest {

    private static class NeutralLinter implements TrymigrateStatementLinter {

        @Override
        public String getId() {
            return getClass().getName();
        }

        @Override
        public LintSeverity getSeverity() {
            return LintSeverity.medium;
        }

        @Override
        public List<ScriptLint> lint(String sql) {
            return List.of();
        }
    }

    private static class ScriptLinter extends NeutralLinter implements TrymigrateScriptLinter {

        @Override
        public List<ScriptLint> lint(List<String> statements) {
            return List.of();
        }
    }

    private static class WrongIdLinter extends NeutralLinter {

        @Override
        public String getId() {
            return "custom.id";
        }
    }

    private static class NoisyLinter extends NeutralLinter {

        @Override
        public List<ScriptLint> lint(String sql) {
            return List.of(new ScriptLint("always reported"));
        }
    }

    @Test
    @DisplayName("GIVEN neutral statement and script linters WHEN checking contract THEN pass")
    void neutralLintersPassContract() {
        assertThatCode(() -> ScriptLinterContracts.assertContract(new NeutralLinter()))
                .doesNotThrowAnyException();
        assertThatCode(() -> ScriptLinterContracts.assertContract(new ScriptLinter()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN linter with non-FQCN ID WHEN checking contract THEN fail metadata check")
    void nonFqcnIdFailsContract() {
        assertThatThrownBy(() -> ScriptLinterContracts.assertContract(new WrongIdLinter()))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("ID must match its implementation class name");
    }

    @Test
    @DisplayName("GIVEN linter reporting neutral SQL WHEN checking contract THEN fail")
    void noisyLinterFailsContract() {
        assertThatThrownBy(() -> ScriptLinterContracts.assertContract(new NoisyLinter()))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("must ignore neutral SQL");
    }

    @Test
    @DisplayName("GIVEN invalid module descriptor WHEN constructing THEN fail fast")
    void invalidModuleDescriptorRejected() {
        assertThatThrownBy(() -> new DatabaseModule(null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DatabaseModule(" ", null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DatabaseModule(" ", io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin.class))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("packageName must not be blank");
        assertThat(new DatabaseModule(
                "io.github.bekoenig.trymigrate.database.example",
                io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin.class).packageName())
                .isEqualTo("io.github.bekoenig.trymigrate.database.example");
    }

}
