package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import schemacrawler.tools.lint.LintSeverity;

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
            "ALTER TABLE customers ADD COLUMN status varchar(20) NOT NULL;|true",
            "ALTER TABLE customers ADD status varchar(20) NOT NULL;|true",
            "ALTER TABLE \"app\".\"customers\" ADD COLUMN \"status\" varchar(20) NOT NULL;|true",
            "ALTER TABLE customers ADD COLUMN id bigint NOT NULL GENERATED ALWAYS AS IDENTITY;|false",
            "ALTER TABLE customers ADD COLUMN status varchar(20) NOT NULL DEFAULT 'new';|false",
            "ALTER TABLE customers ADD COLUMN note varchar(20);|false",
            "SELECT 'ALTER TABLE customers ADD COLUMN status varchar(20) NOT NULL';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting NOT NULL additions THEN report columns without defaults")
    void addColumnNotNullWithoutDefault(String sql, boolean expected) {
        List<ScriptLint> findings = addColumnNotNull.lint(List.of(sql));

        assertThat(findings).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN linting NOT NULL additions THEN report each column")
    void addColumnNotNullWithoutDefault_multipleActions() {
        List<ScriptLint> findings = addColumnNotNull.lint(List.of(
                "ALTER TABLE customers ADD COLUMN a int NOT NULL, "
                        + "ADD COLUMN b int NOT NULL DEFAULT 0, "
                        + "ADD COLUMN c int NOT NULL;"));

        assertThat(findings).hasSize(2);
        assertThat(findings.get(0).message()).contains("a");
        assertThat(findings.get(1).message()).contains("c");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "CREATE TABLE new_table (id int);",
            "CREATE TEMPORARY TABLE new_table (id int);",
            "CREATE TABLE IF NOT EXISTS \"public\".\"new_table\" (id int);",
    })
    @DisplayName("GIVEN ANSI CREATE TABLE WHEN adding NOT NULL column THEN exempt new table")
    void addColumnNotNullWithoutDefault_newTables(String create) {
        assertThat(addColumnNotNull.lint(List.of(
                create,
                "ALTER TABLE new_table ADD COLUMN extra int NOT NULL;")))
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ALTER COLUMN total SET DATA TYPE DECIMAL(12, 2) NOT NULL;|1",
            "ALTER TABLE orders ALTER COLUMN total SET DATA TYPE NUMERIC(12, 2);|1",
            "ALTER TABLE \"app\".\"orders\" ALTER COLUMN \"total\" SET DATA TYPE NUMERIC(12, 2);|1",
            "ALTER TABLE orders ALTER total SET DATA TYPE bigint;|1",
            "ALTER TABLE orders ALTER COLUMN total SET NOT NULL;|0",
            "ALTER TABLE orders ALTER COLUMN total DROP DEFAULT;|0",
            "ALTER TABLE orders ALTER COLUMN total SET DEFAULT 0;|0",
            "ALTER TABLE orders ADD COLUMN comment text;|0",
            "SELECT 'ALTER TABLE orders ALTER COLUMN total SET DATA TYPE bigint';|0",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting column type changes THEN detect table rewrites")
    void alterColumnType(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @Test
    @DisplayName("GIVEN allowlist WHEN linting ANSI type changes THEN match normalized target types")
    void alterColumnType_allowlistedTypes() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES,
                "varchar, numeric"));

        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN total SET DATA TYPE NUMERIC(12, 2);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN total SET DATA TYPE VARCHAR(200);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN total SET DATA TYPE DATE;")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ALTER COLUMN a SET DATA TYPE text, ALTER COLUMN b SET DATA TYPE varchar(20);|2",
            "ALTER TABLE orders ALTER COLUMN a SET DATA TYPE varchar(20), ALTER COLUMN b SET NOT NULL;|1",
    })
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN linting ANSI type changes THEN report each rewrite")
    void alterColumnType_multipleActions(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE customers ALTER COLUMN email DROP NOT NULL;|true",
            "ALTER TABLE customers ALTER email DROP NOT NULL;|true",
            "ALTER TABLE \"app\".\"customers\" ALTER COLUMN \"email\" DROP NOT NULL;|true",
            "ALTER DOMAIN positive_amount DROP NOT NULL;|true",
            "ALTER TABLE customers ALTER COLUMN email SET NOT NULL;|false",
            "ALTER TABLE customers DROP COLUMN email;|false",
            "ALTER TABLE customers ALTER COLUMN email DROP DEFAULT;|false",
            "SELECT 'ALTER TABLE customers ALTER COLUMN email DROP NOT NULL';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting relaxed nullability THEN detect DROP NOT NULL")
    void dropNotNull(String sql, boolean expected) {
        assertThat(dropNotNull.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN dropping NOT NULL THEN report each column")
    void dropNotNull_multipleActions() {
        List<ScriptLint> findings = dropNotNull.lint(
                "ALTER TABLE customers ALTER COLUMN email DROP NOT NULL, "
                        + "ALTER COLUMN phone DROP NOT NULL;");

        assertThat(findings).hasSize(2);
        assertThat(findings.get(0).message()).contains("customers.email");
        assertThat(findings.get(1).message()).contains("customers.phone");
    }

    @Test
    @DisplayName("GIVEN quoted schema-qualified table WHEN dropping NOT NULL THEN strip layout quotes")
    void dropNotNull_qualifiedTable() {
        List<ScriptLint> findings = dropNotNull.lint(
                "ALTER TABLE \"app\".\"customers\" ALTER COLUMN email DROP NOT NULL;");

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("app.customers.email");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE customers ALTER COLUMN status DROP DEFAULT;|true",
            "ALTER TABLE customers ALTER status DROP DEFAULT;|true",
            "ALTER TABLE \"app\".\"customers\" ALTER COLUMN \"status\" DROP DEFAULT;|true",
            "ALTER TABLE customers ALTER COLUMN status SET DEFAULT NULL;|true",
            "ALTER TABLE customers ALTER COLUMN status SET DEFAULT (NULL);|true",
            "ALTER TABLE customers ALTER COLUMN status SET DEFAULT 'new';|false",
            "ALTER TABLE customers DROP COLUMN status;|false",
            "ALTER DOMAIN order_state DROP DEFAULT;|true",
            "ALTER DOMAIN order_state SET DEFAULT NULL;|true",
            "ALTER DOMAIN order_state SET DEFAULT 'new';|false",
            "SELECT 'ALTER TABLE customers ALTER COLUMN status DROP DEFAULT';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting default removal THEN detect DROP DEFAULT and DEFAULT NULL")
    void dropDefault(String sql, boolean expected) {
        assertThat(dropDefault.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN dropping defaults THEN report each column")
    void dropDefault_multipleActions() {
        List<ScriptLint> findings = dropDefault.lint(
                "ALTER TABLE customers ALTER COLUMN status DROP DEFAULT, "
                        + "ALTER COLUMN priority DROP DEFAULT;");

        assertThat(findings).hasSize(2);
        assertThat(findings.get(0).message()).contains("customers.status");
        assertThat(findings.get(1).message()).contains("customers.priority");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders DROP CONSTRAINT fk_orders_customer;|true",
            "ALTER TABLE orders DROP CONSTRAINT IF EXISTS ck_total CASCADE;|true",
            "ALTER TABLE IF EXISTS orders DROP CONSTRAINT ck_total;|true",
            "ALTER TABLE app.orders DROP CONSTRAINT ck_total;|true",
            "ALTER TABLE \"app\".\"orders\" DROP CONSTRAINT \"ck total\";|true",
            "ALTER TABLE orders ADD CONSTRAINT ck CHECK (total >= 0);|false",
            "ALTER TABLE orders DROP COLUMN phone;|false",
            "SELECT 'ALTER TABLE orders DROP CONSTRAINT ck_total';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting constraint removal THEN cover DROP CONSTRAINT variants")
    void dropConstraint(String sql, boolean expected) {
        assertThat(dropConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN linting THEN report only DROP CONSTRAINT action")
    void dropConstraint_multipleActions() {
        List<ScriptLint> findings = dropConstraint.lint(
                "ALTER TABLE orders ADD COLUMN note text, DROP CONSTRAINT ck_total, "
                        + "ALTER COLUMN phone DROP NOT NULL;");

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("DROP CONSTRAINT");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP TABLE legacy;|true",
            "DROP TABLE IF EXISTS legacy;|true",
            "DROP TEMPORARY TABLE scratch;|true",
            "DROP GLOBAL TEMPORARY TABLE legacy;|true",
            "DROP LOCAL TEMPORARY TABLE scratch;|true",
            "ALTER TABLE orders DROP COLUMN legacy_name;|true",
            "ALTER TABLE orders DROP legacy_name;|true",
            "ALTER TABLE orders DROP COLUMN IF EXISTS legacy_name;|true",
            "ALTER TABLE orders DROP CONSTRAINT ck_total;|false",
            "DROP VIEW legacy_view;|false",
            "DROP INDEX idx_legacy;|false",
            "CREATE TABLE customer (phone varchar(20));|false",
            "SELECT 'DROP TABLE legacy';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting destructive drops THEN recognize tables and columns only")
    void dropTableOrColumn(String sql, boolean expected) {
        assertThat(dropTableOrColumn.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP VIEW legacy_view;|true",
            "DROP VIEW IF EXISTS legacy_view;|true",
            "DROP SCHEMA legacy;|true",
            "DROP INDEX idx_legacy;|true",
            "DROP SEQUENCE seq_legacy;|true",
            "DROP TYPE legacy_type;|true",
            "DROP DOMAIN positive_integer;|true",
            "DROP FUNCTION legacy_function();|true",
            "DROP PROCEDURE archive_orders();|true",
            "DROP TRIGGER trg_legacy;|true",
            "DROP ROLE app_role;|true",
            "DROP USER app_user;|true",
            "DROP TABLE legacy;|false",
            "SELECT 'DROP VIEW legacy_view';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting other dropped objects THEN cover standard object types")
    void dropOtherObject(String sql, boolean expected) {
        assertThat(dropOtherObject.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ADD CHECK (total >= 0);|true",
            "ALTER TABLE orders ADD CONSTRAINT ck_total CHECK (total >= 0);|false",
            "ALTER TABLE orders ADD FOREIGN KEY (customer_id) REFERENCES customers (id);|true",
            "ALTER TABLE orders ADD CONSTRAINT fk_customer FOREIGN KEY (customer_id) REFERENCES customers (id);|false",
            "ALTER TABLE orders ADD UNIQUE (order_number);|true",
            "ALTER TABLE orders ADD PRIMARY KEY (id);|true",
            "ALTER TABLE orders ADD CONSTRAINT uq_orders UNIQUE (order_number);|false",
            "ALTER TABLE orders ADD COLUMN total numeric;|false",
            "ALTER TABLE \"app\".\"orders\" ADD CHECK (\"total\" >= 0);|true",
            "SELECT 'ALTER TABLE orders ADD CHECK (total >= 0)';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting unnamed constraints THEN detect additions without name")
    void unnamedConstraint(String sql, boolean expected) {
        assertThat(unnamedConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN adding unnamed constraints THEN report each")
    void unnamedConstraint_multipleActions() {
        List<ScriptLint> findings = unnamedConstraint.lint(
                "ALTER TABLE orders ADD CHECK (a > 0), ADD CONSTRAINT ck_b CHECK (b > 0), "
                        + "ADD UNIQUE (c);");

        assertThat(findings).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE customer RENAME TO customer_old;|true",
            "ALTER TABLE customer RENAME COLUMN a TO b;|true",
            "ALTER TABLE \"My Table\" RENAME TO other;|true",
            "ALTER TABLE app.customer RENAME TO other;|true",
            "ALTER TABLE IF EXISTS customer RENAME TO other;|true",
            "ALTER INDEX idx_customer RENAME TO idx_new;|false",
            "ALTER TABLE customer ADD COLUMN rename text;|false",
            "SELECT 'ALTER TABLE customer RENAME TO other';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting ALTER TABLE ... RENAME THEN detect table and column renames")
    void alterTableRename(String sql, boolean expected) {
        assertThat(alterTableRename.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "GRANT ALL ON TABLE orders TO app;|true",
            "GRANT ALL PRIVILEGES ON orders TO PUBLIC;|true",
            "GRANT SELECT ON orders TO PUBLIC;|true",
            "GRANT SELECT ON orders TO app;|false",
            "GRANT SELECT ON orders TO \"PUBLIC\";|false",
            "REVOKE ALL ON orders FROM PUBLIC;|false",
            "SELECT 'GRANT ALL ON orders TO PUBLIC';|false",
    })
    @DisplayName("GIVEN ANSI grants WHEN linting THEN detect GRANT ALL and grants to PUBLIC")
    void grantAllOrPublic(String sql, boolean expected) {
        assertThat(grantAllOrPublic.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "BEGIN;|true",
            "START TRANSACTION;|true",
            "START TRANSACTION READ ONLY;|true",
            "COMMIT;|true",
            "COMMIT WORK;|true",
            "END;|true",
            "ROLLBACK;|true",
            "ROLLBACK WORK;|true",
            "SAVEPOINT sp1;|true",
            "RELEASE SAVEPOINT sp1;|true",
            "SET TRANSACTION READ WRITE;|true",
            "SET TRANSACTION ISOLATION LEVEL READ COMMITTED;|true",
            "SELECT 'COMMIT';|false",
            "SELECT 'BEGIN; COMMIT;';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting transaction control THEN detect transaction statements")
    void transactionControl(String sql, boolean expected) {
        assertThat(transactionControl.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "PREPARE p AS SELECT 1;|true",
            "EXECUTE prepared_stmt;|true",
            "SELECT 'EXECUTE prepared_stmt';|false",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql AS 'SELECT 1';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting dynamic SQL THEN detect PREPARE and EXECUTE")
    void dynamicSql(String sql, boolean expected) {
        assertThat(dynamicSql.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "UPDATE orders SET status = 'archived' WHERE 1 = 1;|true",
            "DELETE FROM orders WHERE TRUE;|true",
            "DELETE FROM \"app\".\"orders\" WHERE 1 = 1;|true",
            "UPDATE \"app\".\"orders\" SET \"status\" = 'archived' WHERE 1 = 1;|true",
            "UPDATE orders SET status = 'archived' WHERE id = 1;|false",
            "DELETE FROM orders WHERE status = 'TRUE';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting tautological WHERE THEN detect unbounded DML")
    void dmlTautologicalWhere(String sql, boolean expected) {
        assertThat(tautologicalWhere.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE orders (id int);|true",
            "CREATE TABLE app.orders (id int);|false",
            "CREATE TABLE \"APP\".\"ORDERS\" (id int);|false",
            "ALTER TABLE app.orders ADD COLUMN status text;|false",
            "CREATE INDEX idx_orders ON app.orders (id);|false",
            "CREATE OR REPLACE VIEW \"APP\".\"V_ORDERS\" AS SELECT * FROM \"APP\".\"ORDERS\";|false",
            "DROP TABLE IF EXISTS orders;|true",
            "CREATE INDEX IF NOT EXISTS idx_orders_id ON orders (id);|true",
    })
    @DisplayName("GIVEN ANSI DDL WHEN linting schema qualification THEN support quoted identifiers")
    void missingSchemaQualification(String sql, boolean expected) {
        assertThat(missingSchemaQualification.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE TEMPORARY TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE GLOBAL TEMPORARY TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE TABLE IF NOT EXISTS order_copy AS (SELECT * FROM orders) WITH NO DATA;|true",
            "CREATE TABLE app.order_copy AS SELECT * FROM app.orders;|true",
            "CREATE TABLE orders (id int);|false",
            "CREATE VIEW orders_view AS SELECT * FROM orders;|false",
            "SELECT 'CREATE TABLE order_copy AS SELECT * FROM orders';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting CREATE TABLE AS THEN detect implicit definitions")
    void createTableAs(String sql, boolean expected) {
        assertThat(createTableAs.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN ANSI quoted identifiers WHEN linting identifier length THEN count unquoted bytes")
    void identifierTooLong_quotedIdentifiers() {
        String tooLong = "a".repeat(64);
        assertThat(identifierTooLong.lint("CREATE TABLE \"" + tooLong + "\" (id int);")).hasSize(1);
        assertThat(identifierTooLong.lint("CREATE TABLE \"" + "a".repeat(63) + "\" (id int);"))
                .isEmpty();
        assertThat(identifierTooLong.lint(
                "CREATE TABLE customer_order_fulfillment_adjustment_history_with_extra_suffix_v2 (id bigint);"))
                .hasSize(1);
        assertThat(identifierTooLong.lint(
                "CREATE TABLE \"customer_order_fulfillment_adjustment_history_with_extra_suffix_v2\" (id bigint);"))
                .hasSize(1);
        assertThat(identifierTooLong.lint(
                "CREATE TABLE \"customer_order_fulfillment_adjustment_history_with_extra_suffix\" (id bigint);"))
                .isEmpty();
        assertThat(identifierTooLong.lint(
                "SELECT customer_order_fulfillment_adjustment_history_with_extra_suffix_v2 FROM t;"))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN multibyte ANSI identifier WHEN linting lengths THEN count UTF-8 bytes")
    void identifierTooLong_utf8Bytes() {
        String identifier = "\u00e4".repeat(32);
        assertThat(identifier.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(64);

        List<ScriptLint> findings = identifierTooLong.lint(
                "CREATE TABLE \"" + identifier + "\" (id int);");

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("64 bytes");
    }

    @Test
    @DisplayName("GIVEN configured maxLength WHEN linting identifiers THEN use configured byte limit")
    void identifierTooLong_configured() {
        IdentifierTooLongLinter configured = new IdentifierTooLongLinter();
        configured.configure(Map.of(IdentifierTooLongLinter.CONFIG_MAX_LENGTH, "10"));

        assertThat(configured.lint("CREATE TABLE orders (id int);")).isEmpty();
        assertThat(configured.lint("CREATE TABLE order_items (id int);")).hasSize(1);
        assertThat(configured.lint("CREATE TABLE \"a b c d e f\" (id int);")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE customers (id bigint, email text, email text);|true",
            "CREATE TABLE \"app\".\"customers\" (\"id\" bigint, \"email\" text, \"email\" text);|true",
            "CREATE TEMPORARY TABLE scratch (id int, id int);|true",
            "CREATE GLOBAL TEMPORARY TABLE scratch (id int, id int);|true",
            "CREATE VIEW v_customers (id, email, email) AS SELECT id, email, email FROM customers;|true",
            "UPDATE customers SET status = 'active', status = 'blocked';|true",
            "UPDATE \"app\".\"customers\" SET \"status\" = 'active', \"status\" = 'blocked';|true",
            "UPDATE customers SET status = 'active', note = 'x' WHERE id = 1;|false",
            "CREATE TABLE customers (id bigint, email text);|false",
            "SELECT 'CREATE TABLE duplicate (id int, id int)';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting duplicate columns/assignments THEN support quoted names")
    void duplicateColumnAssignments(String sql, boolean expected) {
        assertThat(duplicateColumnAssignments.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders SET SCHEMA archive;|true",
            "ALTER TABLE \"app\".\"orders\" SET SCHEMA archive;|true",
            "ALTER VIEW reporting.active_orders SET SCHEMA archive;|true",
            "ALTER SCHEMA archive RENAME TO old_archive;|false",
            "CREATE TABLE archive.orders (id bigint);|false",
            "SELECT 'ALTER TABLE orders SET SCHEMA archive';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting schema moves THEN flag SET SCHEMA")
    void banSetSchema(String sql, boolean expected) {
        assertThat(banSetSchema.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "LOCK TABLE orders IN EXCLUSIVE MODE;|true",
            "LOCK TABLE \"app\".\"orders\" IN EXCLUSIVE MODE;|true",
            "SELECT * FROM orders FOR UPDATE;|false",
            "SELECT 'LOCK TABLE orders IN EXCLUSIVE MODE';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting explicit locks THEN flag LOCK TABLE")
    void explicitLock(String sql, boolean expected) {
        assertThat(explicitLock.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SELECT 'ALTER TABLE orders ADD COLUMN status text';|false",
            "CREATE TABLE orders (check_constraint int);|false",
            "ALTER TABLE orders ADD CONSTRAINT fk_orders FOREIGN KEY (customer_id) REFERENCES customers (id);|false",
            "ALTER TABLE orders ADD COLUMN note text;|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting disabled checks THEN ignore unrelated statements")
    void disableChecks_negativeCases(String sql, boolean expected) {
        assertThat(disableChecks.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ADD COLUMN note text;|false",
            "CREATE TABLE orders (id int);|false",
            "SELECT 'ALTER TABLE orders ADD COLUMN note text';|false",
            "/* ALTER TABLE orders ADD COLUMN note text */ SELECT 1;|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting blocking maintenance THEN ignore unrelated statements")
    void blockingMaintenance_negativeCases(String sql, boolean expected) {
        assertThat(blockingMaintenance.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE INDEX idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE INDEX IF NOT EXISTS idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE INDEX \"idx_orders_lookup\" ON \"app\".\"orders\" (\"customer_id\", \"status\", \"created_at\", \"currency\");|true",
            "CREATE INDEX idx_orders_expr ON orders (lower(email), status, created_at, currency);|true",
            "CREATE INDEX idx_orders_lookup ON orders (customer_id, status, created_at);|false",
            "CREATE UNIQUE INDEX ux_orders_lookup ON orders (customer_id, status, created_at, currency);|false",
            "SELECT 'CREATE INDEX idx ON orders (a, b, c, d)';|false",
    })
    @DisplayName("GIVEN ANSI SQL WHEN linting wide indexes THEN flag non-unique indexes over 3 columns")
    void tooManyIndexColumns(String sql, boolean expected) {
        assertThat(tooManyIndexColumns.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN comments and multiline wide index WHEN linting THEN still detect finding")
    void tooManyIndexColumns_comments() {
        assertThat(tooManyIndexColumns.lint(
                "CREATE /* c */ INDEX idx_orders_lookup\n"
                        + "  ON orders (customer_id, /* c */ status, created_at, currency);"))
                .hasSize(1);
    }

    @Test
    @DisplayName("GIVEN actor metadata WHEN checking linter contract THEN expose id and severity")
    void linterMetadata() {
        assertThat(tooManyIndexColumns.getId()).isEqualTo(TooManyIndexColumnsLinter.ID);
        assertThat(tooManyIndexColumns.getSeverity()).isEqualTo(LintSeverity.low);
        assertThat(dropTableOrColumn.getId()).isEqualTo(DropTableOrColumnLinter.ID);
        assertThat(dropTableOrColumn.getSeverity()).isEqualTo(LintSeverity.high);
    }

}
