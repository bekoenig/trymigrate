package io.github.bekoenig.trymigrate.database.db2.internal.lint.catalog;

import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import io.github.bekoenig.trymigrate.database.db2.TrymigrateDb2Plugin;
import io.github.bekoenig.trymigrate.database.db2.lint.catalog.InoperativeConstraintLinter;
import io.github.bekoenig.trymigrate.database.db2.lint.catalog.InoperativeConstraintLinterProvider;
import io.github.bekoenig.trymigrate.database.db2.lint.catalog.InoperativeIndexLinter;
import io.github.bekoenig.trymigrate.database.db2.lint.catalog.InoperativeIndexLinterProvider;
import io.github.bekoenig.trymigrate.database.db2.lint.catalog.ReorgPendingLinter;
import io.github.bekoenig.trymigrate.database.db2.lint.catalog.ReorgPendingLinterProvider;

/**
 * Registers the default DB2 catalog linters.
 */
public class DefaultLinters implements TrymigrateLintersConfigurer, TrymigrateDb2Plugin {

    @Override
    public void accept(TrymigrateLintersConfiguration configuration) {
        configuration
                .register(new ReorgPendingLinterProvider())
                .register(new InoperativeIndexLinterProvider())
                .register(new InoperativeConstraintLinterProvider())
                .configure(ReorgPendingLinter.ID)
                .configure(InoperativeIndexLinter.ID)
                .configure(InoperativeConstraintLinter.ID);
    }

}
