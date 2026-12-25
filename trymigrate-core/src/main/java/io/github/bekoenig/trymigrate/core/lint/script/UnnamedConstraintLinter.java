package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting constraints added without an explicit {@code CONSTRAINT <name>} clause.
 * <p>
 * By default only {@code ALTER TABLE ... ADD ...} actions are inspected. Set the boolean
 * configuration parameter {@code checkCreateTable} to {@code true} to also inspect table-level
 * constraints inside {@code CREATE TABLE} statements. Inline column constraints such as
 * {@code id int PRIMARY KEY} are never reported.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE orders ADD CHECK (total >= 0);
 * ALTER TABLE orders ADD UNIQUE (order_number);
 * ALTER TABLE orders ADD FOREIGN KEY (customer_id) REFERENCES customers (id);
 * }</pre>
 * Named constraints such as {@code ADD CONSTRAINT ck_total CHECK (total >= 0)} are accepted.
 * With {@code checkCreateTable=true}, unnamed table-level constraints in
 * {@code CREATE TABLE orders (id bigint, CHECK (id > 0))} are also flagged.
 */
public class UnnamedConstraintLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.UnnamedConstraintLinter";

    /**
     * Configuration key to also inspect table-level constraints in {@code CREATE TABLE}.
     */
    public static final String CONFIG_CHECK_CREATE_TABLE = "checkCreateTable";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + QUALIFIED_IDENTIFIER + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+(?:(?:(?:GLOBAL|LOCAL|PRIVATE)\\s+)?(?:TEMP|TEMPORARY)\\s+"
                    + "|(?:UNLOGGED|MEMORY|CACHED|TEXT)\\s+)?TABLE\\s+"
                    + "(?:IF\\s+NOT\\s+EXISTS\\s+)?" + QUALIFIED_IDENTIFIER + "\\s*\\(",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private boolean checkCreateTable;

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.medium;
    }

    @Override
    public void configure(Map<String, Object> config) {
        if (config == null) {
            return;
        }
        Object value = config.get(CONFIG_CHECK_CREATE_TABLE);
        if (value != null) {
            checkCreateTable = Boolean.parseBoolean(String.valueOf(value));
        }
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        String masked = SqlStatementText.maskCommentsAndStrings(sql);
        String statement = stripTrailingTerminator(masked);
        if (statement.isBlank()) {
            return List.of();
        }

        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (alterTable.matches()) {
            List<ScriptLint> findings = new ArrayList<>();
            for (String action : SqlStatementText.splitTopLevel(alterTable.group(1), ',')) {
                addAlterFindings(action.trim(), findings);
            }
            return findings;
        }

        if (checkCreateTable) {
            Matcher createTable = CREATE_TABLE.matcher(statement);
            if (createTable.find()) {
                int openParen = createTable.end() - 1;
                int closeParen = findMatchingParen(masked, openParen);
                if (closeParen > openParen) {
                    List<ScriptLint> findings = new ArrayList<>();
                    String columnDefinitions = masked.substring(openParen + 1, closeParen);
                    for (String definition : SqlStatementText.splitTopLevel(columnDefinitions, ',')) {
                        String unnamed = unnamedTableConstraintType(definition);
                        if (unnamed != null) {
                            findings.add(new ScriptLint(unnamed + " constraint without explicit name"));
                        }
                    }
                    return findings;
                }
            }
        }
        return List.of();
    }

    private static void addAlterFindings(String action, List<ScriptLint> findings) {
        if (startsWithWord(action, "ADD")) {
            String afterAdd = action.substring("ADD".length()).trim();
            String unwrapped = SqlStatementText.unwrapOuterParentheses(afterAdd);
            if (!unwrapped.equals(afterAdd)) {
                for (String definition : SqlStatementText.splitTopLevel(unwrapped, ',')) {
                    String unnamed = unnamedTableConstraintType(definition.trim());
                    if (unnamed != null) {
                        findings.add(new ScriptLint("ADD " + unnamed
                                + " constraint without explicit name"));
                    }
                }
                return;
            }
        }
        String unnamed = unnamedConstraintType(SqlStatementText.normalize(action));
        if (unnamed != null) {
            findings.add(new ScriptLint("ADD " + unnamed + " constraint without explicit name"));
        }
    }

    private static boolean startsWithWord(String sql, String word) {
        return sql.regionMatches(true, 0, word, 0, word.length())
                && (sql.length() == word.length()
                || !Character.isLetterOrDigit(sql.charAt(word.length())));
    }

    private static String unnamedConstraintType(String action) {
        List<SqlStatementText.Token> tokens = topLevelTokens(action);
        int index = 0;
        if (isWord(tokens, 0, "WITH")
                && (isWord(tokens, 1, "CHECK") || isWord(tokens, 1, "NOCHECK"))) {
            index = 2;
        }
        if (!isWord(tokens, index, "ADD")) {
            return null;
        }
        return constraintTypeAt(tokens, index + 1);
    }

    private static String unnamedTableConstraintType(String definition) {
        return constraintTypeAt(topLevelTokens(definition), 0);
    }

    private static String constraintTypeAt(List<SqlStatementText.Token> tokens, int index) {
        if (index < 0 || index >= tokens.size()) {
            return null;
        }
        SqlStatementText.Token firstToken = tokens.get(index);
        if (!firstToken.word()) {
            return null;
        }
        String first = firstToken.text().toUpperCase(Locale.ROOT);
        if ("CONSTRAINT".equals(first)) {
            return null;
        }
        if ("PRIMARY".equals(first) && isWord(tokens, index + 1, "KEY")) {
            return "PRIMARY KEY";
        }
        if ("FOREIGN".equals(first) && isWord(tokens, index + 1, "KEY")) {
            return "FOREIGN KEY";
        }
        if ("UNIQUE".equals(first)) {
            return isUnnamedUnique(tokens, index + 1) ? "UNIQUE" : null;
        }
        if ("CHECK".equals(first) || "EXCLUDE".equals(first)) {
            return first;
        }
        return null;
    }

    private static boolean isUnnamedUnique(List<SqlStatementText.Token> tokens, int afterUnique) {
        if (afterUnique >= tokens.size()) {
            return false;
        }
        SqlStatementText.Token next = tokens.get(afterUnique);
        if (next.isWord("KEY") || next.isWord("INDEX")) {
            if (afterUnique + 1 >= tokens.size()) {
                return false;
            }
            SqlStatementText.Token afterKey = tokens.get(afterUnique + 1);
            if (afterKey.isSymbol("(")) {
                return true;
            }
            return afterKey.word() && isUnnamedUniqueOption(
                    afterKey.text().toUpperCase(Locale.ROOT));
        }
        if (next.isSymbol("(")) {
            return true;
        }
        return next.word() && isUnnamedUniqueOption(next.text().toUpperCase(Locale.ROOT));
    }

    private static boolean isUnnamedUniqueOption(String word) {
        return "USING".equals(word) || "NULLS".equals(word) || "NOT".equals(word)
                || "DEFERRABLE".equals(word) || "INITIALLY".equals(word)
                || "VISIBLE".equals(word) || "INVISIBLE".equals(word);
    }

    private static boolean isWord(List<SqlStatementText.Token> tokens, int index, String word) {
        return index >= 0 && index < tokens.size() && tokens.get(index).isWord(word);
    }

    private static List<SqlStatementText.Token> topLevelTokens(String sql) {
        return SqlStatementText.tokenize(SqlStatementText.normalize(sql)).stream()
                .filter(token -> token.depth() == 0)
                .toList();
    }

    private static int findMatchingParen(String sql, int openIndex) {
        if (openIndex < 0) {
            return -1;
        }
        int depth = 0;
        int index = openIndex;
        int length = sql.length();
        while (index < length) {
            char current = sql.charAt(index);
            if (current == '"') {
                index++;
                while (index < length) {
                    if (sql.charAt(index) == '"') {
                        if (index + 1 < length && sql.charAt(index + 1) == '"') {
                            index += 2;
                            continue;
                        }
                        index++;
                        break;
                    }
                    index++;
                }
                continue;
            }
            if (current == '`') {
                index++;
                while (index < length) {
                    if (sql.charAt(index) == '`') {
                        if (index + 1 < length && sql.charAt(index + 1) == '`') {
                            index += 2;
                            continue;
                        }
                        index++;
                        break;
                    }
                    index++;
                }
                continue;
            }
            if (current == '[' && index + 1 < length && sql.charAt(index + 1) != ']') {
                index++;
                while (index < length) {
                    if (sql.charAt(index) == ']') {
                        if (index + 1 < length && sql.charAt(index + 1) == ']') {
                            index += 2;
                            continue;
                        }
                        index++;
                        break;
                    }
                    index++;
                }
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

    private static String stripTrailingTerminator(String sql) {
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

}
