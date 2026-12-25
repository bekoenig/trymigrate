package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * PostgreSQL linter detecting fixed-length {@code char(n)} / {@code character(n)} columns and
 * {@code bpchar}.
 * <p>
 * Fixed-length character types pad values with spaces and can produce surprising comparisons.
 * Use {@code varchar} or {@code text} instead; {@code character varying} is accepted.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE countries (code char(2));
 * ALTER TABLE countries ADD COLUMN iso_code character(2);
 * ALTER TABLE countries ALTER COLUMN code TYPE char(2);
 * }</pre>
 */
public class BanCharFieldLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.BanCharFieldLinter";

    private static final Set<String> FIXED_CHAR_TYPES = Set.of("CHAR", "CHARACTER", "BPCHAR");

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.low;
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        List<ScriptLint> findings = new ArrayList<>();
        for (DataTypeSupport.TypeUsage usage : DataTypeSupport.findTypeUsages(sql)) {
            String type = usage.firstWord();
            if (type == null || !FIXED_CHAR_TYPES.contains(type)) {
                continue;
            }
            if ("CHARACTER".equals(type) && "VARYING".equals(usage.secondWord())) {
                continue;
            }
            findings.add(new ScriptLint(
                    "Avoid fixed-length " + type.toLowerCase(Locale.ROOT)
                            + " for column " + usage.column() + "; use varchar or text instead"));
        }
        return findings;
    }

}
