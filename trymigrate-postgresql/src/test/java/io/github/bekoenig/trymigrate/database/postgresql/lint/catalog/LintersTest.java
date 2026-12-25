package io.github.bekoenig.trymigrate.database.postgresql.lint.catalog;

import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import io.github.bekoenig.trymigrate.database.postgresql.internal.lint.catalog.DefaultLinters;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.AddColumnRewriteLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.BanCharFieldLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.BanMoneyTypeLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.ConcurrentlyInTransactionLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.ConstraintWithoutNotValidLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.ConstraintWithoutUsingIndexLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.CreateIndexWithoutConcurrentlyLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.DetachPartitionWithoutConcurrentlyLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.DisableAutovacuumLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.DisableTriggerLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.DomainConstraintLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.DropIndexWithoutConcurrentlyLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.EnumValueChangeLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.ExcludeConstraintLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.FloatingPointTypeLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.JsonInsteadOfJsonbLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.PreferIdentityLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.PreferTextFieldLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.ReindexWithoutConcurrentlyLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.ReplicaIdentityLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.RobustStatementsLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.SetNotNullWithoutSafePatternLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.TableStorageChangeLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.TimestampWithoutTimeZoneLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.UnloggedTableLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.VacuumFullLinter;
import io.github.bekoenig.trymigrate.database.postgresql.lint.script.VolatileDefaultLinter;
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
import java.util.ServiceLoader;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LintersTest {
    @Test
    @DisplayName("GIVEN PostgreSQL invalid indexes WHEN queried THEN map index names by table")
    void findInvalidIndexes() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.getString("schema_name")).thenReturn("public", "public");
        when(resultSet.getString("table_name")).thenReturn("orders", "customers");
        when(resultSet.getString("index_name")).thenReturn("idx_bad", "idx_bad_2");

        Map<String, List<String>> found = InvalidIndexLinter.findInvalidIndexes(connection);

        assertThat(found).containsEntry("public.orders", List.of("idx_bad"))
                .containsEntry("public.customers", List.of("idx_bad_2"));
    }

    @Test
    @DisplayName("GIVEN unvalidated constraints WHEN queried THEN map constraint names by table")
    void findUnvalidatedConstraints() throws SQLException {
        Connection connection = mockConnection("PostgreSQL");
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString("schema_name")).thenReturn("public");
        when(resultSet.getString("table_name")).thenReturn("orders");
        when(resultSet.getString("constraint_name")).thenReturn("fk_orders_customer");

        Map<String, List<String>> found = UnvalidatedConstraintLinter.findUnvalidatedConstraints(connection);

        assertThat(found).containsEntry("public.orders", List.of("fk_orders_customer"));
    }

    @Test
    @DisplayName("GIVEN PostgreSQL catalog linters THEN require a live connection")
    void catalogLintersUseConnection() {
        LintCollector collector = mock(LintCollector.class);

        assertThat(new InvalidIndexLinterProvider().newLinter(collector).usesConnection()).isTrue();
        assertThat(new UnvalidatedConstraintLinterProvider().newLinter(collector).usesConnection()).isTrue();
    }

    @Test
    @DisplayName("GIVEN non-PostgreSQL connection WHEN querying catalog linters THEN skip query")
    void catalogQueries_nonPostgreSQL() throws SQLException {
        Connection connection = mockConnection("H2");

        assertThat(InvalidIndexLinter.findInvalidIndexes(connection)).isEmpty();
        assertThat(UnvalidatedConstraintLinter.findUnvalidatedConstraints(connection)).isEmpty();
        verify(connection, never()).prepareStatement(anyString());
    }

    @Test
    @DisplayName("GIVEN PostgreSQL default linters WHEN accepted THEN register and configure both catalog linters")
    void defaultLintersRegistration() {
        TrymigrateLintersConfigurer.TrymigrateLintersConfiguration configuration =
                mock(TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.class);
        TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration linterConfiguration =
                mock(TrymigrateLintersConfigurer.TrymigrateLintersConfiguration.TrymigrateLinterConfiguration.class);
        when(configuration.register(any())).thenReturn(configuration);
        when(configuration.configure(anyString())).thenReturn(linterConfiguration);
        when(linterConfiguration.configure(anyString())).thenReturn(linterConfiguration);

        new DefaultLinters().accept(configuration);

        verify(configuration).register(any(InvalidIndexLinterProvider.class));
        verify(configuration).register(any(UnvalidatedConstraintLinterProvider.class));
        verify(configuration).register(any(SecurityDefinerLinterProvider.class));
        verify(configuration).register(any(DisabledTriggerLinterProvider.class));
        verify(configuration).register(any(PublicPrivilegeLinterProvider.class));
        verify(configuration).register(any(UnpopulatedMaterializedViewLinterProvider.class));
        verify(configuration).register(any(NarrowPrimaryKeyLinterProvider.class));
        verify(configuration).register(any(RandomUuidPrimaryKeyLinterProvider.class));
        verify(configuration).register(any(DisabledRowLevelSecurityLinterProvider.class));
        verify(configuration).register(any(PartitionedTableWithoutPartitionsLinterProvider.class));
        verify(configuration).register(any(AutovacuumDisabledLinterProvider.class));
        verify(configuration).configure(InvalidIndexLinter.ID);
        verify(linterConfiguration).configure(UnvalidatedConstraintLinter.ID);
        verify(linterConfiguration).configure(SecurityDefinerLinter.ID);
        verify(linterConfiguration).configure(DisabledTriggerLinter.ID);
        verify(linterConfiguration).configure(PublicPrivilegeLinter.ID);
        verify(linterConfiguration).configure(UnpopulatedMaterializedViewLinter.ID);
        verify(linterConfiguration).configure(NarrowPrimaryKeyLinter.ID);
        verify(linterConfiguration).configure(RandomUuidPrimaryKeyLinter.ID);
        verify(linterConfiguration).configure(DisabledRowLevelSecurityLinter.ID);
        verify(linterConfiguration).configure(PartitionedTableWithoutPartitionsLinter.ID);
        verify(linterConfiguration).configure(AutovacuumDisabledLinter.ID);
    }

    @Test
    @DisplayName("GIVEN PostgreSQL module SPI THEN discover PostgreSQL linters and default configurer")
    void spiDiscovery() {
        Set<String> pluginClasses = ServiceLoader.load(TrymigratePlugin.class).stream()
                .map(provider -> provider.type().getName())
                .collect(Collectors.toSet());

        assertThat(pluginClasses).contains(
                CreateIndexWithoutConcurrentlyLinter.class.getName(),
                ConstraintWithoutNotValidLinter.class.getName(),
                JsonInsteadOfJsonbLinter.class.getName(),
                TimestampWithoutTimeZoneLinter.class.getName(),
                DropIndexWithoutConcurrentlyLinter.class.getName(),
                ReindexWithoutConcurrentlyLinter.class.getName(),
                SetNotNullWithoutSafePatternLinter.class.getName(),
                ConstraintWithoutUsingIndexLinter.class.getName(),
                VolatileDefaultLinter.class.getName(),
                BanMoneyTypeLinter.class.getName(),
                BanCharFieldLinter.class.getName(),
                PreferIdentityLinter.class.getName(),
                DisableTriggerLinter.class.getName(),
                ExcludeConstraintLinter.class.getName(),
                DomainConstraintLinter.class.getName(),
                TableStorageChangeLinter.class.getName(),
                AddColumnRewriteLinter.class.getName(),
                ConcurrentlyInTransactionLinter.class.getName(),
                VacuumFullLinter.class.getName(),
                UnloggedTableLinter.class.getName(),
                DetachPartitionWithoutConcurrentlyLinter.class.getName(),
                FloatingPointTypeLinter.class.getName(),
                EnumValueChangeLinter.class.getName(),
                PreferTextFieldLinter.class.getName(),
                ReplicaIdentityLinter.class.getName(),
                DisableAutovacuumLinter.class.getName(),
                RobustStatementsLinter.class.getName(),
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
