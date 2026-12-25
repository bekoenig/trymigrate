package io.github.bekoenig.trymigrate.core.internal.lint.script;

import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult;
import org.flywaydb.core.api.MigrationVersion;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Stores script lints grouped by the migration version which produced them.
 */
public class ScriptLintsHistory {

    private final Map<MigrationVersion, List<ScriptLintResult>> lints = new TreeMap<>();

    public void put(MigrationVersion migrationVersion, List<ScriptLintResult> results) {
        lints.put(migrationVersion, List.copyOf(results));
    }

    public Map<MigrationVersion, List<ScriptLintResult>> lintsByOrigin(MigrationVersion source,
                                                                       MigrationVersion target) {
        Map<MigrationVersion, List<ScriptLintResult>> result = new LinkedHashMap<>();
        lints.forEach((version, versionLints) -> {
            if (version.isNewerThan(source) && !version.isNewerThan(target) && !versionLints.isEmpty()) {
                result.put(version, versionLints);
            }
        });
        return result;
    }

}
