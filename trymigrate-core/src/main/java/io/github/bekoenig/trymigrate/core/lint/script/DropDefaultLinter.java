package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting statements that remove a column or domain default value with
 * {@code DROP DEFAULT}, MySQL/MariaDB/Oracle {@code MODIFY ... DEFAULT NULL}, or
 * {@code ALTER [COLUMN] ... SET DEFAULT NULL}.
 * <p>
 * Removing a default is a behavior change for existing writers: inserts that rely on the default
 * can start failing or storing unexpected values. It also often accompanies a type or nullability
 * change and should be rolled out with application compatibility in mind.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE customers ALTER COLUMN status DROP DEFAULT;
 * ALTER TABLE orders MODIFY status DEFAULT NULL;
 * ALTER TABLE customers MODIFY (status DEFAULT NULL);
 * ALTER TABLE customers ALTER COLUMN status SET DEFAULT NULL;
 * ALTER DOMAIN order_state DROP DEFAULT;
 * }</pre>
 */
public class DropDefaultLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.DropDefaultLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?(" + QUALIFIED_IDENTIFIER
                    + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ALTER_DOMAIN = Pattern.compile(
            "^\\s*ALTER\\s+DOMAIN\\s+(" + QUALIFIED_IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DROP_DEFAULT_COLUMN = Pattern.compile(
            "^ALTER\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+DROP\\s+DEFAULT$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DROP_DEFAULT_DOMAIN = Pattern.compile(
            "^DROP\\s+DEFAULT$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern SET_DEFAULT_NULL = Pattern.compile(
            "^SET\\s+DEFAULT\\s+(?:\\(\\s*NULL\\s*\\)|NULL)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ALTER_COLUMN_SET_DEFAULT = Pattern.compile(
            "^ALTER\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+SET\\s+DEFAULT\\s+(?:\\(\\s*NULL\\s*\\)|NULL)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern MODIFY_COLUMN = Pattern.compile(
            "^MODIFY\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern MODIFY_COLUMN_DEFINITION = Pattern.compile(
            "^(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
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
        String masked = SqlStatementText.maskCommentsAndStrings(sql);
        String statement = stripTrailingTerminator(masked);
        if (statement.isEmpty()) {
            return List.of();
        }

        List<ScriptLint> findings = new ArrayList<>();
        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (alterTable.matches()) {
            String table = formatIdentifier(alterTable.group(1));
            for (String action : SqlStatementText.splitTopLevel(alterTable.group(2), ',')) {
                addActionFindings(table, action.trim(), findings);
            }
            return findings;
        }

        Matcher alterDomain = ALTER_DOMAIN.matcher(statement);
        if (alterDomain.matches()) {
            String action = alterDomain.group(2).trim();
            if (DROP_DEFAULT_DOMAIN.matcher(action).matches()
                    || SET_DEFAULT_NULL.matcher(action).matches()) {
                findings.add(new ScriptLint("DROP DEFAULT changes insert behavior for domain "
                        + formatIdentifier(alterDomain.group(1))));
            }
        }
        return findings;
    }

    private static void addActionFindings(String table, String action, List<ScriptLint> findings) {
        Matcher dropDefault = DROP_DEFAULT_COLUMN.matcher(action);
        if (dropDefault.matches()) {
            addFinding(table, dropDefault.group(1), findings);
            return;
        }

        Matcher alterColumn = ALTER_COLUMN_SET_DEFAULT.matcher(action);
        if (alterColumn.matches()) {
            addFinding(table, alterColumn.group(1), findings);
            return;
        }

        Matcher modifyColumn = MODIFY_COLUMN.matcher(action);
        if (modifyColumn.matches()) {
            if (defaultsToNull(modifyColumn.group(2))) {
                addFinding(table, modifyColumn.group(1), findings);
            }
            return;
        }
        if (startsWithWord(action, "MODIFY")) {
            String afterModify = action.substring("MODIFY".length()).trim();
            String unwrapped = SqlStatementText.unwrapOuterParentheses(afterModify);
            if (!unwrapped.equals(afterModify)) {
                for (String definition : SqlStatementText.splitTopLevel(unwrapped, ',')) {
                    Matcher matcher = MODIFY_COLUMN_DEFINITION.matcher(definition.trim());
                    if (matcher.matches() && defaultsToNull(matcher.group(2))) {
                        addFinding(table, matcher.group(1), findings);
                    }
                }
            }
        }
    }

    private static boolean defaultsToNull(String definition) {
        return SqlStatementText.hasTopLevelPhrase(
                SqlStatementText.normalize(definition), "DEFAULT", "NULL");
    }

    private static boolean startsWithWord(String sql, String word) {
        return sql.regionMatches(true, 0, word, 0, word.length())
                && (sql.length() == word.length()
                || !Character.isLetterOrDigit(sql.charAt(word.length())));
    }

    private static void addFinding(String table, String column, List<ScriptLint> findings) {
        findings.add(new ScriptLint("DROP DEFAULT changes insert behavior for "
                + table + "." + formatIdentifier(column)));
    }

    private static String stripTrailingTerminator(String sql) {
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

    private static String formatIdentifier(String identifier) {
        List<String> parts = new ArrayList<>();
        for (String part : SqlStatementText.splitTopLevel(identifier, '.')) {
            String unquoted = SqlStatementText.unquoteIdentifier(part);
            if (!unquoted.isEmpty()) {
                parts.add(unquoted);
            }
        }
        return String.join(".", parts);
    }

}
