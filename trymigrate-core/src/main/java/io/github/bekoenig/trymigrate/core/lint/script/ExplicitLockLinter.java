package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;

/**
 * Default linter detecting explicit lock statements in migrations.
 * <p>
 * {@code LOCK TABLE}/{@code LOCK TABLES}, Oracle {@code LOCK INSTANCE FOR BACKUP}, and MySQL
 * {@code FLUSH TABLES ... WITH READ LOCK}/{@code FOR EXPORT} acquire locks across the migration
 * script instead of for a single statement. Because Flyway already wraps migrations in a
 * transaction where supported, explicit locks can hold out other sessions for the remainder of the
 * migration or deadlock with application traffic.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * LOCK TABLE orders IN ACCESS EXCLUSIVE MODE;
 * LOCK TABLES orders WRITE, order_items READ;
 * LOCK INSTANCE FOR BACKUP;
 * FLUSH TABLES orders WITH READ LOCK;
 * FLUSH TABLES orders FOR EXPORT;
 * }</pre>
 * {@code UNLOCK TABLES}, regular transactional DML, and row-level locking clauses in queries are
 * not reported by this rule.
 */
public class ExplicitLockLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.ExplicitLockLinter";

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
        if (statement.isBlank()) {
            return List.of();
        }
        String normalized = SqlStatementText.normalize(statement);
        List<String> words = SqlStatementText.tokenize(normalized).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        if (words.isEmpty()) {
            return List.of();
        }
        if ("LOCK".equals(words.get(0)) && words.size() > 1) {
            String next = words.get(1);
            if ("TABLE".equals(next) || "TABLES".equals(next)) {
                return List.of(new ScriptLint(
                        "Explicit lock statement LOCK " + next + " holds locks through the migration"));
            }
            if ("INSTANCE".equals(next)) {
                return List.of(new ScriptLint(
                        "Explicit lock statement LOCK INSTANCE holds locks through the migration"));
            }
        }
        if ("FLUSH".equals(words.get(0)) && words.size() > 1 && "TABLES".equals(words.get(1))) {
            if (SqlStatementText.hasTopLevelPhrase(normalized, "WITH", "READ", "LOCK")
                    || SqlStatementText.hasTopLevelPhrase(normalized, "FOR", "EXPORT")) {
                return List.of(new ScriptLint(
                        "FLUSH TABLES with a lock/export clause blocks concurrent writes during the migration"));
            }
        }
        return List.of();
    }

}
