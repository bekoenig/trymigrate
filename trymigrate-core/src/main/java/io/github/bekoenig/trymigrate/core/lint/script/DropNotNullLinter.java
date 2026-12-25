package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting statements that relax an existing {@code NOT NULL} guarantee:
 * {@code ALTER [COLUMN] ... DROP NOT NULL}, MySQL/MariaDB {@code MODIFY ... NULL}, Oracle
 * {@code MODIFY ... NULL} / {@code MODIFY (... NULL)}, SQL Server {@code ALTER COLUMN ... NULL},
 * and {@code ALTER DOMAIN ... DROP NOT NULL}.
 * <p>
 * Relaxing nullability is backward incompatible for application code, unique indexes, and
 * reconciliation jobs that assume every row has a value. Prefer writing the new nullable value
 * first and only relax the constraint after every reader tolerates {@code NULL}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE customers ALTER COLUMN email DROP NOT NULL;
 * ALTER TABLE customers MODIFY COLUMN email VARCHAR(255) NULL;
 * ALTER TABLE customers MODIFY (email VARCHAR2(255) NULL);
 * ALTER TABLE [dbo].[customers] ALTER COLUMN email NVARCHAR(255) NULL;
 * ALTER DOMAIN positive_amount DROP NOT NULL;
 * }</pre>
 * A multi-action statement reports every column whose {@code NOT NULL} constraint is dropped.
 */
public class DropNotNullLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.DropNotNullLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?(" + QUALIFIED_IDENTIFIER
                    + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ALTER_DOMAIN = Pattern.compile(
            "^\\s*ALTER\\s+DOMAIN\\s+(" + QUALIFIED_IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DROP_NOT_NULL_COLUMN = Pattern.compile(
            "^ALTER\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+DROP\\s+NOT\\s+NULL$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DROP_NOT_NULL_DOMAIN = Pattern.compile(
            "^DROP\\s+NOT\\s+NULL$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern MODIFY_COLUMN = Pattern.compile(
            "^MODIFY\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern CHANGE_COLUMN = Pattern.compile(
            "^CHANGE\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern COLUMN_DEFINITION = Pattern.compile(
            "^(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ALTER_COLUMN = Pattern.compile(
            "^ALTER\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Set<String> NON_COLUMN_ALTER_ACTIONS = Set.of(
            "SET", "DROP", "ADD", "RESTART", "RESET", "TYPE");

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
        if (alterDomain.matches()
                && DROP_NOT_NULL_DOMAIN.matcher(alterDomain.group(2).trim()).matches()) {
            findings.add(new ScriptLint("DROP NOT NULL weakens domain "
                    + formatIdentifier(alterDomain.group(1))));
        }
        return findings;
    }

    private static void addActionFindings(String table, String action, List<ScriptLint> findings) {
        Matcher dropNotNull = DROP_NOT_NULL_COLUMN.matcher(action);
        if (dropNotNull.matches()) {
            addFinding(table, dropNotNull.group(1), findings);
            return;
        }

        Matcher modifyColumn = MODIFY_COLUMN.matcher(action);
        if (modifyColumn.matches()) {
            if (allowsNull(modifyColumn.group(2))) {
                addFinding(table, modifyColumn.group(1), findings);
            }
            return;
        }
        if (startsWithWord(action, "MODIFY")) {
            String afterModify = action.substring("MODIFY".length()).trim();
            String unwrapped = SqlStatementText.unwrapOuterParentheses(afterModify);
            if (!unwrapped.equals(afterModify)) {
                for (String definition : SqlStatementText.splitTopLevel(unwrapped, ',')) {
                    Matcher matcher = COLUMN_DEFINITION.matcher(definition.trim());
                    if (matcher.matches() && allowsNull(matcher.group(2))) {
                        addFinding(table, matcher.group(1), findings);
                    }
                }
            }
            return;
        }

        Matcher changeColumn = CHANGE_COLUMN.matcher(action);
        if (changeColumn.matches()) {
            if (allowsNull(changeColumn.group(3))) {
                addFinding(table, changeColumn.group(2), findings);
            }
            return;
        }

        Matcher alterColumn = ALTER_COLUMN.matcher(action);
        if (alterColumn.matches()) {
            String definition = alterColumn.group(2).trim();
            String firstKeyword = SqlStatementText.firstStatementKeyword(
                    SqlStatementText.normalize(definition));
            if (firstKeyword != null && NON_COLUMN_ALTER_ACTIONS.contains(firstKeyword)) {
                return;
            }
            if (allowsNull(definition)) {
                addFinding(table, alterColumn.group(1), findings);
            }
        }
    }

    private static boolean allowsNull(String columnDefinition) {
        List<String> words = SqlStatementText.tokenize(SqlStatementText.normalize(columnDefinition))
                .stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        for (int index = 0; index < words.size(); index++) {
            if ("NULL".equals(words.get(index))) {
                if (index > 0 && ("NOT".equals(words.get(index - 1))
                        || "DEFAULT".equals(words.get(index - 1)))) {
                    continue;
                }
                return true;
            }
        }
        return false;
    }

    private static boolean startsWithWord(String sql, String word) {
        return sql.regionMatches(true, 0, word, 0, word.length())
                && (sql.length() == word.length()
                || !Character.isLetterOrDigit(sql.charAt(word.length())));
    }

    private static void addFinding(String table, String column, List<ScriptLint> findings) {
        findings.add(new ScriptLint("DROP NOT NULL removes the non-null guarantee on "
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
