package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting {@code CREATE [UNIQUE] INDEX} statements without
 * {@code CONCURRENTLY}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE INDEX idx_orders_status ON orders (status);
 * CREATE UNIQUE INDEX ux_customers_email ON customers (email);
 * }</pre>
 * Using {@code CREATE INDEX CONCURRENTLY} is accepted.
 */
public class CreateIndexWithoutConcurrentlyLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.CreateIndexWithoutConcurrentlyLinter";

    private static final Pattern CREATE_INDEX = Pattern.compile(
            "^\\s*CREATE\\s+(?:UNIQUE\\s+)?INDEX\\s+([\\s\\S]+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONCURRENTLY = Pattern.compile(
            "^CONCURRENTLY\\b", Pattern.CASE_INSENSITIVE);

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
        String normalized = SqlStatementText.normalize(sql).trim();
        Matcher matcher = CREATE_INDEX.matcher(normalized);
        if (matcher.find() && !CONCURRENTLY.matcher(matcher.group(1).trim()).find()) {
            return List.of(new ScriptLint("CREATE INDEX without CONCURRENTLY locks writes"));
        }
        return List.of();
    }

}
