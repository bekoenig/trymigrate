package io.github.bekoenig.trymigrate.database.mysql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.AddColumnNotNullWithoutDefaultLinter;
import io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter;
import io.github.bekoenig.trymigrate.core.lint.script.AlterTableRenameLinter;
import io.github.bekoenig.trymigrate.core.lint.script.BanDuplicateColumnAssignmentsLinter;
import io.github.bekoenig.trymigrate.core.lint.script.BanSetSchemaLinter;
import io.github.bekoenig.trymigrate.core.lint.script.CreateTableAsLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DmlTautologicalWhereLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropConstraintLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropDefaultLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropNotNullLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropOtherObjectLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter;
import io.github.bekoenig.trymigrate.core.lint.script.GrantAllOrPublicLinter;
import io.github.bekoenig.trymigrate.core.lint.script.MissingSchemaQualificationLinter;
import io.github.bekoenig.trymigrate.core.lint.script.RenameOtherObjectLinter;
import io.github.bekoenig.trymigrate.core.lint.script.TransactionControlLinter;
import io.github.bekoenig.trymigrate.core.lint.script.UnnamedConstraintLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DialectScriptLintersTest {

    private final AddColumnNotNullWithoutDefaultLinter addColumnNotNull =
            new AddColumnNotNullWithoutDefaultLinter();
    private final AlterColumnTypeLinter alterColumnType = new AlterColumnTypeLinter();
    private final DropNotNullLinter dropNotNull = new DropNotNullLinter();
    private final DropDefaultLinter dropDefault = new DropDefaultLinter();
    private final DropConstraintLinter dropConstraint = new DropConstraintLinter();
    private final DropTableOrColumnLinter dropTableOrColumn = new DropTableOrColumnLinter();
    private final DropOtherObjectLinter dropOtherObject = new DropOtherObjectLinter();
    private final UnnamedConstraintLinter unnamedConstraint = new UnnamedConstraintLinter();
    private final AlterTableRenameLinter alterTableRename = new AlterTableRenameLinter();
    private final GrantAllOrPublicLinter grantAllOrPublic = new GrantAllOrPublicLinter();
    private final TransactionControlLinter transactionControl = new TransactionControlLinter();
    private final DmlTautologicalWhereLinter tautologicalWhere = new DmlTautologicalWhereLinter();
    private final MissingSchemaQualificationLinter missingSchemaQualification =
            new MissingSchemaQualificationLinter();
    private final CreateTableAsLinter createTableAs = new CreateTableAsLinter();
    private final BanDuplicateColumnAssignmentsLinter duplicateColumnAssignments =
            new BanDuplicateColumnAssignmentsLinter();
    private final BanSetSchemaLinter banSetSchema = new BanSetSchemaLinter();
    private final RenameOtherObjectLinter renameOtherObject = new RenameOtherObjectLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `customers` ADD COLUMN `status` varchar(20) NOT NULL;|true",
            "ALTER TABLE customers ADD COLUMN id bigint NOT NULL AUTO_INCREMENT;|false",
            "ALTER TABLE customers ADD COLUMN status varchar(20) NOT NULL; # trailing comment|true",
    })
    @DisplayName("GIVEN MySQL syntax WHEN linting NOT NULL additions THEN support backticks and options")
    void addColumnNotNullWithoutDefault(String sql, boolean expected) {
        assertThat(addColumnNotNull.lint(List.of(sql))).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN hash comments and new tables WHEN linting NOT NULL additions THEN ignore or exempt")
    void addColumnNotNullWithoutDefault_commentsAndNewTables() {
        assertThat(addColumnNotNull.lint(List.of(
                "# ALTER TABLE customers ADD COLUMN status varchar(20) NOT NULL\nSELECT 1;")))
                .isEmpty();
        assertThat(addColumnNotNull.lint(List.of(
                "CREATE TABLE `new_table` (id int);",
                "ALTER TABLE new_table ADD COLUMN extra int NOT NULL;")))
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` MODIFY COLUMN `total` DECIMAL(12, 2) NOT NULL;|1",
            "ALTER TABLE orders MODIFY total BIGINT NOT NULL DEFAULT 0;|1",
            "ALTER TABLE orders CHANGE COLUMN total order_total NUMERIC(12, 2);|1",
            "ALTER TABLE orders CHANGE total order_total BIGINT NOT NULL;|1",
            "ALTER TABLE orders MODIFY COLUMN total BIGINT NULL;|1",
            "ALTER TABLE orders MODIFY COLUMN total BIGINT NULL DEFAULT NULL;|1",
            "ALTER TABLE orders MODIFY COLUMN total BIGINT NOT NULL;|1",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting column type changes THEN detect MODIFY and CHANGE")
    void alterColumnType(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @Test
    @DisplayName("GIVEN allowlist WHEN linting MySQL type changes THEN match normalized target types")
    void alterColumnType_allowlistedDialects() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES, "varchar, numeric"));

        assertThat(configured.lint(
                "ALTER TABLE `orders` MODIFY COLUMN `total` NUMERIC(12, 2) NOT NULL;")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders CHANGE COLUMN total order_total VARCHAR(200);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders MODIFY COLUMN total DATE NOT NULL;")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `customers` MODIFY COLUMN `email` varchar(255) NULL;|true",
            "ALTER TABLE customers MODIFY email varchar(255) NULL;|true",
            "ALTER TABLE customers CHANGE COLUMN email email_address varchar(255) NULL;|true",
            "ALTER TABLE customers MODIFY email varchar(255) NOT NULL;|false",
            "ALTER TABLE customers MODIFY email varchar(255) DEFAULT NULL;|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting relaxed nullability THEN detect MODIFY and CHANGE")
    void dropNotNull(String sql, boolean expected) {
        assertThat(dropNotNull.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `customers` MODIFY COLUMN `status` varchar(20) DEFAULT NULL;|true",
            "ALTER TABLE customers MODIFY status varchar(20) DEFAULT NULL;|true",
            "ALTER TABLE customers MODIFY status varchar(20) DEFAULT 'new';|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting default removal THEN detect MODIFY DEFAULT NULL")
    void dropDefault(String sql, boolean expected) {
        assertThat(dropDefault.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` DROP FOREIGN KEY `fk_orders_customer`;|true",
            "ALTER TABLE `orders` DROP PRIMARY KEY;|true",
            "ALTER TABLE orders DROP CHECK ck_total;|true",
            "ALTER TABLE orders DROP UNIQUE (order_number);|true",
            "ALTER TABLE orders DROP INDEX idx_orders_status;|false",
            "ALTER TABLE orders DROP KEY idx_orders_status;|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting constraint removal THEN cover MySQL constraint variants")
    void dropConstraint(String sql, boolean expected) {
        assertThat(dropConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` DROP COLUMN `legacy_name`;|true",
            "ALTER TABLE `orders` DROP `legacy_name`;|true",
            "ALTER TABLE orders DROP KEY idx_orders_status;|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting destructive drops THEN support backticks")
    void dropTableOrColumn(String sql, boolean expected) {
        assertThat(dropTableOrColumn.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` DROP INDEX `idx_orders_status`;|true",
            "ALTER TABLE orders ADD COLUMN x int, DROP KEY idx_orders_status;|true",
            "ALTER TABLE orders DROP COLUMN legacy_name;|false",
            "ALTER TABLE orders DROP CONSTRAINT ck_total;|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting other dropped objects THEN detect DROP INDEX and DROP KEY")
    void dropOtherObject(String sql, boolean expected) {
        assertThat(dropOtherObject.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` ADD UNIQUE KEY (order_number);|true",
            "ALTER TABLE `orders` ADD UNIQUE KEY (order_number) USING BTREE;|true",
            "ALTER TABLE `orders` ADD UNIQUE KEY ux_orders (order_number);|false",
            "ALTER TABLE `orders` ADD UNIQUE INDEX (order_number);|true",
            "ALTER TABLE orders ADD UNIQUE ux_orders (order_number);|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting unnamed constraints THEN detect key and index forms")
    void unnamedConstraint(String sql, boolean expected) {
        assertThat(unnamedConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "RENAME TABLE customers TO clients;|true",
            "RENAME TABLE a TO b, c TO d;|true",
            "ALTER TABLE `customers` RENAME TO `clients`;|true",
            "EXEC some_procedure;|false",
            "SELECT 'EXEC sp_rename';|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting renames THEN detect RENAME TABLE and quoted renames")
    void alterTableRename(String sql, boolean expected) {
        assertThat(alterTableRename.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN MySQL RENAME forms WHEN linting other object renames THEN report breaking changes")
    void renameOtherObject() {
        assertThat(renameOtherObject.lint("RENAME USER app_user TO legacy_app_user;")).hasSize(1);
        assertThat(renameOtherObject.lint("RENAME INDEX idx_orders TO ux_orders;")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "GRANT ALL ON *.* TO app_user;|true",
            "GRANT SELECT ON orders TO app_user;|false",
    })
    @DisplayName("GIVEN MySQL grants WHEN linting THEN detect GRANT ALL on global privileges")
    void grantAllOrPublic(String sql, boolean expected) {
        assertThat(grantAllOrPublic.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET SESSION TRANSACTION ISOLATION LEVEL READ COMMITTED;|true",
            "SET GLOBAL TRANSACTION ISOLATION LEVEL READ COMMITTED;|true",
            "CREATE PROCEDURE p() BEGIN SELECT 1; END;|false",
            "SELECT 'SET SESSION TRANSACTION ISOLATION LEVEL READ COMMITTED';|false",
    })
    @DisplayName("GIVEN MySQL SQL WHEN linting transaction control THEN distinguish statements from blocks")
    void transactionControl(String sql, boolean expected) {
        assertThat(transactionControl.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "UPDATE `orders` SET `status` = 'archived' WHERE 1 = 1;|true",
            "DELETE FROM `orders` WHERE TRUE;|true",
            "UPDATE `orders` SET `status` = 'archived' WHERE `id` = 1;|false",
    })
    @DisplayName("GIVEN MySQL quoted SQL WHEN linting tautological WHERE THEN detect unbounded DML")
    void dmlTautologicalWhere(String sql, boolean expected) {
        assertThat(tautologicalWhere.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE `orders` (id int);|true",
            "CREATE TABLE `app`.`orders` (id int);|false",
            "ALTER TABLE `app`.`orders` ADD COLUMN status text;|false",
            "CREATE INDEX `idx_orders` ON `app`.`orders` (`id`);|false",
    })
    @DisplayName("GIVEN MySQL quoted DDL WHEN linting schema qualification THEN support backtick identifiers")
    void missingSchemaQualification(String sql, boolean expected) {
        assertThat(missingSchemaQualification.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE `app`.`order_copy` AS SELECT * FROM `app`.`orders`;|true",
            "CREATE TABLE orders (id int);|false",
    })
    @DisplayName("GIVEN MySQL quoted SQL WHEN linting CREATE TABLE AS THEN detect implicit definitions")
    void createTableAs(String sql, boolean expected) {
        assertThat(createTableAs.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE `customers` (`id` bigint, `email` text, `email` text);|true",
            "UPDATE `customers` SET `status` = 'active', `status` = 'blocked';|true",
            "UPDATE `customers` SET `status` = 'active', `note` = 'x' WHERE `id` = 1;|false",
    })
    @DisplayName("GIVEN MySQL quoted SQL WHEN linting duplicate columns/assignments THEN support backticks")
    void duplicateColumnAssignments(String sql, boolean expected) {
        assertThat(duplicateColumnAssignments.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` SET SCHEMA archive;|true",
            "ALTER TABLE `orders` SET (fillfactor = 80);|false",
    })
    @DisplayName("GIVEN MySQL quoted SQL WHEN linting schema moves THEN detect SET SCHEMA")
    void banSetSchema(String sql, boolean expected) {
        assertThat(banSetSchema.lint(sql)).hasSize(expected ? 1 : 0);
    }

}
