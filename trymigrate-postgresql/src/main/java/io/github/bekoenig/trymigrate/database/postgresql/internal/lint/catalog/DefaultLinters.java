package io.github.bekoenig.trymigrate.database.postgresql.internal.lint.catalog;

import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.AutovacuumDisabledLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.AutovacuumDisabledLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.DisabledRowLevelSecurityLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.DisabledRowLevelSecurityLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.DisabledTriggerLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.DisabledTriggerLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.InvalidIndexLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.InvalidIndexLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.NarrowPrimaryKeyLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.NarrowPrimaryKeyLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.PartitionedTableWithoutPartitionsLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.PartitionedTableWithoutPartitionsLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.PublicPrivilegeLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.PublicPrivilegeLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.RandomUuidPrimaryKeyLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.RandomUuidPrimaryKeyLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.SecurityDefinerLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.SecurityDefinerLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.UnpopulatedMaterializedViewLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.UnpopulatedMaterializedViewLinterProvider;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.UnvalidatedConstraintLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.UnvalidatedConstraintLinterProvider;

/**
 * Registers the default PostgreSQL catalog linters.
 */
public class DefaultLinters implements TrymigrateLintersConfigurer, TrymigratePostgreSQLPlugin {

    @Override
    public void accept(TrymigrateLintersConfiguration configuration) {
        configuration
                .register(new InvalidIndexLinterProvider())
                .register(new UnvalidatedConstraintLinterProvider())
                .register(new SecurityDefinerLinterProvider())
                .register(new DisabledTriggerLinterProvider())
                .register(new PublicPrivilegeLinterProvider())
                .register(new UnpopulatedMaterializedViewLinterProvider())
                .register(new NarrowPrimaryKeyLinterProvider())
                .register(new RandomUuidPrimaryKeyLinterProvider())
                .register(new DisabledRowLevelSecurityLinterProvider())
                .register(new PartitionedTableWithoutPartitionsLinterProvider())
                .register(new AutovacuumDisabledLinterProvider())
                .configure(InvalidIndexLinter.ID)
                .configure(UnvalidatedConstraintLinter.ID)
                .configure(SecurityDefinerLinter.ID)
                .configure(DisabledTriggerLinter.ID)
                .configure(PublicPrivilegeLinter.ID)
                .configure(UnpopulatedMaterializedViewLinter.ID)
                .configure(NarrowPrimaryKeyLinter.ID)
                .configure(RandomUuidPrimaryKeyLinter.ID)
                .configure(DisabledRowLevelSecurityLinter.ID)
                .configure(PartitionedTableWithoutPartitionsLinter.ID)
                .configure(AutovacuumDisabledLinter.ID);
    }

}
