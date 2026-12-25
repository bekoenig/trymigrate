package io.github.bekoenig.trymigrate.database.db2.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.db2.TrymigrateDb2Plugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

/**
 * DB2 linter detecting deprecated {@code LONG VARCHAR} and {@code LONG VARGRAPHIC} data types.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE documents (id BIGINT, body LONG VARCHAR);
 * ALTER TABLE documents ADD COLUMN summary LONG VARGRAPHIC(1000);
 * }</pre>
 */
public class LongVarcharLinter implements TrymigrateStatementLinter, TrymigrateDb2Plugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.db2.lint.script.LongVarcharLinter";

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
        if (SqlStatementText.hasPhrase(normalized, "LONG", "VARCHAR")) {
            return List.of(new ScriptLint("Avoid LONG VARCHAR; use VARCHAR or CLOB instead"));
        }
        if (SqlStatementText.hasPhrase(normalized, "LONG", "VARGRAPHIC")) {
            return List.of(new ScriptLint("Avoid LONG VARGRAPHIC; use VARGRAPHIC or DBCLOB instead"));
        }
        return List.of();
    }

}
