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
 * PostgreSQL linter detecting {@code ALTER TABLE ... ADD COLUMN ... DEFAULT <volatile function>}
 * on existing tables.
 * <p>
 * A volatile default must be evaluated for every existing row, which rewrites the table under an
 * exclusive lock. Tables created earlier in the same migration script are exempt because they are
 * still empty.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE customers ADD COLUMN token uuid DEFAULT gen_random_uuid();
 * ALTER TABLE customers ADD COLUMN seed double precision DEFAULT random();
 * ALTER TABLE orders ADD COLUMN sequence_number bigint DEFAULT nextval('order_seq');
 * }</pre>
 * Stable defaults such as {@code now()}, constants, and adding columns to newly created tables are
 * accepted. Only common built-in volatile functions are detected statically.
 */
public class VolatileDefaultLinter
        implements TrymigrateScriptLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.VolatileDefaultLinter";

    private static final Set<String> VOLATILE_FUNCTIONS = Set.of(
            "RANDOM",
            "CLOCK_TIMESTAMP",
            "TIMEOFDAY",
            "NEXTVAL",
            "GEN_RANDOM_UUID",
            "UUID_GENERATE_V4",
            "GEN_RANDOM_BYTES",
            "TXID_CURRENT",
            "TXID_CURRENT_SNAPSHOT",
            "PG_CURRENT_XACT_ID",
            "PG_CURRENT_XACT_ID_IF_ASSIGNED");

    private static final Set<String> DEFAULT_END_KEYWORDS = Set.of(
            "NOT",
            "CHECK",
            "CONSTRAINT",
            "PRIMARY",
            "UNIQUE",
            "REFERENCES",
            "COLLATE",
            "GENERATED",
            "DEFERRABLE",
            "INITIALLY");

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
        String volatileFunction = volatileFunctionInDefault(definition);
        if (volatileFunction != null) {
            findings.add(new ScriptLint("ADD COLUMN " + column + " DEFAULT "
                    + volatileFunction.toLowerCase(Locale.ROOT)
                    + "() is volatile and rewrites the table"));
        }
    }

    private static String volatileFunctionInDefault(String normalizedDefinition) {
        List<SqlStatementText.Token> tokens = SqlStatementText.tokenize(normalizedDefinition);
        int defaultIndex = -1;
        for (int index = 0; index < tokens.size(); index++) {
            if (tokens.get(index).depth() == 0 && tokens.get(index).isWord("DEFAULT")) {
                defaultIndex = index;
                break;
            }
        }
        if (defaultIndex < 0) {
            return null;
        }
        for (int index = defaultIndex + 1; index < tokens.size(); index++) {
            SqlStatementText.Token token = tokens.get(index);
            if (!token.word()) {
                continue;
            }
            String name = token.text().toUpperCase(Locale.ROOT);
            if (token.depth() == 0 && DEFAULT_END_KEYWORDS.contains(name)) {
                break;
            }
            if (VOLATILE_FUNCTIONS.contains(name)
                    && index + 1 < tokens.size()
                    && tokens.get(index + 1).isSymbol("(")) {
                return name;
            }
        }
        return null;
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
