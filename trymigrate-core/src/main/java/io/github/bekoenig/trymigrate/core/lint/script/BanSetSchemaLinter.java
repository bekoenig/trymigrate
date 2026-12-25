package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;

/**
 * Default DDL linter detecting statements that move an existing object to another schema.
 * <p>
 * Moving a table, index, view, sequence, type, or routine with PostgreSQL
 * {@code ALTER ... SET SCHEMA} or SQL Server {@code ALTER SCHEMA ... TRANSFER} breaks already
 * deployed schema-qualified references, grants, and ORM metadata. Prefer creating the replacement
 * object in the target schema and migrating consumers explicitly.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE orders SET SCHEMA archive;
 * ALTER VIEW reporting.active_orders SET SCHEMA archive;
 * ALTER SCHEMA archive TRANSFER dbo.orders;
 * }</pre>
 * Statements that only change an object's name or options are not reported.
 */
public class BanSetSchemaLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.BanSetSchemaLinter";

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
        if (statement.isBlank()) {
            return List.of();
        }
        String normalized = SqlStatementText.normalize(statement);
        List<String> words = SqlStatementText.tokenize(normalized).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        if (words.size() < 2 || !"ALTER".equals(words.get(0))) {
            return List.of();
        }
        if ("SCHEMA".equals(words.get(1))) {
            if (SqlStatementText.hasTopLevelKeyword(normalized, "TRANSFER")) {
                return List.of(new ScriptLint(
                        "ALTER SCHEMA ... TRANSFER moves an object to another schema and breaks "
                                + "qualified references"));
            }
            return List.of();
        }
        if (SqlStatementText.hasTopLevelPhrase(normalized, "SET", "SCHEMA")) {
            return List.of(new ScriptLint(
                    "ALTER ... SET SCHEMA moves an object to another schema and breaks "
                            + "qualified references"));
        }
        return List.of();
    }

}
