package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting {@code ALTER TABLE ... ALTER COLUMN ... SET NOT NULL} statements
 * that are not backed by a validated {@code CHECK (column IS NOT NULL)} constraint.
 * <p>
 * The recommended safe pattern is to add the check constraint with {@code NOT VALID}, validate it
 * with {@code VALIDATE CONSTRAINT}, and only then set {@code NOT NULL}. Tables created earlier in
 * the same migration script are exempt by default because they are still empty.
 * <p>
 * Supported configuration parameters:
 * <ul>
 *   <li>{@code allowedTables}: exact table names (optionally schema-qualified) to ignore.</li>
 *   <li>{@code allowedColumns}: exact {@code table.column} or {@code schema.table.column} names
 *       to ignore.</li>
 *   <li>{@code exemptNewTables}: whether to ignore tables created earlier in the same script
 *       (default {@code true}).</li>
 * </ul>
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE customers ALTER COLUMN email SET NOT NULL;
 *
 * ALTER TABLE customers ADD CONSTRAINT ck_email CHECK (email IS NOT NULL) NOT VALID;
 * ALTER TABLE customers ALTER COLUMN email SET NOT NULL;
 * }</pre>
 * In the second example the last statement is flagged because the check constraint was never
 * validated. The safe sequence is accepted:
 * <pre>{@code
 * ALTER TABLE customers ADD CONSTRAINT ck_email CHECK (email IS NOT NULL) NOT VALID;
 * ALTER TABLE customers VALIDATE CONSTRAINT ck_email;
 * ALTER TABLE customers ALTER COLUMN email SET NOT NULL;
 * }</pre>
 */
