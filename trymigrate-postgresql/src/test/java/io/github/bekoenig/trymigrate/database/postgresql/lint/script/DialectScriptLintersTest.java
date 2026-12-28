package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.AddColumnNotNullWithoutDefaultLinter;
import io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter;
import io.github.bekoenig.trymigrate.core.lint.script.BanSetSchemaLinter;
import io.github.bekoenig.trymigrate.core.lint.script.CreateTableAsLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DisableChecksLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DmlWithoutWhereLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropOtherObjectLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DynamicSqlLinter;
import io.github.bekoenig.trymigrate.core.lint.script.ExplicitLockLinter;
import io.github.bekoenig.trymigrate.core.lint.script.GrantAllOrPublicLinter;
import io.github.bekoenig.trymigrate.core.lint.script.MissingSchemaQualificationLinter;
import io.github.bekoenig.trymigrate.core.lint.script.RenameOtherObjectLinter;
import io.github.bekoenig.trymigrate.core.lint.script.SecurityDefinerWithoutSearchPathLinter;
import io.github.bekoenig.trymigrate.core.lint.script.TooManyIndexColumnsLinter;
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
    private final CreateTableAsLinter createTableAs = new CreateTableAsLinter();
    private final DisableChecksLinter disableChecks = new DisableChecksLinter();
    private final DmlWithoutWhereLinter dmlWithoutWhere = new DmlWithoutWhereLinter();
    private final DropOtherObjectLinter dropOtherObject = new DropOtherObjectLinter();
    private final DynamicSqlLinter dynamicSql = new DynamicSqlLinter();
    private final ExplicitLockLinter explicitLock = new ExplicitLockLinter();
    private final GrantAllOrPublicLinter grantAllOrPublic = new GrantAllOrPublicLinter();
    private final MissingSchemaQualificationLinter missingSchemaQualification =
            new MissingSchemaQualificationLinter();
    private final RenameOtherObjectLinter renameOtherObject = new RenameOtherObjectLinter();
    private final SecurityDefinerWithoutSearchPathLinter securityDefiner =
            new SecurityDefinerWithoutSearchPathLinter();
    private final TooManyIndexColumnsLinter tooManyIndexColumns = new TooManyIndexColumnsLinter();
    private final TransactionControlLinter transactionControl = new TransactionControlLinter();
    private final UnnamedConstraintLinter unnamedConstraint = new UnnamedConstraintLinter();

    @Test
    @DisplayName("GIVEN UNLOGGED table created earlier WHEN adding NOT NULL column THEN exempt")
    void addColumnNotNullWithoutDefault_unloggedTableExempt() {
        assertThat(addColumnNotNull.lint(List.of(
                "CREATE UNLOGGED TABLE new_table (id int);",
                "ALTER TABLE new_table ADD COLUMN status varchar(20) NOT NULL;")))
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ALTER COLUMN total TYPE numeric(12, 2);|1",
            "ALTER TABLE app.orders ALTER COLUMN total TYPE numeric(12, 2) USING total::numeric;|1",
            "ALTER TABLE orders ALTER COLUMN a TYPE text, ALTER COLUMN b TYPE varchar(20);|2",
            "ALTER TABLE orders ALTER COLUMN total SET NOT NULL;|0",
            "SELECT 'ALTER TABLE orders ALTER COLUMN total TYPE bigint';|0",
    })
    @DisplayName("GIVEN PostgreSQL TYPE syntax WHEN linting column type changes THEN detect rewrites")
    void alterColumnType_postgresSyntax(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @Test
    @DisplayName("GIVEN PostgreSQL TYPE syntax WHEN linting allowed types THEN handle arrays and aliases")
    void alterColumnType_allowedTypes() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES,
                List.of("varchar", "numeric", "text[]")));

        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN a TYPE varchar(200);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN a TYPE character varying(200);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN b TYPE NUMERIC(12, 2);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN tags TYPE text[];")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN tags TYPE text;")).hasSize(1);
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN c TYPE bigint;")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP MATERIALIZED VIEW legacy_view;|true",
            "DROP TRIGGER trg_legacy ON customer;|true",
            "DROP POLICY order_access_policy ON orders;|true",
            "DROP EXTENSION pgcrypto;|true",
            "DROP EVENT TRIGGER ddl_audit;|true",
            "DROP CAST (varchar AS legacy_type);|true",
            "DROP TRANSFORM FOR legacy_type LANGUAGE sql;|true",
            "DROP TABLE legacy;|false",
            "SELECT 'DROP EXTENSION pgcrypto';|false",
    })
    @DisplayName("GIVEN PostgreSQL DROP forms WHEN linting other objects THEN detect them")
    void dropOtherObject_postgresSyntax(String sql, boolean expected) {
        assertThat(dropOtherObject.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER MATERIALIZED VIEW mv_orders RENAME TO mv_current_orders;|true",
            "ALTER TRIGGER trg_orders_audit ON orders RENAME TO trg_orders_history;|true",
            "ALTER POLICY orders_owner ON orders RENAME TO orders_tenant;|true",
            "ALTER INDEX idx_orders RENAME TO idx_orders_v2;|true",
            "SELECT 'ALTER MATERIALIZED VIEW mv_orders RENAME TO mv_current_orders';|false",
    })
    @DisplayName("GIVEN PostgreSQL rename forms WHEN linting objects THEN detect them")
    void renameOtherObject_postgresSyntax(String sql, boolean expected) {
        assertThat(renameOtherObject.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE INDEX CONCURRENTLY idx_orders_number ON orders (order_number);|true",
            "CREATE INDEX idx_orders_customer ON orders USING btree (customer_id);|true",
            "CREATE INDEX idx_orders_customer ON app.orders USING btree (customer_id);|false",
            "CREATE MATERIALIZED VIEW mv_orders AS SELECT * FROM orders;|true",
            "SELECT 'CREATE MATERIALIZED VIEW mv_orders AS SELECT * FROM orders';|false",
    })
    @DisplayName("GIVEN PostgreSQL DDL WHEN linting schema qualification THEN handle PostgreSQL modifiers")
    void missingSchemaQualification_postgresSyntax(String sql, boolean expected) {
        assertThat(missingSchemaQualification.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE orders (LIKE other INCLUDING ALL);|false",
            "CREATE TABLE orders (id int) PARTITION BY RANGE (id);|false",
            "CREATE TABLE order_copy AS SELECT * FROM orders;|true",
    })
    @DisplayName("GIVEN PostgreSQL CREATE TABLE forms WHEN linting CREATE TABLE AS THEN distinguish")
    void createTableAs_postgresSyntax(String sql, boolean expected) {
        assertThat(createTableAs.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "WITH target AS (SELECT id FROM customer WHERE id > 0) UPDATE customer SET name = 'x' FROM target;|true",
            "WITH target AS (SELECT id FROM customer) DELETE FROM customer USING target;|true",
            "CREATE TRIGGER trg AFTER UPDATE ON customer FOR EACH ROW EXECUTE FUNCTION f();|false",
            "UPDATE customer SET name = x WHERE id = 1;|false",
    })
    @DisplayName("GIVEN PostgreSQL DML WHEN linting missing WHERE THEN support UPDATE FROM and DELETE USING")
    void dmlWithoutWhere_postgresSyntax(String sql, boolean expected) {
        assertThat(dmlWithoutWhere.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DO $$ BEGIN PERFORM 1; END $$;|true",
            "EXECUTE IMMEDIATE 'DROP TABLE t';|true",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql AS $$ SELECT 1 $$;|false",
            "SELECT 'DO $$ BEGIN PERFORM 1; END $$';|false",
    })
    @DisplayName("GIVEN PostgreSQL dynamic SQL WHEN linting THEN detect DO blocks and dynamic execution")
    void dynamicSql_postgresSyntax(String sql, boolean expected) {
        assertThat(dynamicSql.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN PostgreSQL function body containing DDL WHEN linting THEN ignore dollar-quoted content")
    void dollarQuotedFunctionBody() {
        String sql = "CREATE FUNCTION f() RETURNS void LANGUAGE plpgsql AS $body$\n"
                + "BEGIN\n"
                + "  EXECUTE 'DROP TABLE legacy';\n"
                + "END\n"
                + "$body$;";

        assertThat(dropOtherObject.lint(sql)).isEmpty();
        assertThat(dynamicSql.lint(sql)).isEmpty();
        assertThat(transactionControl.lint(sql)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql SECURITY DEFINER AS 'SELECT 1';|true",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql SECURITY DEFINER SET search_path = public AS $$ SELECT 1 $$;|false",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql SECURITY DEFINER SET search_path TO pg_catalog, public AS $$ SELECT 1 $$;|false",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql SET search_path = public AS $$ SELECT 1 $$;|false",
            "CREATE TABLE t (security int, definer int);|false",
            "CREATE FUNCTION f() RETURNS int LANGUAGE sql AS $$ SELECT 'SECURITY DEFINER' $$;|false",
    })
    @DisplayName("GIVEN PostgreSQL routines WHEN linting SECURITY DEFINER THEN require fixed search_path")
    void securityDefiner_postgresSyntax(String sql, boolean expected) {
        assertThat(securityDefiner.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ABORT;|true",
            "BEGIN;|true",
            "COMMIT;|true",
            "CREATE FUNCTION f() RETURNS trigger AS $$ BEGIN RETURN NEW; END; $$ LANGUAGE plpgsql;|false",
            "BEGIN ATOMIC SELECT 1; END;|false",
    })
    @DisplayName("GIVEN PostgreSQL transaction statements WHEN linting THEN detect ABORT and ignore functions")
    void transactionControl_postgresSyntax(String sql, boolean expected) {
        assertThat(transactionControl.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET session_replication_role = 'replica';|true",
            "SET LOCAL session_replication_role TO 'replica';|true",
            "SET session_replication_role = 'origin';|false",
            "SET SESSION session_replication_role = replica;|true",
    })
    @DisplayName("GIVEN PostgreSQL replication role changes WHEN linting disabled checks THEN detect them")
    void disableChecks_postgresSyntax(String sql, boolean expected) {
        assertThat(disableChecks.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "GRANT SELECT ON ALL TABLES IN SCHEMA app TO app_user;|false",
            "GRANT SELECT ON ALL TABLES IN SCHEMA app TO PUBLIC;|true",
            "GRANT ALL ON ALL TABLES IN SCHEMA app TO app_user;|true",
            "GRANT USAGE ON SCHEMA app TO app_user;|false",
    })
    @DisplayName("GIVEN PostgreSQL grants WHEN linting THEN distinguish ALL TABLES from GRANT ALL")
    void grantAllOrPublic_postgresSyntax(String sql, boolean expected) {
        assertThat(grantAllOrPublic.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE INDEX idx_orders_lookup ON orders USING btree (customer_id, status, created_at, currency);|true",
            "CREATE INDEX CONCURRENTLY idx_orders_lookup ON orders (customer_id, status, created_at);|false",
    })
    @DisplayName("GIVEN PostgreSQL index syntax WHEN linting wide indexes THEN handle PostgreSQL modifiers")
    void tooManyIndexColumns_postgresSyntax(String sql, boolean expected) {
        assertThat(tooManyIndexColumns.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ADD UNIQUE NULLS NOT DISTINCT (order_number);|true",
            "ALTER TABLE orders ADD UNIQUE USING INDEX ux_orders;|true",
            "ALTER TABLE orders ADD CONSTRAINT uq_orders UNIQUE USING INDEX ux_orders;|false",
    })
    @DisplayName("GIVEN PostgreSQL unique constraint forms WHEN linting unnamed constraints THEN detect them")
    void unnamedConstraint_postgresSyntax(String sql, boolean expected) {
        assertThat(unnamedConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN PostgreSQL lock mode WHEN linting explicit locks THEN flag lock table")
    void explicitLock_postgresSyntax() {
        assertThat(explicitLock.lint("LOCK TABLE orders IN ACCESS EXCLUSIVE MODE;")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER MATERIALIZED VIEW \"app\".\"mv_orders\" SET SCHEMA archive;|true",
            "ALTER TABLE orders SET (fillfactor = 80);|false",
    })
    @DisplayName("GIVEN PostgreSQL schema moves WHEN linting THEN detect materialized view moves")
    void banSetSchema_postgresSyntax(String sql, boolean expected) {
        assertThat(new BanSetSchemaLinter().lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN PostgreSQL wide index comments WHEN linting THEN still detect finding")
    void commentAwareLinting() {
        List<ScriptLint> findings = tooManyIndexColumns.lint(
                "CREATE /* c */ INDEX CONCURRENTLY idx_orders_lookup\n"
                        + "  ON orders (customer_id, status, created_at, currency);");

        assertThat(findings).hasSize(1);
    }

}
