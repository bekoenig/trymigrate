package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default DDL linter detecting tables, indexes, views, and sequences referenced without an
 * explicit schema.
 * <p>
 * Unqualified object names depend on the session {@code search_path} or current schema. That makes
 * a migration create or alter an object in whichever schema happens to be first, can shadow or be
 * shadowed by objects on the search path, and is unsafe when different environments use different
 * default schemas.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE orders (id bigint);
 * ALTER TABLE orders ADD COLUMN status text;
 * DROP TABLE orders;
 * CREATE INDEX idx_orders_customer ON orders (customer_id);
 * CREATE VIEW active_orders AS SELECT * FROM orders WHERE active;
 * }</pre>
 * Schema-qualified names such as {@code CREATE TABLE app.orders (...)} are accepted. Temporary
 * tables ({@code CREATE TEMP TABLE ...}) and SQL Server local/global temporary tables
 * ({@code #orders}, {@code ##orders}) are exempt because they cannot be bound to a persistent
 * user schema.
 */
public class MissingSchemaQualificationLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.MissingSchemaQualificationLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+(?:(?:(?:GLOBAL|LOCAL|PRIVATE)\\s+)?(?:TEMP|TEMPORARY)\\s+"
                    + "|(?:UNLOGGED|MEMORY|CACHED|TEXT)\\s+)?TABLE\\s+"
                    + "(?:IF\\s+NOT\\s+EXISTS\\s+)?(" + QUALIFIED_IDENTIFIER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?(" + QUALIFIED_IDENTIFIER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern DROP_TABLE = Pattern.compile(
            "^\\s*DROP\\s+(?:(?:GLOBAL|LOCAL)\\s+)?(?:TEMPORARY\\s+)?TABLE\\s+"
                    + "(?:IF\\s+EXISTS\\s+)?(" + QUALIFIED_IDENTIFIER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern CREATE_INDEX = Pattern.compile(
            "^\\s*CREATE\\s+(?:UNIQUE\\s+)?INDEX\\s+(?:CONCURRENTLY\\s+)?"
                    + "(?:IF\\s+NOT\\s+EXISTS\\s+)?(?:" + IDENTIFIER + "\\s+)?"
                    + "(?:USING\\s+[A-Za-z_][A-Za-z0-9_]*\\s+)?"
                    + "ON\\s+(?:ONLY\\s+)?(" + QUALIFIED_IDENTIFIER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern VIEW_OPERATION = Pattern.compile(
            "^\\s*(?:CREATE\\s+(?:OR\\s+REPLACE\\s+)?|ALTER\\s+|DROP\\s+)"
                    + "(?:MATERIALIZED\\s+)?VIEW\\s+(?:IF\\s+(?:NOT\\s+)?EXISTS\\s+)?"
                    + "(" + QUALIFIED_IDENTIFIER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern SEQUENCE_OPERATION = Pattern.compile(
            "^\\s*(?:CREATE\\s+(?:OR\\s+REPLACE\\s+)?|ALTER\\s+|DROP\\s+)SEQUENCE\\s+"
                    + "(?:IF\\s+(?:NOT\\s+)?EXISTS\\s+)?(" + QUALIFIED_IDENTIFIER + ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern TEMPORARY_TABLE = Pattern.compile(
            "^\\s*(?:CREATE|DROP)\\s+(?:(?:GLOBAL|LOCAL|PRIVATE)\\s+)?(?:TEMP|TEMPORARY)\\s+TABLE\\b",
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
        if (statement.isBlank() || TEMPORARY_TABLE.matcher(statement).find()) {
            return List.of();
        }

        String objectType;
        String name;
        Matcher matcher = CREATE_TABLE.matcher(statement);
        if (matcher.find()) {
            objectType = "table";
            name = matcher.group(1);
        } else if ((matcher = ALTER_TABLE.matcher(statement)).find()) {
            objectType = "table";
            name = matcher.group(1);
        } else if ((matcher = DROP_TABLE.matcher(statement)).find()) {
            objectType = "table";
            name = matcher.group(1);
        } else if ((matcher = CREATE_INDEX.matcher(statement)).find()) {
            objectType = "index target table";
            name = matcher.group(1);
        } else if ((matcher = VIEW_OPERATION.matcher(statement)).find()) {
            objectType = "view";
            name = matcher.group(1);
        } else if ((matcher = SEQUENCE_OPERATION.matcher(statement)).find()) {
            objectType = "sequence";
            name = matcher.group(1);
        } else {
            return List.of();
        }

        String unquoted = SqlStatementText.unquoteIdentifier(name.trim());
        if (unquoted.startsWith("#") || isSchemaQualified(name)) {
            return List.of();
        }
        return List.of(new ScriptLint("Unqualified " + objectType + " '" + unquoted
                + "'; specify an explicit schema"));
    }

    private static boolean isSchemaQualified(String qualifiedIdentifier) {
        List<String> parts = SqlStatementText.splitTopLevel(qualifiedIdentifier.trim(), '.');
        long nonBlank = parts.stream().filter(part -> !part.trim().isEmpty()).count();
        return nonBlank > 1;
    }

}
