package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AdditionalLintersTest {
    private final ConstraintWithoutUsingIndexLinter constraintUsingIndex =
            new ConstraintWithoutUsingIndexLinter();
    private final VolatileDefaultLinter volatileDefault = new VolatileDefaultLinter();
    private final BanMoneyTypeLinter moneyType = new BanMoneyTypeLinter();
    private final BanCharFieldLinter charField = new BanCharFieldLinter();
    private final PreferIdentityLinter preferIdentity = new PreferIdentityLinter();
    private final DisableTriggerLinter disableTrigger = new DisableTriggerLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ADD CONSTRAINT pk_orders PRIMARY KEY (id);|true",
            "ALTER TABLE orders ADD PRIMARY KEY (id);|true",
            "ALTER TABLE orders ADD CONSTRAINT uq_orders_number UNIQUE (order_number);|true",
            "ALTER TABLE orders ADD UNIQUE (customer_id, order_number);|true",
            "ALTER TABLE orders ADD CONSTRAINT uq_orders UNIQUE NULLS NOT DISTINCT (customer_id);|true",
            "ALTER TABLE orders ADD CONSTRAINT pk_orders PRIMARY KEY USING INDEX ux_orders_id;|false",
            "ALTER TABLE orders ADD CONSTRAINT uq_orders_number UNIQUE USING INDEX ux_orders_number;|false",
            "ALTER TABLE orders ADD CONSTRAINT ck_total CHECK (total >= 0);|false",
            "ALTER TABLE orders ADD CONSTRAINT fk_customer FOREIGN KEY (customer_id) REFERENCES customers (id);|false",
            "CREATE TABLE orders (id bigint PRIMARY KEY, code text UNIQUE);|false",
            "SELECT 'ALTER TABLE orders ADD UNIQUE (code)';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting PostgreSQL PK/UNIQUE constraints THEN require USING INDEX")
    void constraintWithoutUsingIndex(String sql, boolean expected) {
        List<ScriptLint> findings = constraintUsingIndex.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("USING INDEX");
        }
        assertThat(constraintUsingIndex.getId()).isEqualTo(ConstraintWithoutUsingIndexLinter.ID);
        assertThat(constraintUsingIndex.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN multi-action ALTER TABLE WHEN linting THEN report each inline index constraint")
    void constraintWithoutUsingIndex_multipleActions() {
        List<ScriptLint> findings = constraintUsingIndex.lint(
                "ALTER TABLE orders ADD CONSTRAINT pk PRIMARY KEY (id), "
                        + "ADD CONSTRAINT uq UNIQUE USING INDEX ux_orders, "
                        + "ADD CONSTRAINT uq2 UNIQUE (code);");

        assertThat(findings).hasSize(2);
    }

    @Test
    @DisplayName("GIVEN volatile default on existing table WHEN linting script THEN report")
    void volatileDefault_existingTable() {
        List<ScriptLint> findings = volatileDefault.lint(List.of(
                "ALTER TABLE customers ADD COLUMN token uuid DEFAULT gen_random_uuid();",
                "ALTER TABLE customers ADD COLUMN seed double precision DEFAULT random();",
                "ALTER TABLE customers ADD COLUMN created_on timestamptz DEFAULT clock_timestamp();",
                "ALTER TABLE customers ADD COLUMN seq bigint DEFAULT nextval('customer_seq');",
                "ALTER TABLE customers ADD COLUMN token2 uuid DEFAULT (gen_random_uuid());",
                "ALTER TABLE customers ADD COLUMN token3 uuid DEFAULT pg_catalog.gen_random_uuid();"));

        assertThat(findings).hasSize(6);
        assertThat(findings.get(0).message()).contains("token").contains("volatile").contains("rewrites");
        assertThat(volatileDefault.getId()).isEqualTo(VolatileDefaultLinter.ID);
        assertThat(volatileDefault.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN stable defaults and new tables WHEN linting volatile defaults THEN accept")
    void volatileDefault_safeCases() {
        assertThat(volatileDefault.lint(List.of(
                "CREATE TABLE new_customers (token uuid DEFAULT gen_random_uuid());",
                "CREATE LOCAL TEMPORARY TABLE tmp_customers (id int);",
                "ALTER TABLE new_customers ADD COLUMN seed double precision DEFAULT random();",
                "ALTER TABLE tmp_customers ADD COLUMN token uuid DEFAULT gen_random_uuid();")))
                .isEmpty();
        assertThat(volatileDefault.lint(List.of(
                "ALTER TABLE customers ADD COLUMN created_at timestamptz DEFAULT now();",
                "ALTER TABLE customers ADD COLUMN ratio double precision DEFAULT 0.5;",
                "ALTER TABLE customers ADD COLUMN label text DEFAULT 'random()';",
                "ALTER TABLE customers ADD COLUMN score int DEFAULT 0 CHECK (random() > 0);",
                "ALTER TABLE customers ALTER COLUMN token SET DEFAULT gen_random_uuid();",
                "ALTER TABLE customers ADD CONSTRAINT ck CHECK (random() > 0);")))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN leading comment before ALTER TABLE WHEN linting volatile default THEN report")
    void volatileDefault_leadingComment() {
        List<ScriptLint> findings = volatileDefault.lint(List.of(
                "-- add random token\nALTER TABLE customers ADD COLUMN token uuid DEFAULT gen_random_uuid();"));

        assertThat(findings).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN multiple ADD COLUMN actions WHEN linting volatile defaults THEN report each")
    void volatileDefault_multipleActions() {
        List<ScriptLint> findings = volatileDefault.lint(List.of(
                "ALTER TABLE customers ADD COLUMN a int DEFAULT random(), "
                        + "ADD COLUMN b uuid DEFAULT uuid_generate_v4();"));

        assertThat(findings).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE invoices (id bigint, amount money);|true",
            "CREATE TABLE invoices (id bigint, amount money NOT NULL);|true",
            "CREATE TABLE invoices (id bigint, amount pg_catalog.money);|true",
            "ALTER TABLE invoices ADD COLUMN fee money;|true",
            "ALTER TABLE invoices ALTER COLUMN amount TYPE money;|true",
            "ALTER TABLE invoices ALTER COLUMN amount SET DATA TYPE money;|true",
            "CREATE TABLE invoices (id bigint, amount numeric(12, 2));|false",
            "CREATE TABLE money (id bigint);|false",
            "CREATE TABLE invoices (money text);|false",
            "ALTER TABLE invoices ADD CONSTRAINT ck CHECK (amount::money > 0);|false",
            "SELECT 'money';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting PostgreSQL money type THEN flag type usages")
    void banMoneyType(String sql, boolean expected) {
        List<ScriptLint> findings = moneyType.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("money").contains("numeric");
        }
        assertThat(moneyType.getId()).isEqualTo(BanMoneyTypeLinter.ID);
        assertThat(moneyType.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @Test
    @DisplayName("GIVEN CREATE TABLE with two money columns WHEN linting THEN report both")
    void banMoneyType_multipleColumns() {
        assertThat(moneyType.lint("CREATE TABLE invoices (amount money, fee money);")).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE countries (code char(2));|true",
            "CREATE TABLE countries (code character(2));|true",
            "CREATE TABLE countries (code char);|true",
            "CREATE TABLE countries (code pg_catalog.char(2));|true",
            "ALTER TABLE countries ADD COLUMN code character(2);|true",
            "ALTER TABLE countries ALTER COLUMN code TYPE char(2);|true",
            "CREATE TABLE countries (code varchar(2));|false",
            "CREATE TABLE countries (code character varying(2));|false",
            "CREATE TABLE countries (code text);|false",
            "CREATE TABLE char (id int);|false",
            "CREATE TABLE countries (char text);|false",
            "SELECT 'char(2)';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting fixed-length char columns THEN flag char types")
    void banCharField(String sql, boolean expected) {
        List<ScriptLint> findings = charField.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("varchar");
        }
        assertThat(charField.getId()).isEqualTo(BanCharFieldLinter.ID);
        assertThat(charField.getSeverity()).isEqualTo(LintSeverity.low);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE orders (id serial PRIMARY KEY);|true",
            "CREATE TABLE orders (id bigserial);|true",
            "CREATE TABLE orders (id smallserial);|true",
            "CREATE TABLE orders (id pg_catalog.serial);|true",
            "ALTER TABLE orders ADD COLUMN legacy_id bigserial;|true",
            "ALTER TABLE orders ALTER COLUMN id TYPE serial;|true",
            "CREATE TABLE orders (id bigint GENERATED BY DEFAULT AS IDENTITY);|false",
            "CREATE TABLE orders (id bigint);|false",
            "CREATE SEQUENCE serial;|false",
            "CREATE TABLE orders (serial text);|false",
            "SELECT 'serial';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting PostgreSQL serial columns THEN prefer identity")
    void preferIdentity(String sql, boolean expected) {
        List<ScriptLint> findings = preferIdentity.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("IDENTITY").contains("serial");
        }
        assertThat(preferIdentity.getId()).isEqualTo(PreferIdentityLinter.ID);
        assertThat(preferIdentity.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @Test
    @DisplayName("GIVEN CREATE TABLE with multiple serial columns WHEN linting THEN report both")
    void preferIdentity_multipleColumns() {
        assertThat(preferIdentity.lint("CREATE TABLE t (id serial, legacy_id bigserial);")).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders DISABLE TRIGGER trg_orders_audit;|true",
            "ALTER TABLE orders DISABLE TRIGGER USER;|true",
            "ALTER TABLE IF EXISTS orders DISABLE TRIGGER ALL;|true",
            "ALTER TABLE orders ADD COLUMN note text, DISABLE TRIGGER trg_orders_audit;|true",
            "ALTER TABLE orders ENABLE TRIGGER trg_orders_audit;|false",
            "ALTER TABLE orders DISABLE ROW LEVEL SECURITY;|false",
            "CREATE TRIGGER trg AFTER UPDATE ON orders FOR EACH ROW EXECUTE FUNCTION f();|false",
            "SELECT 'ALTER TABLE orders DISABLE TRIGGER trg_orders_audit';|false",
            "-- ALTER TABLE orders DISABLE TRIGGER trg_orders_audit\\nSELECT 1;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting DISABLE TRIGGER THEN flag disabled triggers")
    void disableTrigger(String sql, boolean expected) {
        List<ScriptLint> findings = disableTrigger.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(disableTrigger.getId()).isEqualTo(DisableTriggerLinter.ID);
        assertThat(disableTrigger.getSeverity()).isEqualTo(LintSeverity.high);
    }
}
