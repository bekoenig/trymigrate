package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.LintCollector;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UnpopulatedMaterializedViewLinterTest {
    @Test
    @DisplayName("GIVEN unpopulated materialized views WHEN queried THEN list schema-qualified names")
    void findUnpopulatedMaterializedViews() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString("schema_name")).thenReturn("public");
        when(resultSet.getString("materialized_view_name")).thenReturn("mv_order_totals");

        assertThat(UnpopulatedMaterializedViewLinter.findUnpopulatedMaterializedViews(connection))
                .containsExactly("public.mv_order_totals");
    }

    @Test
    @DisplayName("GIVEN PostgreSQL materialized view catalog linter THEN require a live connection")
    void unpopulatedMaterializedViewLinterUsesConnection() {
        assertThat(new UnpopulatedMaterializedViewLinterProvider()
                .newLinter(mock(schemacrawler.tools.lint.LintCollector.class))
                .usesConnection()).isTrue();
    }

    @Test
    @DisplayName("GIVEN non-PostgreSQL connection WHEN querying materialized views THEN skip query")
    void findUnpopulatedMaterializedViews_nonPostgreSQL() throws SQLException {
        Connection connection = mockConnection("H2");

        assertThat(UnpopulatedMaterializedViewLinter.findUnpopulatedMaterializedViews(connection))
                .isEmpty();
        verify(connection, never()).prepareStatement(anyString());
    }

    private static Connection mockConnection(String productName) throws SQLException {
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn(productName);
        return connection;
    }
}
