package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;

/**
 * PostgreSQL linter detecting {@code ALTER TABLE ... DISABLE TRIGGER} statements.
 * <p>
 * Disabling triggers suppresses audit logging, integrity checks, or derived data maintenance.
 * Leave triggers enabled or, if an operational bypass is truly required, make it explicit and
 * temporary outside the migration.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE orders DISABLE TRIGGER trg_orders_audit;
 * ALTER TABLE orders DISABLE TRIGGER USER;
 * }</pre>
 * Re-enabling triggers is accepted:
 * <pre>{@code
 * ALTER TABLE orders ENABLE TRIGGER trg_orders_audit;
 * }</pre>
 */
public class DisableTriggerLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.DisableTriggerLinter";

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
        boolean altersTable = topLevelWords.size() >= 2
                && "ALTER".equals(topLevelWords.get(0))
                && "TABLE".equals(topLevelWords.get(1));
        if (altersTable && SqlStatementText.hasTopLevelPhrase(normalized, "DISABLE", "TRIGGER")) {
            return List.of(new ScriptLint("Disabling triggers: ALTER TABLE ... DISABLE TRIGGER"));
        }
        return List.of();
    }

}