public class SetNotNullWithoutSafePatternLinter implements TrymigrateScriptLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.SetNotNullWithoutSafePatternLinter";

    /**
     * Configuration key for allowed table names.
     */
    public static final String CONFIG_ALLOWED_TABLES = "allowedTables";

    /**
     * Configuration key for allowed {@code table.column} names.
     */
    public static final String CONFIG_ALLOWED_COLUMNS = "allowedColumns";

    /**
     * Configuration key to exempt tables created earlier in the same migration script.
     */
    public static final String CONFIG_EXEMPT_NEW_TABLES = "exemptNewTables";

    private static final String IDENTIFIER =
            "(?:\"(?:[^\"]|\"\")*\"|[A-Za-z_][A-Za-z0-9_$]*)";
    private static final String QUALIFIED_IDENTIFIER =
            IDENTIFIER + "(?:\\s*\\.\\s*" + IDENTIFIER + ")*";

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+(?:(?:GLOBAL\\s+)?(?:TEMP|TEMPORARY)\\s+|UNLOGGED\\s+)?TABLE\\s+"
                    + "(?:IF\\s+NOT\\s+EXISTS\\s+)?(" + QUALIFIED_IDENTIFIER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?(" + QUALIFIED_IDENTIFIER
                    + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ADD_CHECK = Pattern.compile(
            "^ADD\\s+(?:CONSTRAINT\\s+(" + IDENTIFIER + ")\\s+)?CHECK\\s*\\(",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern VALIDATE_CONSTRAINT = Pattern.compile(
            "^VALIDATE\\s+CONSTRAINT\\s+(" + IDENTIFIER + ")$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern SET_NOT_NULL = Pattern.compile(
            "^ALTER\\s+(?:COLUMN\\s+)?" + "(" + IDENTIFIER + ")\\s+SET\\s+NOT\\s+NULL$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern NOT_NULL_EXPRESSION = Pattern.compile(
            "^(" + IDENTIFIER + ")\\s+IS\\s+NOT\\s+NULL$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern NOT_NULL_NEGATED_EXPRESSION = Pattern.compile(
            "^NOT\\s*\\(\\s*(" + IDENTIFIER + ")\\s+IS\\s+NULL\\s*\\)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private final List<List<String>> allowedTables = new ArrayList<>();
    private final List<List<String>> allowedColumns = new ArrayList<>();
    private boolean exemptNewTables = true;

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
        allowedTables.clear();
        allowedColumns.clear();
        for (String value : asStringList(config.get(CONFIG_ALLOWED_TABLES))) {
            List<String> parts = parseIdentifierParts(value);
            if (!parts.isEmpty()) {
                allowedTables.add(parts);
            }
        }
        for (String value : asStringList(config.get(CONFIG_ALLOWED_COLUMNS))) {
            List<String> parts = parseIdentifierParts(value);
            if (parts.size() >= 2) {
                allowedColumns.add(parts);
            }
        }
        Object exempt = config.get(CONFIG_EXEMPT_NEW_TABLES);
        if (exempt != null) {
            exemptNewTables = Boolean.parseBoolean(String.valueOf(exempt));
        }
    }

    @Override
    public List<ScriptLint> lint(List<String> statements) {
        Set<String> createdTableKeys = new HashSet<>();
        Map<String, Set<String>> safeColumnsByKey = new HashMap<>();
        Map<String, Map<String, Set<String>>> pendingConstraintsByKey = new HashMap<>();
        List<ScriptLint> findings = new ArrayList<>();

        for (String statement : statements) {
            String masked = SqlStatementText.maskCommentsAndStrings(statement);
            String cleaned = stripTrailingTerminator(masked);

            Matcher createTable = CREATE_TABLE.matcher(cleaned);
            if (createTable.find()) {
                List<String> tableParts = parseIdentifierParts(createTable.group(1));
                if (!tableParts.isEmpty()) {
                    createdTableKeys.addAll(tableKeys(tableParts));
                }
                continue;
            }

            Matcher alterTable = ALTER_TABLE.matcher(cleaned);
            if (!alterTable.matches()) {
                continue;
            }
            List<String> tableParts = parseIdentifierParts(alterTable.group(1));
            if (tableParts.isEmpty()) {
                continue;
            }
            for (String action : SqlStatementText.splitTopLevel(alterTable.group(2), ',')) {
                processAction(tableParts, action.trim(), createdTableKeys, safeColumnsByKey,
                        pendingConstraintsByKey, findings);
            }
        }
        return findings;
    }

    private void processAction(List<String> tableParts, String action, Set<String> createdTableKeys,
                               Map<String, Set<String>> safeColumnsByKey,
                               Map<String, Map<String, Set<String>>> pendingConstraintsByKey,
                               List<ScriptLint> findings) {
        if (action.isEmpty()) {
            return;
        }

        Matcher addCheck = ADD_CHECK.matcher(action);
        if (addCheck.find()) {
            handleAddCheck(tableParts, action, addCheck, safeColumnsByKey, pendingConstraintsByKey);
            return;
        }

        Matcher validate = VALIDATE_CONSTRAINT.matcher(action);
        if (validate.matches()) {
            String constraintName = normalizeIdentifier(validate.group(1));
            Set<String> columns = takePendingConstraint(tableParts, constraintName, pendingConstraintsByKey);
            if (columns != null) {
                addSafeColumns(tableParts, columns, safeColumnsByKey);
            }
            return;
        }

        Matcher setNotNull = SET_NOT_NULL.matcher(action);
        if (!setNotNull.matches()) {
            return;
        }
        String column = normalizeIdentifier(setNotNull.group(1));
        if (isAllowed(tableParts, column)
                || (exemptNewTables && createsMatch(tableParts, createdTableKeys))
                || hasSafeColumn(tableParts, column, safeColumnsByKey)) {
            return;
        }
        findings.add(new ScriptLint(
                "SET NOT NULL on " + String.join(".", tableParts) + "." + column
                        + " without a validated CHECK constraint; use ADD CHECK ... NOT VALID, "
                        + "VALIDATE CONSTRAINT, then SET NOT NULL"));
    }

    private static void handleAddCheck(List<String> tableParts, String action, Matcher addCheck,
                                       Map<String, Set<String>> safeColumnsByKey,
                                       Map<String, Map<String, Set<String>>> pendingConstraintsByKey) {
        int openParen = addCheck.end() - 1;
        int closeParen = findMatchingParen(action, openParen);
        if (closeParen < 0) {
            return;
        }
        String expression = action.substring(openParen + 1, closeParen);
        Set<String> columns = extractNotNullColumns(expression);
        if (columns.isEmpty()) {
            return;
        }
        String tail = action.substring(closeParen + 1);
        String normalizedTail = SqlStatementText.normalize(tail);
        boolean notValid = SqlStatementText.hasTopLevelPhrase(normalizedTail, "NOT", "VALID");
        if (!notValid) {
            addSafeColumns(tableParts, columns, safeColumnsByKey);
            return;
        }
        String constraintName = addCheck.group(1);
        if (constraintName == null) {
            return;
        }
        addPendingConstraint(tableParts, normalizeIdentifier(constraintName), columns,
                pendingConstraintsByKey);
    }

    private static Set<String> extractNotNullColumns(String expression) {
        String trimmed = stripOuterParentheses(expression.trim());
        Matcher direct = NOT_NULL_EXPRESSION.matcher(trimmed);
        if (direct.matches()) {
            return Set.of(normalizeIdentifier(direct.group(1)));
        }
        Matcher negated = NOT_NULL_NEGATED_EXPRESSION.matcher(trimmed);
        if (negated.matches()) {
            return Set.of(normalizeIdentifier(negated.group(1)));
        }
        return Set.of();
    }

    private boolean isAllowed(List<String> tableParts, String column) {
        for (List<String> allowedTable : allowedTables) {
            if (matchesSuffix(tableParts, allowedTable)) {
                return true;
            }
        }
        List<String> tableColumn = new ArrayList<>(tableParts);
        tableColumn.add(column);
        for (List<String> allowedColumn : allowedColumns) {
            if (matchesSuffix(tableColumn, allowedColumn)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesSuffix(List<String> target, List<String> allowed) {
        if (allowed.isEmpty() || allowed.size() > target.size()) {
            return false;
        }
        int offset = target.size() - allowed.size();
        for (int index = 0; index < allowed.size(); index++) {
            if (!target.get(offset + index).equals(allowed.get(index))) {
                return false;
            }
        }
        return true;
    }

    private static boolean createsMatch(List<String> tableParts, Set<String> createdTableKeys) {
        for (String key : tableKeys(tableParts)) {
            if (createdTableKeys.contains(key)) {
                return true;
            }
        }
        return false;
    }

    private static void addSafeColumns(List<String> tableParts, Set<String> columns,
                                       Map<String, Set<String>> safeColumnsByKey) {
        for (String key : tableKeys(tableParts)) {
            safeColumnsByKey.computeIfAbsent(key, ignored -> new HashSet<>()).addAll(columns);
        }
    }

    private static boolean hasSafeColumn(List<String> tableParts, String column,
                                         Map<String, Set<String>> safeColumnsByKey) {
        for (String key : tableKeys(tableParts)) {
            Set<String> columns = safeColumnsByKey.get(key);
            if (columns != null && columns.contains(column)) {
                return true;
            }
        }
        return false;
    }

    private static void addPendingConstraint(List<String> tableParts, String constraintName,
                                             Set<String> columns,
                                             Map<String, Map<String, Set<String>>> pendingConstraintsByKey) {
        for (String key : tableKeys(tableParts)) {
            pendingConstraintsByKey
                    .computeIfAbsent(key, ignored -> new HashMap<>())
                    .put(constraintName, columns);
        }
    }

    private static Set<String> takePendingConstraint(List<String> tableParts, String constraintName,
                                                     Map<String, Map<String, Set<String>>> pendingConstraintsByKey) {
        Set<String> columns = null;
        for (String key : tableKeys(tableParts)) {
            Map<String, Set<String>> byConstraint = pendingConstraintsByKey.get(key);
            if (columns == null && byConstraint != null && byConstraint.containsKey(constraintName)) {
                columns = byConstraint.get(constraintName);
            }
        }
        if (columns != null) {
            for (String key : tableKeys(tableParts)) {
                Map<String, Set<String>> byConstraint = pendingConstraintsByKey.get(key);
                if (byConstraint != null) {
                    byConstraint.remove(constraintName);
                }
            }
        }
        return columns;
    }

    private static Set<String> tableKeys(List<String> tableParts) {
        Set<String> keys = new LinkedHashSet<>();
        String bare = tableParts.get(tableParts.size() - 1);
        keys.add(bare);
        if (tableParts.size() > 1) {
            keys.add(tableParts.get(tableParts.size() - 2) + "." + bare);
        }
        if (tableParts.size() > 2) {
            keys.add(String.join(".", tableParts));
        }
        return keys;
    }

    private static String stripOuterParentheses(String expression) {
        String current = expression.trim();
        while (true) {
            if (current.length() < 2 || !current.startsWith("(")) {
                return current;
            }
            if (findMatchingParen(current, 0) != current.length() - 1) {
                return current;
            }
            current = current.substring(1, current.length() - 1).trim();
        }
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

    private static List<String> parseIdentifierParts(String qualifiedIdentifier) {
        List<String> parts = new ArrayList<>();
        for (String part : SqlStatementText.splitTopLevel(qualifiedIdentifier, '.')) {
            String normalized = normalizeIdentifier(part);
            if (!normalized.isEmpty()) {
                parts.add(normalized);
            }
        }
        return parts;
    }

    private static String normalizeIdentifier(String identifier) {
        String unquoted = unquote(identifier.trim());
        return unquoted.toLowerCase(Locale.ROOT);
    }

    private static String unquote(String identifier) {
        if (identifier.length() >= 2 && identifier.startsWith("\"") && identifier.endsWith("\"")) {
            return identifier.substring(1, identifier.length() - 1).replace("\"\"", "\"");
        }
        return identifier;
    }

    private static List<String> asStringList(Object value) {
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
            for (String part : String.valueOf(value).split(",")) {
                values.add(part);
            }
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

}
