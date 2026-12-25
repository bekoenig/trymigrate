package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;

/**
 * PostgreSQL linter detecting constraints added to domains with {@code CHECK} or
 * {@code CONSTRAINT}.
 * <p>
 * PostgreSQL domain constraints cannot be added as {@code NOT VALID}. Creating or extending a
 * domain with a constraint forces PostgreSQL to validate existing values and can take strong
 * locks on every column that uses the domain. Prefer a table-level {@code CHECK} constraint that
 * can be added {@code NOT VALID} and validated separately, or introduce a new domain in an
 * expand/contract migration.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE DOMAIN positive_amount AS numeric(12, 2)
 *     CHECK (VALUE > 0);
 * ALTER DOMAIN currency_code ADD CONSTRAINT ck_currency_code CHECK (VALUE ~ '^[A-Z]{3}$');
 * ALTER DOMAIN currency_code ADD CHECK (VALUE <> '');
 * }</pre>
 */
public class DomainConstraintLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.DomainConstraintLinter";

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
        List<String> words = SqlStatementText.tokenize(normalized).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        if (words.size() < 2) {
            return List.of();
        }
        if ("CREATE".equals(words.get(0)) && "DOMAIN".equals(words.get(1))) {
            boolean hasCheck = SqlStatementText.hasTopLevelKeyword(normalized, "CHECK");
            boolean hasConstraint = SqlStatementText.hasTopLevelKeyword(normalized, "CONSTRAINT");
            if (hasCheck || hasConstraint) {
                return List.of(new ScriptLint(
                        "Domain constraint cannot be NOT VALID; add a table CHECK constraint instead"));
            }
        }
        if ("ALTER".equals(words.get(0)) && "DOMAIN".equals(words.get(1))) {
            boolean addsConstraint = SqlStatementText.hasTopLevelPhrase(normalized, "ADD", "CONSTRAINT")
                    || SqlStatementText.hasTopLevelPhrase(normalized, "ADD", "CHECK");
            if (addsConstraint) {
                return List.of(new ScriptLint(
                        "Adding a domain constraint cannot use NOT VALID and locks dependent columns"));
            }
        }
        return List.of();
    }

}
