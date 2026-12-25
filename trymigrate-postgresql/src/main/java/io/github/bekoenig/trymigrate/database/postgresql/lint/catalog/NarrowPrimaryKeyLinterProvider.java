package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.BaseLinterProvider;
import schemacrawler.tools.lint.LintCollector;

import java.io.Serial;

/**
 * SchemaCrawler linter provider for narrow PostgreSQL primary key integer types.
 */
public class NarrowPrimaryKeyLinterProvider extends BaseLinterProvider {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider.
     */
    public NarrowPrimaryKeyLinterProvider() {
        super(NarrowPrimaryKeyLinter.ID);
    }

    @Override
    public BaseLinter newLinter(LintCollector lintCollector) {
        return new NarrowPrimaryKeyLinter(getPropertyName(), lintCollector);
    }

}
