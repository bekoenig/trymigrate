package io.github.bekoenig.trymigrate.core.internal.lint;

import io.github.bekoenig.trymigrate.core.TrymigrateCatalogAttributes;
import io.github.bekoenig.trymigrate.core.internal.lint.config.RestrictedPattern;
import io.github.bekoenig.trymigrate.core.internal.lint.config.LintersBuilder;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintsReporter;
import org.flywaydb.core.api.MigrationVersion;
import schemacrawler.schema.Catalog;
import schemacrawler.tools.command.lint.options.LintOptions;
import schemacrawler.tools.lint.Lint;
import schemacrawler.tools.lint.Linters;
import schemacrawler.tools.lint.Lints;
import us.fatehi.utility.datasource.DatabaseConnectionSources;

import java.io.Serializable;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LintProcessor {

    private final LintPatterns excludedLintPatterns;
    private final List<TrymigrateLintersConfigurer> lintersConfigurers;
    private final LintsHistory lintsHistory;
    private final List<TrymigrateLintsReporter> lintsReporters;
    private final LintOptions lintOptions;
    private final LintsVerifier lintsVerifier;

    public LintProcessor(LintPatterns excludedLintPatterns,
                         List<TrymigrateLintersConfigurer> lintersConfigurers,
                         LintsHistory lintsHistory,
                         List<TrymigrateLintsReporter> lintsReporters,
                         LintOptions lintOptions,
                         LintsVerifier lintsVerifier) {
        this.excludedLintPatterns = excludedLintPatterns;
        this.lintersConfigurers = lintersConfigurers;
        this.lintsHistory = lintsHistory;
        this.lintsReporters = lintsReporters;
        this.lintOptions = lintOptions;
        this.lintsVerifier = lintsVerifier;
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

    public boolean isAnalysed(MigrationVersion migrationVersion) {
        return lintsHistory.isAnalysed(migrationVersion);
    }

    public void verify(MigrationVersion lastVersion, MigrationVersion currentVersion,
                       LintPatterns suppressedLintPatterns) {
        lintsVerifier.verify(lintsHistory.diffLints(lastVersion, currentVersion), suppressedLintPatterns);
    }

    public void verifyEach(MigrationVersion from, MigrationVersion currentTarget,
                           LintPatterns allVersionLintPatterns,
                           Map<MigrationVersion, LintPatterns> versionLintPatterns) {
        List<MigrationVersion> versions = lintsHistory.getAnalyzedVersions().stream()
                .filter(version -> version.isNewerThan(from) && !version.isNewerThan(currentTarget))
                .distinct()
                .sorted()
                .toList();

        Map<Lint<? extends Serializable>, MigrationVersion> toleratedAt = new HashMap<>();
        MigrationVersion previous = from;
        for (MigrationVersion version : versions) {
            Lints diff = lintsHistory.diffLints(previous, version);
            LintPatterns allowed = versionLintPatterns
                    .getOrDefault(version, LintPatterns.EMPTY)
                    .plus(allVersionLintPatterns);

            for (Map.Entry<Lint<? extends Serializable>, MigrationVersion> entry
                    : new ArrayList<>(toleratedAt.entrySet())) {
                Lint<? extends Serializable> lint = entry.getKey();
                if (!lintsHistory.getLints(version).getLints().contains(lint)) {
                    toleratedAt.remove(lint);
                } else if (allowed.matches(lint)) {
                    toleratedAt.put(lint, version);
                } else {
                    lintsVerifier.verifyNotPersisted(entry.getValue(), version, lint);
                }
            }

            diff.getLints().stream()
                    .filter(allowed::matches)
                    .forEach(lint -> toleratedAt.put(lint, version));

            lintsVerifier.verify(version, diff, allowed);
            previous = version;
        }
    }

    public Lints getLints(MigrationVersion currentVersion) {
        return lintsHistory.getLints(currentVersion);
    }
}
