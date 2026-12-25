package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.BaseLinterProvider;
import schemacrawler.tools.lint.LintCollector;

import java.io.Serial;

/**
 * SchemaCrawler linter provider for PostgreSQL privileges granted to {@code PUBLIC}.
 */
public class PublicPrivilegeLinterProvider extends BaseLinterProvider {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider.
     */
    public PublicPrivilegeLinterProvider() {
        super(PublicPrivilegeLinter.ID);
    }

    @Override
    public BaseLinter newLinter(LintCollector lintCollector) {
        return new PublicPrivilegeLinter(getPropertyName(), lintCollector);
    }

}
