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
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import static java.util.Locale.ROOT;

/**
 * Catalog linter detecting PostgreSQL indexes that are invalid ({@code pg_index.indisvalid = false}).
 * <p>
 * Example state that is flagged ({@code pg_index.indisvalid = false}):
 * <pre>{@code
 * CREATE UNIQUE INDEX CONCURRENTLY ux_customers_email ON customers (email);
 * -- If the concurrent build fails or is interrupted, ux_customers_email remains INVALID.
 * }</pre>
 */
public class InvalidIndexLinter extends BaseLinter {

    public static final String ID = InvalidIndexLinter.class.getName();

    private static final Logger LOGGER = Logger.getLogger(InvalidIndexLinter.class.getName());
    private static final String QUERY = """
            SELECT n.nspname AS schema_name,
                   tc.relname AS table_name,
                   ic.relname AS index_name
              FROM pg_index i
              JOIN pg_class tc ON tc.oid = i.indrelid
              JOIN pg_namespace n ON n.oid = tc.relnamespace
              JOIN pg_class ic ON ic.oid = i.indexrelid
             WHERE NOT i.indisvalid
            """;

    private Map<String, List<String>> invalidIndexesByTable = Map.of();

    InvalidIndexLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "invalid index";
    }

    @Override
    protected void start(Connection connection) {
        invalidIndexesByTable = findInvalidIndexes(connection);
    }

    static Map<String, List<String>> findInvalidIndexes(Connection connection) {
        if (!CatalogSupport.isPostgreSQL(connection)) {
            return Map.of();
        }
        Map<String, List<String>> found = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                String key = CatalogSupport.tableKey(
                        resultSet.getString("schema_name"), resultSet.getString("table_name"));
                found.computeIfAbsent(key, ignored -> new ArrayList<>())
                        .add(resultSet.getString("index_name"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query invalid PostgreSQL indexes", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        List<String> indexes = invalidIndexesByTable.get(CatalogSupport.key(table));
        if (indexes == null) {
            return;
        }
        for (String index : indexes) {
            addTableLint(table, getSummary(), index);
        }
    }

}
