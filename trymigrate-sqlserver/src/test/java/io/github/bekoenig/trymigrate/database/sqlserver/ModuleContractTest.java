package io.github.bekoenig.trymigrate.database.sqlserver;

import io.github.bekoenig.trymigrate.testkit.DatabaseModule;
import io.github.bekoenig.trymigrate.testkit.DatabaseModuleContractTest;

class ModuleContractTest extends DatabaseModuleContractTest {

    @Override
    protected DatabaseModule module() {
        return new DatabaseModule(
                "io.github.bekoenig.trymigrate.database.sqlserver", TrymigrateSQLServerPlugin.class);
    }

}
