package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Set;

/**
 * Default linter detecting explicit transaction control statements inside migrations
 * ({@code BEGIN}, {@code START TRANSACTION}, {@code COMMIT}, {@code END}, {@code ROLLBACK},
 * {@code ABORT}, {@code SAVEPOINT}, {@code RELEASE SAVEPOINT}).
 * <p>
 * Flyway already manages the transaction boundary of a migration. Explicit transaction control
 * can prematurely commit partial DDL, interact badly with databases that already wrap the script,
 * or leave nested savepoints that change failure semantics.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * BEGIN;
 * START TRANSACTION;
 * COMMIT;
 * END;
 * ROLLBACK;
 * ABORT;
 * SAVEPOINT before_cleanup;
 * RELEASE SAVEPOINT before_cleanup;
 * SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
 * }</pre>
 * Compound/procedural blocks that merely start with {@code BEGIN} (for example Oracle PL/SQL
 * {@code BEGIN ... END;}, DB2 {@code BEGIN ATOMIC ... END}, or SQL Server
 * {@code BEGIN TRY ... END TRY}) are not flagged as transaction control.
 */
public class TransactionControlLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID = "io.github.bekoenig.trymigrate.core.lint.script.TransactionControlLinter";

    private static final Set<String> TRANSACTION_KEYWORDS = Set.of(
            "BEGIN", "COMMIT", "END", "ROLLBACK", "ABORT", "SAVEPOINT", "RELEASE");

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
        List<String> words = SqlStatementText.tokenize(normalized).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(java.util.Locale.ROOT))
                .toList();
        if (words.isEmpty()) {
            return List.of();
        }
        String first = words.get(0);
        if ("BEGIN".equals(first)) {
            if (words.size() > 1 && ("TRY".equals(words.get(1)) || "CATCH".equals(words.get(1))
                    || "ATOMIC".equals(words.get(1)))) {
                return List.of();
            }
            if (words.stream().skip(1).anyMatch("END"::equals)) {
                return List.of();
            }
            return List.of(new ScriptLint("Transaction control statement: BEGIN"));
        }
        if (TRANSACTION_KEYWORDS.contains(first)) {
            return List.of(new ScriptLint("Transaction control statement: " + first));
        }
        if ("START".equals(first) && words.size() > 1 && "TRANSACTION".equals(words.get(1))) {
            return List.of(new ScriptLint("Transaction control statement: START TRANSACTION"));
        }
        if ("SET".equals(first) && words.size() > 1) {
            if ("TRANSACTION".equals(words.get(1))) {
                return List.of(new ScriptLint("Transaction control statement: SET TRANSACTION"));
            }
            if (words.size() > 2
                    && ("SESSION".equals(words.get(1)) || "GLOBAL".equals(words.get(1)))
                    && "TRANSACTION".equals(words.get(2))) {
                return List.of(new ScriptLint("Transaction control statement: SET TRANSACTION"));
            }
        }
        return List.of();
    }

}
