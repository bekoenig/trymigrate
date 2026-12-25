package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.schema.Table;
import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.LinterProvider;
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

/**
 * Catalog linter detecting PostgreSQL constraints that are not validated
 * ({@code pg_constraint.convalidated = false}).
 * <p>
 * Example state that is flagged ({@code pg_constraint.convalidated = false}):
 * <pre>{@code
 * ALTER TABLE orders
 *     ADD CONSTRAINT fk_customer FOREIGN KEY (customer_id) REFERENCES customers (id) NOT VALID;
 * -- Until VALIDATE CONSTRAINT fk_customer runs, the constraint remains unvalidated.
 * }</pre>
 */
public class UnvalidatedConstraintLinter extends BaseLinter {

    public static final String ID = UnvalidatedConstraintLinter.class.getName();

    private static final Logger LOGGER = Logger.getLogger(UnvalidatedConstraintLinter.class.getName());
    private static final String QUERY = """
            SELECT n.nspname AS schema_name,
                   c.relname AS table_name,
                   con.conname AS constraint_name
              FROM pg_constraint con
              JOIN pg_class c ON c.oid = con.conrelid
              JOIN pg_namespace n ON n.oid = c.relnamespace
             WHERE NOT con.convalidated
            """;

    private Map<String, List<String>> unvalidatedByTable = Map.of();

    UnvalidatedConstraintLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "unvalidated constraint";
    }

    @Override
    protected void start(Connection connection) {
        unvalidatedByTable = findUnvalidatedConstraints(connection);
    }

    static Map<String, List<String>> findUnvalidatedConstraints(Connection connection) {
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
                        .add(resultSet.getString("constraint_name"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query unvalidated PostgreSQL constraints", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        List<String> constraints = unvalidatedByTable.get(CatalogSupport.key(table));
        if (constraints == null) {
            return;
        }
        for (String constraint : constraints) {
            addTableLint(table, getSummary(), constraint);
        }
    }

}
