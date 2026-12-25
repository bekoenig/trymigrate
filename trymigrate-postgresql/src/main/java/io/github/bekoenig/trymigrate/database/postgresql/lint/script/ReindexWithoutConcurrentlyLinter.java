package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

/**
 * PostgreSQL linter detecting {@code REINDEX} statements without {@code CONCURRENTLY}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * REINDEX INDEX idx_orders_status;
 * REINDEX TABLE orders;
 * }</pre>
 * {@code REINDEX INDEX CONCURRENTLY idx_orders_status} is accepted.
 */
public class ReindexWithoutConcurrentlyLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.ReindexWithoutConcurrentlyLinter";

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
        if (!"REINDEX".equalsIgnoreCase(keyword)) {
            return List.of();
        }
        if (SqlStatementText.hasTopLevelKeyword(normalized, "CONCURRENTLY")) {
            return List.of();
        }
        return List.of(new ScriptLint("REINDEX without CONCURRENTLY takes a heavy lock on the table or index"));
    }

}
