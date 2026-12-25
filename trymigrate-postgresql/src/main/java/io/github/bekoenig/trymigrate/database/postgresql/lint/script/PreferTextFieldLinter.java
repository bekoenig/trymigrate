package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting columns declared with a length-limited {@code varchar(n)} or
 * {@code character varying(n)} type.
 * <p>
 * In PostgreSQL {@code varchar(n)} and {@code text} have the same storage and performance
 * characteristics; the length limit only adds an implicit check constraint that is awkward to
 * change. Prefer {@code text} with an explicit named {@code CHECK} constraint (or domain) when a
 * maximum length is a domain rule, so validation can be added as {@code NOT VALID}, validated
 * separately, or adjusted without altering the column type.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE customers (id bigint, email varchar(255));
 * ALTER TABLE customers ADD COLUMN country character varying(2);
 * ALTER TABLE customers ALTER COLUMN email TYPE varchar(320);
 * }</pre>
 * Unlimited {@code varchar}, {@code character varying}, {@code text}, and a length limit enforced
 * by an explicit {@code CHECK} constraint are accepted.
 */
public class PreferTextFieldLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.PreferTextFieldLinter";

    private static final String IDENTIFIER = "(?:\"(?:[^\"]|\"\")*\"|[A-Za-z_][A-Za-z0-9_$]*)";

    private static final Pattern LIMITED_VARCHAR = Pattern.compile(
            "^\\s*(?:" + IDENTIFIER + "\\s*\\.\\s*)*"
                    + "(?:VARCHAR|CHARACTER\\s+VARYING)\\s*\\(",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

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
            String second = usage.secondWord();
            boolean varchar = "VARCHAR".equals(type)
                    || ("CHARACTER".equals(type) && "VARYING".equals(second));
            if (!varchar) {
                continue;
            }
            if (LIMITED_VARCHAR.matcher(usage.typeDefinition()).find()) {
                findings.add(new ScriptLint("Column " + usage.column()
                        + " uses a length-limited varchar; prefer text with an explicit CHECK "
                        + "constraint"));
            }
        }
        return findings;
    }

}
