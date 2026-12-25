package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.LintCollector;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PrimaryKeyCatalogLintersTest {
    @Test
    @DisplayName("GIVEN PostgreSQL narrow primary key query WHEN queried THEN map columns by table")
    void findNarrowPrimaryKeys() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.getString("schema_name")).thenReturn("public", "public");
        when(resultSet.getString("table_name")).thenReturn("orders", "orders");
        when(resultSet.getString("column_name")).thenReturn("id", "legacy_id");
        when(resultSet.getString("type_name")).thenReturn("int4", "int2");

        assertThat(NarrowPrimaryKeyLinter.findNarrowPrimaryKeys(connection))
                .containsEntry("public.orders", List.of("id (integer)", "legacy_id (smallint)"));
    }

    @Test
    @DisplayName("GIVEN PostgreSQL narrow primary key catalog linter THEN require a live connection")
    void narrowPrimaryKeyLinterUsesConnection() {
        assertThat(new NarrowPrimaryKeyLinterProvider()
                .newLinter(mock(LintCollector.class))
                .usesConnection()).isTrue();
    }

    @Test
    @DisplayName("GIVEN non-PostgreSQL connection WHEN querying narrow primary keys THEN skip query")
    void findNarrowPrimaryKeys_nonPostgreSQL() throws SQLException {
        Connection connection = mockConnection("H2");

        assertThat(NarrowPrimaryKeyLinter.findNarrowPrimaryKeys(connection)).isEmpty();
        verify(connection, never()).prepareStatement(anyString());
    }

    @Test
    @DisplayName("GIVEN PostgreSQL random UUID primary key defaults WHEN queried THEN list flagged columns")
    void findRandomUuidPrimaryKeys() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, true, true, true, false);
        when(resultSet.getString("schema_name")).thenReturn("public", "public", "public", "public");
        when(resultSet.getString("table_name")).thenReturn("orders", "orders", "events", "tokens");
        when(resultSet.getString("column_name")).thenReturn("id", "legacy_id", "id", "id");
        when(resultSet.getString("default_expression")).thenReturn(
                "gen_random_uuid()",
                "public.uuid_generate_v4()",
                "uuidv4()",
                "uuidv7()");

        Map<String, List<String>> found =
                RandomUuidPrimaryKeyLinter.findRandomUuidPrimaryKeys(connection);

        assertThat(found)
                .containsEntry("public.orders", List.of(
                        "id (gen_random_uuid())",
                        "legacy_id (public.uuid_generate_v4())"))
                .containsEntry("public.events", List.of("id (uuidv4())"))
                .doesNotContainKey("public.tokens");
    }

    @Test
    @DisplayName("GIVEN PostgreSQL random UUID primary key linter THEN require a live connection")
    void randomUuidPrimaryKeyLinterUsesConnection() {
        assertThat(new RandomUuidPrimaryKeyLinterProvider()
                .newLinter(mock(LintCollector.class))
                .usesConnection()).isTrue();
    }

    @Test
    @DisplayName("GIVEN non-PostgreSQL connection WHEN querying random UUID keys THEN skip query")
    void findRandomUuidPrimaryKeys_nonPostgreSQL() throws SQLException {
        Connection connection = mockConnection("H2");

        assertThat(RandomUuidPrimaryKeyLinter.findRandomUuidPrimaryKeys(connection)).isEmpty();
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
