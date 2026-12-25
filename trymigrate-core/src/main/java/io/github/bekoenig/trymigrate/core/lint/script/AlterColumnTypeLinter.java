package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting column type changes, which can rewrite the whole table and block
 * concurrent access. It recognizes the common DBMS syntaxes:
 * PostgreSQL/DB2/H2 style {@code ALTER TABLE ... ALTER [COLUMN] ... [SET DATA] TYPE ...},
 * SQL Server/H2/HSQLDB style {@code ALTER TABLE ... ALTER [COLUMN] ... <type>},
 * MySQL/MariaDB {@code ALTER TABLE ... MODIFY [COLUMN] ... <type>} and
 * {@code CHANGE [COLUMN] old new <type>}, and Oracle {@code MODIFY ...} (including parenthesized
 * {@code MODIFY (...)} forms).
 * <p>
 * Use the {@code allowedTypes} configuration parameter to allow target data types that are known
 * to be safe (for example {@code varchar} for widening changes). Type modifiers such as lengths
 * for {@code VARCHAR}/{@code CHAR} or precision and scale for {@code NUMERIC} are accepted in both
 * the SQL statement and allowlist entries and are ignored when comparing. Common aliases such as
 * {@code character varying}, {@code character}, and {@code decimal} are normalized as well.
 * Column constraints/options after the type (for example MySQL {@code NOT NULL DEFAULT ...}) are
 * ignored when extracting the target type.
 * <p>
 * Examples that are flagged unless the target type is listed in {@code allowedTypes}:
 * <pre>{@code
 * ALTER TABLE orders ALTER COLUMN total TYPE numeric(12, 2);
 * ALTER TABLE orders ALTER total SET DATA TYPE bigint USING total::bigint;
 * ALTER TABLE orders MODIFY COLUMN total DECIMAL(12, 2) NOT NULL;
 * ALTER TABLE orders CHANGE COLUMN total order_total NUMERIC(12, 2);
 * ALTER TABLE [dbo].[orders] ALTER COLUMN total DECIMAL(12, 2) NOT NULL;
 * ALTER TABLE orders MODIFY (total NUMERIC(12, 2) NOT NULL);
 * }</pre>
 */
