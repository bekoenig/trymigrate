package io.github.bekoenig.trymigrate.database.db2.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.db2.TrymigrateDb2Plugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;

/**
 * DB2 linter detecting {@code SET INTEGRITY} statements and constraint deactivation via
 * {@code NOT ENFORCED}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * SET INTEGRITY FOR orders ALL IMMEDIATE UNCHECKED;
 * ALTER TABLE orders ALTER CHECK ck_total NOT ENFORCED;
 * }</pre>
 */
public class SetIntegrityLinter implements TrymigrateStatementLinter, TrymigrateDb2Plugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.db2.lint.script.SetIntegrityLinter";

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
        List<ScriptLint> findings = new ArrayList<>();
        if ("SET".equals(SqlStatementText.firstStatementKeyword(normalized))
                && SqlStatementText.hasTopLevelKeyword(normalized, "INTEGRITY")) {
            findings.add(new ScriptLint("Data integrity checks are changed by SET INTEGRITY"));
        }
        if (SqlStatementText.hasPhrase(normalized, "NOT", "ENFORCED")) {
            findings.add(new ScriptLint("Constraint deactivation: NOT ENFORCED"));
        }
        return findings;
    }

}
