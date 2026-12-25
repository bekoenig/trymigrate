package io.github.bekoenig.trymigrate.core.internal.lint;

import io.github.bekoenig.trymigrate.core.TrymigrateCatalogAttributes;
import io.github.bekoenig.trymigrate.core.internal.lint.catalog.LintsHistory;
import io.github.bekoenig.trymigrate.core.internal.lint.catalog.RestrictedPattern;
import io.github.bekoenig.trymigrate.core.internal.lint.catalog.LintersBuilder;
import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintProcessor;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintsReporter;
import org.flywaydb.core.api.MigrationVersion;
import schemacrawler.schema.Catalog;
import schemacrawler.tools.command.lint.options.LintOptions;
import schemacrawler.tools.lint.Linters;
import schemacrawler.tools.lint.Lints;
import us.fatehi.utility.datasource.DatabaseConnectionSources;

import java.sql.Connection;
import java.util.List;

public class LintProcessor {

    private final LintPatterns excludedLintPatterns;
    private final List<TrymigrateLintersConfigurer> lintersConfigurers;
    private final LintsHistory lintsHistory;
    private final List<TrymigrateLintsReporter> lintsReporters;
    private final LintOptions lintOptions;
    private final LintsVerifier lintsVerifier;
    private final ScriptLintProcessor scriptLintProcessor;

    public LintProcessor(LintPatterns excludedLintPatterns,
                         List<TrymigrateLintersConfigurer> lintersConfigurers,
                         LintsHistory lintsHistory,
                         List<TrymigrateLintsReporter> lintsReporters,
                         LintOptions lintOptions,
                         LintsVerifier lintsVerifier) {
        this(excludedLintPatterns, lintersConfigurers, lintsHistory, lintsReporters, lintOptions, lintsVerifier,
                new ScriptLintProcessor(List.of(), excludedLintPatterns));
    }

    public LintProcessor(LintPatterns excludedLintPatterns,
                         List<TrymigrateLintersConfigurer> lintersConfigurers,
                         LintsHistory lintsHistory,
                         List<TrymigrateLintsReporter> lintsReporters,
                         LintOptions lintOptions,
                         LintsVerifier lintsVerifier,
                         ScriptLintProcessor scriptLintProcessor) {
        this.excludedLintPatterns = excludedLintPatterns;
        this.lintersConfigurers = lintersConfigurers;
        this.lintsHistory = lintsHistory;
        this.lintsReporters = lintsReporters;
        this.lintOptions = lintOptions;
        this.lintsVerifier = lintsVerifier;
        this.scriptLintProcessor = scriptLintProcessor;
    }

    public void lint(Connection connection, Catalog catalog, RestrictedPattern tablePattern) {
        LintersBuilder lintersBuilder = LintersBuilder.builder(tablePattern);
        lintersConfigurers.forEach(x -> x.accept(lintersBuilder));

        Linters linters = lintersBuilder.build();
        linters.setCatalog(catalog);
        linters.setConnectionSource(DatabaseConnectionSources.fromConnection(connection));
        linters.lint();
        Lints currentLints = new Lints(excludedLintPatterns.dropMatching(linters.getLints().stream()).toList());

        Lints newLints = lintsHistory.diffNewLints(
                MigrationVersion.fromVersion(catalog.getAttribute(TrymigrateCatalogAttributes.MIGRATION_VERSION)),
                currentLints);
        lintsReporters.forEach(x -> x.report(catalog, newLints, lintOptions));
    }

    public void lintScript(MigrationVersion migrationVersion, List<String> statements) {
        lintScript(migrationVersion, statements, LintPatterns.EMPTY);
    }

    public void lintScript(MigrationVersion migrationVersion, List<String> statements,
                           LintPatterns suppressedLintPatterns) {
        if (!lintsVerifier.isEnabled()) {
            return;
        }
        scriptLintProcessor.lint(migrationVersion, statements, suppressedLintPatterns);
    }

    public void validateSuppressedLintPatterns(LintPatterns suppressedLintPatterns) {
        scriptLintProcessor.validatePatterns(suppressedLintPatterns);
    }

    public boolean isAnalysed(MigrationVersion migrationVersion) {
        return lintsHistory.isAnalysed(migrationVersion);
    }

    public void verify(MigrationVersion lastVersion, MigrationVersion currentVersion,
                       LintPatterns suppressedLintPatterns) {
        lintsVerifier.verify(
                lintsHistory.diffLintsByOrigin(lastVersion, currentVersion),
                scriptLintProcessor.lintsByOrigin(lastVersion, currentVersion),
                suppressedLintPatterns);
    }

    public Lints getLints(MigrationVersion currentVersion) {
        return lintsHistory.getLints(currentVersion);
    }
}