public class AlterColumnTypeLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter";

    /**
     * Configuration key for a list of allowed target data types.
     */
    public static final String CONFIG_ALLOWED_TYPES = "allowedTypes";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + QUALIFIED_IDENTIFIER + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_COLUMN_TYPE = Pattern.compile(
            "^ALTER\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+"
                    + "(?:SET\\s+DATA\\s+)?TYPE\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_COLUMN_IMPLICIT_TYPE = Pattern.compile(
            "^ALTER\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern MODIFY_COLUMN = Pattern.compile(
            "^MODIFY\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern MODIFY_COLUMN_DEFINITION = Pattern.compile(
            "^(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern CHANGE_COLUMN = Pattern.compile(
            "^CHANGE\\s+(?:COLUMN\\s+)?(" + IDENTIFIER + ")\\s+(" + IDENTIFIER + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Set<String> TYPE_END_KEYWORDS = Set.of(
            "USING", "COLLATE", "NOT", "NULL", "DEFAULT", "PRIMARY", "UNIQUE", "REFERENCES",
            "CHECK", "CONSTRAINT", "GENERATED", "IDENTITY", "AUTO_INCREMENT", "AUTOINCREMENT",
            "COMMENT", "CHARSET", "FIRST", "AFTER", "ENABLE", "DISABLE", "VISIBLE", "INVISIBLE",
            "STORAGE", "COMPRESSION", "MASKED", "SPARSE", "ROWGUIDCOL", "ALWAYS", "ON");

    private static final Set<String> NON_TYPE_ALTER_ACTIONS = Set.of(
            "SET", "DROP", "ADD", "RESTART", "RESET", "TYPE", "NULL", "NOT", "DEFAULT");

    private static final Pattern TYPE_MODIFIERS = Pattern.compile("\\([^()]*\\)");

    private final Set<String> allowedTypes = new HashSet<>();

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.high;
    }

    @Override
    public void configure(Map<String, Object> config) {
        if (config == null) {
            return;
        }
        allowedTypes.clear();
        for (String type : asStringList(config.get(CONFIG_ALLOWED_TYPES))) {
            String normalized = normalizeTypeName(type);
            if (!normalized.isEmpty()) {
                allowedTypes.add(normalized);
            }
        }
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        String masked = SqlStatementText.maskCommentsAndStrings(sql);
        String statement = stripTrailingTerminator(masked);
        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (!alterTable.matches()) {
            return List.of();
        }

        List<ScriptLint> findings = new ArrayList<>();
        for (String action : SqlStatementText.splitTopLevel(alterTable.group(1), ',')) {
            addFindings(action, findings);
        }
        return findings;
    }

    private void addFindings(String action, List<ScriptLint> findings) {
        String trimmed = stripTrailingTerminator(action.trim());
        if (trimmed.isEmpty()) {
            return;
        }

        Matcher modifyColumn = MODIFY_COLUMN.matcher(trimmed);
        if (modifyColumn.matches()) {
            addTypeFinding(unquote(modifyColumn.group(1)), modifyColumn.group(2), findings);
            return;
        }
        if (startsWithWord(trimmed, "MODIFY")) {
            String afterModify = trimmed.substring("MODIFY".length()).trim();
            String unwrapped = SqlStatementText.unwrapOuterParentheses(afterModify);
            if (!unwrapped.equals(afterModify)) {
                for (String definition : SqlStatementText.splitTopLevel(unwrapped, ',')) {
                    Matcher matcher = MODIFY_COLUMN_DEFINITION.matcher(definition.trim());
                    if (matcher.matches()) {
                        addTypeFinding(unquote(matcher.group(1)), matcher.group(2), findings);
                    }
                }
            }
            return;
        }

        Matcher changeColumn = CHANGE_COLUMN.matcher(trimmed);
        if (changeColumn.matches()) {
            String column = unquote(changeColumn.group(1)) + " TO " + unquote(changeColumn.group(2));
            addTypeFinding(column, changeColumn.group(3), findings);
            return;
        }

        Matcher alterColumn = ALTER_COLUMN_TYPE.matcher(trimmed);
        if (alterColumn.matches()) {
            addTypeFinding(unquote(alterColumn.group(1)), alterColumn.group(2), findings);
            return;
        }

        Matcher implicitAlter = ALTER_COLUMN_IMPLICIT_TYPE.matcher(trimmed);
        if (implicitAlter.matches()) {
            String definition = implicitAlter.group(2).trim();
            String firstKeyword = SqlStatementText.firstStatementKeyword(
                    SqlStatementText.normalize(definition));
            if (firstKeyword != null && NON_TYPE_ALTER_ACTIONS.contains(firstKeyword)) {
                return;
            }
            addTypeFinding(unquote(implicitAlter.group(1)), definition, findings);
        }
    }

    private void addTypeFinding(String column, String rawTypeExpression, List<ScriptLint> findings) {
        String typeExpression = extractTypeExpression(rawTypeExpression);
        if (typeExpression.isEmpty() || allowedTypes.contains(normalizeTypeName(typeExpression))) {
            return;
        }
        String displayType = typeExpression.replaceAll("\\s+", " ");
        findings.add(new ScriptLint(
                "ALTER COLUMN " + column + " TYPE " + displayType + " may rewrite the table and lock it"));
    }

    private static String extractTypeExpression(String rawTypeExpression) {
        String expression = rawTypeExpression.trim();
        int end = SqlStatementText.indexOfTopLevelWord(expression, TYPE_END_KEYWORDS);
        if (end >= 0) {
            expression = expression.substring(0, end).trim();
        }
        return expression;
    }

    private static boolean startsWithWord(String sql, String word) {
        return sql.regionMatches(true, 0, word, 0, word.length())
                && (sql.length() == word.length()
                || !Character.isLetterOrDigit(sql.charAt(word.length())));
    }

    static String normalizeTypeName(String typeExpression) {
        if (typeExpression == null) {
            return "";
        }
        String normalized = typeExpression.trim().toLowerCase(Locale.ROOT);
        normalized = TYPE_MODIFIERS.matcher(normalized).replaceAll(" ");
        normalized = normalized.replaceAll("\\s+", " ").trim();
        normalized = normalized.replaceAll("\\bcharacter\\s+varying\\b", "varchar");
        normalized = normalized.replaceAll("\\bcharacter\\b", "char");
        normalized = normalized.replaceAll("\\bdecimal\\b", "numeric");
        normalized = normalized.replaceAll("\\s*\\[\\s*\\]", "[]");
        return normalized.trim();
    }

    private static Collection<String> asStringList(Object value) {
        List<String> values = new ArrayList<>();
        if (value == null) {
            return values;
        }
        if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (item != null) {
                    values.add(String.valueOf(item));
                }
            }
        } else if (value instanceof Object[] array) {
            for (Object item : array) {
                if (item != null) {
                    values.add(String.valueOf(item));
                }
            }
        } else {
            values.addAll(SqlStatementText.splitTopLevel(String.valueOf(value), ','));
        }
        return values;
    }

    private static String stripTrailingTerminator(String sql) {
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

    private static String unquote(String identifier) {
        return SqlStatementText.unquoteIdentifier(identifier);
    }

}
