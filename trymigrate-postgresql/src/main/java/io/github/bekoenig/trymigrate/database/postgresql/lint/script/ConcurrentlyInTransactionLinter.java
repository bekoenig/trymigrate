package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PostgreSQL linter detecting operations that use {@code CONCURRENTLY} inside an explicit
 * transaction block.
 * <p>
 * {@code CREATE INDEX CONCURRENTLY}, {@code DROP INDEX CONCURRENTLY},
 * {@code REINDEX ... CONCURRENTLY}, and {@code ALTER TABLE ... DETACH PARTITION CONCURRENTLY}
 * cannot run inside a transaction. When a migration contains an explicit {@code BEGIN} or
 * {@code START TRANSACTION} before one of these statements, the statement fails at runtime and can
 * leave invalid indexes behind. Flyway migrations that use these statements also need to disable
 * Flyway's transaction wrapper (for example with {@code executeInTransaction=false}), although this
 * script linter can only see explicit transaction statements in the SQL script itself.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * BEGIN;
 * CREATE INDEX CONCURRENTLY idx_orders_status ON orders (status);
 * COMMIT;
 *
 * START TRANSACTION;
 * DROP INDEX CONCURRENTLY IF EXISTS idx_orders_status;
 * COMMIT;
 * }</pre>
 * The same statements outside an explicit transaction block are accepted.
 */
public class ConcurrentlyInTransactionLinter
        implements TrymigrateScriptLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.ConcurrentlyInTransactionLinter";

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.high;
    }

    @Override
    public List<ScriptLint> lint(List<String> statements) {
        List<ScriptLint> findings = new ArrayList<>();
        boolean inTransaction = false;
        for (String sql : statements) {
            String normalized = SqlStatementText.normalize(sql);
            List<SqlStatementText.Token> topLevelTokens = SqlStatementText.tokenize(normalized)
                    .stream()
                    .filter(token -> token.depth() == 0)
                    .toList();
            if (topLevelTokens.isEmpty()) {
                continue;
            }

            List<String> words = topLevelTokens.stream()
                    .filter(SqlStatementText.Token::word)
                    .map(token -> token.text().toUpperCase(Locale.ROOT))
                    .toList();
            if (words.isEmpty()) {
                continue;
            }

            if (startsTransaction(words)) {
                inTransaction = true;
                continue;
            }
            if (endsTransaction(words)) {
                inTransaction = words.contains("CHAIN");
                continue;
            }
            if (inTransaction && usesTransactionRestrictedConcurrently(normalized, words)) {
                findings.add(new ScriptLint(
                        "CONCURRENTLY cannot run inside an explicit transaction block"));
            }
        }
        return findings;
    }

    private static boolean startsTransaction(List<String> words) {
        String first = words.get(0);
        if ("START".equals(first)) {
            return words.size() > 1 && "TRANSACTION".equals(words.get(1));
        }
        if (!"BEGIN".equals(first)) {
            return false;
        }
        if (words.size() > 1) {
            String second = words.get(1);
            if ("ATOMIC".equals(second) || "TRY".equals(second) || "CATCH".equals(second)) {
                return false;
            }
        }
        return !words.contains("END");
    }

    private static boolean endsTransaction(List<String> words) {
        String first = words.get(0);
        if ("COMMIT".equals(first)) {
            return true;
        }
        if ("END".equals(first)) {
            return true;
        }
        if ("ABORT".equals(first)) {
            return true;
        }
        if ("ROLLBACK".equals(first)) {
            return !words.contains("TO");
        }
        return false;
    }

    private static boolean usesTransactionRestrictedConcurrently(String normalized,
                                                                 List<String> words) {
        if (!SqlStatementText.hasTopLevelKeyword(normalized, "CONCURRENTLY")) {
            return false;
        }
        String first = words.get(0);
        if ("REINDEX".equals(first)) {
            return true;
        }
        if ("CREATE".equals(first)) {
            return words.subList(0, Math.min(words.size(), 4)).contains("INDEX");
        }
        if ("DROP".equals(first)) {
            return words.size() > 1 && "INDEX".equals(words.get(1));
        }
        if ("ALTER".equals(first)) {
            return SqlStatementText.hasTopLevelPhrase(normalized, "DETACH", "PARTITION");
        }
        return false;
    }

}
