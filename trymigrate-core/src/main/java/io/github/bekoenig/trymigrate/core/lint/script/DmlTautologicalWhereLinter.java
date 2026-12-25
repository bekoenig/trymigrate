package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting {@code UPDATE} and {@code DELETE} statements whose top-level
 * {@code WHERE} condition is always true, making the statement behave like an unbounded DML
 * statement.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * DELETE FROM customers WHERE TRUE;
 * UPDATE orders SET status = 'archived' WHERE 1 = 1;
 * DELETE FROM order_items WHERE 1 = 1 OR id = 42;
 * UPDATE payments SET processed = true WHERE NOT FALSE;
 * }</pre>
 * Conditions that depend on row values, for example {@code WHERE id = 1} or
 * {@code WHERE archived_at IS NULL}, are accepted. Statements without a {@code WHERE} clause are
 * reported by {@link DmlWithoutWhereLinter}.
 */
public class DmlTautologicalWhereLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.DmlTautologicalWhereLinter";

    private static final Set<String> CLAUSE_TERMINATORS = Set.of(
            "ORDER", "LIMIT", "OFFSET", "FETCH", "RETURNING", "OPTION", "FOR");

    private static final Pattern NUMERIC_COMPARISON = Pattern.compile(
            "^([+-]?\\d+(?:\\.\\d+)?)\\s*(=|<>|!=|<=|>=|<|>)\\s*([+-]?\\d+(?:\\.\\d+)?)$");

    private static final Pattern NULL_CHECK = Pattern.compile(
            "^NULL\\s+IS\\s+(NOT\\s+)?NULL$", Pattern.CASE_INSENSITIVE);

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
        String normalized = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.normalize(sql));
        String keyword = SqlStatementText.firstStatementKeyword(normalized);
        boolean isDelete = "DELETE".equals(keyword);
        boolean isUpdate = "UPDATE".equals(keyword);
        if (!isDelete && !isUpdate) {
            return List.of();
        }

        String whereClause = topLevelWhereClause(normalized);
        if (whereClause == null || !Boolean.TRUE.equals(evaluate(whereClause))) {
            return List.of();
        }
        return List.of(new ScriptLint(
                (isDelete ? "DELETE" : "UPDATE") + " with always-true WHERE condition"));
    }

    private static String topLevelWhereClause(String normalized) {
        List<SqlStatementText.Token> tokens = SqlStatementText.tokenize(normalized);
        int whereIndex = -1;
        for (int index = 0; index < tokens.size(); index++) {
            SqlStatementText.Token token = tokens.get(index);
            if (token.depth() == 0 && token.isWord("WHERE")) {
                whereIndex = index;
                break;
            }
        }
        if (whereIndex < 0) {
            return null;
        }
        int start = tokens.get(whereIndex).end();
        int end = normalized.length();
        for (int index = whereIndex + 1; index < tokens.size(); index++) {
            SqlStatementText.Token token = tokens.get(index);
            if (token.depth() == 0 && token.word()
                    && CLAUSE_TERMINATORS.contains(token.text().toUpperCase(Locale.ROOT))) {
                end = token.start();
                break;
            }
        }
        String clause = normalized.substring(start, end).trim();
        return clause.isEmpty() ? null : clause;
    }

    private static Boolean evaluate(String rawExpression) {
        String expression = unwrapOuterParentheses(rawExpression.trim());
        if (expression.isEmpty()) {
            return null;
        }

        String upper = expression.toUpperCase(Locale.ROOT);
        if ("TRUE".equals(upper)) {
            return Boolean.TRUE;
        }
        if ("FALSE".equals(upper)) {
            return Boolean.FALSE;
        }

        List<String> orParts = splitByTopLevelWord(expression, "OR");
        if (orParts.size() > 1) {
            boolean unknown = false;
            for (String part : orParts) {
                Boolean value = evaluate(part);
                if (Boolean.TRUE.equals(value)) {
                    return Boolean.TRUE;
                }
                if (value == null) {
                    unknown = true;
                }
            }
            return unknown ? null : Boolean.FALSE;
        }

        List<String> andParts = splitByTopLevelWord(expression, "AND");
        if (andParts.size() > 1) {
            boolean unknown = false;
            for (String part : andParts) {
                Boolean value = evaluate(part);
                if (Boolean.FALSE.equals(value)) {
                    return Boolean.FALSE;
                }
                if (value == null) {
                    unknown = true;
                }
            }
            return unknown ? null : Boolean.TRUE;
        }

        List<SqlStatementText.Token> tokens = SqlStatementText.tokenize(expression).stream()
                .filter(token -> token.depth() == 0)
                .toList();
        if (!tokens.isEmpty() && tokens.get(0).isWord("NOT")
                && tokens.get(0).start() == 0 && tokens.get(0).end() < expression.length()) {
            Boolean negated = evaluate(expression.substring(tokens.get(0).end()));
            return negated == null ? null : !negated;
        }

        Matcher comparison = NUMERIC_COMPARISON.matcher(expression);
        if (comparison.matches()) {
            BigDecimal left = new BigDecimal(comparison.group(1));
            BigDecimal right = new BigDecimal(comparison.group(3));
            int result = left.compareTo(right);
            return switch (comparison.group(2)) {
                case "=" -> result == 0;
                case "<>", "!=" -> result != 0;
                case "<" -> result < 0;
                case ">" -> result > 0;
                case "<=" -> result <= 0;
                case ">=" -> result >= 0;
                default -> null;
            };
        }

        Matcher nullCheck = NULL_CHECK.matcher(expression);
        if (nullCheck.matches()) {
            return nullCheck.group(1) == null;
        }
        return null;
    }

    private static String unwrapOuterParentheses(String expression) {
        String current = expression;
        while (true) {
            String unwrapped = SqlStatementText.unwrapOuterParentheses(current);
            if (unwrapped.equals(current)) {
                return current;
            }
            current = unwrapped;
        }
    }

    private static List<String> splitByTopLevelWord(String expression, String word) {
        List<SqlStatementText.Token> tokens = SqlStatementText.tokenize(expression).stream()
                .filter(token -> token.depth() == 0 && token.isWord(word))
                .toList();
        if (tokens.isEmpty()) {
            return List.of(expression);
        }
        List<String> parts = new ArrayList<>();
        int start = 0;
        for (SqlStatementText.Token token : tokens) {
            parts.add(expression.substring(start, token.start()).trim());
            start = token.end();
        }
        parts.add(expression.substring(start).trim());
        return parts;
    }

}
