package io.github.bekoenig.trymigrate.database.db2.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter;
import io.github.bekoenig.trymigrate.database.db2.TrymigrateDb2Plugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * DB2 linter requiring every {@code RUNSTATS} execution to be the first executable statement of a
 * migration script. Only comments and whitespace may precede it. In DB2, {@code RUNSTATS} is a
 * utility command rather than a SQL statement; SQL migrations executed via JDBC/Flyway must invoke
 * it through {@code CALL SYSPROC.ADMIN_CMD('RUNSTATS ...')}. Bare {@code RUNSTATS} command syntax
 * is also recognized for defense-in-depth, but is not executable as standalone SQL through JDBC.
 * <p>
 * Example that is flagged (only comments and whitespace may precede the call):
 * <pre>{@code
 * SET CURRENT SCHEMA example_schema;
 * CALL SYSPROC.ADMIN_CMD('RUNSTATS ON TABLE example_entity1');
 * }</pre>
 * The same finding is reported for a bare {@code RUNSTATS ON TABLE example_entity1} statement after
 * a preceding executable statement.
 */
public class RunstatsPlacementLinter implements TrymigrateScriptLinter, TrymigrateDb2Plugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.db2.lint.script.RunstatsPlacementLinter";

    /**
     * Configuration key to enable or disable detection of
     * {@code CALL SYSPROC.ADMIN_CMD('RUNSTATS ...')}.
     */
    public static final String CONFIG_DETECT_ADMIN_CMD = "detectAdminCmd";

    private boolean detectAdminCmd = true;

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.high;
    }

    @Override
    public void configure(Map<String, Object> config) {
        if (config == null) {
            return;
        }
        Object value = config.containsKey(CONFIG_DETECT_ADMIN_CMD)
                ? config.get(CONFIG_DETECT_ADMIN_CMD)
                : config.get("detectAdminCommand");
        if (value != null) {
            detectAdminCmd = Boolean.parseBoolean(String.valueOf(value));
        }
    }

    @Override
    public List<ScriptLint> lint(List<String> statements) {
        List<ScriptLint> findings = new ArrayList<>();
        int firstExecutableIndex = -1;
        for (int index = 0; index < statements.size(); index++) {
            String statement = statements.get(index);
            if (!SqlStatementText.hasExecutableContent(statement)) {
                continue;
            }
            if (firstExecutableIndex < 0) {
                firstExecutableIndex = index;
            }
            if (UtilityStatementSupport.isCommand(statement, "RUNSTATS", detectAdminCmd)
                    && index != firstExecutableIndex) {
                findings.add(new ScriptLint(
                        "RUNSTATS must be the first executable statement; only comments and whitespace are allowed before it"));
            }
        }
        return findings;
    }

}
