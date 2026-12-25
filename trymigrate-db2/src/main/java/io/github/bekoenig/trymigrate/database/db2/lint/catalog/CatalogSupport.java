package io.github.bekoenig.trymigrate.database.db2.lint.catalog;

import schemacrawler.schema.Table;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Locale;

final class CatalogSupport {

    private CatalogSupport() {
    }

    static boolean isDb2(Connection connection) {
        try {
            DatabaseMetaData metaData = connection.getMetaData();
            String productName = metaData.getDatabaseProductName();
            return productName != null && productName.toUpperCase(Locale.ROOT).contains("DB2");
        } catch (SQLException e) {
            return false;
        }
    }

    static String key(Table table) {
        return tableKey(table.getSchema().getName(), table.getName());
    }

    static String tableKey(String schemaName, String tableName) {
        return normalizeName(schemaName) + "." + normalizeName(tableName);
    }

    static String normalizeName(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

}
