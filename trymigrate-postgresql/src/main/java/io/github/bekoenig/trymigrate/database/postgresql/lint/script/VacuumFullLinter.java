package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

/**
 * PostgreSQL linter detecting table-rewriting maintenance commands that hold an
 * {@code ACCESS EXCLUSIVE} lock for the duration of a full table and index rewrite.
 * <p>
 * {@code VACUUM FULL} rewrites the table into a new file and {@code CLUSTER} rewrites it in index
 * order. Both block reads and writes for the whole operation, which is unacceptable during an
 * online migration; prefer regular {@code VACUUM}, {@code CREATE INDEX CONCURRENTLY}, or
 * partitioning/rollout strategies for large tables.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * VACUUM FULL orders;
 * VACUUM (FULL, ANALYZE) order_items;
 * CLUSTER orders USING idx_orders_customer;
 * }</pre>
 * Regular {@code VACUUM orders}, {@code VACUUM (ANALYZE) orders}, and the metadata-only
 * {@code ALTER TABLE orders CLUSTER ON idx_orders_customer} are accepted.
 */
public class VacuumFullLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.VacuumFullLinter";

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
        String normalized = SqlStatementText.normalize(sql);
        String keyword = SqlStatementText.firstStatementKeyword(normalized);
        if ("VACUUM".equals(keyword)) {
            boolean full = SqlStatementText.tokenize(normalized).stream()
                    .anyMatch(token -> token.isWord("FULL"));
            if (full) {
                return List.of(new ScriptLint(
                        "VACUUM FULL rewrites the table under an ACCESS EXCLUSIVE lock"));
            }
            return List.of();
        }
        if ("CLUSTER".equals(keyword)) {
            return List.of(new ScriptLint(
                    "CLUSTER rewrites the table under an ACCESS EXCLUSIVE lock"));
        }
        return List.of();
    }

}
