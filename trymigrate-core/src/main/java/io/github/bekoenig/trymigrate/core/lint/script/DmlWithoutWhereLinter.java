package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

/**
 * Default linter detecting {@code DELETE} and {@code UPDATE} statements without a top-level
 * {@code WHERE} clause.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * DELETE FROM customers;
 * UPDATE orders SET status = 'archived';
 * }</pre>
 * A statement with a top-level {@code WHERE} clause is accepted.
 */
public class DmlWithoutWhereLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID = "io.github.bekoenig.trymigrate.core.lint.script.DmlWithoutWhereLinter";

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
        String statementKeyword = SqlStatementText.firstStatementKeyword(normalized);
        boolean isDelete = "DELETE".equals(statementKeyword);
        boolean isUpdate = "UPDATE".equals(statementKeyword);
        if ((isDelete || isUpdate) && !SqlStatementText.hasTopLevelKeyword(normalized, "WHERE")) {
            return List.of(new ScriptLint(isDelete
                    ? "Destructive statement: DELETE without WHERE"
                    : "Destructive statement: UPDATE without WHERE"));
        }
        return List.of();
    }

}
