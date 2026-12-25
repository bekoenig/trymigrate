package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.BaseLinterProvider;
import schemacrawler.tools.lint.LintCollector;

import java.io.Serial;

/**
 * SchemaCrawler linter provider for PostgreSQL {@code SECURITY DEFINER} routines without a fixed
 * {@code search_path}.
 */
public class SecurityDefinerLinterProvider extends BaseLinterProvider {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider.
     */
    public SecurityDefinerLinterProvider() {
        super(SecurityDefinerLinter.ID);
    }

    @Override
    public BaseLinter newLinter(LintCollector lintCollector) {
        return new SecurityDefinerLinter(getPropertyName(), lintCollector);
    }

}
