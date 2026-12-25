package io.github.bekoenig.trymigrate.core.internal.lint.script;

import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLintersConfigurer;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLintersConfigurer.TrymigrateScriptLintersConfiguration;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Collects script linter configurations and applies them to registered linters before linting.
 */
public class ScriptLintersBuilder implements
        TrymigrateScriptLintersConfigurer.TrymigrateScriptLintersConfiguration,
        TrymigrateScriptLintersConfigurer.TrymigrateScriptLintersConfiguration.TrymigrateScriptLinterConfiguration {

    /**
     * A script linter with its effective severity after configuration.
     */
    public record ConfiguredScriptLinter(TrymigrateStatementLinter linter, LintSeverity severity) {
    }

    private static final class RuleConfig {
        private LintSeverity severity;
        private Map<String, Object> config = Map.of();
    }

    private final Map<String, RuleConfig> configs = new LinkedHashMap<>();
    private final Set<String> disabled = new LinkedHashSet<>();
    private String currentLinterId;

    public static ScriptLintersBuilder builder() {
        return new ScriptLintersBuilder();
    }

    private RuleConfig currentConfig() {
        if (currentLinterId == null) {
            throw new IllegalStateException("No script linter configured");
        }
        return configs.computeIfAbsent(currentLinterId, ignored -> new RuleConfig());
    }

    @Override
    public TrymigrateScriptLinterConfiguration configure(String linterId) {
        this.currentLinterId = linterId;
        if (linterId != null) {
            disabled.remove(linterId);
            configs.computeIfAbsent(linterId, ignored -> new RuleConfig());
        }
        return this;
    }

    @Override
    public TrymigrateScriptLintersConfiguration disable(String linterId) {
        this.currentLinterId = null;
        if (linterId != null) {
            disabled.add(linterId);
            configs.remove(linterId);
        }
        return this;
    }

    @Override
    public TrymigrateScriptLinterConfiguration reconfigure(String linterId) {
        if (linterId != null) {
            disabled.remove(linterId);
            configs.remove(linterId);
        }
        return configure(linterId);
    }

    @Override
    public TrymigrateScriptLinterConfiguration severity(LintSeverity severity) {
        currentConfig().severity = severity;
        return this;
    }

    @Override
    public TrymigrateScriptLinterConfiguration config(Map<String, Object> config) {
        currentConfig().config = config == null ? Map.of() : new LinkedHashMap<>(config);
        return this;
    }

    public List<ConfiguredScriptLinter> build(List<TrymigrateStatementLinter> linters) {
        List<ConfiguredScriptLinter> configured = new ArrayList<>();
        for (TrymigrateStatementLinter linter : linters) {
            String linterId = linter.getId();
            if (disabled.contains(linterId)) {
                continue;
            }
            RuleConfig ruleConfig = configs.get(linterId);
            LintSeverity severity = linter.getSeverity();
            if (ruleConfig != null) {
                if (ruleConfig.config != null && !ruleConfig.config.isEmpty()) {
                    linter.configure(Collections.unmodifiableMap(ruleConfig.config));
                }
                if (ruleConfig.severity != null) {
                    severity = ruleConfig.severity;
                }
            }
            configured.add(new ConfiguredScriptLinter(linter, severity));
        }
        return configured;
    }

}
