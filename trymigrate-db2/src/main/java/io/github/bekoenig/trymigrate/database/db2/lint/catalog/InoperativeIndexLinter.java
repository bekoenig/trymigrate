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
 * DB2 catalog linter detecting indexes that require a rebuild.
 * <p>
 * Example catalog query showing an index that requires rebuild
 * ({@code INDEX_REQUIRES_REBUILD = 'Y'}):
 * <pre>{@code
 * SELECT TABSCHEMA, TABNAME, INDNAME
 *   FROM TABLE(SYSPROC.ADMIN_GET_INDEX_INFO('I', '', ''))
 *  WHERE INDEX_REQUIRES_REBUILD = 'Y';
 * }</pre>
 */
public class InoperativeIndexLinter extends BaseLinter {

    public static final String ID = InoperativeIndexLinter.class.getName();

    private static final Logger LOGGER = Logger.getLogger(InoperativeIndexLinter.class.getName());
    private static final String QUERY = """
            SELECT TABSCHEMA, TABNAME, INDNAME
              FROM TABLE(SYSPROC.ADMIN_GET_INDEX_INFO('I', '', '')) AS T
             WHERE INDEX_REQUIRES_REBUILD = 'Y'
            """;

    private Map<String, Set<String>> indexesByTable = Map.of();

    InoperativeIndexLinter(PropertyName propertyName, LintCollector lintCollector) {
        super(propertyName, lintCollector);
        setSeverity(LintSeverity.high);
    }

    @Override
    public boolean usesConnection() {
        return true;
    }

    @Override
    public String getSummary() {
        return "inoperative index";
    }

    @Override
    protected void start(Connection connection) {
        indexesByTable = findInoperativeIndexes(connection);
    }

    static Map<String, Set<String>> findInoperativeIndexes(Connection connection) {
        if (!CatalogSupport.isDb2(connection)) {
            return Map.of();
        }
        Map<String, Set<String>> found = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(QUERY);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                String key = CatalogSupport.tableKey(
                        resultSet.getString(1), resultSet.getString(2));
                found.computeIfAbsent(key, ignored -> new LinkedHashSet<>())
                        .add(resultSet.getString(3).trim());
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not query DB2 inoperative indexes", e);
        }
        return found;
    }

    @Override
    protected void lint(Table table, Connection connection) {
        Set<String> indexes = indexesByTable.get(CatalogSupport.key(table));
        if (indexes == null) {
            return;
        }
        for (String index : indexes) {
            addTableLint(table, getSummary(), index);
        }
    }

}
