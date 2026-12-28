package io.github.bekoenig.trymigrate.database.oracle.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.AddColumnNotNullWithoutDefaultLinter;
import io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter;
import io.github.bekoenig.trymigrate.core.lint.script.BlockingMaintenanceLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DisableChecksLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropCascadeLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropConstraintLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropDefaultLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropNotNullLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropOtherObjectLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DynamicSqlLinter;
import io.github.bekoenig.trymigrate.core.lint.script.ExplicitLockLinter;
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
    private final BlockingMaintenanceLinter blockingMaintenance = new BlockingMaintenanceLinter();
    private final DisableChecksLinter disableChecks = new DisableChecksLinter();
    private final DropCascadeLinter dropCascade = new DropCascadeLinter();
    private final DropConstraintLinter dropConstraint = new DropConstraintLinter();
    private final DropDefaultLinter dropDefault = new DropDefaultLinter();
    private final DropNotNullLinter dropNotNull = new DropNotNullLinter();
    private final DropOtherObjectLinter dropOtherObject = new DropOtherObjectLinter();
    private final DropTableOrColumnLinter dropTableOrColumn = new DropTableOrColumnLinter();
    private final DynamicSqlLinter dynamicSql = new DynamicSqlLinter();
    private final ExplicitLockLinter explicitLock = new ExplicitLockLinter();
    private final TooManyIndexColumnsLinter tooManyIndexColumns = new TooManyIndexColumnsLinter();
    private final TransactionControlLinter transactionControl = new TransactionControlLinter();
    private final UnnamedConstraintLinter unnamedConstraint = new UnnamedConstraintLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE customers ADD (status varchar(20) NOT NULL);|true",
            "ALTER TABLE customers ADD (status varchar(20), note varchar(20) NOT NULL);|true",
            "ALTER TABLE customers ADD (status varchar(20) DEFAULT 'new');|false",
            "ALTER TABLE customers ADD (status varchar(20) NOT NULL DEFAULT 'new');|false",
    })
    @DisplayName("GIVEN Oracle parenthesized ADD WHEN linting NOT NULL additions THEN detect columns")
    void addColumnNotNullWithoutDefault(String sql, boolean expected) {
        assertThat(addColumnNotNull.lint(List.of(sql))).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders MODIFY (total NUMERIC(12, 2) NOT NULL);|1",
            "ALTER TABLE orders MODIFY (total DEFAULT NULL);|0",
            "ALTER TABLE orders MODIFY (total NOT NULL);|0",
            "ALTER TABLE orders MODIFY (a DATE NOT NULL, b VARCHAR2(20));|2",
    })
    @DisplayName("GIVEN Oracle parenthesized MODIFY WHEN linting column types THEN detect type changes")
    void alterColumnType(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @Test
    @DisplayName("GIVEN Oracle parenthesized MODIFY WHEN linting allowed types THEN match normalized types")
    void alterColumnType_allowedTypes() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES, "numeric, varchar2"));

        assertThat(configured.lint(
                "ALTER TABLE orders MODIFY (total NUMERIC(12, 2) NOT NULL);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders MODIFY (name VARCHAR2(200));")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders MODIFY (created_at DATE NOT NULL);")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE customers MODIFY email VARCHAR2(255) NULL;|true",
            "ALTER TABLE customers MODIFY (email VARCHAR2(255) NULL);|true",
            "ALTER TABLE customers MODIFY (email VARCHAR2(255) NOT NULL);|false",
            "ALTER TABLE customers MODIFY (email VARCHAR2(255), phone VARCHAR2(255) NULL);|true",
            "ALTER TABLE customers MODIFY (email VARCHAR2(255) NOT NULL, phone VARCHAR2(255) NOT NULL);|false",
    })
    @DisplayName("GIVEN Oracle MODIFY syntax WHEN linting relaxed nullability THEN detect NULL columns")
    void dropNotNull(String sql, boolean expected) {
        assertThat(dropNotNull.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN Oracle multi-column MODIFY WHEN dropping NOT NULL THEN report nullable column")
    void dropNotNull_multiColumnMessage() {
        List<ScriptLint> findings = dropNotNull.lint(
                "ALTER TABLE orders MODIFY (email VARCHAR2(255), phone VARCHAR2(255) NULL);");

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("orders.phone");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders MODIFY status DEFAULT NULL;|true",
            "ALTER TABLE customers MODIFY (status DEFAULT NULL);|true",
            "ALTER TABLE customers MODIFY (status DEFAULT 'new');|false",
            "ALTER TABLE customers MODIFY (status NOT NULL);|false",
    })
    @DisplayName("GIVEN Oracle MODIFY syntax WHEN linting defaults THEN detect DEFAULT NULL")
    void dropDefault(String sql, boolean expected) {
        assertThat(dropDefault.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ADD (CHECK (total >= 0));|true",
            "ALTER TABLE orders ADD (CONSTRAINT ck_total CHECK (total >= 0));|false",
            "ALTER TABLE orders ADD (UNIQUE (order_number));|true",
            "ALTER TABLE orders ADD (CONSTRAINT uq_orders UNIQUE (order_number));|false",
    })
    @DisplayName("GIVEN Oracle parenthesized ADD WHEN linting unnamed constraints THEN detect them")
    void unnamedConstraint(String sql, boolean expected) {
        assertThat(unnamedConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP PACKAGE legacy_package;|true",
            "DROP SYNONYM legacy_orders;|true",
            "DROP TABLE legacy;|false",
            "DROP VIEW legacy_view;|true",
    })
    @DisplayName("GIVEN Oracle DROP forms WHEN linting other objects THEN detect package and synonym")
    void dropOtherObject(String sql, boolean expected) {
        assertThat(dropOtherObject.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP TABLE legacy CASCADE CONSTRAINTS;|true",
            "DROP TABLE legacy;|false",
    })
    @DisplayName("GIVEN Oracle cascade drops WHEN linting THEN detect CASCADE CONSTRAINTS")
    void dropCascade(String sql, boolean expected) {
        assertThat(dropCascade.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders DROP CONSTRAINT fk_orders_customer;|false",
            "ALTER TABLE orders DROP (legacy_name);|true",
            "ALTER TABLE orders DROP COLUMN legacy_name;|true",
            "ALTER TABLE orders DROP SUBPARTITION p_old;|false",
    })
    @DisplayName("GIVEN Oracle ALTER TABLE drops WHEN linting destructive drops THEN classify them")
    void dropTableOrColumn(String sql, boolean expected) {
        assertThat(dropTableOrColumn.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders DISABLE CONSTRAINT fk_orders_customer;|true",
            "ALTER TABLE orders ENABLE CONSTRAINT fk_orders_customer;|false",
    })
    @DisplayName("GIVEN Oracle constraint changes WHEN linting disabled checks THEN detect disable")
    void disableChecks(String sql, boolean expected) {
        assertThat(disableChecks.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders SHRINK SPACE;|true",
            "ALTER TABLE orders SHRINK SPACE CASCADE;|true",
            "ALTER TABLE orders MOVE TABLESPACE fast_storage;|true",
            "ALTER TABLE orders ADD COLUMN move int;|false",
            "ALTER INDEX idx_orders_status REBUILD ONLINE;|false",
    })
    @DisplayName("GIVEN Oracle maintenance SQL WHEN linting blocking maintenance THEN classify actions")
    void blockingMaintenance(String sql, boolean expected) {
        assertThat(blockingMaintenance.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "LOCK INSTANCE FOR BACKUP;|true",
            "LOCK TABLE orders IN EXCLUSIVE MODE;|true",
            "SELECT * FROM orders FOR UPDATE;|false",
    })
    @DisplayName("GIVEN Oracle locks WHEN linting explicit locks THEN detect LOCK INSTANCE and LOCK TABLE")
    void explicitLock(String sql, boolean expected) {
        assertThat(explicitLock.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE BITMAP INDEX bmx_orders_lookup ON orders (customer_id, status, created_at, currency);|true",
            "CREATE UNIQUE BITMAP INDEX ubmx_orders_lookup ON orders (customer_id, status, created_at, currency);|false",
            "CREATE BITMAP INDEX bmx_orders_lookup ON orders (customer_id, status);|false",
    })
    @DisplayName("GIVEN Oracle index syntax WHEN linting wide indexes THEN detect BITMAP indexes")
    void tooManyIndexColumns(String sql, boolean expected) {
        assertThat(tooManyIndexColumns.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EXECUTE IMMEDIATE 'DROP TABLE orders';|true",
            "BEGIN NULL; END;|false",
            "COMMIT;|true",
            "BEGIN;|true",
    })
    @DisplayName("GIVEN Oracle SQL WHEN linting dynamic SQL and transactions THEN distinguish PL/SQL blocks")
    void dynamicSqlAndTransactions(String sql, boolean expected) {
        if (sql.startsWith("EXECUTE")) {
            assertThat(dynamicSql.lint(sql)).hasSize(1);
        } else {
            assertThat(transactionControl.lint(sql)).hasSize(expected ? 1 : 0);
        }
    }

    @Test
    @DisplayName("GIVEN Oracle PL/SQL block WHEN linting transaction control THEN ignore block boundaries")
    void transactionControl_plsqlBlock() {
        assertThat(transactionControl.lint(
                "BEGIN\n  UPDATE orders SET status = 'open';\nEND;")).isEmpty();
    }

}
