package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting {@code CREATE TABLE ... AS} statements that create a table implicitly
 * from a query instead of declaring its columns, constraints, and indexes.
 * <p>
 * {@code CREATE TABLE AS SELECT} copies data while the migration runs, can hold locks for a long
 * time, and produces a table whose data types, nullability, and identity are derived from the query.
 * The resulting table also lacks primary keys, foreign keys, and secondary indexes unless added
 * separately, which makes the schema harder to review and evolve.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE archived_orders AS SELECT * FROM orders WHERE archived;
 * CREATE TEMP TABLE order_totals AS SELECT customer_id, sum(total) FROM orders GROUP BY customer_id;
 * CREATE TABLE IF NOT EXISTS order_copy AS (SELECT * FROM orders) WITH NO DATA;
 * }</pre>
 * Define the table explicitly with {@code CREATE TABLE ... (...)} and populate it with an
 * {@code INSERT ... SELECT} if needed. Schema-qualified tables and temporary tables created with an
 * explicit column list are accepted.
 */
public class CreateTableAsLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.CreateTableAsLinter";

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "^\\s*CREATE\\s+(?:(?:(?:GLOBAL|LOCAL|PRIVATE)\\s+)?(?:TEMP|TEMPORARY)\\s+"
                    + "|(?:UNLOGGED|MEMORY|CACHED|TEXT)\\s+)?TABLE\\s+"
                    + "(?:IF\\s+NOT\\s+EXISTS\\s+)?" + SqlStatementText.QUALIFIED_IDENTIFIER
                    + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.medium;
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        String statement = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.maskCommentsAndStrings(sql));
        Matcher matcher = CREATE_TABLE.matcher(statement);
        if (!matcher.matches()) {
            return List.of();
        }
        String rest = SqlStatementText.normalize(matcher.group(1));
        boolean hasTopLevelAs = SqlStatementText.tokenize(rest).stream()
                .anyMatch(token -> token.depth() == 0 && token.isWord("AS"));
        if (!hasTopLevelAs) {
            return List.of();
        }
        return List.of(new ScriptLint(
                "CREATE TABLE ... AS derives columns implicitly and copies data; define the schema explicitly"));
    }

}
