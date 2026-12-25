package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting {@code ADD COLUMN} statements that add a {@code STORED} generated
 * column or an identity column to an existing table.
 * <p>
 * PostgreSQL must compute and persist values for every existing row during {@code ALTER TABLE},
 * rewriting the table under an {@code ACCESS EXCLUSIVE} lock. Add the column without generated or
 * identity semantics, backfill in batches, and enforce the final definition afterwards, or create
 * the column together with a newly created table. Virtual generated columns do not require a
 * rewrite and are accepted.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE customers ADD COLUMN display_name text
 *     GENERATED ALWAYS AS (first_name || ' ' || last_name) STORED;
 * ALTER TABLE customers ADD COLUMN surrogate_id bigint GENERATED ALWAYS AS IDENTITY;
 * }</pre>
 * Tables created earlier in the same migration script are exempt because they are still empty.
 */
public class AddColumnRewriteLinter
        implements TrymigrateScriptLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.AddColumnRewriteLinter";

    private static final String IDENTIFIER =
            "(?:\"(?:[^\"]|\"\")*\"|[A-Za-z_][A-Za-z0-9_$]*)";
    private static final String QUALIFIED_IDENTIFIER =
            IDENTIFIER + "(?:\\s*\\.\\s*" + IDENTIFIER + ")*";

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+(?:(?:(?:GLOBAL|LOCAL)\\s+)?(?:TEMP|TEMPORARY)\\s+|UNLOGGED\\s+)?"
                    + "TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(" + QUALIFIED_IDENTIFIER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?(" + QUALIFIED_IDENTIFIER
                    + ")\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ADD_ACTION = Pattern.compile(
            "^ADD\\s+([\\s\\S]+)$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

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
            String masked = SqlStatementText.maskCommentsAndStrings(statement);
            String cleaned = stripTrailingTerminator(masked);
            Matcher createMatcher = CREATE_TABLE.matcher(cleaned);
            if (createMatcher.find()) {
                List<String> tableParts = parseIdentifierParts(createMatcher.group(1));
                if (!tableParts.isEmpty()) {
                    createdBareNames.add(tableParts.get(tableParts.size() - 1));
                    createdQualifiedNames.add(qualifiedKey(tableParts));
                }
                continue;
            }

            Matcher alterMatcher = ALTER_TABLE.matcher(cleaned);
            if (!alterMatcher.matches()) {
                continue;
            }
            List<String> tableParts = parseIdentifierParts(alterMatcher.group(1));
            if (tableParts.isEmpty() || wasCreated(tableParts, createdBareNames, createdQualifiedNames)) {
                continue;
            }
            for (String action : SqlStatementText.splitTopLevel(alterMatcher.group(2), ',')) {
                addFindings(action, findings);
            }
        }
        return findings;
    }

    private static void addFindings(String action, List<ScriptLint> findings) {
        Matcher addMatcher = ADD_ACTION.matcher(action.trim());
        if (!addMatcher.matches()) {
            return;
        }
        String remainder = addMatcher.group(1).trim();
        if (CONSTRAINT_START.matcher(remainder).find()) {
            return;
        }
        Matcher columnMatcher = LEADING_COLUMN.matcher(remainder);
        if (!columnMatcher.matches()) {
            return;
        }
        String column = unquote(columnMatcher.group(1));
        String definition = SqlStatementText.normalize(columnMatcher.group(2));
        if (!SqlStatementText.hasTopLevelKeyword(definition, "GENERATED")) {
            return;
        }
        if (SqlStatementText.hasTopLevelKeyword(definition, "STORED")) {
            findings.add(new ScriptLint("ADD COLUMN " + column
                    + " GENERATED ... STORED computes every row and rewrites the table"));
        } else if (SqlStatementText.hasTopLevelPhrase(definition, "AS", "IDENTITY")) {
            findings.add(new ScriptLint("ADD COLUMN " + column
                    + " GENERATED ... AS IDENTITY populates every row and rewrites the table"));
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
