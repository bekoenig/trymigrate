package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting destructive {@code DROP} statements for schemas, views, indexes,
 * sequences, types, functions, procedures, triggers, policies, domains, extensions, roles, users,
 * synonyms, packages, and other database objects, including MySQL/MariaDB
 * {@code ALTER TABLE ... DROP INDEX/KEY}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * DROP VIEW v_active_customers;
 * DROP INDEX idx_orders_status;
 * DROP SEQUENCE order_number_seq;
 * DROP MATERIALIZED VIEW mv_order_totals;
 * DROP TRIGGER trg_orders_audit ON orders;
 * DROP POLICY order_access_policy ON orders;
 * DROP DOMAIN positive_integer;
 * DROP SYNONYM legacy_orders;
 * DROP ROLE legacy_app;
 * ALTER TABLE orders DROP INDEX idx_orders_status;
 * }</pre>
 */
public class DropOtherObjectLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID = "io.github.bekoenig.trymigrate.core.lint.script.DropOtherObjectLinter";

    private static final Pattern DROP_OBJECT = Pattern.compile(
            "^\\s*DROP\\s+(MATERIALIZED\\s+VIEW|EVENT\\s+TRIGGER|EVENT\\s+MONITOR|"
                    + "FOREIGN\\s+DATA\\s+WRAPPER|FOREIGN\\s+TABLE|USER\\s+MAPPING|ACCESS\\s+METHOD|"
                    + "TEXT\\s+SEARCH|DISTINCT\\s+TYPE|"
                    + "SCHEMA|DATABASE|VIEW|INDEX|SEQUENCE|TYPE|DOMAIN|FUNCTION|PROCEDURE|PROC|"
                    + "TRIGGER|POLICY|RULE|AGGREGATE|OPERATOR|COLLATION|CONVERSION|EXTENSION|"
                    + "PUBLICATION|SUBSCRIPTION|TABLESPACE|SYNONYM|ROLE|USER|LOGIN|PACKAGE|"
                    + "EVENT|CLUSTER|ALIAS|NICKNAME|SERVER|STATISTICS|LANGUAGE|OWNED|"
                    + "CAST|TRANSFORM|ROUTINE|DIRECTORY|MODULE|JAR|BUFFERPOOL|WRAPPER|LOGFILE)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + SqlStatementText.QUALIFIED_IDENTIFIER + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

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
        Matcher matcher = DROP_OBJECT.matcher(SqlStatementText.normalize(sql));
        if (matcher.find()) {
            String objectType = matcher.group(1).toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
            return List.of(new ScriptLint("Destructive statement: DROP " + objectType));
        }

        String statement = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.maskCommentsAndStrings(sql));
        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (alterTable.matches()) {
            for (String action : SqlStatementText.splitTopLevel(alterTable.group(1), ',')) {
                List<String> words = SqlStatementText.tokenize(
                                SqlStatementText.normalize(action)).stream()
                        .filter(token -> token.depth() == 0 && token.word())
                        .map(token -> token.text().toUpperCase(Locale.ROOT))
                        .toList();
                if (words.size() >= 2 && "DROP".equals(words.get(0))
                        && ("INDEX".equals(words.get(1)) || "KEY".equals(words.get(1)))) {
                    return List.of(new ScriptLint("Destructive statement: ALTER TABLE ... DROP "
                            + words.get(1)));
                }
            }
        }
        return List.of();
    }

}
