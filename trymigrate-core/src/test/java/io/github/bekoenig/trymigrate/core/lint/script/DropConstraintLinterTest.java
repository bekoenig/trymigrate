package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DropConstraintLinterTest {

    private final DropConstraintLinter dropConstraint = new DropConstraintLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders DROP CONSTRAINT fk_orders_customer;|true",
            "ALTER TABLE orders DROP CONSTRAINT IF EXISTS ck_total CASCADE;|true",
            "ALTER TABLE IF EXISTS orders DROP CONSTRAINT ck_total;|true",
            "ALTER TABLE app.orders DROP CONSTRAINT ck_total;|true",
            "ALTER DOMAIN positive_integer DROP CONSTRAINT positive_integer_check;|true",
            "ALTER TABLE orders DROP PRIMARY KEY;|true",
            "ALTER TABLE orders DROP FOREIGN KEY fk_orders_customer;|true",
            "ALTER TABLE orders DROP CHECK ck_total;|true",
            "ALTER TABLE orders ADD CONSTRAINT ck CHECK (total >= 0);|false",
            "ALTER TABLE orders DROP COLUMN phone;|false",
            "ALTER TABLE orders ALTER COLUMN phone DROP NOT NULL;|false",
            "ALTER TABLE orders ALTER COLUMN id DROP DEFAULT;|false",
            "SELECT 'ALTER TABLE orders DROP CONSTRAINT ck_total';|false",
            "-- ALTER TABLE orders DROP CONSTRAINT ck_total\\nSELECT 1;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting DROP CONSTRAINT THEN detect constraint removal")
    void dropConstraint(String sql, boolean expected) {
        List<ScriptLint> findings = dropConstraint.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        if (expected) {
            assertThat(findings.get(0).message()).contains("DROP");
        }
        assertThat(dropConstraint.getId()).isEqualTo(DropConstraintLinter.ID);
        assertThat(dropConstraint.getSeverity()).isEqualTo(LintSeverity.high);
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

}
