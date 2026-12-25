package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;

/**
 * PostgreSQL linter detecting {@code DROP INDEX} statements without {@code CONCURRENTLY}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * DROP INDEX idx_orders_status;
 * DROP INDEX IF EXISTS idx_orders_status;
 * }</pre>
 * {@code DROP INDEX CONCURRENTLY idx_orders_status} is accepted.
 */
public class DropIndexWithoutConcurrentlyLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.DropIndexWithoutConcurrentlyLinter";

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
        List<String> topLevelWords = SqlStatementText.tokenize(normalized).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        if (topLevelWords.size() < 2
                || !"DROP".equals(topLevelWords.get(0))
                || !"INDEX".equals(topLevelWords.get(1))) {
            return List.of();
        }
        if (SqlStatementText.hasTopLevelKeyword(normalized, "CONCURRENTLY")) {
            return List.of();
        }
        return List.of(new ScriptLint("DROP INDEX without CONCURRENTLY takes a heavy lock on the table"));
    }

}
