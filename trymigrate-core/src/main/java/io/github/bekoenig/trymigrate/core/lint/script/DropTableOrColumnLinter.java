package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Default linter detecting {@code DROP TABLE} and {@code ALTER TABLE ... DROP COLUMN} statements.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * DROP TABLE legacy_orders;
 * ALTER TABLE customers DROP COLUMN legacy_name;
 * ALTER TABLE customers DROP legacy_name;
 * ALTER TABLE customers DROP (legacy_name);
 * }</pre>
 */
public class DropTableOrColumnLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID = "io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter";

    private static final Pattern DROP_TABLE = Pattern.compile(
            "^\\s*DROP\\s+(?:(?:GLOBAL|LOCAL)\\s+)?(?:TEMPORARY\\s+)?TABLE\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DROP_COLUMN = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\b[\\s\\S]*\\bDROP\\s+(?:COLUMN\\b|\\(|(?!CONSTRAINT\\b|DEFAULT\\b|NOT\\b|"
                    + "EXPRESSION\\b|IDENTITY\\b|IF\\b|PRIMARY\\b|FOREIGN\\b|UNIQUE\\b|CHECK\\b|"
                    + "INDEX\\b|KEY\\b|PARTITION\\b|SUBPARTITION\\b|SYSTEM\\b|UNUSED\\b|PERIOD\\b|"
                    + "SUPPLEMENTAL\\b)[A-Za-z_][A-Za-z0-9_$#]*)",
            Pattern.CASE_INSENSITIVE);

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
        if (DROP_TABLE.matcher(normalized).find()) {
            return List.of(new ScriptLint("Destructive statement: DROP TABLE"));
        }
        if (DROP_COLUMN.matcher(normalized).find()) {
            return List.of(new ScriptLint("Destructive statement: ALTER TABLE ... DROP COLUMN"));
        }
        return List.of();
    }

}
