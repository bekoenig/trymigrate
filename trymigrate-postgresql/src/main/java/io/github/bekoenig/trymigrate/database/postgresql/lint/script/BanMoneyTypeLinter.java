package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;

/**
 * PostgreSQL linter detecting use of the {@code money} data type.
 * <p>
 * The {@code money} type depends on the server locale and is not recommended for portable
 * schemas. Use {@code numeric} with an explicit precision and scale instead.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE invoices (id bigint, amount money);
 * ALTER TABLE invoices ADD COLUMN fee money;
 * ALTER TABLE invoices ALTER COLUMN amount TYPE money;
 * }</pre>
 */
public class BanMoneyTypeLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.BanMoneyTypeLinter";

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
        List<ScriptLint> findings = new ArrayList<>();
        for (DataTypeSupport.TypeUsage usage : DataTypeSupport.findTypeUsages(sql)) {
            if ("MONEY".equals(usage.firstWord())) {
                findings.add(new ScriptLint(
                        "Avoid money type for column " + usage.column() + "; use numeric(12, 2) instead"));
            }
        }
        return findings;
    }

}
