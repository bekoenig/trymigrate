package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting constraints removed with {@code ALTER TABLE ... DROP CONSTRAINT}
 * as well as MySQL-style {@code DROP PRIMARY KEY} and {@code DROP FOREIGN KEY} actions.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE orders DROP CONSTRAINT fk_orders_customer;
 * ALTER TABLE orders DROP CONSTRAINT IF EXISTS ck_total CASCADE;
 * ALTER TABLE orders DROP FOREIGN KEY fk_orders_customer;
 * ALTER TABLE orders DROP PRIMARY KEY;
 * ALTER TABLE orders DROP UNIQUE (order_number);
 * ALTER DOMAIN positive_integer DROP CONSTRAINT positive_integer_check;
 * }</pre>
 * Dropping columns other than constraints, such as {@code DROP COLUMN} or
 * {@code ALTER COLUMN ... DROP DEFAULT}, is handled by other linters.
 */
public class DropConstraintLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.DropConstraintLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern ALTER_OBJECT = Pattern.compile(
            "^\\s*ALTER\\s+(TABLE|DOMAIN)\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + QUALIFIED_IDENTIFIER + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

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
        String masked = SqlStatementText.maskCommentsAndStrings(sql);
        String statement = stripTrailingTerminator(masked);
        Matcher matcher = ALTER_OBJECT.matcher(statement);
        if (!matcher.matches()) {
            return List.of();
        }

        String objectType = matcher.group(1).toUpperCase(Locale.ROOT);
        List<ScriptLint> findings = new ArrayList<>();
        for (String action : SqlStatementText.splitTopLevel(matcher.group(2), ',')) {
            List<String> words = topLevelWords(action);
            if (words.size() >= 2 && "DROP".equals(words.get(0))) {
                String constraintType = constraintType(words);
                if (constraintType != null) {
                    findings.add(new ScriptLint("Destructive statement: ALTER " + objectType
                            + " ... DROP " + constraintType));
                }
            }
        }
        return findings;
    }

    private static String constraintType(List<String> words) {
        String first = words.get(1);
        if ("CONSTRAINT".equals(first)) {
            return "CONSTRAINT";
        }
        if (words.size() >= 3 && "KEY".equals(words.get(2))) {
            if ("PRIMARY".equals(first)) {
                return "PRIMARY KEY";
            }
            if ("FOREIGN".equals(first)) {
                return "FOREIGN KEY";
            }
        }
        if ("UNIQUE".equals(first)) {
            return "UNIQUE";
        }
        if ("CHECK".equals(first)) {
            return "CHECK";
        }
        return null;
    }

    private static List<String> topLevelWords(String sql) {
        return SqlStatementText.tokenize(SqlStatementText.normalize(sql)).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
    }

    private static String stripTrailingTerminator(String sql) {
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

}
