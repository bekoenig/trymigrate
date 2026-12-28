package io.github.bekoenig.trymigrate.database.mariadb.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.AddColumnNotNullWithoutDefaultLinter;
import io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter;
import io.github.bekoenig.trymigrate.core.lint.script.AlterTableRenameLinter;
import io.github.bekoenig.trymigrate.core.lint.script.BlockingMaintenanceLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DisableChecksLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropConstraintLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DynamicSqlLinter;
import io.github.bekoenig.trymigrate.core.lint.script.ExplicitLockLinter;
import io.github.bekoenig.trymigrate.core.lint.script.GrantAllOrPublicLinter;
import io.github.bekoenig.trymigrate.core.lint.script.MissingSchemaQualificationLinter;
import io.github.bekoenig.trymigrate.core.lint.script.TooManyIndexColumnsLinter;
import io.github.bekoenig.trymigrate.core.lint.script.TransactionControlLinter;
import io.github.bekoenig.trymigrate.core.lint.script.UnnamedConstraintLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DialectScriptLintersTest {

    private final AddColumnNotNullWithoutDefaultLinter addColumnNotNull =
            new AddColumnNotNullWithoutDefaultLinter();
    private final AlterColumnTypeLinter alterColumnType = new AlterColumnTypeLinter();
    private final AlterTableRenameLinter alterTableRename = new AlterTableRenameLinter();
    private final BlockingMaintenanceLinter blockingMaintenance = new BlockingMaintenanceLinter();
    private final DisableChecksLinter disableChecks = new DisableChecksLinter();
    private final DropConstraintLinter dropConstraint = new DropConstraintLinter();
    private final DropTableOrColumnLinter dropTableOrColumn = new DropTableOrColumnLinter();
    private final DynamicSqlLinter dynamicSql = new DynamicSqlLinter();
    private final ExplicitLockLinter explicitLock = new ExplicitLockLinter();
    private final GrantAllOrPublicLinter grantAllOrPublic = new GrantAllOrPublicLinter();
    private final MissingSchemaQualificationLinter missingSchemaQualification =
            new MissingSchemaQualificationLinter();
    private final TooManyIndexColumnsLinter tooManyIndexColumns = new TooManyIndexColumnsLinter();
    private final TransactionControlLinter transactionControl = new TransactionControlLinter();
    private final UnnamedConstraintLinter unnamedConstraint = new UnnamedConstraintLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `customers` ADD COLUMN `status` varchar(20) NOT NULL;|true",
            "ALTER TABLE customers ADD COLUMN id bigint NOT NULL AUTO_INCREMENT;|false",
            "CREATE TABLE `new_table` (id int);|false",
    })
    @DisplayName("GIVEN MariaDB SQL WHEN linting NOT NULL additions THEN support backticks and AUTO_INCREMENT")
    void addColumnNotNullWithoutDefault(String sql, boolean expected) {
        if (sql.startsWith("CREATE TABLE")) {
            assertThat(addColumnNotNull.lint(List.of(
                    sql, "ALTER TABLE new_table ADD COLUMN extra int NOT NULL;"))).isEmpty();
        } else {
            assertThat(addColumnNotNull.lint(List.of(sql))).hasSize(expected ? 1 : 0);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` MODIFY COLUMN `total` DECIMAL(12, 2) NOT NULL;|1",
            "ALTER TABLE orders CHANGE COLUMN total order_total NUMERIC(12, 2);|1",
            "ALTER TABLE orders MODIFY total BIGINT NULL;|1",
    })
    @DisplayName("GIVEN MariaDB SQL WHEN linting column type changes THEN detect MODIFY and CHANGE")
    void alterColumnType(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders DROP PRIMARY KEY;|false",
            "ALTER TABLE orders DROP SYSTEM VERSIONING;|false",
            "ALTER TABLE orders DROP SUBPARTITION p_old;|false",
            "ALTER TABLE orders DROP (legacy_name);|true",
    })
    @DisplayName("GIVEN MariaDB ALTER TABLE drops WHEN linting destructive drops THEN classify them")
    void dropTableOrColumn(String sql, boolean expected) {
        assertThat(dropTableOrColumn.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` DROP FOREIGN KEY `fk_orders_customer`;|true",
            "ALTER TABLE `orders` DROP PRIMARY KEY;|true",
            "ALTER TABLE orders DROP CHECK ck_total;|true",
            "ALTER TABLE orders DROP UNIQUE (order_number);|true",
            "ALTER TABLE orders DROP INDEX idx_orders_status;|false",
    })
    @DisplayName("GIVEN MariaDB constraint drops WHEN linting THEN detect MySQL/MariaDB variants")
    void dropConstraint(String sql, boolean expected) {
        assertThat(dropConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "RENAME TABLE customers TO clients;|true",
            "RENAME TABLE a TO b, c TO d;|true",
            "ALTER TABLE `customers` RENAME TO `clients`;|true",
            "CALL some_procedure();|false",
    })
    @DisplayName("GIVEN MariaDB SQL WHEN linting renames THEN detect table renames")
    void alterTableRename(String sql, boolean expected) {
        assertThat(alterTableRename.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "GRANT ALL ON *.* TO app_user;|true",
            "GRANT SELECT ON orders TO app_user;|false",
    })
    @DisplayName("GIVEN MariaDB grants WHEN linting THEN detect global GRANT ALL")
    void grantAllOrPublic(String sql, boolean expected) {
        assertThat(grantAllOrPublic.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET SESSION TRANSACTION ISOLATION LEVEL READ COMMITTED;|true",
            "SET GLOBAL TRANSACTION ISOLATION LEVEL READ COMMITTED;|true",
            "CREATE PROCEDURE p() BEGIN SELECT 1; END;|false",
    })
    @DisplayName("GIVEN MariaDB transaction SQL WHEN linting THEN distinguish settings from blocks")
    void transactionControl(String sql, boolean expected) {
        assertThat(transactionControl.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EXECUTE IMMEDIATE 'DROP TABLE orders';|true",
            "PREPARE p FROM 'SELECT 1';|true",
    })
    @DisplayName("GIVEN MariaDB dynamic SQL WHEN linting THEN detect EXECUTE IMMEDIATE")
    void dynamicSql(String sql, boolean expected) {
        assertThat(dynamicSql.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET FOREIGN_KEY_CHECKS = 0;|true",
            "SET UNIQUE_CHECKS = 0;|true",
            "SET @@session.foreign_key_checks = false;|true",
            "SET FOREIGN_KEY_CHECKS = 1;|false",
            "SET UNIQUE_CHECKS = ON;|false",
    })
    @DisplayName("GIVEN MariaDB SQL WHEN linting disabled checks THEN detect MySQL/MariaDB forms")
    void disableChecks(String sql, boolean expected) {
        assertThat(disableChecks.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "LOCK TABLES `orders` WRITE;|true",
            "LOCK TABLES orders WRITE, order_items READ;|true",
            "FLUSH TABLES `orders` WITH READ LOCK;|true",
            "FLUSH TABLES `orders` FOR EXPORT;|true",
            "UNLOCK TABLES;|false",
            "FLUSH TABLES orders;|false",
    })
    @DisplayName("GIVEN MariaDB lock SQL WHEN linting THEN detect LOCK TABLES and blocking FLUSH")
    void explicitLock(String sql, boolean expected) {
        assertThat(explicitLock.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "OPTIMIZE TABLE `orders`;|true",
            "REPAIR TABLE `orders`;|true",
            "ALTER TABLE `app`.`orders` ENGINE = InnoDB, ALGORITHM = COPY;|true",
            "ALTER TABLE orders ENGINE = InnoDB, LOCK = SHARED;|true",
            "ALTER TABLE orders ENGINE = InnoDB, LOCK = EXCLUSIVE;|true",
            "ALTER TABLE orders ENGINE = InnoDB, ALGORITHM = INPLACE, LOCK = NONE;|false",
    })
    @DisplayName("GIVEN MariaDB maintenance SQL WHEN linting THEN detect blocking operations")
    void blockingMaintenance(String sql, boolean expected) {
        assertThat(blockingMaintenance.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE INDEX `ix_orders` ON `orders` (`customer_id`, `status`, `created_at`, `currency`);|true",
            "CREATE INDEX idx_orders_lookup ON orders USING BTREE (customer_id, status, created_at, currency);|true",
            "CREATE FULLTEXT INDEX ftx_orders ON orders (a, b, c, d);|false",
            "CREATE SPATIAL INDEX spx_orders ON orders (a, b, c, d);|false",
            "ALTER TABLE orders ADD INDEX idx_orders_lookup (customer_id, status, created_at, currency);|true",
            "ALTER TABLE orders ADD KEY idx_orders_lookup (customer_id, status, created_at, currency);|true",
            "ALTER TABLE orders ADD UNIQUE INDEX ux_orders_lookup (customer_id, status, created_at, currency);|false",
    })
    @DisplayName("GIVEN MariaDB indexes WHEN linting wide indexes THEN detect index forms")
    void tooManyIndexColumns(String sql, boolean expected) {
        assertThat(tooManyIndexColumns.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` ADD UNIQUE KEY (order_number);|true",
            "ALTER TABLE `orders` ADD UNIQUE INDEX (order_number);|true",
            "ALTER TABLE `orders` ADD UNIQUE KEY ux_orders (order_number);|false",
    })
    @DisplayName("GIVEN MariaDB SQL WHEN linting unnamed constraints THEN detect key and index forms")
    void unnamedConstraint(String sql, boolean expected) {
        assertThat(unnamedConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE `orders` (id int);|true",
            "CREATE TABLE `app`.`orders` (id int);|false",
            "ALTER TABLE `app`.`orders` ADD COLUMN status text;|false",
    })
    @DisplayName("GIVEN MariaDB quoted DDL WHEN linting schema qualification THEN support backticks")
    void missingSchemaQualification(String sql, boolean expected) {
        assertThat(missingSchemaQualification.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN MariaDB comments and strings WHEN linting THEN ignore commented content")
    void commentAwareLinting() {
        assertThat(dropTableOrColumn.lint("# DROP TABLE legacy\nSELECT 1;")).isEmpty();
        assertThat(disableChecks.lint("# SET FOREIGN_KEY_CHECKS = 0\nSELECT 1;")).isEmpty();
        assertThat(dropTableOrColumn.lint(
                "SELECT 'DROP TABLE legacy', `DROP TABLE quoted`;")).isEmpty();
    }

}
