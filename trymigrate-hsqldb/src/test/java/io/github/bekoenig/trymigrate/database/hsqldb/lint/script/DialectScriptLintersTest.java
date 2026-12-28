package io.github.bekoenig.trymigrate.database.hsqldb.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.AddColumnNotNullWithoutDefaultLinter;
import io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter;
import io.github.bekoenig.trymigrate.core.lint.script.CreateTableAsLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DisableChecksLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter;
import io.github.bekoenig.trymigrate.core.lint.script.TransactionControlLinter;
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
    private final DropTableOrColumnLinter dropTableOrColumn = new DropTableOrColumnLinter();
    private final TransactionControlLinter transactionControl = new TransactionControlLinter();

    @Test
    @DisplayName("GIVEN HSQLDB MEMORY and CACHED tables WHEN adding NOT NULL column THEN exempt")
    void addColumnNotNullWithoutDefault_memoryAndCachedTables() {
        assertThat(addColumnNotNull.lint(List.of(
                "CREATE MEMORY TABLE new_table (id int);",
                "ALTER TABLE new_table ADD COLUMN status varchar(20) NOT NULL;")))
                .isEmpty();
        assertThat(addColumnNotNull.lint(List.of(
                "CREATE CACHED TABLE cached_table (id int);",
                "ALTER TABLE cached_table ADD COLUMN status varchar(20) NOT NULL;")))
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ALTER COLUMN total DECIMAL(12, 2) NOT NULL;|1",
            "ALTER TABLE orders ALTER total BIGINT;|1",
            "ALTER TABLE orders ALTER COLUMN total SET DATA TYPE DECIMAL(12, 2);|1",
            "ALTER TABLE orders ALTER COLUMN total SET NOT NULL;|0",
            "ALTER TABLE orders ALTER COLUMN total DROP DEFAULT;|0",
    })
    @DisplayName("GIVEN HSQLDB SQL WHEN linting column type changes THEN support HSQLDB ALTER COLUMN forms")
    void alterColumnType(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @Test
    @DisplayName("GIVEN HSQLDB SQL WHEN linting allowed types THEN match configured types")
    void alterColumnType_allowedTypes() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES, "varchar, numeric"));

        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN name VARCHAR(200);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN total NUMERIC(12, 2) NOT NULL;")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN created_at TIMESTAMP NOT NULL;")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET DATABASE REFERENTIAL INTEGRITY FALSE;|true",
            "SET DATABASE REFERENTIAL INTEGRITY OFF;|true",
            "SET DATABASE REFERENTIAL INTEGRITY 0;|true",
            "SET DATABASE REFERENTIAL INTEGRITY TRUE;|false",
            "SET DATABASE REFERENTIAL INTEGRITY ON;|false",
            "SELECT 'SET DATABASE REFERENTIAL INTEGRITY FALSE';|false",
    })
    @DisplayName("GIVEN HSQLDB SQL WHEN linting disabled checks THEN detect referential integrity changes")
    void disableChecks(String sql, boolean expected) {
        assertThat(disableChecks.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE MEMORY TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE CACHED TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE TABLE order_copy AS (SELECT * FROM orders) WITH NO DATA;|true",
            "CREATE CACHED TABLE orders (id int);|false",
    })
    @DisplayName("GIVEN HSQLDB table forms WHEN linting CREATE TABLE AS THEN distinguish definitions")
    void createTableAs(String sql, boolean expected) {
        assertThat(createTableAs.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders DROP COLUMN legacy_name;|true",
            "ALTER TABLE orders DROP legacy_name;|true",
            "ALTER TABLE orders DROP CONSTRAINT ck_total;|false",
    })
    @DisplayName("GIVEN HSQLDB ALTER TABLE drops WHEN linting destructive drops THEN classify them")
    void dropTableOrColumn(String sql, boolean expected) {
        assertThat(dropTableOrColumn.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET TRANSACTION READ ONLY;|true",
            "START TRANSACTION READ WRITE;|true",
            "COMMIT;|true",
            "ROLLBACK;|true",
            "BEGIN ATOMIC SELECT 1; END;|false",
    })
    @DisplayName("GIVEN HSQLDB transaction SQL WHEN linting THEN detect transaction control")
    void transactionControl(String sql, boolean expected) {
        assertThat(transactionControl.lint(sql)).hasSize(expected ? 1 : 0);
    }

}
