package io.github.bekoenig.trymigrate.database.db2.lint.catalog;

import schemacrawler.schema.Table;
import schemacrawler.tools.lint.BaseLinter;
import schemacrawler.tools.lint.LintCollector;
import schemacrawler.tools.lint.LintSeverity;
import us.fatehi.utility.property.PropertyName;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * DB2 catalog linter detecting tables with {@code REORG_PENDING = 'Y'}.
 * <p>
 * Example that leaves a table in the {@code REORG_PENDING} state:
 * <pre>{@code
 * ALTER TABLE example_entity1 ALTER COLUMN amount SET DATA TYPE DECIMAL(18, 2);
 * -- Until CALL SYSPROC.ADMIN_CMD('REORG TABLE example_entity1') completes,
 * -- REORG_PENDING remains 'Y'.
 * }</pre>
 */
public class ReorgPendingLinter extends BaseLinter {

    public static final String ID = ReorgPendingLinter.class.getName();

    private static final Logger LOGGER = Logger.getLogger(ReorgPendingLinter.class.getName());
    private static final String QUERY = """
            SELECT TABSCHEMA, TABNAME
              FROM SYSIBMADM.ADMINTABINFO
             WHERE REORG_PENDING = 'Y'
            """;

    private Set<String> pendingTables = Set.of();

    ReorgPendingLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "REORG pending";
    }

    @Override
    protected void start(Connection connection) {
        pendingTables = findReorgPending(connection);
    }

    static Set<String> findReorgPending(Connection connection) {
        if (!CatalogSupport.isDb2(connection)) {
            return Set.of();
        }
        Set<String> found = new HashSet<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                found.add(CatalogSupport.tableKey(
                        resultSet.getString(1), resultSet.getString(2)));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query DB2 tables pending REORG", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        if (pendingTables.contains(CatalogSupport.key(table))) {
            addTableLint(table, getSummary(), table.getName());
        }
    }

}
