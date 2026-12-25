package io.github.bekoenig.trymigrate.database.db2.lint.catalog;

import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import io.github.bekoenig.trymigrate.database.db2.internal.lint.catalog.DefaultLinters;
import io.github.bekoenig.trymigrate.database.db2.lint.script.LongVarcharLinter;
import io.github.bekoenig.trymigrate.database.db2.lint.script.ReorgPlacementLinter;
import io.github.bekoenig.trymigrate.database.db2.lint.script.RunstatsPlacementLinter;
import io.github.bekoenig.trymigrate.database.db2.lint.script.SetIntegrityLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.LintCollector;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LintersTest {
    @Test
    @DisplayName("GIVEN DB2 tables pending REORG WHEN queried THEN map table keys")
    void findReorgPending() throws SQLException {
        Connection connection = mockConnection("DB2/LINUXX8664");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString(1)).thenReturn("EXAMPLE_SCHEMA");
        when(resultSet.getString(2)).thenReturn("EXAMPLE_ENTITY1");

        assertThat(ReorgPendingLinter.findReorgPending(connection))
                .containsExactly("example_schema.example_entity1");
    }

    @Test
    @DisplayName("GIVEN DB2 indexes requiring rebuild WHEN queried THEN map index names by table")
    void findInoperativeIndexes() throws SQLException {
        Connection connection = mockConnection("DB2/LINUXX8664");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.getString(1)).thenReturn("EXAMPLE_SCHEMA", "EXAMPLE_SCHEMA");
        when(resultSet.getString(2)).thenReturn("EXAMPLE_ENTITY1", "EXAMPLE_ENTITY1");
        when(resultSet.getString(3)).thenReturn("IDX_1 ", "IDX_2");

        assertThat(InoperativeIndexLinter.findInoperativeIndexes(connection))
                .containsEntry("example_schema.example_entity1", Set.of("IDX_1", "IDX_2"));
    }

    @Test
    @DisplayName("GIVEN DB2 disabled constraints and abnormal table status WHEN queried THEN map findings")
    void findInoperativeConstraints() throws SQLException {
        Connection connection = mockConnection("DB2/LINUXX8664");
        PreparedStatement constraintsStatement = mock(PreparedStatement.class);
        ResultSet constraintsResult = mock(ResultSet.class);
        when(connection.prepareStatement(contains("SYSCAT.TABCONST"))).thenReturn(constraintsStatement);
        when(constraintsStatement.executeQuery()).thenReturn(constraintsResult);
        when(constraintsResult.next()).thenReturn(true, false);
        when(constraintsResult.getString(1)).thenReturn("EXAMPLE_SCHEMA");
        when(constraintsResult.getString(2)).thenReturn("EXAMPLE_ENTITY1");
        when(constraintsResult.getString(3)).thenReturn("CK_1");

        PreparedStatement statusStatement = mock(PreparedStatement.class);
        ResultSet statusResult = mock(ResultSet.class);
        when(connection.prepareStatement(contains("SYSCAT.TABLES"))).thenReturn(statusStatement);
        when(statusStatement.executeQuery()).thenReturn(statusResult);
        when(statusResult.next()).thenReturn(true, true, false);
        when(statusResult.getString(1)).thenReturn("EXAMPLE_SCHEMA", "EXAMPLE_SCHEMA");
        when(statusResult.getString(2)).thenReturn("EXAMPLE_ENTITY1", "EXAMPLE_ENTITY2");
        when(statusResult.getString(3)).thenReturn("C", "X");

        Map<String, Set<String>> found = InoperativeConstraintLinter.findInoperativeConstraints(connection);

        assertThat(found).containsEntry("example_schema.example_entity1", Set.of("CK_1", "set integrity pending"))
                .containsEntry("example_schema.example_entity2", Set.of("inoperative table"));
    }

    @Test
    @DisplayName("GIVEN DB2 catalog linters THEN require a live connection")
    void catalogLintersUseConnection() {
        LintCollector collector = mock(LintCollector.class);

        assertThat(new ReorgPendingLinterProvider().newLinter(collector).usesConnection()).isTrue();
        assertThat(new InoperativeIndexLinterProvider().newLinter(collector).usesConnection()).isTrue();
        assertThat(new InoperativeConstraintLinterProvider().newLinter(collector).usesConnection()).isTrue();
    }

    @Test
    @DisplayName("GIVEN non-DB2 connection WHEN querying catalog linters THEN skip query")
    void catalogQueries_nonDb2() throws SQLException {
        Connection connection = mockConnection("H2");

        assertThat(ReorgPendingLinter.findReorgPending(connection)).isEmpty();
        assertThat(InoperativeIndexLinter.findInoperativeIndexes(connection)).isEmpty();
        assertThat(InoperativeConstraintLinter.findInoperativeConstraints(connection)).isEmpty();
        verify(connection, never()).prepareStatement(anyString());
    }

    @Test
    @DisplayName("GIVEN DB2 default linters WHEN accepted THEN register and configure all catalog linters")
    void defaultLintersRegistration() {
        TrymigrateLintersConfigurer.TrymigrateLintersConfiguration configuration =
                mock(TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.class);
        TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration linterConfiguration =
                mock(TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration.class);
        when(configuration.register(any())).thenReturn(configuration);
        when(configuration.configure(anyString())).thenReturn(linterConfiguration);
        when(linterConfiguration.configure(anyString())).thenReturn(linterConfiguration);

        new DefaultLinters().accept(configuration);

        verify(configuration).register(any(ReorgPendingLinterProvider.class));
        verify(configuration).register(any(InoperativeIndexLinterProvider.class));
        verify(configuration).register(any(InoperativeConstraintLinterProvider.class));
        verify(configuration).configure(ReorgPendingLinter.ID);
        verify(linterConfiguration).configure(InoperativeIndexLinter.ID);
        verify(linterConfiguration).configure(InoperativeConstraintLinter.ID);
    }

    @Test
    @DisplayName("GIVEN DB2 module SPI THEN discover DB2 linters and default configurer")
    void spiDiscovery() {
        Set<String> pluginClasses = ServiceLoader.load(TrymigratePlugin.class).stream()
                .map(provider -> provider.type().getName())
                .collect(Collectors.toSet());

        assertThat(pluginClasses).contains(
                ReorgPlacementLinter.class.getName(),
                RunstatsPlacementLinter.class.getName(),
                LongVarcharLinter.class.getName(),
                SetIntegrityLinter.class.getName(),
                DefaultLinters.class.getName());
    }

    private static Connection mockConnection(String productName) throws SQLException {
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn(productName);
        return connection;
    }
}
