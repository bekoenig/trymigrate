package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

/**
 * Default linter detecting dynamic SQL and {@code DO} blocks in migrations.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * DO $$ BEGIN NULL; END $$;
 * EXECUTE IMMEDIATE 'ALTER TABLE orders ADD COLUMN note varchar(100)';
 * PREPARE stmt AS SELECT * FROM orders;
 * EXECUTE stmt;
 * EXEC sp_executesql N'ALTER TABLE orders ADD COLUMN note varchar(100)';
 * }</pre>
 */
public class DynamicSqlLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID = "io.github.bekoenig.trymigrate.core.lint.script.DynamicSqlLinter";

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
        String firstKeyword = SqlStatementText.firstStatementKeyword(normalized);
        if ("DO".equals(firstKeyword)) {
            return List.of(new ScriptLint("Dynamic SQL: DO block"));
        }
        if (SqlStatementText.hasTopLevelPhrase(normalized, "EXECUTE", "IMMEDIATE")) {
            return List.of(new ScriptLint("Dynamic SQL: EXECUTE IMMEDIATE"));
        }
        if ("EXECUTE".equals(firstKeyword)) {
            return List.of(new ScriptLint("Dynamic SQL: EXECUTE"));
        }
        if ("EXEC".equals(firstKeyword)) {
            return List.of(new ScriptLint("Dynamic SQL: EXEC"));
        }
        if ("PREPARE".equals(firstKeyword)) {
            return List.of(new ScriptLint("Dynamic SQL: PREPARE"));
        }
        return List.of();
    }

}
