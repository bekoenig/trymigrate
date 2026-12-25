package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.schema.Table;
import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.LintCollector;
import schemacrawler.tools.lint.LintSeverity;
import us.fatehi.utility.property.PropertyName;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Catalog linter detecting PostgreSQL UUID primary keys whose default is a random UUID v4.
 * <p>
 * Random UUID v4 values insert at random positions in the B-tree index, causing page splits and
 * poor locality at scale. Prefer {@code bigint GENERATED ... AS IDENTITY}, or time-ordered UUID
 * v7/ULID values when globally unique keys are required.
 * <p>
 * Example that creates a flagged primary key:
 * <pre>{@code
 * CREATE TABLE orders (
 *     id uuid PRIMARY KEY DEFAULT gen_random_uuid()
 * );
 * }</pre>
 * A primary key defaulting to a time-ordered {@code uuidv7()} value is accepted.
 */
public class RandomUuidPrimaryKeyLinter extends BaseLinter {

    public static final String ID = RandomUuidPrimaryKeyLinter.class.getName();

    private static final Logger LOGGER =
            Logger.getLogger(RandomUuidPrimaryKeyLinter.class.getName());
    private static final Pattern RANDOM_UUID_FUNCTION = Pattern.compile(
            "\\b(?:gen_random_uuid|uuid_generate_v4|uuidv4)\\s*\\(",
            Pattern.CASE_INSENSITIVE);
    private static final String QUERY = """
            SELECT n.nspname AS schema_name,
                   c.relname AS table_name,
                   a.attname AS column_name,
                   pg_get_expr(ad.adbin, ad.adrelid) AS default_expression
              FROM pg_index i
              JOIN pg_class c ON c.oid = i.indrelid
              JOIN pg_namespace n ON n.oid = c.relnamespace
              JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = ANY (i.indkey)
              JOIN pg_attrdef ad ON ad.adrelid = c.oid AND ad.adnum = a.attnum
              JOIN pg_type t ON t.oid = a.atttypid
             WHERE i.indisprimary
               AND a.attnum > 0
               AND t.typname = 'uuid'
            """;

    private Map<String, List<String>> randomUuidPrimaryKeysByTable = Map.of();

    RandomUuidPrimaryKeyLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.medium);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "primary key uses random UUID v4 default";
    }

    @Override
    protected void start(Connection connection) {
        randomUuidPrimaryKeysByTable = findRandomUuidPrimaryKeys(connection);
    }

    static Map<String, List<String>> findRandomUuidPrimaryKeys(Connection connection) {
        if (!CatalogSupport.isPostgreSQL(connection)) {
            return Map.of();
        }
        Map<String, List<String>> found = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                String defaultExpression = resultSet.getString("default_expression");
                if (defaultExpression == null
                        || !RANDOM_UUID_FUNCTION.matcher(defaultExpression).find()) {
                    continue;
                }
                String key = CatalogSupport.tableKey(
                        resultSet.getString("schema_name"), resultSet.getString("table_name"));
                found.computeIfAbsent(key, ignored -> new ArrayList<>())
                        .add(resultSet.getString("column_name") + " (" + defaultExpression + ")");
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query PostgreSQL random UUID primary keys", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        List<String> columns = randomUuidPrimaryKeysByTable.get(CatalogSupport.key(table));
        if (columns == null) {
            return;
        }
        for (String column : columns) {
            addTableLint(table, getSummary(), column
                    + "; prefer bigint identity or time-ordered UUID v7/ULID");
        }
    }

}
