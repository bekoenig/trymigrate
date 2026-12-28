package io.github.bekoenig.trymigrate.core.lint.script;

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
    private final BanDuplicateColumnAssignmentsLinter duplicateColumnAssignments =
            new BanDuplicateColumnAssignmentsLinter();
    private final CreateTableAsLinter createTableAs = new CreateTableAsLinter();
    private final DisableChecksLinter disableChecks = new DisableChecksLinter();
    private final DropOtherObjectLinter dropOtherObject = new DropOtherObjectLinter();
    private final MissingSchemaQualificationLinter missingSchemaQualification =
            new MissingSchemaQualificationLinter();

    @Test
    @DisplayName("GIVEN H2 MEMORY and CACHED tables WHEN adding NOT NULL column THEN exempt")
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
            "ALTER TABLE orders ALTER COLUMN total SET DATA TYPE DECIMAL(12, 2);|1",
            "ALTER TABLE orders ALTER total SET DATA TYPE BIGINT;|1",
            "ALTER TABLE orders ALTER COLUMN total DECIMAL(12, 2) NOT NULL;|1",
            "ALTER TABLE orders ALTER COLUMN total SET NOT NULL;|0",
            "ALTER TABLE orders ALTER COLUMN total DROP DEFAULT;|0",
    })
    @DisplayName("GIVEN H2 SQL WHEN linting column type changes THEN support H2 ALTER COLUMN forms")
    void alterColumnType(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @Test
    @DisplayName("GIVEN H2 SQL WHEN linting allowed types THEN normalize aliases and modifiers")
    void alterColumnType_allowedTypes() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES,
                "varchar, decimal"));

        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN name CHARACTER VARYING(200);")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN total NUMERIC(12, 2);")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SET REFERENTIAL_INTEGRITY FALSE;|true",
            "SET REFERENTIAL_INTEGRITY OFF;|true",
            "SET REFERENTIAL_INTEGRITY 0;|true",
            "SET REFERENTIAL_INTEGRITY TRUE;|false",
            "SET REFERENTIAL_INTEGRITY ON;|false",
            "SELECT 'SET REFERENTIAL_INTEGRITY FALSE';|false",
    })
    @DisplayName("GIVEN H2 SQL WHEN linting disabled checks THEN detect referential integrity changes")
    void disableChecks(String sql, boolean expected) {
        assertThat(disableChecks.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE MEMORY TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE CACHED TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE TABLE order_copy AS SELECT * FROM orders;|true",
            "CREATE MEMORY TABLE orders (id int);|false",
    })
    @DisplayName("GIVEN H2 table forms WHEN linting CREATE TABLE AS THEN distinguish definitions")
    void createTableAs(String sql, boolean expected) {
        assertThat(createTableAs.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE MEMORY TABLE orders (id int);|true",
            "CREATE CACHED TABLE app.orders (id int);|false",
            "CREATE MEMORY TABLE app.orders (id int);|false",
    })
    @DisplayName("GIVEN H2 table types WHEN linting schema qualification THEN still report unqualified tables")
    void missingSchemaQualification(String sql, boolean expected) {
        assertThat(missingSchemaQualification.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP ALIAS legacy_alias;|true",
            "DROP VIEW legacy_view;|true",
            "DROP TABLE legacy;|false",
    })
    @DisplayName("GIVEN H2 DROP forms WHEN linting other objects THEN detect H2 aliases")
    void dropOtherObject(String sql, boolean expected) {
        assertThat(dropOtherObject.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN H2 MEMORY table WHEN linting duplicate columns THEN detect duplicates")
    void duplicateColumnAssignments() {
        assertThat(duplicateColumnAssignments.lint(
                "CREATE MEMORY TABLE scratch (id int, id int);")).hasSize(1);
        assertThat(duplicateColumnAssignments.lint(
                "CREATE MEMORY TABLE scratch (id int, name varchar(20));")).isEmpty();
    }

}
