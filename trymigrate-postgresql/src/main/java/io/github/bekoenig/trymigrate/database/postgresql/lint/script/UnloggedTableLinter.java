package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting creation of {@code UNLOGGED} tables in migrations.
 * <p>
 * Unlogged tables skip the write-ahead log: their contents are truncated after an unclean shutdown
 * and they are not replicated to physical standbys. They are useful only for transient,
 * rebuildable data. Durable application tables should be logged; if the table is intentionally
 * disposable, document and isolate it outside durable domain migrations.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE UNLOGGED TABLE import_staging (id bigint, payload jsonb);
 * CREATE UNLOGGED TABLE IF NOT EXISTS session_cache (session_id text PRIMARY KEY);
 * }</pre>
 * Regular {@code CREATE TABLE} and temporary tables ({@code CREATE TEMP TABLE}) are accepted.
 * Changing an existing table with {@code ALTER TABLE ... SET UNLOGGED} is reported by
 * {@link TableStorageChangeLinter}.
 */
public class UnloggedTableLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.UnloggedTableLinter";

    private static final Pattern CREATE_UNLOGGED_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+UNLOGGED\\s+TABLE\\b", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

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
        if (CREATE_UNLOGGED_TABLE.matcher(statement).find()) {
            return List.of(new ScriptLint(
                    "UNLOGGED tables are truncated after crash and are not replicated"));
        }
        return List.of();
    }

}
