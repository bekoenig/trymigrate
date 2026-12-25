package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting table or materialized view storage options that disable autovacuum
 * ({@code autovacuum_enabled = false}, {@code off}, or {@code 0}, optionally for
 * {@code toast.autovacuum_enabled}).
 * <p>
 * Disabling autovacuum stops dead-tuple cleanup and transaction ID freezing for the table, causing
 * bloat, index degradation, and eventually transaction ID wraparound risk. Tune autovacuum cost or
 * scale-factor parameters for busy tables instead of turning autovacuum off.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE orders SET (autovacuum_enabled = false);
 * ALTER TABLE orders SET (toast.autovacuum_enabled = off);
 * CREATE TABLE staging_events (id bigint) WITH (autovacuum_enabled = false);
 * }</pre>
 * Setting {@code autovacuum_enabled = true}, resetting the option, and tuning thresholds are
 * accepted.
 */
public class DisableAutovacuumLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.DisableAutovacuumLinter";

    private static final Pattern TABLE_DDL = Pattern.compile(
            "^\\s*(?:CREATE|ALTER)\\s+"
                    + "(?:(?:(?:GLOBAL|LOCAL|PRIVATE)\\s+)?(?:TEMP|TEMPORARY)\\s+"
                    + "|(?:UNLOGGED|MEMORY|CACHED|TEXT)\\s+)?"
                    + "(?:TABLE|MATERIALIZED\\s+VIEW)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern AUTOVACUUM_DISABLED = Pattern.compile(
            "\\b(?:toast\\s*\\.\\s*)?autovacuum_enabled\\s*(?:=\\s*|\\s+)"
                    + "(?:FALSE|OFF|0)\\b",
            Pattern.CASE_INSENSITIVE);

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.medium;
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        String statement = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.maskCommentsAndStrings(sql));
        if (statement.isBlank() || !TABLE_DDL.matcher(statement).find()) {
            return List.of();
        }
        Matcher disabled = AUTOVACUUM_DISABLED.matcher(statement);
        if (disabled.find()) {
            return List.of(new ScriptLint(
                    "Disabling autovacuum causes table bloat and transaction ID wraparound risk; "
                            + "tune autovacuum parameters instead"));
        }
        return List.of();
    }

}
