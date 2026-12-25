package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import schemacrawler.schema.Table;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Locale;

final class CatalogSupport {

    private CatalogSupport() {
    }

    static boolean isPostgreSQL(Connection connection) {
        try {
            DatabaseMetaData metaData = connection.getMetaData();
            String productName = metaData.getDatabaseProductName();
            return productName != null && productName.toLowerCase(Locale.ROOT).contains("postgresql");
        } catch (SQLException e) {
            return false;
        }
    }

    static String key(Table table) {
        return tableKey(table.getSchema().getName(), table.getName());
    }

    static String tableKey(String schemaName, String tableName) {
        return (schemaName + "." + tableName).toLowerCase(Locale.ROOT);
    }

}
