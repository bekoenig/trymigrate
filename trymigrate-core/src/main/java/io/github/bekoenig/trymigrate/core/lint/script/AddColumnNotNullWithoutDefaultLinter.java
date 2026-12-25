package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting {@code ALTER TABLE ... ADD [COLUMN] ... NOT NULL} without a default
 * value on tables that were not created earlier in the same migration script.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE customers ADD COLUMN status varchar(20) NOT NULL;
 * ALTER TABLE customers ADD COLUMN created_at timestamp NOT NULL;
 * }</pre>
 * Adding the column to a table created earlier in the same migration script is accepted.
 */
public class AddColumnNotNullWithoutDefaultLinter implements TrymigrateScriptLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.AddColumnNotNullWithoutDefaultLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+(?:(?:(?:GLOBAL|LOCAL|PRIVATE)\\s+)?(?:TEMP|TEMPORARY)\\s+"
                    + "|(?:UNLOGGED|MEMORY|CACHED|TEXT)\\s+)?TABLE\\s+"
                    + "(?:IF\\s+NOT\\s+EXISTS\\s+)?(" + QUALIFIED_IDENTIFIER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?(" + QUALIFIED_IDENTIFIER
                    + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ADD_ACTION = Pattern.compile("^ADD\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern LEADING_COLUMN = Pattern.compile(
            "^(?:COLUMN\\s+)?(?:IF\\s+NOT\\s+EXISTS\\s+)?(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern CONSTRAINT_START = Pattern.compile(
            "^(?:CONSTRAINT|PRIMARY\\b|UNIQUE\\b|FOREIGN\\b|CHECK\\b|EXCLUDE\\b)",
            Pattern.CASE_INSENSITIVE);

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.high;
    }

    @Override
    public List<ScriptLint> lint(List<String> statements) {
        Set<String> createdBareNames = new HashSet<>();
        Set<String> createdQualifiedNames = new HashSet<>();
        List<ScriptLint> findings = new ArrayList<>();

        for (String statement : statements) {
            String masked = SqlStatementText.stripTrailingTerminator(
                    SqlStatementText.maskCommentsAndStrings(statement));
            Matcher createMatcher = CREATE_TABLE.matcher(masked);
            if (createMatcher.find()) {
                List<String> tableParts = parseIdentifierParts(createMatcher.group(1));
                if (!tableParts.isEmpty()) {
                    createdBareNames.add(tableParts.get(tableParts.size() - 1));
                    createdQualifiedNames.add(qualifiedKey(tableParts));
                }
                continue;
            }

            Matcher alterMatcher = ALTER_TABLE.matcher(masked);
            if (!alterMatcher.matches()) {
                continue;
            }
            List<String> tableParts = parseIdentifierParts(alterMatcher.group(1));
            if (tableParts.isEmpty() || wasCreated(tableParts, createdBareNames, createdQualifiedNames)) {
                continue;
            }
            String actions = alterMatcher.group(2);
            for (String action : SqlStatementText.splitTopLevel(actions, ',')) {
                addFindings(action, findings);
            }
        }
        return findings;
    }

    private static void addFindings(String action, List<ScriptLint> findings) {
        String trimmed = action.trim();
        Matcher addMatcher = ADD_ACTION.matcher(trimmed);
        if (!addMatcher.find()) {
            return;
        }
        String remainder = addMatcher.group(1).trim();
        if (CONSTRAINT_START.matcher(remainder).find()) {
            return;
        }
        String unwrapped = SqlStatementText.unwrapOuterParentheses(remainder);
        if (!unwrapped.equals(remainder)) {
            for (String columnDefinition : SqlStatementText.splitTopLevel(unwrapped, ',')) {
                addColumnFinding(columnDefinition.trim(), findings);
            }
            return;
        }
        addColumnFinding(remainder, findings);
    }

    private static void addColumnFinding(String remainder, List<ScriptLint> findings) {
        if (CONSTRAINT_START.matcher(remainder).find()) {
            return;
        }
        Matcher columnMatcher = LEADING_COLUMN.matcher(remainder);
        if (!columnMatcher.matches()) {
            return;
        }
        String columnName = unquote(columnMatcher.group(1));
        String definition = SqlStatementText.normalize(columnMatcher.group(2));
        if (SqlStatementText.hasTopLevelPhrase(definition, "NOT", "NULL")
                && !SqlStatementText.hasTopLevelKeyword(definition, "DEFAULT")
                && !SqlStatementText.hasTopLevelKeyword(definition, "GENERATED")
                && !SqlStatementText.hasTopLevelKeyword(definition, "IDENTITY")
                && !SqlStatementText.hasTopLevelKeyword(definition, "AUTO_INCREMENT")) {
            findings.add(new ScriptLint("ADD COLUMN " + columnName + " NOT NULL without DEFAULT"));
        }
    }

    private static boolean wasCreated(List<String> tableParts, Set<String> createdBareNames,
                                      Set<String> createdQualifiedNames) {
        String bare = tableParts.get(tableParts.size() - 1);
        if (tableParts.size() == 1) {
            return createdBareNames.contains(bare);
        }
        return createdQualifiedNames.contains(qualifiedKey(tableParts)) || createdBareNames.contains(bare);
    }

    private static String qualifiedKey(List<String> parts) {
        if (parts.size() <= 2) {
            return String.join(".", parts);
        }
        return String.join(".", parts.subList(parts.size() - 2, parts.size()));
    }

    private static List<String> parseIdentifierParts(String qualifiedIdentifier) {
        List<String> parts = new ArrayList<>();
        for (String part : SqlStatementText.splitTopLevel(qualifiedIdentifier, '.')) {
            String unquoted = unquote(part.trim());
            if (!unquoted.isEmpty()) {
                parts.add(unquoted.toLowerCase(Locale.ROOT));
            }
        }
        return parts;
    }

    private static String unquote(String identifier) {
        return SqlStatementText.unquoteIdentifier(identifier);
    }

}
