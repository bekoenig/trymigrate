package io.github.bekoenig.trymigrate.core.internal.lint.catalog;

import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import schemacrawler.tools.lint.LinterProvider;
import schemacrawler.tools.lint.LinterRegistry;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Collects all known SchemaCrawler catalog linter IDs without building or running any linters.
 */
public class LinterIdCollector implements
        TrymigrateLintersConfigurer.TrymigrateLintersConfiguration,
        TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration {

    private final Set<String> linterIds = new LinkedHashSet<>();

    public static Set<String> collect(List<TrymigrateLintersConfigurer> configurers) {
        LinterIdCollector collector = new LinterIdCollector();
        configurers.forEach(configurer -> configurer.accept(collector));
        collector.linterIds.addAll(LinterRegistry.getRegistry().getRegisteredLinters());
        return collector.linterIds;
    }

    private void add(String linterId) {
        if (linterId != null) {
            linterIds.add(linterId);
        }
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration register(LinterProvider linterProvider) {
        if (linterProvider != null) {
            add(linterProvider.getLinterId());
        }
        return this;
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration configure(String linterId) {
        add(linterId);
        return this;
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration disable(String linterId) {
        add(linterId);
        return this;
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration reconfigure(String linterId) {
        add(linterId);
        return this;
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration config(Map<String, Object> config) {
        return this;
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration severity(schemacrawler.tools.lint.LintSeverity severity) {
        return this;
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration tableInclusionPattern(String tableInclusionPattern) {
        return this;
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration tableExclusionPattern(String tableExclusionPattern) {
        return this;
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration columnInclusionPattern(String columnInclusionPattern) {
        return this;
    }

    @Override
    public TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration columnExclusionPattern(String columnExclusionPattern) {
        return this;
    }

}
