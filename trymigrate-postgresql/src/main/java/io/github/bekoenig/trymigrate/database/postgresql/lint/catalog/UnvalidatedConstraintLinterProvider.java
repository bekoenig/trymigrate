package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.BaseLinterProvider;
import schemacrawler.tools.lint.LintCollector;

import java.io.Serial;

/**
 * SchemaCrawler linter provider for unvalidated PostgreSQL constraints.
 */
public class UnvalidatedConstraintLinterProvider extends BaseLinterProvider {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider.
     */
    public UnvalidatedConstraintLinterProvider() {
        super(UnvalidatedConstraintLinter.ID);
    }

    @Override
    public BaseLinter newLinter(LintCollector lintCollector) {
        return new UnvalidatedConstraintLinter(getPropertyName(), lintCollector);
    }

}
