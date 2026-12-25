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
 * Catalog linter detecting PostgreSQL tables that have row level security policies defined while
 * row level security itself is disabled ({@code pg_class.relrowsecurity = false}).
 * <p>
 * PostgreSQL silently ignores policies on tables where row level security is disabled, so a
 * migration that creates policies without {@code ALTER TABLE ... ENABLE ROW LEVEL SECURITY} leaves
 * data exposed to every role that has table privileges.
 * <p>
 * Example state that is flagged:
 * <pre>{@code
 * CREATE POLICY orders_tenant_isolation ON orders
 *     USING (tenant_id = current_setting('app.tenant_id')::bigint);
 * -- Missing: ALTER TABLE orders ENABLE ROW LEVEL SECURITY;
 * }</pre>
 * The linter reports each table with policies whose {@code relrowsecurity} flag is false.
 */
public class DisabledRowLevelSecurityLinter extends BaseLinter {

    public static final String ID = DisabledRowLevelSecurityLinter.class.getName();

    private static final Logger LOGGER =
            Logger.getLogger(DisabledRowLevelSecurityLinter.class.getName());
    private static final String QUERY = """
            SELECT n.nspname AS schema_name,
                   c.relname AS table_name,
                   string_agg(p.polname, ', ' ORDER BY p.polname) AS policy_names
              FROM pg_class c
              JOIN pg_namespace n ON n.oid = c.relnamespace
              JOIN pg_policy p ON p.polrelid = c.oid
             WHERE c.relkind IN ('r', 'p')
               AND NOT c.relrowsecurity
             GROUP BY n.nspname, c.relname
            """;

    private Map<String, String> policiesByTable = Map.of();

    DisabledRowLevelSecurityLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "row level security is disabled while policies exist";
    }

    @Override
    protected void start(Connection connection) {
        policiesByTable = findDisabledRowLevelSecurity(connection);
    }

    static Map<String, String> findDisabledRowLevelSecurity(Connection connection) {
        if (!CatalogSupport.isPostgreSQL(connection)) {
            return Map.of();
        }
        Map<String, String> found = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                String key = CatalogSupport.tableKey(
                        resultSet.getString("schema_name"), resultSet.getString("table_name"));
                found.put(key, resultSet.getString("policy_names"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING,
                    "Could not query PostgreSQL tables with disabled row level security", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        String policies = policiesByTable.get(CatalogSupport.key(table));
        if (policies == null) {
            return;
        }
        addTableLint(table, getSummary(), "policies ignored: " + policies);
    }

}
