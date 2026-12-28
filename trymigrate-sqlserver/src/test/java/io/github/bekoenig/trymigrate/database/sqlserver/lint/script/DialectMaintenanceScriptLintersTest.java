package io.github.bekoenig.trymigrate.database.sqlserver.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.BanDuplicateColumnAssignmentsLinter;
import io.github.bekoenig.trymigrate.core.lint.script.BanSetSchemaLinter;
import io.github.bekoenig.trymigrate.core.lint.script.BlockingMaintenanceLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter;
import io.github.bekoenig.trymigrate.core.lint.script.ExplicitLockLinter;
import io.github.bekoenig.trymigrate.core.lint.script.IdentifierTooLongLinter;
import io.github.bekoenig.trymigrate.core.lint.script.TooManyIndexColumnsLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DialectMaintenanceScriptLintersTest {

    private final BanDuplicateColumnAssignmentsLinter duplicateColumnAssignments =
            new BanDuplicateColumnAssignmentsLinter();
    private final BanSetSchemaLinter banSetSchema = new BanSetSchemaLinter();
    private final BlockingMaintenanceLinter blockingMaintenance = new BlockingMaintenanceLinter();
    private final DropTableOrColumnLinter dropTableOrColumn = new DropTableOrColumnLinter();
    private final ExplicitLockLinter explicitLock = new ExplicitLockLinter();
    private final IdentifierTooLongLinter identifierTooLong = new IdentifierTooLongLinter();
    private final TooManyIndexColumnsLinter tooManyIndexColumns = new TooManyIndexColumnsLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER INDEX idx_orders_status ON orders REBUILD;|true",
            "ALTER INDEX idx_orders_status ON orders REBUILD WITH (ONLINE = ON);|false",
            "ALTER INDEX [ix_orders] ON [dbo].[orders] REBUILD;|true",
            "ALTER INDEX [ix_orders] ON [dbo].[orders] REBUILD WITH (ONLINE = ON);|false",
            "ALTER INDEX idx_orders_status REBUILD;|true",
            "ALTER INDEX idx_orders_status REBUILD ONLINE;|false",
            "ALTER INDEX idx_orders_status ON orders REORGANIZE;|false",
            "DBCC DBREINDEX ('orders');|true",
            "DBCC INDEXDEFRAG (orders, idx_orders_status);|true",
            "DBCC CHECKDB;|false",
    })
    @DisplayName("GIVEN SQL Server maintenance SQL WHEN linting blocking maintenance THEN classify online/offline")
    void blockingMaintenance(String sql, boolean expected) {
        assertThat(blockingMaintenance.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE CLUSTERED INDEX idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE NONCLUSTERED INDEX idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE UNIQUE CLUSTERED INDEX ux_orders_lookup ON orders (customer_id, status, created_at, currency);|false",
            "CREATE INDEX [ix_orders] ON [dbo].[orders] ([customer_id], [status], [created_at], [currency]);|true",
    })
    @DisplayName("GIVEN SQL Server index SQL WHEN linting wide indexes THEN detect CLUSTERED variants")
    void tooManyIndexColumns(String sql, boolean expected) {
        assertThat(tooManyIndexColumns.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE [dbo].[orders] SET SCHEMA archive;|true",
            "ALTER SCHEMA archive TRANSFER dbo.orders;|true",
            "ALTER TABLE orders SET SCHEMA archive;|true",
    })
    @DisplayName("GIVEN SQL Server schema moves WHEN linting THEN detect SET SCHEMA and TRANSFER")
    void banSetSchema(String sql, boolean expected) {
        assertThat(banSetSchema.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE [dbo].[customers] ([id] bigint, [id] bigint);|true",
            "UPDATE [dbo].[customers] SET [status] = 'active', [status] = 'blocked' WHERE [id] = 42;|true",
            "CREATE TABLE [dbo].[customers] ([id] bigint, [email] text);|false",
    })
    @DisplayName("GIVEN SQL Server brackets WHEN linting duplicate columns/assignments THEN detect duplicates")
    void duplicateColumnAssignments(String sql, boolean expected) {
        assertThat(duplicateColumnAssignments.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN SQL Server bracketed identifiers and comments WHEN linting THEN ignore literals")
    void commentsStringsAndBrackets() {
        assertThat(dropTableOrColumn.lint(
                "SELECT 'DROP TABLE legacy;', \"DROP TABLE quoted\", [DROP TABLE bracket];"))
                .isEmpty();
        assertThat(dropTableOrColumn.lint("-- DROP TABLE legacy\nSELECT 1;")).isEmpty();
        assertThat(dropTableOrColumn.lint("/* DROP TABLE legacy */ SELECT 1;")).isEmpty();
    }

    @Test
    @DisplayName("GIVEN SQL Server bracketed lock WHEN linting explicit locks THEN detect LOCK TABLE")
    void explicitLock() {
        assertThat(explicitLock.lint("LOCK TABLE [dbo].[orders] IN EXCLUSIVE MODE;")).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN SQL Server bracketed long identifier WHEN linting length THEN count bytes")
    void identifierTooLong() {
        String tooLong = "a".repeat(64);
        assertThat(identifierTooLong.lint("CREATE TABLE [" + tooLong + "] (id int);")).hasSize(1);
        assertThat(identifierTooLong.lint("CREATE TABLE [" + "a".repeat(63) + "] (id int);"))
                .isEmpty();
    }

}
