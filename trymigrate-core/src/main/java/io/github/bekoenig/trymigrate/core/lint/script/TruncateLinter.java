package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Default linter detecting {@code TRUNCATE} statements.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * TRUNCATE TABLE staging_orders;
 * TRUNCATE customers CASCADE;
 * }</pre>
 */
public class TruncateLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID = "io.github.bekoenig.trymigrate.core.lint.script.TruncateLinter";

    private static final Pattern TRUNCATE = Pattern.compile("^\\s*TRUNCATE\\b", Pattern.CASE_INSENSITIVE);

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
        if (TRUNCATE.matcher(SqlStatementText.normalize(sql)).find()) {
            return List.of(new ScriptLint("Destructive statement: TRUNCATE"));
        }
        return List.of();
    }

}
