package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.BaseLinterProvider;
import schemacrawler.tools.lint.LintCollector;

import java.io.Serial;

/**
 * SchemaCrawler linter provider for unpopulated PostgreSQL materialized views.
 */
public class UnpopulatedMaterializedViewLinterProvider extends BaseLinterProvider {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider.
     */
    public UnpopulatedMaterializedViewLinterProvider() {
        super(UnpopulatedMaterializedViewLinter.ID);
    }

    @Override
    public BaseLinter newLinter(LintCollector lintCollector) {
        return new UnpopulatedMaterializedViewLinter(getPropertyName(), lintCollector);
    }

}
