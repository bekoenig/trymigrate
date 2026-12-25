package io.github.bekoenig.trymigrate.core.internal.migrate.callback;

import io.github.bekoenig.trymigrate.core.internal.catalog.CatalogFactory;
import io.github.bekoenig.trymigrate.core.internal.lint.LintProcessor;
import io.github.bekoenig.trymigrate.core.internal.lint.catalog.RestrictedPattern;
import io.github.bekoenig.trymigrate.core.TrymigrateCatalogAttributes;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import schemacrawler.schema.Catalog;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Flyway callback that crawls managed schemas into a {@link Catalog} and runs catalog lints
 * after each applied migration.
 */
public class CatalogLinter implements Callback {

    private final CatalogFactory catalogFactory;
    private final Consumer<Catalog> catalogCache;
    private final LintProcessor lintProcessor;

    public CatalogLinter(CatalogFactory catalogFactory, Consumer<Catalog> catalogCache, LintProcessor lintProcessor) {
        this.catalogFactory = catalogFactory;
        this.catalogCache = catalogCache;
        this.lintProcessor = lintProcessor;
    }

    @Override
    public boolean supports(Event event, Context context) {
        return event == Event.AFTER_EACH_MIGRATE && !lintProcessor.isAnalysed(context.getMigrationInfo().getVersion());
    }

    @Override
    public boolean canHandleInTransaction(Event event, Context context) {
        return false;
    }

    @Override
    public void handle(Event event, Context context) {
        String defaultSchema = ContextSupport.resolveDefaultSchema(context);

        Set<String> schemas = new HashSet<>(List.of(context.getConfiguration().getSchemas()));
        schemas.add(defaultSchema);

        Catalog catalog = catalogFactory.crawl(context.getConnection(), schemas);
        catalog.setAttribute(TrymigrateCatalogAttributes.MIGRATION_VERSION,
                context.getMigrationInfo().getVersion().getVersion());
        catalog.setAttribute(TrymigrateCatalogAttributes.DEFAULT_SCHEMA, defaultSchema);

        catalogCache.accept(catalog);

        RestrictedPattern tablePattern = new RestrictedPattern(
                // include all tables from managed schemas
                "(.*\\.)?(" + String.join("|", schemas) + ")\\..*",
                // exclude history table
                "(.*\\.)?" + defaultSchema + "\\." + context.getConfiguration().getTable()
        );

        lintProcessor.lint(context.getConnection(), catalog, tablePattern);
    }

    @Override
    public String getCallbackName() {
        return getClass().getSimpleName();
    }

}
