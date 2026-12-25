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

class AdvancedCatalogLintersTest {
    @Test
    @DisplayName("GIVEN PostgreSQL SECURITY DEFINER routines without search_path WHEN queried THEN list routines")
    void findSecurityDefinerWithoutSearchPath() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString("schema_name")).thenReturn("public");
        when(resultSet.getString("routine_name")).thenReturn("dangerous_fn");

        assertThat(SecurityDefinerLinter.findSecurityDefinerWithoutSearchPath(connection))
                .containsExactly("public.dangerous_fn");
    }

    @Test
    @DisplayName("GIVEN PostgreSQL disabled triggers WHEN queried THEN map trigger names by table")
    void findDisabledTriggers() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString("schema_name")).thenReturn("public");
        when(resultSet.getString("table_name")).thenReturn("orders");
        when(resultSet.getString("trigger_name")).thenReturn("trg_orders_audit");

        assertThat(DisabledTriggerLinter.findDisabledTriggers(connection))
                .containsEntry("public.orders", List.of("trg_orders_audit"));
    }

    @Test
    @DisplayName("GIVEN PostgreSQL PUBLIC privileges WHEN queried THEN map privileges by table")
    void findPublicPrivileges() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString("schema_name")).thenReturn("public");
        when(resultSet.getString("table_name")).thenReturn("orders");
        when(resultSet.getString("privileges")).thenReturn("DELETE, INSERT, SELECT");

        assertThat(PublicPrivilegeLinter.findPublicPrivileges(connection))
                .containsEntry("public.orders", "DELETE, INSERT, SELECT");
    }

    @Test
    @DisplayName("GIVEN PostgreSQL tables with policies but disabled RLS WHEN queried THEN map policies by table")
    void findDisabledRowLevelSecurity() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString("schema_name")).thenReturn("public");
        when(resultSet.getString("table_name")).thenReturn("orders");
        when(resultSet.getString("policy_names")).thenReturn("orders_tenant_isolation");

        assertThat(DisabledRowLevelSecurityLinter.findDisabledRowLevelSecurity(connection))
                .containsEntry("public.orders", "orders_tenant_isolation");
    }

    @Test
    @DisplayName("GIVEN PostgreSQL partitioned tables without partitions WHEN queried THEN list schema-qualified names")
    void findPartitionedTablesWithoutPartitions() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString("schema_name")).thenReturn("public");
        when(resultSet.getString("table_name")).thenReturn("orders");

        assertThat(PartitionedTableWithoutPartitionsLinter.findPartitionedTablesWithoutPartitions(connection))
                .containsExactly("public.orders");
    }

    @Test
    @DisplayName("GIVEN PostgreSQL tables with storage options WHEN queried THEN map disabled autovacuum options")
    void findAutovacuumDisabled() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString("schema_name")).thenReturn("public");
        when(resultSet.getString("table_name")).thenReturn("orders");
        when(resultSet.getString("disabled_options"))
                .thenReturn("autovacuum_enabled=false, toast.autovacuum_enabled=off");

        assertThat(AutovacuumDisabledLinter.findAutovacuumDisabled(connection))
                .containsEntry("public.orders", "autovacuum_enabled=false, toast.autovacuum_enabled=off");
    }

    @Test
    @DisplayName("GIVEN PostgreSQL catalog linters THEN require a live connection")
    void catalogLintersUseConnection() {
        LintCollector collector = mock(LintCollector.class);

        assertThat(new SecurityDefinerLinterProvider().newLinter(collector).usesConnection()).isTrue();
        assertThat(new DisabledTriggerLinterProvider().newLinter(collector).usesConnection()).isTrue();
        assertThat(new PublicPrivilegeLinterProvider().newLinter(collector).usesConnection()).isTrue();
        assertThat(new DisabledRowLevelSecurityLinterProvider().newLinter(collector).usesConnection()).isTrue();
        assertThat(new PartitionedTableWithoutPartitionsLinterProvider().newLinter(collector).usesConnection()).isTrue();
        assertThat(new AutovacuumDisabledLinterProvider().newLinter(collector).usesConnection()).isTrue();
    }

    @Test
    @DisplayName("GIVEN non-PostgreSQL connection WHEN querying new catalog linters THEN skip query")
    void catalogQueries_nonPostgreSQL() throws SQLException {
        Connection connection = mockConnection("H2");

        assertThat(SecurityDefinerLinter.findSecurityDefinerWithoutSearchPath(connection)).isEmpty();
        assertThat(DisabledTriggerLinter.findDisabledTriggers(connection)).isEmpty();
        assertThat(PublicPrivilegeLinter.findPublicPrivileges(connection)).isEmpty();
        assertThat(DisabledRowLevelSecurityLinter.findDisabledRowLevelSecurity(connection)).isEmpty();
        assertThat(PartitionedTableWithoutPartitionsLinter.findPartitionedTablesWithoutPartitions(connection))
                .isEmpty();
        assertThat(AutovacuumDisabledLinter.findAutovacuumDisabled(connection)).isEmpty();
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
