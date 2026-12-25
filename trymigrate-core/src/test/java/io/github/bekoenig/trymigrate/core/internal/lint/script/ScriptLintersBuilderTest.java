package io.github.bekoenig.trymigrate.core.internal.lint.script;

import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintersBuilder.ConfiguredScriptLinter;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.LintSeverity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ScriptLintersBuilderTest {

    @Test
    @DisplayName("GIVEN a registered linter WHEN built without configuration THEN keep default severity")
    void build_defaults() {
        TrackingLinter linter = new TrackingLinter("test.Linter", LintSeverity.medium);
        List<ConfiguredScriptLinter> configured = ScriptLintersBuilder.builder().build(List.of(linter));

        assertThat(configured).hasSize(1);
        assertThat(configured.get(0).linter()).isSameAs(linter);
        assertThat(configured.get(0).severity()).isEqualTo(LintSeverity.medium);
        assertThat(linter.appliedConfig).isNull();
    }

    @Test
    @DisplayName("GIVEN disabled linter WHEN built THEN omit it")
    void build_disabled() {
        TrackingLinter linter = new TrackingLinter("test.Linter", LintSeverity.high);
        ScriptLintersBuilder builder = ScriptLintersBuilder.builder();
        builder.disable("test.Linter");
        List<ConfiguredScriptLinter> configured = builder.build(List.of(linter));

        assertThat(configured).isEmpty();
    }

    @Test
    @DisplayName("GIVEN configured severity and parameters WHEN built THEN override severity and pass config")
    void build_severityAndConfig() {
        TrackingLinter linter = new TrackingLinter("test.Linter", LintSeverity.low);
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("threshold", 3);
        ScriptLintersBuilder builder = ScriptLintersBuilder.builder();
        builder.configure("test.Linter")
                .severity(LintSeverity.critical)
                .config(config);
        List<ConfiguredScriptLinter> configured = builder.build(List.of(linter));

        assertThat(configured).hasSize(1);
        assertThat(configured.get(0).severity()).isEqualTo(LintSeverity.critical);
        assertThat(linter.appliedConfig).containsEntry("threshold", 3);
    }

    @Test
    @DisplayName("GIVEN previously configured linter WHEN disabled THEN omit it")
    void configureThenDisable() {
        TrackingLinter linter = new TrackingLinter("test.Linter", LintSeverity.high);
        ScriptLintersBuilder builder = ScriptLintersBuilder.builder();
        builder.configure("test.Linter")
                .severity(LintSeverity.low)
                .disable("test.Linter");
        List<ConfiguredScriptLinter> configured = builder.build(List.of(linter));

        assertThat(configured).isEmpty();
        assertThat(linter.appliedConfig).isNull();
    }

    @Test
    @DisplayName("GIVEN previously configured linter WHEN reconfigured THEN discard previous configuration")
    void reconfigure_discardsPrevious() {
        TrackingLinter linter = new TrackingLinter("test.Linter", LintSeverity.high);
        ScriptLintersBuilder builder = ScriptLintersBuilder.builder();
        builder.configure("test.Linter")
                .severity(LintSeverity.critical)
                .config(Map.of("old", true))
                .reconfigure("test.Linter")
                .severity(LintSeverity.medium);
        List<ConfiguredScriptLinter> configured = builder.build(List.of(linter));

        assertThat(configured).hasSize(1);
        assertThat(configured.get(0).severity()).isEqualTo(LintSeverity.medium);
        assertThat(linter.appliedConfig).isNull();
    }

    @Test
    @DisplayName("GIVEN disabled linter WHEN configured again THEN enable it")
    void configureAfterDisable_enables() {
        TrackingLinter linter = new TrackingLinter("test.Linter", LintSeverity.low);
        ScriptLintersBuilder builder = ScriptLintersBuilder.builder();
        builder.disable("test.Linter")
                .configure("test.Linter")
                .severity(LintSeverity.high);
        List<ConfiguredScriptLinter> configured = builder.build(List.of(linter));

        assertThat(configured).hasSize(1);
        assertThat(configured.get(0).severity()).isEqualTo(LintSeverity.high);
    }

    private static final class TrackingLinter implements TrymigrateStatementLinter {

        private final String id;
        private final LintSeverity severity;
        private Map<String, Object> appliedConfig;

        private TrackingLinter(String id, LintSeverity severity) {
            this.id = id;
            this.severity = severity;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public LintSeverity getSeverity() {
            return severity;
        }

        @Override
        public List<ScriptLint> lint(String sql) {
            return List.of();
        }

        @Override
        public void configure(Map<String, Object> config) {
            this.appliedConfig = new LinkedHashMap<>(config);
        }
    }

}
