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

/**
 * Catalog linter detecting disabled PostgreSQL triggers ({@code pg_trigger.tgenabled = 'D'}).
 * <p>
 * Example statement that leaves a trigger disabled ({@code pg_trigger.tgenabled = 'D'}):
 * <pre>{@code
 * ALTER TABLE orders DISABLE TRIGGER trg_orders_audit;
 * }</pre>
 */
public class DisabledTriggerLinter extends BaseLinter {

    public static final String ID = DisabledTriggerLinter.class.getName();

    private static final Logger LOGGER = Logger.getLogger(DisabledTriggerLinter.class.getName());
    private static final String QUERY = """
            SELECT n.nspname AS schema_name,
                   c.relname AS table_name,
                   t.tgname AS trigger_name
              FROM pg_trigger t
              JOIN pg_class c ON c.oid = t.tgrelid
              JOIN pg_namespace n ON n.oid = c.relnamespace
             WHERE NOT t.tgisinternal
               AND t.tgenabled = 'D'
            """;

    private Map<String, List<String>> disabledTriggersByTable = Map.of();

    DisabledTriggerLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.medium);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "disabled trigger";
    }

    @Override
    protected void start(Connection connection) {
        disabledTriggersByTable = findDisabledTriggers(connection);
    }

    static Map<String, List<String>> findDisabledTriggers(Connection connection) {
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
                        .add(resultSet.getString("trigger_name"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query disabled PostgreSQL triggers", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        List<String> triggers = disabledTriggersByTable.get(CatalogSupport.key(table));
        if (triggers == null) {
            return;
        }
        for (String trigger : triggers) {
            addTableLint(table, getSummary(), trigger);
        }
    }

}
