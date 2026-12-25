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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * DB2 catalog linter detecting constraints that are not enforced and tables whose integrity is
 * pending ({@code SYSCAT.TABLES.STATUS = 'C'}).
 * <p>
 * Examples that leave a constraint or table inoperative
 * ({@code SYSCAT.TABCONST.ENFORCED = 'N'} or {@code SYSCAT.TABLES.STATUS IN ('C', 'X')}):
 * <pre>{@code
 * ALTER TABLE orders ALTER CHECK ck_total NOT ENFORCED;
 * SET INTEGRITY FOR orders ALL IMMEDIATE UNCHECKED;
 * }</pre>
 */
public class InoperativeConstraintLinter extends BaseLinter {

    public static final String ID = InoperativeConstraintLinter.class.getName();

    private static final Logger LOGGER = Logger.getLogger(InoperativeConstraintLinter.class.getName());
    private static final String DISABLED_CONSTRAINTS_QUERY = """
            SELECT TABSCHEMA, TABNAME, CONSTNAME
              FROM SYSCAT.TABCONST
             WHERE ENFORCED = 'N'
            """;
    private static final String ABNORMAL_STATUS_QUERY = """
            SELECT TABSCHEMA, TABNAME, STATUS
              FROM SYSCAT.TABLES
             WHERE STATUS IN ('C', 'X')
            """;

    private Map<String, Set<String>> constraintsByTable = Map.of();

    InoperativeConstraintLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "inoperative constraint";
    }

    @Override
    protected void start(Connection connection) {
        constraintsByTable = findInoperativeConstraints(connection);
    }

    static Map<String, Set<String>> findInoperativeConstraints(Connection connection) {
        if (!CatalogSupport.isDb2(connection)) {
            return Map.of();
        }
        Map<String, Set<String>> found = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(DISABLED_CONSTRAINTS_QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                String key = CatalogSupport.tableKey(
                        resultSet.getString(1), resultSet.getString(2));
                found.computeIfAbsent(key, ignored -> new LinkedHashSet<>())
                        .add(resultSet.getString(3).trim());
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query DB2 inoperative constraints", e);
        }
        try (PreparedStatement statement = connection.prepareStatement(ABNORMAL_STATUS_QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                String key = CatalogSupport.tableKey(
                        resultSet.getString(1), resultSet.getString(2));
                String status = resultSet.getString(3);
                found.computeIfAbsent(key, ignored -> new LinkedHashSet<>())
                        .add("C".equalsIgnoreCase(status) ? "set integrity pending" : "inoperative table");
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query DB2 tables with abnormal status", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        Set<String> constraints = constraintsByTable.get(CatalogSupport.key(table));
        if (constraints == null) {
            return;
        }
        for (String constraint : constraints) {
            addTableLint(table, getSummary(), constraint);
        }
    }

}
