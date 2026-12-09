package io.github.bekoenig.trymigrate.core.internal.migrate;

import io.github.bekoenig.trymigrate.core.internal.catalog.CatalogFactory;
import io.github.bekoenig.trymigrate.core.internal.database.DatabaseDecorator;
import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.internal.lint.LintProcessor;
import io.github.bekoenig.trymigrate.core.internal.migrate.callback.DataLoader;
import io.github.bekoenig.trymigrate.core.internal.migrate.callback.SchemaLinter;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerificationScope;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateCatalogExporter;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateDataLoader;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateFlywayCustomizer;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.migration.JavaMigration;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.extension.ExtensionContext;
import schemacrawler.schema.Catalog;
import schemacrawler.tools.lint.Lints;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateFlywayCustomizer.addCallbacks;
import static io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateFlywayCustomizer.addJavaMigrations;
import static org.flywaydb.core.api.MigrationVersion.EMPTY;
import static org.flywaydb.core.api.MigrationVersion.fromVersion;

public class MigrateProcessor implements ExtensionContext.Store.CloseableResource, AutoCloseable {

    private final DatabaseDecorator database;
    private final List<TrymigrateFlywayCustomizer> flywayCustomizers;
    private final List<Callback> callbacks;
    private final List<JavaMigration> javaMigrations;
    private final List<TrymigrateDataLoader> dataLoaders;
    private final List<TrymigrateCatalogExporter> catalogExporters;
    private final CatalogFactory catalogFactory;
    private final LintProcessor lintProcessor;
    private final TrymigrateVerificationScope verificationScope;

    private DataSource dataSource;
    private Catalog catalog;
    private MigrationVersion currentTarget;

    public MigrateProcessor(DatabaseDecorator database,
                            List<TrymigrateFlywayCustomizer> flywayCustomizers, List<Callback> callbacks,
                            List<JavaMigration> javaMigrations, List<TrymigrateDataLoader> dataLoaders,
                            List<TrymigrateCatalogExporter> catalogExporters,
                            CatalogFactory catalogFactory, LintProcessor lintProcessor,
                            TrymigrateVerificationScope verificationScope) {
        this.database = database;
        this.flywayCustomizers = flywayCustomizers;
        this.callbacks = callbacks;
        this.javaMigrations = javaMigrations;
        this.dataLoaders = dataLoaders;
        this.catalogExporters = catalogExporters;
        this.catalogFactory = catalogFactory;
        this.lintProcessor = lintProcessor;
        this.verificationScope = verificationScope;

        initialize();
    }

    private void initialize() {
        database.prepare();

        Flyway flyway = getConfiguration().load();
        flyway.info();
        dataSource = flyway.getConfiguration().getDataSource();

        // assume empty as the initial version
        currentTarget = EMPTY;
    }

    private FluentConfiguration getConfiguration() {
        FluentConfiguration fluentConfiguration = new FluentConfiguration();
        flywayCustomizers.forEach(x -> x.accept(fluentConfiguration));
        if (database.isDefined()) {
            fluentConfiguration.dataSource(
                    database.getJdbcUrl(),
                    database.getUsername(),
                    database.getPassword());
        }
        addCallbacks(fluentConfiguration, callbacks);
        addJavaMigrations(fluentConfiguration, javaMigrations);
        return fluentConfiguration;
    }

    public void migrate(MigrationVersion target, List<String> resources, boolean cleanBefore,
                        LintPatterns allVersionLintPatterns,
                        Map<MigrationVersion, LintPatterns> versionedLintPatterns) {
        MigrationVersion from = cleanBefore ? EMPTY : currentTarget;
        MigrationVersion to = target != null ? target : MigrationVersion.LATEST;
        validateVersionedAllowances(from, to, versionedLintPatterns);

        FluentConfiguration fluentConfiguration = getConfiguration();
        if (target != null) {
            fluentConfiguration.target(target);
        }
        addCallbacks(fluentConfiguration, List.of(
                new SchemaLinter(catalogFactory, catalog -> this.catalog = catalog, lintProcessor),
                new DataLoader(database, dataLoaders, target, resources)));

        Flyway flyway = fluentConfiguration.load();

        if (cleanBefore) {
            flyway.clean();
        }

        MigrationVersion lastTarget = currentTarget;
        MigrateResult migrate = flyway.migrate();
        // target schema version of result is null when current version matches target version
        currentTarget = fromVersion(Objects.requireNonNullElse(migrate.targetSchemaVersion,
                migrate.initialSchemaVersion));
        // throw exception when current version is above target (only happens on database reuse)
        if (currentTarget.isNewerThan(flyway.getConfiguration().getTarget())) {
            throw new IllegalStateException("Schema version " + currentTarget +
                    " is newer than target " + flyway.getConfiguration().getTarget() +
                    " for test.");
        }

        if (currentTarget.isNewerThan(lastTarget)) {
            if (migrate.getSuccessfulMigrations().isEmpty()) {
                throw new IllegalStateException("Schema is at version " + currentTarget +
                        ", but no migrations were applied after the last target version " + lastTarget +
                        ". This issue typically occurs when reusing the schema after a previous test.");
            }

            // verify lints only for a newer target
            if (verificationScope == TrymigrateVerificationScope.EVERY_MIGRATION) {
                lintProcessor.verifyEach(from, currentTarget, allVersionLintPatterns,
                        versionedLintPatterns);
            } else {
                lintProcessor.verify(lastTarget, currentTarget, allVersionLintPatterns);
            }
        }
    }

    private void validateVersionedAllowances(MigrationVersion from, MigrationVersion to,
                                             Map<MigrationVersion, LintPatterns> versionedLintPatterns) {
        validateVersionedAllowances(verificationScope, from, to, versionedLintPatterns);
    }

    static void validateVersionedAllowances(TrymigrateVerificationScope scope,
                                            MigrationVersion from, MigrationVersion to,
                                            Map<MigrationVersion, LintPatterns> versionedLintPatterns) {
        if (versionedLintPatterns.isEmpty()) {
            return;
        }
        if (scope != TrymigrateVerificationScope.EVERY_MIGRATION) {
            throw new IllegalStateException("Versioned @TrymigrateSuppressLint requires "
                    + "scope = TrymigrateVerificationScope.EVERY_MIGRATION.");
        }
        for (MigrationVersion version : versionedLintPatterns.keySet()) {
            if (!version.isNewerThan(from) || version.isNewerThan(to)) {
                throw new IllegalStateException("Versioned @TrymigrateSuppressLint for version "
                        + version + " does not apply to this migration step ("
                        + from + ", " + to + "]. A versioned allowance must lie within the "
                        + "migration step and is bound to the test that first reaches the version.");
            }
        }
    }

    public Lints getLints() {
        return lintProcessor.getLints(currentTarget);
    }

    public DataSource getDataSource() {
        return dataSource;
    }

    public Catalog getCatalog() {
        return catalog;
    }

    public void close() {
        if (catalog != null) {
            catalogExporters.forEach(exporter -> exporter.export(catalog));
        }

        if (Objects.nonNull(database)) {
            database.dispose();
        }
    }
}
