package io.github.bekoenig.trymigrate.database.mysql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.BlockingMaintenanceLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DisableChecksLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter;
import io.github.bekoenig.trymigrate.core.lint.script.ExplicitLockLinter;
import io.github.bekoenig.trymigrate.core.lint.script.SecurityDefinerWithoutSearchPathLinter;
import io.github.bekoenig.trymigrate.core.lint.script.TooManyIndexColumnsLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DialectMaintenanceScriptLintersTest {

    private final DropTableOrColumnLinter dropTableOrColumn = new DropTableOrColumnLinter();
    private final ExplicitLockLinter explicitLock = new ExplicitLockLinter();
    private final DisableChecksLinter disableChecks = new DisableChecksLinter();
    private final BlockingMaintenanceLinter blockingMaintenance = new BlockingMaintenanceLinter();
    private final TooManyIndexColumnsLinter tooManyIndexColumns = new TooManyIndexColumnsLinter();
    private final SecurityDefinerWithoutSearchPathLinter securityDefiner =
            new SecurityDefinerWithoutSearchPathLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "LOCK TABLE `orders` IN EXCLUSIVE MODE;|true",
            "LOCK TABLES `orders` WRITE;|true",
            "LOCK TABLES orders WRITE, order_items READ;|true",
            "FLUSH TABLES `orders` WITH READ LOCK;|true",
            "FLUSH TABLES `orders` FOR EXPORT;|true",
            "UNLOCK TABLES;|false",
            "FLUSH TABLES orders;|false",
            "SELECT * FROM orders FOR UPDATE;|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting explicit locks THEN cover LOCK TABLES and FLUSH TABLES")
    void explicitLock(String sql, boolean expected) {
        assertThat(explicitLock.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET FOREIGN_KEY_CHECKS = 0;|true",
            "SET SESSION UNIQUE_CHECKS = OFF;|true",
            "SET @@session.foreign_key_checks = false;|true",
            "SET GLOBAL FOREIGN_KEY_CHECKS = OFF;|true",
            "SET UNIQUE_CHECKS = 0;|true",
            "SET FOREIGN_KEY_CHECKS = 1;|false",
            "SET UNIQUE_CHECKS = ON;|false",
            "SELECT 'SET FOREIGN_KEY_CHECKS = 0';|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting disabled checks THEN cover FOREIGN_KEY/UNIQUE_CHECKS")
    void disableChecks(String sql, boolean expected) {
        assertThat(disableChecks.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "OPTIMIZE TABLE `orders`;|true",
            "REPAIR TABLE `orders`;|true",
            "OPTIMIZE NO_WRITE_TO_BINLOG TABLE orders;|true",
            "ALTER TABLE orders FORCE;|true",
            "ALTER TABLE `orders` ENGINE = InnoDB, ALGORITHM = COPY;|true",
            "ALTER TABLE `orders` ENGINE = InnoDB, LOCK = SHARED;|true",
            "ALTER TABLE orders ENGINE = InnoDB, LOCK = EXCLUSIVE;|true",
            "ALTER TABLE `orders` ENGINE = InnoDB, ALGORITHM = INPLACE, LOCK = NONE;|false",
            "ALTER TABLE orders ADD COLUMN force int;|false",
            "SELECT 'OPTIMIZE TABLE orders';|false",
            "/* OPTIMIZE TABLE orders */ SELECT 1;|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting blocking maintenance THEN cover OPTIMIZE/REPAIR/ALGORITHM/LOCK")
    void blockingMaintenance(String sql, boolean expected) {
        assertThat(blockingMaintenance.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE INDEX `ix_orders` ON `orders` (`customer_id`, `status`, `created_at`, `currency`);|true",
            "CREATE INDEX idx_orders_lookup USING BTREE ON orders (customer_id, status, created_at, currency);|true",
            "ALTER TABLE `orders` ADD INDEX `ix_orders` (`customer_id`, `status`, `created_at`, `currency`);|true",
            "ALTER TABLE orders ADD INDEX idx_orders_lookup (customer_id, status, created_at, currency);|true",
            "ALTER TABLE orders ADD INDEX idx_orders_lookup USING BTREE (customer_id, status, created_at, currency);|true",
            "ALTER TABLE orders ADD KEY idx_orders_lookup (customer_id, status, created_at, currency);|true",
            "CREATE SPATIAL INDEX spx_orders ON orders (a, b, c, d);|false",
            "CREATE FULLTEXT INDEX ftx_orders ON orders (a, b, c, d);|false",
            "ALTER TABLE orders ADD UNIQUE INDEX ux_orders_lookup (customer_id, status, created_at, currency);|false",
            "SELECT 'CREATE INDEX idx ON orders (a, b, c, d)';|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting wide indexes THEN cover MySQL index forms")
    void tooManyIndexColumns(String sql, boolean expected) {
        assertThat(tooManyIndexColumns.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN MySQL hash comments, strings, and SECURITY DEFINER WHEN linting THEN handle MySQL semantics")
    void commentsStringsAndSecurityDefiner() {
        assertThat(dropTableOrColumn.lint("# DROP TABLE legacy\nSELECT 1;")).isEmpty();
        assertThat(dropTableOrColumn.lint("#DROP TABLE legacy\nSELECT 1;")).isEmpty();
        assertThat(dropTableOrColumn.lint("  # drop table legacy\nSELECT 1;")).isEmpty();
        assertThat(dropTableOrColumn.lint("SELECT 1; # DROP TABLE legacy")).isEmpty();
        assertThat(dropTableOrColumn.lint("# trailing comment\nDROP TABLE legacy;")).hasSize(1);
        assertThat(disableChecks.lint("# SET FOREIGN_KEY_CHECKS = 0\nSELECT 1;")).isEmpty();
        assertThat(explicitLock.lint("# LOCK TABLES orders WRITE\nSELECT 1;")).isEmpty();
        assertThat(dropTableOrColumn.lint(
                "# DROP TABLE `legacy`\nSELECT 'DROP TABLE `legacy`', `DROP TABLE quoted`;"))
                .isEmpty();
        assertThat(securityDefiner.lint("CREATE PROCEDURE p() SQL SECURITY DEFINER SELECT 1;"))
                .isEmpty();
    }

}
