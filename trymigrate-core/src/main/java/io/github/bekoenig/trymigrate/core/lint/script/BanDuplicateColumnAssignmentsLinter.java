package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting duplicate column names in {@code CREATE TABLE} and
 * {@code CREATE [MATERIALIZED] VIEW} definitions and duplicate target columns in
 * {@code UPDATE ... SET} assignments.
 * <p>
 * Duplicate table columns are rejected or silently renamed by some databases, and duplicate view
 * column aliases make result-set access ambiguous. In {@code UPDATE ... SET}, assigning the same
 * column twice is order-dependent and usually indicates a copy/paste bug; PostgreSQL raises an
 * error, while other databases apply one of the assignments.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE customers (id bigint, email text, email text);
 * CREATE VIEW active_customers (id, email, email) AS SELECT id, email, email FROM customers;
 * UPDATE customers SET status = 'active', status = 'blocked' WHERE id = 42;
 * UPDATE customers SET (status, status) = ('active', 'blocked') WHERE id = 42;
 * }</pre>
 * Renaming columns differently in the duplicate definitions or keeping one assignment per target
 * is accepted.
 */
public class BanDuplicateColumnAssignmentsLinter
        implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.BanDuplicateColumnAssignmentsLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+(?:(?:(?:GLOBAL|LOCAL|PRIVATE)\\s+)?(?:TEMP|TEMPORARY)\\s+"
                    + "|(?:UNLOGGED|MEMORY|CACHED|TEXT)\\s+)?TABLE\\s+"
                    + "(?:IF\\s+NOT\\s+EXISTS\\s+)?(" + QUALIFIED_IDENTIFIER + ")\\s*\\(",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern CREATE_VIEW = Pattern.compile(
            "^\\s*CREATE\\s+(?:OR\\s+REPLACE\\s+)?(?:(?:TEMP|TEMPORARY)\\s+)?"
                    + "(?:MATERIALIZED\\s+)?VIEW\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?("
                    + QUALIFIED_IDENTIFIER + ")\\s*\\(",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern TABLE_CONSTRAINT_START = Pattern.compile(
            "^(?:CONSTRAINT|PRIMARY|UNIQUE|CHECK|FOREIGN|EXCLUDE|LIKE|INHERITS|PARTITION|OF|"
                    + "TYPEOF|INDEX|KEY|FULLTEXT|SPATIAL|PERIOD|SUPPLEMENTAL)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern LEADING_IDENTIFIER = Pattern.compile(
            "^\\s*(" + IDENTIFIER + ")(?=\\s)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Set<String> UPDATE_END_KEYWORDS = Set.of(
            "WHERE", "FROM", "ORDER", "LIMIT", "RETURNING", "WINDOW");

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
        String statement = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.maskCommentsAndStrings(sql));
        if (statement.isBlank()) {
            return List.of();
        }

        Matcher createTable = CREATE_TABLE.matcher(statement);
        if (createTable.find()) {
            return duplicateDefinitions(statement, createTable, "CREATE TABLE", true);
        }

        Matcher createView = CREATE_VIEW.matcher(statement);
        if (createView.find()) {
            return duplicateDefinitions(statement, createView, "CREATE VIEW", false);
        }

        String normalized = SqlStatementText.normalize(statement);
        if ("UPDATE".equals(SqlStatementText.firstStatementKeyword(normalized))) {
            return duplicateUpdateAssignments(statement);
        }
        return List.of();
    }

    private static List<ScriptLint> duplicateDefinitions(String statement, Matcher matcher,
                                                          String statementType,
                                                          boolean tableDefinitions) {
        int openParen = matcher.end() - 1;
        int closeParen = findMatchingParen(statement, openParen);
        if (closeParen <= openParen) {
            return List.of();
        }
        String body = statement.substring(openParen + 1, closeParen);
        Set<String> seen = new HashSet<>();
        Set<String> reported = new HashSet<>();
        List<ScriptLint> findings = new ArrayList<>();
        for (String definition : SqlStatementText.splitTopLevel(body, ',')) {
            String trimmed = definition.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String column;
            if (tableDefinitions) {
                if (TABLE_CONSTRAINT_START.matcher(trimmed).find()) {
                    continue;
                }
                Matcher leading = LEADING_IDENTIFIER.matcher(trimmed);
                if (!leading.find()) {
                    continue;
                }
                column = unquote(leading.group(1));
            } else {
                column = unquote(trimmed);
            }
            if (column.isEmpty()) {
                continue;
            }
            String key = column.toLowerCase(Locale.ROOT);
            if (!seen.add(key) && reported.add(key)) {
                findings.add(new ScriptLint("Duplicate column '" + column + "' in "
                        + statementType));
            }
        }
        return findings;
    }

    private static List<ScriptLint> duplicateUpdateAssignments(String statement) {
        int setIndex = SqlStatementText.indexOfTopLevelWord(statement, Set.of("SET"));
        if (setIndex < 0) {
            return List.of();
        }
        String assignments = statement.substring(setIndex + "SET".length());
        int end = assignments.length();
        for (String keyword : UPDATE_END_KEYWORDS) {
            int index = SqlStatementText.indexOfTopLevelWord(assignments, Set.of(keyword));
            if (index >= 0 && index < end) {
                end = index;
            }
        }
        if (end < assignments.length()) {
            assignments = assignments.substring(0, end);
        }

        Set<String> seen = new HashSet<>();
        Set<String> reported = new HashSet<>();
        List<ScriptLint> findings = new ArrayList<>();
        for (String assignment : SqlStatementText.splitTopLevel(assignments, ',')) {
            String trimmed = assignment.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            List<String> sides = SqlStatementText.splitTopLevel(trimmed, '=');
            if (sides.size() < 2) {
                continue;
            }
            String left = sides.get(0).trim();
            String unwrapped = SqlStatementText.unwrapOuterParentheses(left);
            if (!unwrapped.equals(left)) {
                for (String target : SqlStatementText.splitTopLevel(unwrapped, ',')) {
                    addAssignmentTarget(target, seen, reported, findings);
                }
            } else {
                addAssignmentTarget(left, seen, reported, findings);
            }
        }
        return findings;
    }

    private static void addAssignmentTarget(String target, Set<String> seen, Set<String> reported,
                                            List<ScriptLint> findings) {
        String trimmed = target.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        List<String> parts = SqlStatementText.splitTopLevel(trimmed, '.');
        String column = unquote(parts.get(parts.size() - 1));
        if (column.isEmpty()) {
            return;
        }
        String key = column.toLowerCase(Locale.ROOT);
        if (!seen.add(key) && reported.add(key)) {
            findings.add(new ScriptLint("Duplicate assignment to column '" + column
                    + "' in UPDATE"));
        }
    }

    private static String unquote(String identifier) {
        return SqlStatementText.unquoteIdentifier(identifier.trim());
    }

    private static int findMatchingParen(String sql, int openIndex) {
        if (openIndex < 0 || openIndex >= sql.length() || sql.charAt(openIndex) != '(') {
            return -1;
        }
        int depth = 0;
        int index = openIndex;
        while (index < sql.length()) {
            char current = sql.charAt(index);
            if (current == '\'' || current == '"' || current == '`') {
                index = skipQuoted(sql, index, current);
                continue;
            }
            if (current == '[') {
                index = skipBracketQuoted(sql, index);
                continue;
            }
            if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;
                if (depth == 0) {
                    return index;
                }
            }
            index++;
        }
        return -1;
    }

    private static int skipQuoted(String sql, int start, char quote) {
        int index = start + 1;
        while (index < sql.length()) {
            if (sql.charAt(index) == quote) {
                if (index + 1 < sql.length() && sql.charAt(index + 1) == quote) {
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            index++;
        }
        return sql.length();
    }

    private static int skipBracketQuoted(String sql, int start) {
        int index = start + 1;
        while (index < sql.length()) {
            if (sql.charAt(index) == ']') {
                if (index + 1 < sql.length() && sql.charAt(index + 1) == ']') {
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            index++;
        }
        return sql.length();
    }

}
