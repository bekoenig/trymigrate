package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AdvancedDefaultScriptLintersTest {

    private final AlterColumnTypeLinter alterColumnType = new AlterColumnTypeLinter();
    private final UnnamedConstraintLinter unnamedConstraint = new UnnamedConstraintLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ALTER COLUMN total TYPE numeric(12, 2);|1",
            "ALTER TABLE orders ALTER total SET DATA TYPE bigint;|1",
            "ALTER TABLE app.orders ALTER COLUMN total TYPE numeric(12, 2) USING total::numeric;|1",
            "ALTER TABLE orders ALTER COLUMN a TYPE text, ALTER COLUMN b TYPE varchar(20);|2",
            "ALTER TABLE orders ALTER COLUMN total SET NOT NULL;|0",
            "ALTER TABLE orders ADD COLUMN comment text;|0",
            "SELECT 'ALTER TABLE orders ALTER COLUMN total TYPE bigint';|0",
            "-- ALTER TABLE orders ALTER COLUMN total TYPE bigint\\nSELECT 1;|0",
    })
    @DisplayName("GIVEN SQL WHEN linting ALTER COLUMN TYPE THEN detect table rewrites")
    void alterColumnType(String sql, int expected) {
        List<ScriptLint> findings = alterColumnType.lint(sql);

        assertThat(findings).hasSize(expected);
        if (expected > 0) {
            assertThat(findings.get(0).message()).contains("rewrite").contains("lock");
        }
        assertThat(alterColumnType.getId()).isEqualTo(AlterColumnTypeLinter.ID);
        assertThat(alterColumnType.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN allowed type configuration WHEN linting ALTER COLUMN TYPE THEN ignore allowed base types")
    void alterColumnType_allowedTypes() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES, List.of("varchar", "numeric")));

        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE varchar(200);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN b TYPE NUMERIC(12, 2);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN c TYPE bigint;")).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN comma separated allowed types WHEN linting ALTER COLUMN TYPE THEN use normalized types")
    void alterColumnType_allowedTypesCommaSeparated() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES, "character varying, text"));

        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN a TYPE character varying(200);")).isEmpty();
    }

    @Test
    @DisplayName("GIVEN allowed types with lengths/precision WHEN linting THEN accept matching parameterized types")
    void alterColumnType_allowedTypesWithModifiers() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES,
                List.of("varchar(100)", "char(10)", "numeric(12, 2)")));

        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE varchar(100);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE varchar(250);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE char(10);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE character(20);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE numeric(12, 2);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE decimal(8, 2);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE text;")).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN comma separated parameterized types WHEN linting THEN keep modifiers with commas together")
    void alterColumnType_allowedTypesCommaSeparatedWithModifiers() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES,
                "varchar(100), char(10), numeric(12, 2)"));

        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE varchar(200);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE char(10);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE numeric(12, 2);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE date;")).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN base type allowlist WHEN SQL uses SQL standard aliases THEN accept parameterized aliases")
    void alterColumnType_allowedTypesAliases() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES, "varchar, char, numeric"));

        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE character varying(100);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE character(10);")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN a TYPE decimal(12, 2);")).isEmpty();
    }

    @Test
    @DisplayName("GIVEN array type allowlist WHEN linting ALTER COLUMN TYPE THEN distinguish arrays from scalars")
    void alterColumnType_arrayTypes() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES, List.of("text[]")));

        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN tags TYPE text[];")).isEmpty();
        assertThat(configured.lint("ALTER TABLE orders ALTER COLUMN tags TYPE text;")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ADD CHECK (total >= 0);|true",
            "ALTER TABLE orders ADD CONSTRAINT ck_total CHECK (total >= 0);|false",
            "ALTER TABLE orders ADD FOREIGN KEY (customer_id) REFERENCES customers (id);|true",
            "ALTER TABLE orders ADD CONSTRAINT fk_customer FOREIGN KEY (customer_id) REFERENCES customers (id);|false",
            "ALTER TABLE orders ADD UNIQUE (order_number);|true",
            "ALTER TABLE orders ADD PRIMARY KEY (id);|true",
            "ALTER TABLE orders ADD EXCLUDE USING gist (period WITH &&);|true",
            "ALTER TABLE orders ADD COLUMN total numeric;|false",
            "ALTER TABLE orders ADD CHECK (a > 0), ADD CONSTRAINT ck_b CHECK (b > 0);|true",
            "SELECT 'ALTER TABLE orders ADD CHECK (total >= 0)';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting unnamed constraints THEN detect ALTER TABLE additions without name")
    void unnamedConstraint(String sql, boolean expected) {
        List<ScriptLint> findings = unnamedConstraint.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("without explicit name");
        }
        assertThat(unnamedConstraint.getId()).isEqualTo(UnnamedConstraintLinter.ID);
        assertThat(unnamedConstraint.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @Test
    @DisplayName("GIVEN unnamed constraint in CREATE TABLE WHEN default THEN ignore")
    void unnamedConstraint_createTableDefault() {
        assertThat(unnamedConstraint.lint(
                "CREATE TABLE orders (id int PRIMARY KEY, customer_id int, CHECK (id > 0));")).isEmpty();
    }

    @Test
    @DisplayName("GIVEN checkCreateTable enabled WHEN linting CREATE TABLE THEN report only table-level unnamed constraints")
    void unnamedConstraint_createTableEnabled() {
        UnnamedConstraintLinter configured = new UnnamedConstraintLinter();
        configured.configure(Map.of(UnnamedConstraintLinter.CONFIG_CHECK_CREATE_TABLE, true));

        assertThat(configured.lint("CREATE TABLE orders (id int PRIMARY KEY, total numeric);")).isEmpty();
        assertThat(configured.lint("CREATE TABLE named (id int, CONSTRAINT ck CHECK (id > 0));")).isEmpty();
        assertThat(configured.lint(
                "CREATE TABLE unnamed (id int, CHECK (id > 0), FOREIGN KEY (id) REFERENCES other (id));"))
                .hasSize(2);
    }

}
