package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting non-unique indexes with more than three key columns.
 * <p>
 * Wide B-tree indexes increase write amplification, storage, and vacuum/compaction work, and are
 * rarely used in full by queries that only filter leading columns. Prefer a narrower index on the
 * selective leading columns, or split access paths into dedicated indexes. Multi-column indexes are
 * not automatically redundant, so this is a low-severity design hint.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE INDEX idx_orders_lookup ON orders (customer_id, status, created_at, currency);
 * CREATE CLUSTERED INDEX idx_orders_lookup ON orders (customer_id, status, created_at, currency);
 * CREATE INDEX idx_order_items_wide ON order_items (order_id, product_id, variant_id, quantity);
 * ALTER TABLE orders ADD INDEX idx_orders_wide (customer_id, status, created_at, currency);
 * }</pre>
 * Indexes with three or fewer key columns, unique indexes, and full-text/spatial indexes are not
 * reported.
 */
public class TooManyIndexColumnsLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.TooManyIndexColumnsLinter";

    private static final int MAX_COLUMNS = 3;

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern CREATE_INDEX = Pattern.compile(
            "^\\s*CREATE\\s+(?:(UNIQUE)\\s+)?"
                    + "(?:(?:CLUSTERED|NONCLUSTERED|BITMAP|HASH)\\s+)?"
                    + "INDEX\\s+(?:CONCURRENTLY\\s+)?(?:IF\\s+NOT\\s+EXISTS\\s+)?"
                    + "(?:" + IDENTIFIER + "\\s+)?(?:USING\\s+" + IDENTIFIER + "\\s+)?"
                    + "ON\\s+(?:ONLY\\s+)?(" + QUALIFIED_IDENTIFIER + ")\\s*([\\s\\S]*)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?(" + QUALIFIED_IDENTIFIER
                    + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ADD_INDEX_ACTION = Pattern.compile(
            "^ADD\\s+(INDEX|KEY)\\b\\s*([\\s\\S]*)$",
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
        String statement = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.maskCommentsAndStrings(sql));
        if (statement.isBlank()) {
            return List.of();
        }

        Matcher createIndex = CREATE_INDEX.matcher(statement);
        if (createIndex.matches()) {
            if (createIndex.group(1) != null) {
                return List.of();
            }
            String rest = createIndex.group(3);
            int openParen = rest.indexOf('(');
            if (openParen < 0) {
                return List.of();
            }
            int columnCount = countColumns(rest, openParen);
            if (columnCount > MAX_COLUMNS) {
                return List.of(new ScriptLint("Index on " + createIndex.group(2).trim() + " has "
                        + columnCount + " key columns; keep non-unique indexes narrow"));
            }
            return List.of();
        }

        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (!alterTable.matches()) {
            return List.of();
        }
        for (String action : SqlStatementText.splitTopLevel(alterTable.group(2), ',')) {
            String trimmed = action.trim();
            Matcher addIndex = ADD_INDEX_ACTION.matcher(trimmed);
            if (!addIndex.matches()) {
                continue;
            }
            String rest = addIndex.group(2);
            int openParen = rest.indexOf('(');
            if (openParen < 0) {
                continue;
            }
            int columnCount = countColumns(rest, openParen);
            if (columnCount > MAX_COLUMNS) {
                return List.of(new ScriptLint("Index on " + alterTable.group(1).trim()
                        + " has " + columnCount
                        + " key columns; keep non-unique indexes narrow"));
            }
        }
        return List.of();
    }

    private static int countColumns(String statement, int openParen) {
        int closeParen = findMatchingParen(statement, openParen);
        if (closeParen <= openParen) {
            return 0;
        }
        String inner = statement.substring(openParen + 1, closeParen);
        return (int) SqlStatementText.splitTopLevel(inner, ',').stream()
                .filter(part -> !part.trim().isEmpty())
                .count();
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
