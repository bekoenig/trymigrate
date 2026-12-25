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
 * Catalog linter detecting PostgreSQL partitioned tables that have no partitions.
 * <p>
 * A partitioned table with no attached partitions accepts the definition but rejects every
 * {@code INSERT} at runtime with {@code no partition of relation ... found for row}. This commonly
 * happens when a migration creates the parent table in an early version and the partition creation
 * is forgotten or fails.
 * <p>
 * Example state that is flagged:
 * <pre>{@code
 * CREATE TABLE orders (
 *     id bigint NOT NULL,
 *     created_at timestamptz NOT NULL
 * ) PARTITION BY RANGE (created_at);
 * -- No CREATE TABLE ... PARTITION OF orders ... statement was applied.
 * }</pre>
 * The linter reports each partitioned table ({@code pg_class.relkind = 'p'}) that is not the parent
 * of any partition in {@code pg_inherits}.
 */
public class PartitionedTableWithoutPartitionsLinter extends BaseLinter {

    public static final String ID = PartitionedTableWithoutPartitionsLinter.class.getName();

    private static final Logger LOGGER =
            Logger.getLogger(PartitionedTableWithoutPartitionsLinter.class.getName());
    private static final String QUERY = """
            SELECT n.nspname AS schema_name,
                   c.relname AS table_name
              FROM pg_class c
              JOIN pg_namespace n ON n.oid = c.relnamespace
             WHERE c.relkind = 'p'
               AND NOT EXISTS (
                   SELECT 1
                     FROM pg_inherits i
                    WHERE i.inhparent = c.oid
               )
            """;

    private List<String> partitionedTables = List.of();

    PartitionedTableWithoutPartitionsLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "partitioned table has no partitions";
    }

    @Override
    protected void start(Connection connection) {
        partitionedTables = findPartitionedTablesWithoutPartitions(connection);
    }

    static List<String> findPartitionedTablesWithoutPartitions(Connection connection) {
        if (!CatalogSupport.isPostgreSQL(connection)) {
            return List.of();
        }
        List<String> found = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                found.add(resultSet.getString("schema_name") + "."
                        + resultSet.getString("table_name"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING,
                    "Could not query PostgreSQL partitioned tables without partitions", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        // Partitioned tables are reported at catalog level in end(Connection).
    }

    @Override
    protected void end(Connection connection) {
        for (String partitionedTable : partitionedTables) {
            addCatalogLint(getSummary(), partitionedTable);
        }
    }

}
