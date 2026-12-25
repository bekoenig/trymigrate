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
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Catalog linter detecting PostgreSQL materialized views that are not populated
 * ({@code pg_class.relispopulated = false}).
 * <p>
 * Example state that is flagged:
 * <pre>{@code
 * CREATE MATERIALIZED VIEW mv_order_totals AS
 * SELECT customer_id, sum(total_amount) AS total FROM orders GROUP BY customer_id
 * WITH NO DATA;
 * }</pre>
 * Until {@code REFRESH MATERIALIZED VIEW mv_order_totals} runs, queries against the materialized
 * view fail.
 */
public class UnpopulatedMaterializedViewLinter extends BaseLinter {

    public static final String ID = UnpopulatedMaterializedViewLinter.class.getName();

    private static final Logger LOGGER =
            Logger.getLogger(UnpopulatedMaterializedViewLinter.class.getName());
    private static final String QUERY = """
            SELECT n.nspname AS schema_name,
                   c.relname AS materialized_view_name
              FROM pg_class c
              JOIN pg_namespace n ON n.oid = c.relnamespace
             WHERE c.relkind = 'm'
               AND NOT c.relispopulated
            """;

    private List<String> materializedViews = List.of();

    UnpopulatedMaterializedViewLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "unpopulated materialized view";
    }

    @Override
    protected void start(Connection connection) {
        materializedViews = findUnpopulatedMaterializedViews(connection);
    }

    static List<String> findUnpopulatedMaterializedViews(Connection connection) {
        if (!CatalogSupport.isPostgreSQL(connection)) {
            return List.of();
        }
        List<String> found = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                found.add(resultSet.getString("schema_name") + "."
                        + resultSet.getString("materialized_view_name"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING,
                    "Could not query unpopulated PostgreSQL materialized views", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        // Materialized views are reported at catalog level in end(Connection).
    }

    @Override
    protected void end(Connection connection) {
        for (String materializedView : materializedViews) {
            addCatalogLint(getSummary(), materializedView);
        }
    }

}
