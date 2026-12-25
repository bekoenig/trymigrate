package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts PostgreSQL column data type usages from {@code CREATE TABLE} and
 * {@code ALTER TABLE} statements for data type linters.
 */
final class DataTypeSupport {

    private static final String IDENTIFIER =
            "(?:\"(?:[^\"]|\"\")*\"|[A-Za-z_][A-Za-z0-9_$]*)";
    private static final String QUALIFIED_IDENTIFIER =
            IDENTIFIER + "(?:\\s*\\.\\s*" + IDENTIFIER + ")*";

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+(?:(?:(?:GLOBAL|LOCAL)\\s+)?(?:TEMP|TEMPORARY)\\s+|UNLOGGED\\s+)?"
                    + "TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?" + QUALIFIED_IDENTIFIER + "\\s*\\(",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?" + QUALIFIED_IDENTIFIER
                    + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ADD_COLUMN = Pattern.compile(
            "^ADD\\s+(?:COLUMN\\s+)?(?:IF\\s+NOT\\s+EXISTS\\s+)?([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ALTER_COLUMN_TYPE = Pattern.compile(
            "^ALTER\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+(?:SET\\s+DATA\\s+)?TYPE\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern COLUMN_DEFINITION = Pattern.compile(
            "^\\s*(" + IDENTIFIER + ")\\s+([\\s\\S]+)$", Pattern.DOTALL);
    private static final Pattern TABLE_CONSTRAINT_START = Pattern.compile(
            "^(?:CONSTRAINT|PRIMARY|UNIQUE|CHECK|FOREIGN|EXCLUDE|LIKE|INHERITS|PARTITION|OF|TYPEOF)\\b",
            Pattern.CASE_INSENSITIVE);

    private DataTypeSupport() {
    }

    record TypeUsage(String column, List<String> typeWords, String typeDefinition) {

        String firstWord() {
            return typeWords.isEmpty() ? null : typeWords.get(0);
        }

        String secondWord() {
            return typeWords.size() < 2 ? null : typeWords.get(1);
        }

    }

    static List<TypeUsage> findTypeUsages(String sql) {
        String masked = SqlStatementText.maskCommentsAndStrings(sql);
        String statement = stripTrailingTerminator(masked);
        if (statement.isEmpty()) {
            return List.of();
        }

        Matcher createTable = CREATE_TABLE.matcher(statement);
        if (createTable.find()) {
            int openParen = createTable.end() - 1;
            int closeParen = findMatchingParen(statement, openParen);
            if (closeParen <= openParen) {
                return List.of();
            }
            List<TypeUsage> usages = new ArrayList<>();
            String definitions = statement.substring(openParen + 1, closeParen);
            for (String definition : SqlStatementText.splitTopLevel(definitions, ',')) {
                String trimmed = definition.trim();
                if (trimmed.isEmpty() || TABLE_CONSTRAINT_START.matcher(trimmed).find()) {
                    continue;
                }
                addColumnDefinition(trimmed, usages);
            }
            return usages;
        }

        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (!alterTable.matches()) {
            return List.of();
        }
        List<TypeUsage> usages = new ArrayList<>();
        for (String action : SqlStatementText.splitTopLevel(alterTable.group(1), ',')) {
            String trimmed = action.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Matcher addColumn = ADD_COLUMN.matcher(trimmed);
            if (addColumn.matches()) {
                String remainder = addColumn.group(1).trim();
                if (!TABLE_CONSTRAINT_START.matcher(remainder).find()) {
                    addColumnDefinition(remainder, usages);
                }
                continue;
            }
            Matcher alterType = ALTER_COLUMN_TYPE.matcher(trimmed);
            if (alterType.matches()) {
                addUsage(unquote(alterType.group(1)), alterType.group(2), usages);
            }
        }
        return usages;
    }

    private static void addColumnDefinition(String definition, List<TypeUsage> usages) {
        Matcher columnDefinition = COLUMN_DEFINITION.matcher(definition);
        if (columnDefinition.matches()) {
            addUsage(unquote(columnDefinition.group(1)), columnDefinition.group(2), usages);
        }
    }

    private static void addUsage(String column, String typeDefinition, List<TypeUsage> usages) {
        List<String> typeWords = leadingTypeWords(typeDefinition);
        if (!typeWords.isEmpty()) {
            usages.add(new TypeUsage(column, typeWords, typeDefinition));
        }
    }

    private static List<String> leadingTypeWords(String typeDefinition) {
        List<String> words = new ArrayList<>();
        List<SqlStatementText.Token> tokens = SqlStatementText.tokenize(
                SqlStatementText.normalize(typeDefinition));
        int index = 0;
        while (index < tokens.size()) {
            SqlStatementText.Token token = tokens.get(index);
            if (!token.word()) {
                break;
            }
            if (index + 2 < tokens.size()
                    && tokens.get(index + 1).isSymbol(".")
                    && tokens.get(index + 2).word()) {
                // Skip schema qualifiers such as pg_catalog.money.
                index += 2;
                continue;
            }
            words.add(token.text().toUpperCase(Locale.ROOT));
            index++;
        }
        return words;
    }

    private static int findMatchingParen(String sql, int openIndex) {
        if (openIndex < 0 || openIndex >= sql.length() || sql.charAt(openIndex) != '(') {
            return -1;
        }
        int depth = 0;
        boolean inDoubleQuote = false;
        for (int index = openIndex; index < sql.length(); index++) {
            char current = sql.charAt(index);
            if (inDoubleQuote) {
                if (current == '"') {
                    if (index + 1 < sql.length() && sql.charAt(index + 1) == '"') {
                        index++;
                    } else {
                        inDoubleQuote = false;
                    }
                }
                continue;
            }
            if (current == '"') {
                inDoubleQuote = true;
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
        }
        return -1;
    }

    private static String unquote(String identifier) {
        String trimmed = identifier.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1).replace("\"\"", "\"");
        }
        return trimmed;
    }

    private static String stripTrailingTerminator(String sql) {
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

}
