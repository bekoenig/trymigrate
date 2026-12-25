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
 * Catalog linter detecting privileges explicitly granted to {@code PUBLIC} on PostgreSQL tables,
 * views, materialized views, and foreign tables.
 * <p>
 * Example statements that create privileges for {@code PUBLIC}:
 * <pre>{@code
 * GRANT SELECT ON orders TO PUBLIC;
 * GRANT INSERT, UPDATE ON orders TO PUBLIC;
 * }</pre>
 */
public class PublicPrivilegeLinter extends BaseLinter {

    public static final String ID = PublicPrivilegeLinter.class.getName();

    private static final Logger LOGGER = Logger.getLogger(PublicPrivilegeLinter.class.getName());
    private static final String QUERY = """
            SELECT n.nspname AS schema_name,
                   c.relname AS table_name,
                   string_agg(DISTINCT a.privilege_type, ', ' ORDER BY a.privilege_type) AS privileges
              FROM pg_class c
              JOIN pg_namespace n ON n.oid = c.relnamespace
              CROSS JOIN LATERAL aclexplode(coalesce(c.relacl, ARRAY[]::aclitem[])) AS a
             WHERE c.relacl IS NOT NULL
               AND a.grantee = 0
               AND c.relkind IN ('r', 'p', 'v', 'm', 'f')
               AND n.nspname NOT IN ('pg_catalog', 'information_schema')
             GROUP BY n.nspname, c.relname
            """;

    private Map<String, String> privilegesByTable = Map.of();

    PublicPrivilegeLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "privileges granted to PUBLIC";
    }

    @Override
    protected void start(Connection connection) {
        privilegesByTable = findPublicPrivileges(connection);
    }

    static Map<String, String> findPublicPrivileges(Connection connection) {
        if (!CatalogSupport.isPostgreSQL(connection)) {
            return Map.of();
        }
        Map<String, String> found = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                String key = CatalogSupport.tableKey(
                        resultSet.getString("schema_name"), resultSet.getString("table_name"));
                found.put(key, resultSet.getString("privileges"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query PostgreSQL privileges granted to PUBLIC", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        String privileges = privilegesByTable.get(CatalogSupport.key(table));
        if (privileges == null) {
            return;
        }
        addTableLint(table, getSummary(), privileges);
    }

}
