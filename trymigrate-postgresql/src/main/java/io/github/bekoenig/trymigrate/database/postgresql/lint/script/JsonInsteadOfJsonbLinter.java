package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

/**
 * PostgreSQL linter detecting use of the {@code json} data type instead of {@code jsonb}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE events (id bigint, payload json);
 * ALTER TABLE events ADD COLUMN metadata json;
 * }</pre>
 * Using {@code jsonb} instead is accepted.
 */
public class JsonInsteadOfJsonbLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.JsonInsteadOfJsonbLinter";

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
        String normalized = SqlStatementText.normalize(sql);
        boolean usesJson = SqlStatementText.tokenize(normalized).stream()
                .anyMatch(token -> token.isWord("JSON"));
        if (usesJson) {
            return List.of(new ScriptLint("Use jsonb instead of json"));
        }
        return List.of();
    }

}
