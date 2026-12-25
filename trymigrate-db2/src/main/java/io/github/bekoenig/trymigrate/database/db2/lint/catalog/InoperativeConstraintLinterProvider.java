package io.github.bekoenig.trymigrate.database.db2.lint.catalog;

import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.BaseLinterProvider;
import schemacrawler.tools.lint.LintCollector;

import java.io.Serial;

/**
 * SchemaCrawler linter provider for DB2 inoperative constraints.
 */
public class InoperativeConstraintLinterProvider extends BaseLinterProvider {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider.
     */
    public InoperativeConstraintLinterProvider() {
        super(InoperativeConstraintLinter.ID);
    }

    @Override
    public BaseLinter newLinter(LintCollector lintCollector) {
        return new InoperativeConstraintLinter(getPropertyName(), lintCollector);
    }

}
