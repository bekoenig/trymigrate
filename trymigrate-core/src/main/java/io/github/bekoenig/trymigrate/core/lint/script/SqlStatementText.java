package io.github.bekoenig.trymigrate.core.lint.script;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Heuristic SQL text helper for script and statement linters. It removes comments, string literals
 * and quoted identifiers so keyword-based rules do not match inside them.
 * <p>
 * This is intentionally a lightweight lexer, not a full SQL parser. Script linters operate without
 * a database connection and support common cross-DBMS statement shapes. Parser boundaries:
 * <ul>
 *   <li>{@code --} line comments, C-style block comments (treated as nested), and
 *       {@code #} line comments are recognized. A {@code #} starts a comment at the beginning of a
 *       line (after optional whitespace) or when immediately followed by whitespace. This avoids
 *       confusing SQL Server {@code #temp}/{@code ##temp} tables, but an inline {@code #comment}
 *       without whitespace after {@code #} is not recognized as a comment.</li>
 *   <li>Single-quoted literals support doubled quotes ({@code ''}) and backslash escapes
 *       ({@code \'}). Because one shared lexer handles both standard SQL and MySQL-style strings,
 *       a standard-SQL literal ending in a backslash (for example {@code 'C:\'}) can be
 *       interpreted as escaping its closing quote and mask the remainder of the statement.</li>
 *   <li>Double-quoted, backtick-quoted, and bracket-quoted identifiers support doubled closing
 *       delimiters ({@code ""}, {@code ``}, {@code ]]}) and are normalized to a placeholder when
 *       keyword matching must ignore identifier contents.</li>
 *   <li>Dollar-quoted strings ({@code $$...$$} or {@code $tag$...$tag$}) are masked only when a
 *       matching closing tag exists. Unclosed dollar quotes and dialect-specific alternatives such
 *       as Oracle {@code q'...'} quoting are not recognized as strings.</li>
 *   <li>Unterminated block comments mask the remainder of the statement. A non-empty
 *       {@code [...]} sequence is lexed as a quoted identifier, so array subscripts such as
 *       {@code arr[1]} are simplified to an identifier in {@link #normalize(String)}.</li>
 * </ul>
 * All methods are stateless and safe to call concurrently.
 */
public final class SqlStatementText {

    /**
     * Regular expression fragment for an unquoted or quoted SQL identifier
     * (double-quoted, MySQL backtick, or SQL Server bracket syntax).
     */
    public static final String IDENTIFIER =
            "(?:\"(?:[^\"]|\"\")*\"|`(?:[^`]|``)*`|\\[(?:[^\\]]|\\]\\])*\\]|#*[A-Za-z_][A-Za-z0-9_$#]*)";

    /**
     * Regular expression fragment for an optionally schema-qualified SQL identifier.
     */
    public static final String QUALIFIED_IDENTIFIER =
            IDENTIFIER + "(?:\\s*\\.\\s*" + IDENTIFIER + ")*";

    private SqlStatementText() {
    }

    /**
     * Token of normalized SQL. {@code word} is {@code true} for identifier/keyword tokens.
     */
    public record Token(String text, boolean word, int depth, int start, int end) {

        /**
         * Returns {@code true} if this is a word token matching the expected keyword or identifier,
         * ignoring case.
         */
        public boolean isWord(String expected) {
            return word && text.equalsIgnoreCase(expected);
        }

        /**
         * Returns {@code true} if this is a symbol token equal to the expected symbol.
         */
        public boolean isSymbol(String expected) {
            return !word && text.equals(expected);
        }

    }

    /**
     * Replaces comments with spaces, masks string and dollar-quoted literals to {@code ''}, and
     * replaces quoted identifiers with an {@code ident} placeholder while preserving whitespace,
     * punctuation, and unquoted words. Comments and literals are handled according to the
     * heuristic boundaries documented on this class.
     */
    public static String normalize(String sql) {
        if (sql == null || sql.isEmpty()) {
            return "";
        }

        StringBuilder result = new StringBuilder(sql.length());
        int length = sql.length();
        int index = 0;
        while (index < length) {
            char current = sql.charAt(index);

            if (current == '-' && index + 1 < length && sql.charAt(index + 1) == '-') {
                index += 2;
                while (index < length && sql.charAt(index) != '\n' && sql.charAt(index) != '\r') {
                    index++;
                }
                result.append(' ');
                continue;
            }

            if (current == '/' && index + 1 < length && sql.charAt(index + 1) == '*') {
                index = skipBlockComment(sql, index);
                result.append(' ');
                continue;
            }

            if (current == '#' && isHashLineComment(sql, index)) {
                index = skipLineComment(sql, index + 1);
                result.append(' ');
                continue;
            }

            if (current == '\'') {
                index = skipSingleQuoted(sql, index);
                result.append("''");
                continue;
            }

            if (current == '"') {
                index = skipDoubleQuoted(sql, index);
                result.append(" ident ");
                continue;
            }

            if (current == '`') {
                index = skipBacktickQuoted(sql, index);
                result.append(" ident ");
                continue;
            }

            if (current == '[' && isBracketIdentifierStart(sql, index)) {
                index = skipBracketQuoted(sql, index);
                result.append(" ident ");
                continue;
            }

            if (current == '$') {
                int tagEnd = scanDollarTag(sql, index);
                if (tagEnd > index) {
                    String tag = sql.substring(index, tagEnd + 1);
                    int contentEnd = sql.indexOf(tag, tagEnd + 1);
                    if (contentEnd >= 0) {
                        index = contentEnd + tag.length();
                        result.append("''");
                        continue;
                    }
                }
            }

            result.append(current);
            index++;
        }
        return result.toString();
    }

    /**
     * Removes comments and string literals while preserving all other characters, including quoted
     * identifiers. This is useful for parsing object names.
     */
    public static String maskCommentsAndStrings(String sql) {
        if (sql == null || sql.isEmpty()) {
            return "";
        }

        StringBuilder result = new StringBuilder(sql.length());
        int length = sql.length();
        int index = 0;
        while (index < length) {
            char current = sql.charAt(index);

            if (current == '-' && index + 1 < length && sql.charAt(index + 1) == '-') {
                index += 2;
                while (index < length && sql.charAt(index) != '\n' && sql.charAt(index) != '\r') {
                    index++;
                }
                result.append(' ');
                continue;
            }

            if (current == '/' && index + 1 < length && sql.charAt(index + 1) == '*') {
                index = skipBlockComment(sql, index);
                result.append(' ');
                continue;
            }

            if (current == '#' && isHashLineComment(sql, index)) {
                index = skipLineComment(sql, index + 1);
                result.append(' ');
                continue;
            }

            if (current == '\'') {
                index = skipSingleQuoted(sql, index);
                result.append(' ');
                continue;
            }

            if (current == '"') {
                int end = skipDoubleQuoted(sql, index);
                result.append(sql, index, end);
                index = end;
                continue;
            }

            if (current == '`') {
                int end = skipBacktickQuoted(sql, index);
                result.append(sql, index, end);
                index = end;
                continue;
            }

            if (current == '[' && isBracketIdentifierStart(sql, index)) {
                int end = skipBracketQuoted(sql, index);
                result.append(sql, index, end);
                index = end;
                continue;
            }

            if (current == '$') {
                int tagEnd = scanDollarTag(sql, index);
                if (tagEnd > index) {
                    String tag = sql.substring(index, tagEnd + 1);
                    int contentEnd = sql.indexOf(tag, tagEnd + 1);
                    if (contentEnd >= 0) {
                        index = contentEnd + tag.length();
                        result.append(' ');
                        continue;
                    }
                }
            }

            result.append(current);
            index++;
        }
        return result.toString();
    }

    /**
     * Removes leading whitespace and comments from a statement.
     */
    public static String stripLeadingCommentsAndWhitespace(String sql) {
        if (sql == null || sql.isEmpty()) {
            return "";
        }

        int length = sql.length();
        int index = 0;
        while (index < length) {
            char current = sql.charAt(index);
            if (Character.isWhitespace(current) || current == '\uFEFF') {
                index++;
                continue;
            }
            if (current == '-' && index + 1 < length && sql.charAt(index + 1) == '-') {
                index += 2;
                while (index < length && sql.charAt(index) != '\n' && sql.charAt(index) != '\r') {
                    index++;
                }
                continue;
            }
            if (current == '/' && index + 1 < length && sql.charAt(index + 1) == '*') {
                index = skipBlockComment(sql, index);
                continue;
            }
            if (current == '#' && isHashLineComment(sql, index)) {
                index = skipLineComment(sql, index + 1);
                continue;
            }
            break;
        }
        return sql.substring(index);
    }

    /**
     * Returns {@code true} if the statement contains anything executable, i.e. is not just comments,
     * whitespace or empty statements. Comments can appear before, between, or after empty
     * semicolon statements.
     */
    public static boolean hasExecutableContent(String sql) {
        String normalized = normalize(sql);
        return !normalized.isBlank()
                && !normalized.chars().allMatch(c -> c == ';' || Character.isWhitespace(c));
    }

    /**
     * Returns {@code true} if the normalized SQL contains the keyword as a word token at
     * parenthesis depth zero, ignoring case.
     */
    public static boolean hasTopLevelKeyword(String normalizedSql, String keyword) {
        return tokenize(normalizedSql).stream()
                .anyMatch(token -> token.depth() == 0 && token.isWord(keyword));
    }

    /**
     * Checks whether the given consecutive words occur at parenthesis depth zero.
     */
    public static boolean hasTopLevelPhrase(String normalizedSql, String... words) {
        List<Token> tokens = tokenize(normalizedSql);
        List<String> topLevelWords = tokens.stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        if (words.length == 0 || topLevelWords.size() < words.length) {
            return false;
        }
        for (int i = 0; i <= topLevelWords.size() - words.length; i++) {
            boolean match = true;
            for (int j = 0; j < words.length; j++) {
                if (!topLevelWords.get(i + j).equalsIgnoreCase(words[j])) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return true;
            }
        }
        return false;
    }

    /**
     * Splits normalized SQL into word, parenthesis, doubled-quote, and single-character symbol
     * tokens, recording the parenthesis depth at each token. Expects comments and literals to have
     * been processed by {@link #normalize(String)}.
     */
    public static List<Token> tokenize(String normalizedSql) {
        List<Token> tokens = new ArrayList<>();
        if (normalizedSql == null) {
            return tokens;
        }
        int depth = 0;
        int index = 0;
        int length = normalizedSql.length();
        while (index < length) {
            char current = normalizedSql.charAt(index);
            if (Character.isWhitespace(current)) {
                index++;
                continue;
            }
            if (Character.isLetter(current) || current == '_') {
                int start = index;
                index++;
                while (index < length) {
                    char part = normalizedSql.charAt(index);
                    if (!Character.isLetterOrDigit(part) && part != '_' && part != '$') {
                        break;
                    }
                    index++;
                }
                tokens.add(new Token(normalizedSql.substring(start, index), true, depth, start, index));
                continue;
            }
            if (current == '(') {
                tokens.add(new Token("(", false, depth, index, index + 1));
                depth++;
                index++;
                continue;
            }
            if (current == ')') {
                if (depth > 0) {
                    depth--;
                }
                tokens.add(new Token(")", false, depth, index, index + 1));
                index++;
                continue;
            }
            if (current == '\'' && index + 1 < length && normalizedSql.charAt(index + 1) == '\'') {
                tokens.add(new Token("''", false, depth, index, index + 2));
                index += 2;
                continue;
            }
            tokens.add(new Token(String.valueOf(current), false, depth, index, index + 1));
            index++;
        }
        return tokens;
    }


    /**
     * Removes SQL comments while preserving string literals and quoted identifiers. Useful for
     * inspecting string arguments of statements without being confused by comments.
     */
    public static String stripComments(String sql) {
        if (sql == null || sql.isEmpty()) {
            return "";
        }
        StringBuilder result = new StringBuilder(sql.length());
        int length = sql.length();
        int index = 0;
        while (index < length) {
            char current = sql.charAt(index);
            if (current == '-' && index + 1 < length && sql.charAt(index + 1) == '-') {
                index += 2;
                while (index < length && sql.charAt(index) != '\n' && sql.charAt(index) != '\r') {
                    index++;
                }
                result.append(' ');
                continue;
            }
            if (current == '/' && index + 1 < length && sql.charAt(index + 1) == '*') {
                index = skipBlockComment(sql, index);
                result.append(' ');
                continue;
            }
            if (current == '#' && isHashLineComment(sql, index)) {
                index = skipLineComment(sql, index + 1);
                result.append(' ');
                continue;
            }
            if (current == '\'') {
                int end = skipSingleQuoted(sql, index);
                result.append(sql, index, end);
                index = end;
                continue;
            }
            if (current == '"') {
                int end = skipDoubleQuoted(sql, index);
                result.append(sql, index, end);
                index = end;
                continue;
            }
            if (current == '`') {
                int end = skipBacktickQuoted(sql, index);
                result.append(sql, index, end);
                index = end;
                continue;
            }
            if (current == '[' && isBracketIdentifierStart(sql, index)) {
                int end = skipBracketQuoted(sql, index);
                result.append(sql, index, end);
                index = end;
                continue;
            }
            if (current == '$') {
                int tagEnd = scanDollarTag(sql, index);
                if (tagEnd > index) {
                    String tag = sql.substring(index, tagEnd + 1);
                    int contentEnd = sql.indexOf(tag, tagEnd + 1);
                    if (contentEnd >= 0) {
                        int end = contentEnd + tag.length();
                        result.append(sql, index, end);
                        index = end;
                        continue;
                    }
                }
            }
            result.append(current);
            index++;
        }
        return result.toString();
    }

    /**
     * Checks whether the given consecutive words occur anywhere in the statement (at any
     * parenthesis depth).
     */
    public static boolean hasPhrase(String normalizedSql, String... words) {
        if (words.length == 0) {
            return false;
        }
        List<Token> tokens = tokenize(normalizedSql);
        for (int i = 0; i <= tokens.size() - words.length; i++) {
            boolean match = true;
            for (int j = 0; j < words.length; j++) {
                Token token = tokens.get(i + j);
                if (!token.word() || !token.text().equalsIgnoreCase(words[j])) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return true;
            }
        }
        return false;
    }

    /**
     * Splits a SQL fragment by a delimiter character at parenthesis depth zero, ignoring quoted
     * identifiers and string literals. Expects comments to have been removed or masked first.
     */
    public static List<String> splitTopLevel(String sql, char delimiter) {
        List<String> parts = new ArrayList<>();
        if (sql == null || sql.isEmpty()) {
            parts.add("");
            return parts;
        }
        int depth = 0;
        int start = 0;
        int index = 0;
        int length = sql.length();
        while (index < length) {
            char current = sql.charAt(index);
            if (current == '\'') {
                index = skipSingleQuoted(sql, index);
                continue;
            }
            if (current == '"') {
                index = skipDoubleQuoted(sql, index);
                continue;
            }
            if (current == '`') {
                index = skipBacktickQuoted(sql, index);
                continue;
            }
            if (current == '[' && isBracketIdentifierStart(sql, index)) {
                index = skipBracketQuoted(sql, index);
                continue;
            }
            if (current == '(') {
                depth++;
                index++;
                continue;
            }
            if (current == ')') {
                if (depth > 0) {
                    depth--;
                }
                index++;
                continue;
            }
            if (current == delimiter && depth == 0) {
                parts.add(sql.substring(start, index));
                start = index + 1;
            }
            index++;
        }
        parts.add(sql.substring(start));
        return parts;
    }

    /**
     * Removes one pair of outer parentheses if the entire trimmed expression is wrapped in them.
     */
    public static String unwrapOuterParentheses(String sql) {
        if (sql == null) {
            return null;
        }
        String trimmed = sql.trim();
        if (trimmed.length() < 2 || trimmed.charAt(0) != '('
                || trimmed.charAt(trimmed.length() - 1) != ')') {
            return trimmed;
        }
        int index = 0;
        int depth = 0;
        int length = trimmed.length();
        while (index < length) {
            char current = trimmed.charAt(index);
            if (current == '\'') {
                index = skipSingleQuoted(trimmed, index);
                continue;
            }
            if (current == '"') {
                index = skipDoubleQuoted(trimmed, index);
                continue;
            }
            if (current == '`') {
                index = skipBacktickQuoted(trimmed, index);
                continue;
            }
            if (current == '[' && isBracketIdentifierStart(trimmed, index)) {
                index = skipBracketQuoted(trimmed, index);
                continue;
            }
            if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;
                if (depth == 0) {
                    return index == length - 1 ? trimmed.substring(1, length - 1).trim() : trimmed;
                }
            }
            index++;
        }
        return trimmed;
    }

    /**
     * Finds the index of a top-level keyword in masked SQL, or {@code -1} if it is not present.
     * Parenthesized expressions, string literals, and quoted identifiers are skipped; expects
     * comments to have been removed or masked first.
     */
    public static int indexOfTopLevelWord(String sql, Set<String> words) {
        if (sql == null || words.isEmpty()) {
            return -1;
        }
        int depth = 0;
        int index = 0;
        int length = sql.length();
        while (index < length) {
            char current = sql.charAt(index);
            if (current == '\'') {
                index = skipSingleQuoted(sql, index);
                continue;
            }
            if (current == '"') {
                index = skipDoubleQuoted(sql, index);
                continue;
            }
            if (current == '`') {
                index = skipBacktickQuoted(sql, index);
                continue;
            }
            if (current == '[' && isBracketIdentifierStart(sql, index)) {
                index = skipBracketQuoted(sql, index);
                continue;
            }
            if (current == '(') {
                depth++;
                index++;
                continue;
            }
            if (current == ')') {
                if (depth > 0) {
                    depth--;
                }
                index++;
                continue;
            }
            if (Character.isLetter(current) || current == '_') {
                int start = index;
                index++;
                while (index < length) {
                    char part = sql.charAt(index);
                    if (!Character.isLetterOrDigit(part) && part != '_' && part != '$' && part != '#') {
                        break;
                    }
                    index++;
                }
                if (depth == 0
                        && words.contains(sql.substring(start, index).toUpperCase(Locale.ROOT))) {
                    return start;
                }
                continue;
            }
            index++;
        }
        return -1;
    }

    /**
     * Removes trailing semicolons and whitespace from a SQL statement.
     */
    public static String stripTrailingTerminator(String sql) {
        if (sql == null) {
            return "";
        }
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

    /**
     * Strips quotes from an identifier in double-quote, backtick, or bracket form.
     */
    public static String unquoteIdentifier(String identifier) {
        if (identifier == null) {
            return "";
        }
        String trimmed = identifier.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1).replace("\"\"", "\"");
        }
        if (trimmed.length() >= 2 && trimmed.startsWith("`") && trimmed.endsWith("`")) {
            return trimmed.substring(1, trimmed.length() - 1).replace("``", "`");
        }
        if (trimmed.length() >= 2 && trimmed.startsWith("[") && trimmed.endsWith("]")) {
            return trimmed.substring(1, trimmed.length() - 1).replace("]]", "]");
        }
        return trimmed;
    }

    /**
     * Returns the leading keyword of the SQL statement, looking through an optional
     * {@code WITH} clause, or {@code null} if no keyword could be determined.
     */
    public static String firstStatementKeyword(String normalizedSql) {
        Word first = readWord(normalizedSql, skipWhitespace(normalizedSql, 0));
        if (first == null) {
            return null;
        }
        if (!"WITH".equalsIgnoreCase(first.word())) {
            return first.word().toUpperCase(Locale.ROOT);
        }

        int index = skipWhitespace(normalizedSql, first.end());
        Word maybeRecursive = readWord(normalizedSql, index);
        if (maybeRecursive != null && "RECURSIVE".equalsIgnoreCase(maybeRecursive.word())) {
            index = skipWhitespace(normalizedSql, maybeRecursive.end());
        }

        while (index < normalizedSql.length()) {
            Word cteName = readWord(normalizedSql, index);
            if (cteName == null) {
                return null;
            }
            index = skipWhitespace(normalizedSql, cteName.end());
            if (index < normalizedSql.length() && normalizedSql.charAt(index) == '(') {
                index = skipBalanced(normalizedSql, index);
                index = skipWhitespace(normalizedSql, index);
            }

            Word as = readWord(normalizedSql, index);
            if (as == null || !"AS".equalsIgnoreCase(as.word())) {
                return null;
            }
            index = skipWhitespace(normalizedSql, as.end());

            Word modifier = readWord(normalizedSql, index);
            if (modifier != null && "NOT".equalsIgnoreCase(modifier.word())) {
                index = skipWhitespace(normalizedSql, modifier.end());
                Word materialized = readWord(normalizedSql, index);
                if (materialized != null && "MATERIALIZED".equalsIgnoreCase(materialized.word())) {
                    index = skipWhitespace(normalizedSql, materialized.end());
                }
            } else if (modifier != null && "MATERIALIZED".equalsIgnoreCase(modifier.word())) {
                index = skipWhitespace(normalizedSql, modifier.end());
            }

            if (index >= normalizedSql.length() || normalizedSql.charAt(index) != '(') {
                return null;
            }
            index = skipWhitespace(normalizedSql, skipBalanced(normalizedSql, index));
            if (index < normalizedSql.length() && normalizedSql.charAt(index) == ',') {
                index = skipWhitespace(normalizedSql, index + 1);
                continue;
            }

            Word mainStatement = readWord(normalizedSql, index);
            return mainStatement == null ? null : mainStatement.word().toUpperCase(Locale.ROOT);
        }
        return null;
    }

    private static int skipBlockComment(String sql, int start) {
        int index = start + 2;
        int depth = 1;
        int length = sql.length();
        while (index < length && depth > 0) {
            if (index + 1 < length && sql.charAt(index) == '/' && sql.charAt(index + 1) == '*') {
                depth++;
                index += 2;
            } else if (index + 1 < length && sql.charAt(index) == '*' && sql.charAt(index + 1) == '/') {
                depth--;
                index += 2;
            } else {
                index++;
            }
        }
        return index;
    }

    private static int skipLineComment(String sql, int start) {
        int index = start;
        int length = sql.length();
        while (index < length && sql.charAt(index) != '\n' && sql.charAt(index) != '\r') {
            index++;
        }
        return index;
    }

    private static boolean isHashLineComment(String sql, int index) {
        int length = sql.length();
        if (index + 1 < length && Character.isWhitespace(sql.charAt(index + 1))) {
            return true;
        }
        int cursor = index - 1;
        while (cursor >= 0 && sql.charAt(cursor) != '\n' && sql.charAt(cursor) != '\r') {
            if (!Character.isWhitespace(sql.charAt(cursor))) {
                return false;
            }
            cursor--;
        }
        return true;
    }

    private static int skipSingleQuoted(String sql, int start) {
        int index = start + 1;
        int length = sql.length();
        while (index < length) {
            char current = sql.charAt(index);
            if (current == '\'') {
                if (index + 1 < length && sql.charAt(index + 1) == '\'') {
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            if (current == '\\' && index + 1 < length) {
                index += 2;
                continue;
            }
            index++;
        }
        return length;
    }

    private static int skipDoubleQuoted(String sql, int start) {
        int index = start + 1;
        int length = sql.length();
        while (index < length) {
            if (sql.charAt(index) == '"') {
                if (index + 1 < length && sql.charAt(index + 1) == '"') {
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            index++;
        }
        return length;
    }

    private static int skipBacktickQuoted(String sql, int start) {
        int index = start + 1;
        int length = sql.length();
        while (index < length) {
            if (sql.charAt(index) == '`') {
                if (index + 1 < length && sql.charAt(index + 1) == '`') {
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            index++;
        }
        return length;
    }

    private static boolean isBracketIdentifierStart(String sql, int index) {
        return sql.charAt(index) == '['
                && index + 1 < sql.length()
                && sql.charAt(index + 1) != ']';
    }

    private static int skipBracketQuoted(String sql, int start) {
        int index = start + 1;
        int length = sql.length();
        while (index < length) {
            if (sql.charAt(index) == ']') {
                if (index + 1 < length && sql.charAt(index + 1) == ']') {
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            index++;
        }
        return length;
    }

    /**
     * Returns the index of the closing {@code $} of a dollar-quote tag beginning at {@code start},
     * or {@code -1} if the {@code $} is not a dollar-quote tag.
     */
    private static int scanDollarTag(String sql, int start) {
        int index = start + 1;
        int length = sql.length();
        while (index < length) {
            char current = sql.charAt(index);
            if (current == '$') {
                return index;
            }
            if (!Character.isLetterOrDigit(current) && current != '_') {
                return -1;
            }
            index++;
        }
        return -1;
    }

    private static int skipWhitespace(String sql, int start) {
        int index = start;
        while (index < sql.length() && Character.isWhitespace(sql.charAt(index))) {
            index++;
        }
        return index;
    }

    private static Word readWord(String sql, int start) {
        int index = start;
        if (index >= sql.length()) {
            return null;
        }
        char first = sql.charAt(index);
        if (!Character.isLetter(first) && first != '_') {
            return null;
        }
        index++;
        while (index < sql.length()) {
            char current = sql.charAt(index);
            if (!Character.isLetterOrDigit(current) && current != '_' && current != '$') {
                break;
            }
            index++;
        }
        return new Word(sql.substring(start, index), index);
    }

    private static int skipBalanced(String sql, int start) {
        int index = start;
        int depth = 0;
        while (index < sql.length()) {
            char current = sql.charAt(index);
            if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;
                if (depth == 0) {
                    return index + 1;
                }
            }
            index++;
        }
        return index;
    }

    private record Word(String word, int end) {
    }

}
