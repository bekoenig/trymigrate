package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.BaseLinterProvider;
import schemacrawler.tools.lint.LintCollector;

import java.io.Serial;

/**
 * SchemaCrawler linter provider for PostgreSQL UUID primary keys with random UUID v4 defaults.
 */
public class RandomUuidPrimaryKeyLinterProvider extends BaseLinterProvider {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider.
     */
    public RandomUuidPrimaryKeyLinterProvider() {
        super(RandomUuidPrimaryKeyLinter.ID);
    }

    @Override
    public BaseLinter newLinter(LintCollector lintCollector) {
        return new RandomUuidPrimaryKeyLinter(getPropertyName(), lintCollector);
    }

}
