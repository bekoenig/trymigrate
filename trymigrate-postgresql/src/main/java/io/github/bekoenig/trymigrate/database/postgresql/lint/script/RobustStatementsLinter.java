package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting non-idempotent versioned DDL that omits supported
 * {@code IF [NOT] EXISTS} guards.
 * <p>
 * Flyway migrations are normally applied once, but retries, repaired history, baseline drift, or
 * hand-executed SQL can re-run a script against a partially migrated database. Explicit guards such
 * as {@code CREATE TABLE IF NOT EXISTS}, {@code CREATE INDEX IF NOT EXISTS},
 * {@code ALTER TABLE ... ADD COLUMN IF NOT EXISTS}, and {@code DROP ... IF EXISTS} make object
 * creation/removal safe to retry without masking destructive drops (which are still reported by
 * the high-severity destructive DDL linters).
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE customers (id bigint);
 * CREATE INDEX idx_orders_status ON orders (status);
 * DROP TABLE legacy_orders;
 * ALTER TABLE customers ADD COLUMN status text;
 * ALTER TABLE customers DROP COLUMN legacy_name;
 * }</pre>
 * Explicitly guarded variants are accepted:
 * <pre>{@code
 * CREATE TABLE IF NOT EXISTS customers (id bigint);
 * CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_orders_status ON orders (status);
 * DROP TABLE IF EXISTS legacy_orders;
 * ALTER TABLE customers ADD COLUMN IF NOT EXISTS status text;
 * ALTER TABLE customers DROP COLUMN IF EXISTS legacy_name;
 * }</pre>
 * This is a low-severity best-practice lint; it still reports destructive drops through the other
 * destructive DDL linters.
 */
public class RobustStatementsLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.RobustStatementsLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final String DROP_OBJECTS =
            "MATERIALIZED\\s+VIEW|FOREIGN\\s+DATA\\s+WRAPPER|FOREIGN\\s+TABLE|"
                    + "EVENT\\s+TRIGGER|TEXT\\s+SEARCH\\s+CONFIGURATION|"
                    + "TEXT\\s+SEARCH\\s+DICTIONARY|TEXT\\s+SEARCH\\s+PARSER|"
                    + "TEXT\\s+SEARCH\\s+TEMPLATE|USER\\s+MAPPING|ACCESS\\s+METHOD|"
                    + "TABLE|INDEX|VIEW|SEQUENCE|TYPE|DOMAIN|FUNCTION|PROCEDURE|ROUTINE|"
                    + "TRIGGER|POLICY|RULE|SCHEMA|EXTENSION|AGGREGATE|OPERATOR|SERVER|"
                    + "PUBLICATION|SUBSCRIPTION|TABLESPACE|ROLE|USER|GROUP|DATABASE|"
                    + "LANGUAGE|CAST|COLLATION|CONVERSION|STATISTICS";

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+(?:(?:(?:GLOBAL|LOCAL|PRIVATE)\\s+)?(?:TEMP|TEMPORARY)\\s+"
                    + "|(?:UNLOGGED|MEMORY|CACHED|TEXT)\\s+)?TABLE\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern CREATE_INDEX = Pattern.compile(
            "^\\s*CREATE\\s+(?:UNIQUE\\s+)?INDEX\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern CREATE_OTHER = Pattern.compile(
            "^\\s*CREATE\\s+(SEQUENCE|SCHEMA|EXTENSION|MATERIALIZED\\s+VIEW)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern DROP_OBJECT = Pattern.compile(
            "^\\s*DROP\\s+(" + DROP_OBJECTS + ")\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + QUALIFIED_IDENTIFIER + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Set<String> NON_COLUMN_ADD_TARGETS = Set.of(
            "CONSTRAINT", "PRIMARY", "UNIQUE", "FOREIGN", "CHECK", "EXCLUDE");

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
        String normalized = SqlStatementText.normalize(statement);
        boolean ifExists = SqlStatementText.hasTopLevelPhrase(normalized, "IF", "EXISTS");
        boolean ifNotExists = SqlStatementText.hasTopLevelPhrase(normalized, "IF", "NOT", "EXISTS");

        if (CREATE_TABLE.matcher(statement).find()) {
            return ifNotExists
                    ? List.of()
                    : List.of(new ScriptLint(
                    "CREATE TABLE without IF NOT EXISTS is not idempotent"));
        }
        if (CREATE_INDEX.matcher(statement).find()) {
            return ifNotExists
                    ? List.of()
                    : List.of(new ScriptLint(
                    "CREATE INDEX without IF NOT EXISTS is not idempotent"));
        }
        Matcher createOther = CREATE_OTHER.matcher(statement);
        if (createOther.find()) {
            return ifNotExists
                    ? List.of()
                    : List.of(new ScriptLint("CREATE " + normalizeObjectType(createOther.group(1))
                    + " without IF NOT EXISTS is not idempotent"));
        }
        Matcher drop = DROP_OBJECT.matcher(statement);
        if (drop.find()) {
            return ifExists
                    ? List.of()
                    : List.of(new ScriptLint("DROP " + normalizeObjectType(drop.group(1))
                    + " without IF EXISTS is not idempotent"));
        }
        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (!alterTable.matches()) {
            return List.of();
        }
        List<ScriptLint> findings = new ArrayList<>();
        for (String action : SqlStatementText.splitTopLevel(alterTable.group(1), ',')) {
            addAlterTableActionFinding(action.trim(), findings);
        }
        return findings;
    }

    private static void addAlterTableActionFinding(String action, List<ScriptLint> findings) {
        if (action.isEmpty()) {
            return;
        }
        String normalizedAction = SqlStatementText.normalize(action);
        List<String> words = SqlStatementText.tokenize(normalizedAction).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        if (words.isEmpty()) {
            return;
        }
        if ("DROP".equals(words.get(0))) {
            if (!SqlStatementText.hasTopLevelPhrase(normalizedAction, "IF", "EXISTS")) {
                findings.add(new ScriptLint(
                        "ALTER TABLE ... DROP without IF EXISTS is not idempotent"));
            }
            return;
        }
        if (!"ADD".equals(words.get(0)) || words.size() < 2) {
            return;
        }
        int targetIndex = 1;
        if ("COLUMN".equals(words.get(targetIndex))) {
            targetIndex++;
        } else if (NON_COLUMN_ADD_TARGETS.contains(words.get(targetIndex))) {
            return;
        }
        if (targetIndex >= words.size()) {
            return;
        }
        if (!SqlStatementText.hasTopLevelPhrase(normalizedAction, "IF", "NOT", "EXISTS")) {
            findings.add(new ScriptLint(
                    "ALTER TABLE ... ADD COLUMN without IF NOT EXISTS is not idempotent"));
        }
    }

    private static String normalizeObjectType(String value) {
        return value.replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

}
