package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CrossDbmsScriptLintersTest {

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
    private final DynamicSqlLinter dynamicSql = new DynamicSqlLinter();
    private final DmlTautologicalWhereLinter tautologicalWhere = new DmlTautologicalWhereLinter();
    private final IdentifierTooLongLinter identifierTooLong = new IdentifierTooLongLinter();
    private final MissingSchemaQualificationLinter missingSchemaQualification =
            new MissingSchemaQualificationLinter();
    private final CreateTableAsLinter createTableAs = new CreateTableAsLinter();
    private final BanDuplicateColumnAssignmentsLinter duplicateColumnAssignments =
            new BanDuplicateColumnAssignmentsLinter();
    private final BanSetSchemaLinter banSetSchema = new BanSetSchemaLinter();
    private final ExplicitLockLinter explicitLock = new ExplicitLockLinter();
    private final DisableChecksLinter disableChecks = new DisableChecksLinter();
    private final BlockingMaintenanceLinter blockingMaintenance = new BlockingMaintenanceLinter();
    private final TooManyIndexColumnsLinter tooManyIndexColumns = new TooManyIndexColumnsLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `customers` ADD COLUMN `status` varchar(20) NOT NULL;|true",
            "ALTER TABLE [dbo].[customers] ADD status varchar(20) NOT NULL;|true",
            "ALTER TABLE customers ADD (status varchar(20) NOT NULL);|true",
            "ALTER TABLE customers ADD (status varchar(20), note varchar(20) NOT NULL);|true",
            "ALTER TABLE customers ADD COLUMN id bigint NOT NULL AUTO_INCREMENT;|false",
            "ALTER TABLE customers ADD COLUMN id bigint IDENTITY(1, 1) NOT NULL;|false",
            "ALTER TABLE customers ADD COLUMN id bigint NOT NULL GENERATED ALWAYS AS IDENTITY;|false",
            "ALTER TABLE #orders ADD COLUMN status varchar(20) NOT NULL;|true",
            "ALTER TABLE ##orders ADD COLUMN status varchar(20) NOT NULL;|true",
            "ALTER TABLE customers ADD COLUMN status varchar(20) NOT NULL; # trailing comment|true",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting NOT NULL additions THEN support quoted identifiers and options")
    void addColumnNotNullWithoutDefault(String sql, boolean expected) {
        List<ScriptLint> findings = addColumnNotNull.lint(List.of(sql));

        assertThat(findings).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN hash comment line WHEN linting NOT NULL additions THEN ignore commented statement")
    void addColumnNotNullWithoutDefault_hashComment() {
        assertThat(addColumnNotNull.lint(List.of(
                "# ALTER TABLE customers ADD COLUMN status varchar(20) NOT NULL\nSELECT 1;")))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "CREATE MEMORY TABLE new_table (id int);",
            "CREATE CACHED TABLE new_table (id int);",
            "CREATE TEMPORARY TABLE new_table (id int);",
            "CREATE UNLOGGED TABLE new_table (id int);",
            "CREATE TABLE `new_table` (id int);",
            "CREATE TABLE [dbo].[new_table] (id int);",
            "CREATE TABLE IF NOT EXISTS \"public\".\"new_table\" (id int);",
    })
    @DisplayName("GIVEN dialect CREATE TABLE WHEN adding NOT NULL column THEN exempt new table")
    void addColumnNotNullWithoutDefault_newTables(String create) {
        assertThat(addColumnNotNull.lint(List.of(
                create,
                "ALTER TABLE new_table ADD COLUMN extra int NOT NULL;")))
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` MODIFY COLUMN `total` DECIMAL(12, 2) NOT NULL;|1",
            "ALTER TABLE orders MODIFY total BIGINT NOT NULL DEFAULT 0;|1",
            "ALTER TABLE orders CHANGE COLUMN total order_total NUMERIC(12, 2);|1",
            "ALTER TABLE orders CHANGE total order_total BIGINT NOT NULL;|1",
            "ALTER TABLE [dbo].[orders] ALTER COLUMN total DECIMAL(12, 2) NOT NULL;|1",
            "ALTER TABLE orders ALTER COLUMN total DECIMAL(12, 2) NULL;|1",
            "ALTER TABLE orders MODIFY (total NUMERIC(12, 2) NOT NULL);|1",
            "ALTER TABLE orders MODIFY (total DEFAULT NULL);|0",
            "ALTER TABLE orders MODIFY (total NOT NULL);|0",
            "ALTER TABLE orders ALTER COLUMN total SET NOT NULL;|0",
            "ALTER TABLE orders ALTER COLUMN total DROP DEFAULT;|0",
            "ALTER TABLE orders MODIFY COLUMN total BIGINT NULL;|1",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting column type changes THEN detect rewrites on all syntaxes")
    void alterColumnType(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @Test
    @DisplayName("GIVEN allowlist WHEN linting dialect type changes THEN match normalized target types")
    void alterColumnType_allowlistedDialects() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES,
                "varchar, numeric"));

        assertThat(configured.lint(
                "ALTER TABLE `orders` MODIFY COLUMN `total` NUMERIC(12, 2) NOT NULL;")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders CHANGE COLUMN total order_total VARCHAR(200);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE [dbo].[orders] ALTER COLUMN total VARCHAR(200) NULL;")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders MODIFY (total NUMERIC(12, 2) NOT NULL);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders MODIFY (total DATE NOT NULL);")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `customers` MODIFY COLUMN `email` varchar(255) NULL;|true",
            "ALTER TABLE customers MODIFY email varchar(255) NULL;|true",
            "ALTER TABLE customers CHANGE COLUMN email email_address varchar(255) NULL;|true",
            "ALTER TABLE customers MODIFY email varchar(255) NOT NULL;|false",
            "ALTER TABLE customers MODIFY email varchar(255) DEFAULT NULL;|false",
            "ALTER TABLE [dbo].[customers] ALTER COLUMN email NVARCHAR(255) NULL;|true",
            "ALTER TABLE customers ALTER COLUMN email NVARCHAR(255) NOT NULL;|false",
            "ALTER TABLE customers MODIFY (email VARCHAR2(255) NULL);|true",
            "ALTER TABLE customers MODIFY (email VARCHAR2(255) NOT NULL);|false",
            "ALTER TABLE customers ALTER COLUMN email VARCHAR(255) NULL;|true",
            "ALTER TABLE customers ALTER COLUMN email VARCHAR(255) NOT NULL;|false",
            "ALTER TABLE customers MODIFY (email VARCHAR2(255), phone VARCHAR2(255) NULL);|true",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting relaxed nullability THEN detect all MODIFY/CHANGE/ALTER forms")
    void dropNotNull(String sql, boolean expected) {
        assertThat(dropNotNull.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN SQL Server bracketed identifiers WHEN dropping NOT NULL THEN format column")
    void dropNotNull_bracketedIdentifierMessage() {
        List<ScriptLint> findings = dropNotNull.lint(
                "ALTER TABLE [dbo].[My Table] ALTER COLUMN [Email] NVARCHAR(255) NULL;");

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("dbo.My Table.Email");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `customers` MODIFY COLUMN `status` varchar(20) DEFAULT NULL;|true",
            "ALTER TABLE customers MODIFY status varchar(20) DEFAULT NULL;|true",
            "ALTER TABLE customers MODIFY status varchar(20) DEFAULT 'new';|false",
            "ALTER TABLE customers ALTER COLUMN status SET DEFAULT NULL;|true",
            "ALTER TABLE customers ALTER COLUMN status SET DEFAULT (NULL);|true",
            "ALTER TABLE customers ALTER COLUMN status SET DEFAULT 'new';|false",
            "ALTER TABLE customers ALTER COLUMN status DROP DEFAULT;|true",
            "ALTER TABLE customers MODIFY (status DEFAULT NULL);|true",
            "ALTER TABLE customers MODIFY (status DEFAULT 'new');|false",
            "ALTER DOMAIN order_state SET DEFAULT NULL;|true",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting default removal THEN detect DROP DEFAULT and DEFAULT NULL")
    void dropDefault(String sql, boolean expected) {
        assertThat(dropDefault.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` DROP FOREIGN KEY `fk_orders_customer`;|true",
            "ALTER TABLE `orders` DROP PRIMARY KEY;|true",
            "ALTER TABLE orders DROP UNIQUE (order_number);|true",
            "ALTER TABLE orders DROP CHECK ck_total;|true",
            "ALTER TABLE [dbo].[orders] DROP CONSTRAINT [fk_orders_customer];|true",
            "ALTER TABLE orders DROP INDEX idx_orders_status;|false",
            "ALTER TABLE orders DROP KEY idx_orders_status;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting constraint removal THEN cover DROP CONSTRAINT variants")
    void dropConstraint(String sql, boolean expected) {
        assertThat(dropConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP GLOBAL TEMPORARY TABLE legacy;|true",
            "DROP TABLE [dbo].[legacy];|true",
            "ALTER TABLE `orders` DROP COLUMN `legacy_name`;|true",
            "ALTER TABLE `orders` DROP `legacy_name`;|true",
            "ALTER TABLE orders DROP (legacy_name);|true",
            "ALTER TABLE orders DROP KEY idx_orders_status;|false",
            "ALTER TABLE orders DROP SYSTEM VERSIONING;|false",
            "ALTER TABLE orders DROP SUBPARTITION p_old;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting destructive drops THEN recognize tables and columns only")
    void dropTableOrColumn(String sql, boolean expected) {
        assertThat(dropTableOrColumn.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP VIEW [dbo].[v_orders];|true",
            "DROP SYNONYM legacy_orders;|true",
            "DROP ROLE app_role;|true",
            "DROP USER app_user;|true",
            "DROP ALIAS legacy_alias;|true",
            "DROP PACKAGE legacy_package;|true",
            "DROP DISTINCT TYPE legacy_type;|true",
            "DROP CAST (varchar AS legacy_type);|true",
            "DROP TRANSFORM FOR legacy_type LANGUAGE sql;|true",
            "ALTER TABLE `orders` DROP INDEX `idx_orders_status`;|true",
            "ALTER TABLE orders ADD COLUMN x int, DROP KEY idx_orders_status;|true",
            "ALTER TABLE orders DROP COLUMN legacy_name;|false",
            "ALTER TABLE orders DROP CONSTRAINT ck_total;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting other dropped objects THEN cover cross-DBMS object types")
    void dropOtherObject(String sql, boolean expected) {
        assertThat(dropOtherObject.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` ADD UNIQUE KEY (order_number);|true",
            "ALTER TABLE `orders` ADD UNIQUE KEY (order_number) USING BTREE;|true",
            "ALTER TABLE `orders` ADD UNIQUE KEY ux_orders (order_number);|false",
            "ALTER TABLE `orders` ADD UNIQUE INDEX (order_number);|true",
            "ALTER TABLE orders ADD (CHECK (total >= 0));|true",
            "ALTER TABLE orders ADD (CONSTRAINT ck_total CHECK (total >= 0));|false",
            "ALTER TABLE orders WITH CHECK ADD CHECK (total >= 0);|true",
            "ALTER TABLE orders WITH NOCHECK ADD CONSTRAINT ck_total CHECK (total >= 0);|false",
            "ALTER TABLE orders WITH CHECK ADD CONSTRAINT ck_total CHECK (total >= 0);|false",
            "ALTER TABLE orders ADD UNIQUE NULLS NOT DISTINCT (order_number);|true",
            "ALTER TABLE orders ADD UNIQUE USING INDEX ux_orders;|true",
            "ALTER TABLE orders ADD UNIQUE ux_orders (order_number);|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting unnamed constraints THEN detect unnamed MySQL/Oracle/SQL Server forms")
    void unnamedConstraint(String sql, boolean expected) {
        assertThat(unnamedConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "RENAME TABLE customers TO clients;|true",
            "RENAME TABLE a TO b, c TO d;|true",
            "EXEC sp_rename 'dbo.customers', 'clients';|true",
            "EXECUTE sys.sp_rename 'dbo.customers', 'clients';|true",
            "ALTER TABLE `customers` RENAME TO `clients`;|true",
            "ALTER TABLE [dbo].[customers] RENAME COLUMN email TO email_address;|true",
            "EXEC some_procedure;|false",
            "SELECT 'EXEC sp_rename';|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting renames THEN detect table and column renames")
    void alterTableRename(String sql, boolean expected) {
        assertThat(alterTableRename.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "GRANT SELECT ON ALL TABLES IN SCHEMA app TO app_user;|false",
            "GRANT SELECT ON ALL TABLES IN SCHEMA app TO PUBLIC;|true",
            "GRANT ALL ON ALL TABLES IN SCHEMA app TO app_user;|true",
            "GRANT ALL ON *.* TO app_user;|true",
            "GRANT USAGE ON SCHEMA app TO app_user;|false",
    })
    @DisplayName("GIVEN dialect grants WHEN linting THEN distinguish ALL TABLES from GRANT ALL")
    void grantAllOrPublic(String sql, boolean expected) {
        assertThat(grantAllOrPublic.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "BEGIN TRAN;|true",
            "BEGIN TRANSACTION;|true",
            "SET SESSION TRANSACTION ISOLATION LEVEL READ COMMITTED;|true",
            "SET GLOBAL TRANSACTION ISOLATION LEVEL READ COMMITTED;|true",
            "START TRANSACTION READ ONLY;|true",
            "COMMIT WORK;|true",
            "ROLLBACK WORK;|true",
            "BEGIN ATOMIC ... END;|false",
            "BEGIN TRY SELECT 1; END TRY BEGIN CATCH SELECT 2; END CATCH;|false",
            "BEGIN TRY SELECT 1; END TRY|false",
            "BEGIN SELECT 1; END;|false",
            "CREATE PROCEDURE p() BEGIN SELECT 1; END;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting transaction control THEN handle blocks and transaction variants")
    void transactionControl(String sql, boolean expected) {
        assertThat(transactionControl.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EXEC sp_executesql N'ALTER TABLE orders ADD COLUMN note varchar(100)';|true",
            "EXECUTE('SELECT 1');|true",
            "DO $$ BEGIN NULL; END $$;|true",
            "EXECUTE IMMEDIATE 'DROP TABLE orders';|true",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql AS $$ SELECT 1 $$;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting dynamic SQL THEN detect EXEC and EXECUTE forms")
    void dynamicSql(String sql, boolean expected) {
        assertThat(dynamicSql.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "UPDATE `orders` SET `status` = 'archived' WHERE 1 = 1;|true",
            "DELETE FROM [dbo].[orders] WHERE TRUE;|true",
            "DELETE FROM \"app\".\"orders\" WHERE 1 = 1;|true",
            "UPDATE orders SET status = 'archived' WHERE id = 1;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting tautological WHERE THEN detect unbounded DML")
    void dmlTautologicalWhere(String sql, boolean expected) {
        assertThat(tautologicalWhere.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE `orders` (id int);|true",
            "CREATE TABLE `app`.`orders` (id int);|false",
            "CREATE TABLE [orders] (id int);|true",
            "CREATE TABLE [app].[orders] (id int);|false",
            "CREATE TABLE \"APP\".\"ORDERS\" (id int);|false",
            "ALTER TABLE `app`.`orders` ADD COLUMN status text;|false",
            "CREATE INDEX `idx_orders` ON `app`.`orders` (`id`);|false",
            "CREATE OR REPLACE VIEW \"APP\".\"V_ORDERS\" AS SELECT * FROM \"APP\".\"ORDERS\";|false",
    })
    @DisplayName("GIVEN dialect DDL WHEN linting schema qualification THEN support quoted identifiers")
    void missingSchemaQualification(String sql, boolean expected) {
        assertThat(missingSchemaQualification.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE MEMORY TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE CACHED TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE GLOBAL TEMPORARY TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE TABLE `app`.`order_copy` AS SELECT * FROM `app`.`orders`;|true",
            "CREATE TABLE orders (id int);|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting CREATE TABLE AS THEN detect implicit definitions")
    void createTableAs(String sql, boolean expected) {
        assertThat(createTableAs.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN dialect quoted identifiers WHEN linting identifier length THEN count unquoted bytes")
    void identifierTooLong_quotedDialects() {
        String tooLong = "a".repeat(64);
        assertThat(identifierTooLong.lint("CREATE TABLE `" + tooLong + "` (id int);")).hasSize(1);
        assertThat(identifierTooLong.lint("CREATE TABLE [" + tooLong + "] (id int);")).hasSize(1);
        assertThat(identifierTooLong.lint("CREATE TABLE \"" + tooLong + "\" (id int);")).hasSize(1);
        assertThat(identifierTooLong.lint("CREATE TABLE `" + "a".repeat(63) + "` (id int);")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE `customers` (`id` bigint, `email` text, `email` text);|true",
            "CREATE TABLE [dbo].[customers] ([id] bigint, [id] bigint);|true",
            "CREATE MEMORY TABLE scratch (id int, id int);|true",
            "CREATE GLOBAL TEMPORARY TABLE scratch (id int, id int);|true",
            "CREATE VIEW v_customers (id, email, email) AS SELECT id, email, email FROM customers;|true",
            "UPDATE `customers` SET `status` = 'active', `status` = 'blocked';|true",
            "UPDATE [dbo].[customers] SET [status] = 'active', [status] = 'blocked';|true",
            "CREATE TABLE customers (id bigint, email text);|false",
            "UPDATE customers SET status = 'active', note = 'x' WHERE id = 1;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting duplicate columns/assignments THEN support quoted names")
    void duplicateColumnAssignments(String sql, boolean expected) {
        assertThat(duplicateColumnAssignments.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE `orders` SET SCHEMA archive;|true",
            "ALTER TABLE \"app\".\"orders\" SET SCHEMA archive;|true",
            "ALTER TABLE [dbo].[orders] SET SCHEMA archive;|true",
            "ALTER SCHEMA archive TRANSFER dbo.orders;|true",
            "ALTER TABLE `orders` SET (fillfactor = 80);|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting schema moves THEN support quoted identifiers and SQL Server")
    void banSetSchema(String sql, boolean expected) {
        assertThat(banSetSchema.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "LOCK TABLE `orders` IN EXCLUSIVE MODE;|true",
            "LOCK TABLE [dbo].[orders] IN EXCLUSIVE MODE;|true",
            "LOCK TABLES `orders` WRITE;|true",
            "LOCK INSTANCE FOR BACKUP;|true",
            "FLUSH TABLES `orders` WITH READ LOCK;|true",
            "FLUSH TABLES `orders` FOR EXPORT;|true",
            "UNLOCK TABLES;|false",
            "SELECT * FROM orders FOR UPDATE;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting explicit locks THEN support quoted identifiers and MySQL/Oracle forms")
    void explicitLock(String sql, boolean expected) {
        assertThat(explicitLock.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET FOREIGN_KEY_CHECKS = 0;|true",
            "SET SESSION UNIQUE_CHECKS = OFF;|true",
            "SET @@session.foreign_key_checks = false;|true",
            "SET REFERENTIAL_INTEGRITY FALSE;|true",
            "SET DATABASE REFERENTIAL INTEGRITY FALSE;|true",
            "SET session_replication_role = 'replica';|true",
            "ALTER TABLE [dbo].[orders] NOCHECK CONSTRAINT [fk_orders];|true",
            "ALTER TABLE orders WITH NOCHECK ADD CONSTRAINT fk_orders FOREIGN KEY (customer_id) REFERENCES customers (id);|true",
            "ALTER TABLE orders DISABLE CONSTRAINT fk_orders;|true",
            "SET FOREIGN_KEY_CHECKS = ON;|false",
            "SET REFERENTIAL_INTEGRITY TRUE;|false",
            "ALTER TABLE orders ENABLE CONSTRAINT fk_orders;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting disabled checks THEN cover MySQL/H2/HSQLDB/PostgreSQL/SQL Server/Oracle")
    void disableChecks(String sql, boolean expected) {
        assertThat(disableChecks.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "OPTIMIZE TABLE `orders`;|true",
            "REPAIR TABLE `orders`;|true",
            "ALTER TABLE `orders` ENGINE = InnoDB, ALGORITHM = COPY;|true",
            "ALTER TABLE `orders` ENGINE = InnoDB, LOCK = SHARED;|true",
            "ALTER TABLE orders FORCE;|true",
            "ALTER TABLE orders SHRINK SPACE;|true",
            "ALTER TABLE orders MOVE TABLESPACE fast_storage;|true",
            "ALTER INDEX [ix_orders] ON [dbo].[orders] REBUILD;|true",
            "ALTER INDEX idx_orders REBUILD;|true",
            "ALTER INDEX idx_orders REBUILD ONLINE;|false",
            "ALTER INDEX [ix_orders] ON [dbo].[orders] REBUILD WITH (ONLINE = ON);|false",
            "DBCC DBREINDEX ('orders');|true",
            "ALTER TABLE `orders` ENGINE = InnoDB, ALGORITHM = INPLACE, LOCK = NONE;|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting blocking maintenance THEN cover MySQL/Oracle/SQL Server forms")
    void blockingMaintenance(String sql, boolean expected) {
        assertThat(blockingMaintenance.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE CLUSTERED INDEX ix_orders ON orders (customer_id, status, created_at, currency);|true",
            "CREATE NONCLUSTERED INDEX ix_orders ON orders (customer_id, status, created_at, currency);|true",
            "CREATE UNIQUE CLUSTERED INDEX ux_orders ON orders (customer_id, status, created_at, currency);|false",
            "CREATE BITMAP INDEX bmx_orders ON orders (customer_id, status, created_at, currency);|true",
            "CREATE INDEX `ix_orders` ON `orders` (`customer_id`, `status`, `created_at`, `currency`);|true",
            "ALTER TABLE `orders` ADD INDEX `ix_orders` (`customer_id`, `status`, `created_at`, `currency`);|true",
            "CREATE SPATIAL INDEX spx_orders ON orders (a, b, c, d);|false",
            "CREATE FULLTEXT INDEX ftx_orders ON orders (a, b, c, d);|false",
    })
    @DisplayName("GIVEN dialect SQL WHEN linting wide indexes THEN cover SQL Server/Oracle/MySQL forms")
    void tooManyIndexColumns(String sql, boolean expected) {
        assertThat(tooManyIndexColumns.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN MySQL hash comments WHEN linting THEN ignore commented statements")
    void hashComments() {
        assertThat(dropTableOrColumn.lint("# DROP TABLE legacy\nSELECT 1;")).isEmpty();
        assertThat(dropTableOrColumn.lint("#DROP TABLE legacy\nSELECT 1;")).isEmpty();
        assertThat(dropTableOrColumn.lint("  # drop table legacy\nSELECT 1;")).isEmpty();
        assertThat(dropTableOrColumn.lint("SELECT 1; # DROP TABLE legacy")).isEmpty();
        assertThat(dropTableOrColumn.lint("# trailing comment\nDROP TABLE legacy;")).hasSize(1);
    }

}
