package io.github.bekoenig.trymigrate.database.db2.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter;
import io.github.bekoenig.trymigrate.core.lint.script.CreateTableAsLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropOtherObjectLinter;
import io.github.bekoenig.trymigrate.core.lint.script.MissingSchemaQualificationLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DialectScriptLintersTest {

    private final AlterColumnTypeLinter alterColumnType = new AlterColumnTypeLinter();
    private final CreateTableAsLinter createTableAs = new CreateTableAsLinter();
    private final DropOtherObjectLinter dropOtherObject = new DropOtherObjectLinter();
    private final MissingSchemaQualificationLinter missingSchemaQualification =
            new MissingSchemaQualificationLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ALTER COLUMN total SET DATA TYPE DECIMAL(12, 2);|1",
            "ALTER TABLE orders ALTER total SET DATA TYPE BIGINT;|1",
            "ALTER TABLE orders ALTER COLUMN total SET NOT NULL;|0",
    })
    @DisplayName("GIVEN DB2 SQL WHEN linting column type changes THEN detect SET DATA TYPE rewrites")
    void alterColumnType(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP DISTINCT TYPE legacy_type;|true",
            "DROP ALIAS legacy_alias;|true",
            "DROP MODULE legacy_module;|true",
            "DROP TABLE legacy;|false",
    })
    @DisplayName("GIVEN DB2 DROP forms WHEN linting other objects THEN detect DB2 object types")
    void dropOtherObject(String sql, boolean expected) {
        assertThat(dropOtherObject.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE order_copy AS (SELECT * FROM orders) WITH NO DATA;|true",
            "CREATE TABLE orders (id int);|false",
    })
    @DisplayName("GIVEN DB2 table forms WHEN linting CREATE TABLE AS THEN distinguish definitions")
    void createTableAs(String sql, boolean expected) {
        assertThat(createTableAs.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE app.orders (id int);|false",
            "CREATE TABLE orders (id int);|true",
    })
    @DisplayName("GIVEN DB2 DDL WHEN linting schema qualification THEN require schema names")
    void missingSchemaQualification(String sql, boolean expected) {
        assertThat(missingSchemaQualification.lint(sql)).hasSize(expected ? 1 : 0);
    }

}
