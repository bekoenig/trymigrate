package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AdditionalCoreScriptLintersTest {

    private final DropNotNullLinter dropNotNull = new DropNotNullLinter();
    private final DropDefaultLinter dropDefault = new DropDefaultLinter();
    private final RenameOtherObjectLinter renameOtherObject = new RenameOtherObjectLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE customers ALTER COLUMN email DROP NOT NULL;|true",
            "ALTER TABLE customers ALTER email DROP NOT NULL;|true",
            "ALTER TABLE app.customers ALTER COLUMN \"Email\" DROP NOT NULL;|true",
            "ALTER DOMAIN positive_amount DROP NOT NULL;|true",
            "ALTER TABLE customers ALTER COLUMN email SET NOT NULL;|false",
            "ALTER TABLE customers DROP COLUMN email;|false",
            "CREATE TABLE customers (email text NOT NULL);|false",
            "SELECT 'ALTER TABLE customers ALTER COLUMN email DROP NOT NULL';|false",
            "-- ALTER TABLE customers ALTER COLUMN email DROP NOT NULL\\nSELECT 1;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting DROP NOT NULL THEN detect relaxed nullability")
    void dropNotNull(String sql, boolean expected) {
        List<ScriptLint> findings = dropNotNull.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("DROP NOT NULL");
        }
        assertThat(dropNotNull.getId()).isEqualTo(DropNotNullLinter.ID);
        assertThat(dropNotNull.getSeverity()).isEqualTo(LintSeverity.high);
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
    @DisplayName("GIVEN quoted schema-qualified table WHEN dropping NOT NULL THEN strip layout whitespace")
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
            "ALTER TABLE app.customers ALTER COLUMN status DROP DEFAULT;|true",
            "ALTER DOMAIN order_state DROP DEFAULT;|true",
            "ALTER TABLE customers ALTER COLUMN status SET DEFAULT 'new';|false",
            "ALTER TABLE customers DROP COLUMN status;|false",
            "CREATE TABLE customers (status text DEFAULT 'new');|false",
            "SELECT 'ALTER TABLE customers ALTER COLUMN status DROP DEFAULT';|false",
            "-- ALTER TABLE customers ALTER COLUMN status DROP DEFAULT\\nSELECT 1;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting DROP DEFAULT THEN detect changed insert behavior")
    void dropDefault(String sql, boolean expected) {
        List<ScriptLint> findings = dropDefault.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("DROP DEFAULT");
        }
        assertThat(dropDefault.getId()).isEqualTo(DropDefaultLinter.ID);
        assertThat(dropDefault.getSeverity()).isEqualTo(LintSeverity.medium);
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
            "ALTER INDEX ux_orders_number RENAME TO ux_orders_order_number;|true",
            "ALTER MATERIALIZED VIEW mv_orders RENAME TO mv_current_orders;|true",
            "ALTER VIEW v_orders RENAME TO v_current_orders;|true",
            "ALTER SEQUENCE seq_orders RENAME TO seq_order_numbers;|true",
            "ALTER TYPE order_state RENAME TO order_status;|true",
            "ALTER TRIGGER trg_orders_audit ON orders RENAME TO trg_orders_history;|true",
            "ALTER POLICY orders_owner ON orders RENAME TO orders_tenant;|true",
            "ALTER FUNCTION archive_orders() RENAME TO archive_orders_v2;|true",
            "ALTER TABLE customers RENAME TO clients;|false",
            "ALTER TABLE customers RENAME COLUMN email TO email_address;|false",
            "ALTER INDEX ux_orders_number SET (fillfactor = 80);|false",
            "CREATE INDEX idx_orders_number ON orders (order_number);|false",
            "SELECT 'ALTER INDEX ux_orders_number RENAME TO ux_orders_order_number';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting non-table renames THEN detect breaking schema renames")
    void renameOtherObject(String sql, boolean expected) {
        List<ScriptLint> findings = renameOtherObject.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("RENAME");
        }
        assertThat(renameOtherObject.getId()).isEqualTo(RenameOtherObjectLinter.ID);
        assertThat(renameOtherObject.getSeverity()).isEqualTo(LintSeverity.medium);
    }

}
