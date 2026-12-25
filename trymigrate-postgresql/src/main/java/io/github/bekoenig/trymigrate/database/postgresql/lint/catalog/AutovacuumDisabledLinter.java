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
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Catalog linter detecting PostgreSQL tables and materialized views whose storage options disable
 * autovacuum ({@code reloptions} contains {@code autovacuum_enabled = false/off/0} or the
 * {@code toast} equivalent).
 * <p>
 * Example statement that leaves autovacuum disabled:
 * <pre>{@code
 * ALTER TABLE orders SET (autovacuum_enabled = false);
 * }</pre>
 * Disabling autovacuum causes table bloat, index degradation, and eventually transaction ID
 * wraparound risk. Tune autovacuum parameters instead.
 */
public class AutovacuumDisabledLinter extends BaseLinter {

    public static final String ID = AutovacuumDisabledLinter.class.getName();

    private static final Logger LOGGER = Logger.getLogger(AutovacuumDisabledLinter.class.getName());
    private static final String QUERY = """
            SELECT n.nspname AS schema_name,
                   c.relname AS table_name,
                   string_agg(DISTINCT opt, ', ' ORDER BY opt) AS disabled_options
              FROM pg_class c
              JOIN pg_namespace n ON n.oid = c.relnamespace
              CROSS JOIN LATERAL unnest(c.reloptions) AS opt(opt)
             WHERE c.relkind IN ('r', 'm', 'p')
               AND lower(opt) IN ('autovacuum_enabled=false',
                                  'autovacuum_enabled=off',
                                  'autovacuum_enabled=0',
                                  'toast.autovacuum_enabled=false',
                                  'toast.autovacuum_enabled=off',
                                  'toast.autovacuum_enabled=0')
             GROUP BY n.nspname, c.relname
            """;

    private Map<String, String> disabledOptionsByTable = Map.of();

    AutovacuumDisabledLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.medium);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "autovacuum is disabled";
    }

    @Override
    protected void start(Connection connection) {
        disabledOptionsByTable = findAutovacuumDisabled(connection);
    }

    static Map<String, String> findAutovacuumDisabled(Connection connection) {
        if (!CatalogSupport.isPostgreSQL(connection)) {
            return Map.of();
        }
        Map<String, String> found = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                String key = CatalogSupport.tableKey(
                        resultSet.getString("schema_name"), resultSet.getString("table_name"));
                found.put(key, resultSet.getString("disabled_options"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING,
                    "Could not query PostgreSQL tables with autovacuum disabled", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        String options = disabledOptionsByTable.get(CatalogSupport.key(table));
        if (options == null) {
            return;
        }
        addTableLint(table, getSummary(), options);
    }

}
