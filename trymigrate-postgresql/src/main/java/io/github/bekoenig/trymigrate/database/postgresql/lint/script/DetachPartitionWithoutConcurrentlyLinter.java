package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting {@code ALTER TABLE ... DETACH PARTITION} without
 * {@code CONCURRENTLY} or {@code FINALIZE}.
 * <p>
 * Detaching a partition without {@code CONCURRENTLY} takes an {@code ACCESS EXCLUSIVE} lock on the
 * partitioned table and can block all reads and writes while waiting for concurrent transactions.
 * Use {@code DETACH PARTITION ... CONCURRENTLY} outside a transaction, then use
 * {@code FINALIZE} only to complete an interrupted concurrent detach.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE orders DETACH PARTITION orders_2024;
 * ALTER TABLE app.orders DETACH PARTITION app.orders_2024;
 * }</pre>
 * {@code ALTER TABLE orders DETACH PARTITION orders_2024 CONCURRENTLY} and
 * {@code ALTER TABLE orders DETACH PARTITION orders_2024 FINALIZE} are accepted.
 */
public class DetachPartitionWithoutConcurrentlyLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.DetachPartitionWithoutConcurrentlyLinter";

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + SqlStatementText.QUALIFIED_IDENTIFIER + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.high;
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        String statement = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.maskCommentsAndStrings(sql));
        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (!alterTable.matches()) {
            return List.of();
        }
        List<ScriptLint> findings = new ArrayList<>();
        for (String action : SqlStatementText.splitTopLevel(alterTable.group(1), ',')) {
            String normalized = SqlStatementText.normalize(action);
            if (!SqlStatementText.hasTopLevelPhrase(normalized, "DETACH", "PARTITION")) {
                continue;
            }
            if (!SqlStatementText.hasTopLevelKeyword(normalized, "CONCURRENTLY")
                    && !SqlStatementText.hasTopLevelKeyword(normalized, "FINALIZE")) {
                findings.add(new ScriptLint(
                        "DETACH PARTITION without CONCURRENTLY takes an ACCESS EXCLUSIVE lock"));
            }
        }
        return findings;
    }

}
