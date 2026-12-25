package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.BaseLinterProvider;
import schemacrawler.tools.lint.LintCollector;

import java.io.Serial;

/**
 * SchemaCrawler linter provider for PostgreSQL tables with disabled row level security policies.
 */
public class DisabledRowLevelSecurityLinterProvider extends BaseLinterProvider {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider.
     */
    public DisabledRowLevelSecurityLinterProvider() {
        super(DisabledRowLevelSecurityLinter.ID);
    }

    @Override
    public BaseLinter newLinter(LintCollector lintCollector) {
        return new DisabledRowLevelSecurityLinter(getPropertyName(), lintCollector);
    }

}
