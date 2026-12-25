package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.BaseLinterProvider;
import schemacrawler.tools.lint.LintCollector;

import java.io.Serial;

/**
 * SchemaCrawler linter provider for PostgreSQL partitioned tables without partitions.
 */
public class PartitionedTableWithoutPartitionsLinterProvider extends BaseLinterProvider {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the provider.
     */
    public PartitionedTableWithoutPartitionsLinterProvider() {
        super(PartitionedTableWithoutPartitionsLinter.ID);
    }

    @Override
    public BaseLinter newLinter(LintCollector lintCollector) {
        return new PartitionedTableWithoutPartitionsLinter(getPropertyName(), lintCollector);
    }

}
