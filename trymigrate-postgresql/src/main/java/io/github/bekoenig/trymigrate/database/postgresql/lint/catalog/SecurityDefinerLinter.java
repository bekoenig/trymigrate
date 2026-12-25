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
 * Catalog linter detecting PostgreSQL {@code SECURITY DEFINER} routines without a fixed
 * {@code search_path} in {@code pg_proc.proconfig}.
 * <p>
 * Example state that is flagged ({@code pg_proc.prosecdef = true} without a {@code search_path}
 * entry in {@code pg_proc.proconfig}):
 * <pre>{@code
 * CREATE FUNCTION run_as_owner() RETURNS void
 * LANGUAGE plpgsql SECURITY DEFINER AS $$ BEGIN NULL; END $$;
 * }</pre>
 * Adding {@code ALTER FUNCTION run_as_owner() SET search_path = pg_catalog, public;} avoids the
 * finding.
 */
public class SecurityDefinerLinter extends BaseLinter {

    public static final String ID = SecurityDefinerLinter.class.getName();

    private static final Logger LOGGER = Logger.getLogger(SecurityDefinerLinter.class.getName());
    private static final String QUERY = """
            SELECT DISTINCT n.nspname AS schema_name,
                            p.proname AS routine_name
              FROM pg_proc p
              JOIN pg_namespace n ON n.oid = p.pronamespace
             WHERE p.prosecdef
               AND n.nspname NOT IN ('pg_catalog', 'information_schema')
               AND NOT EXISTS (
                   SELECT 1
                     FROM unnest(coalesce(p.proconfig, ARRAY[]::text[])) AS cfg
                    WHERE lower(cfg) LIKE 'search_path=%'
               )
            """;

    private List<String> routines = List.of();

    SecurityDefinerLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "SECURITY DEFINER routine without fixed search_path";
    }

    @Override
    protected void start(Connection connection) {
        routines = findSecurityDefinerWithoutSearchPath(connection);
    }

    static List<String> findSecurityDefinerWithoutSearchPath(Connection connection) {
        if (!CatalogSupport.isPostgreSQL(connection)) {
            return List.of();
        }
        List<String> found = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                found.add(resultSet.getString("schema_name") + "." + resultSet.getString("routine_name"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query PostgreSQL SECURITY DEFINER routines", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        // Routines are reported at catalog level in end(Connection).
    }

    @Override
    protected void end(Connection connection) {
        for (String routine : routines) {
            addCatalogLint(getSummary(), routine);
        }
    }

}
