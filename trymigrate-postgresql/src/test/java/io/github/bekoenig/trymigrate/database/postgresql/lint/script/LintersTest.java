package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LintersTest {
    private final CreateIndexWithoutConcurrentlyLinter createIndex = new CreateIndexWithoutConcurrentlyLinter();
    private final ConstraintWithoutNotValidLinter constraint = new ConstraintWithoutNotValidLinter();
    private final JsonInsteadOfJsonbLinter json = new JsonInsteadOfJsonbLinter();
    private final TimestampWithoutTimeZoneLinter timestamp = new TimestampWithoutTimeZoneLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE INDEX idx_t_c ON t (c);|true",
            "CREATE UNIQUE INDEX idx_t_c ON t (c);|true",
            "CREATE INDEX IF NOT EXISTS idx_t_c ON t (c);|true",
            "CREATE INDEX CONCURRENTLY idx_t_c ON t (c);|false",
            "CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS idx_t_c ON t (c);|false",
            "CREATE TABLE t (id int);|false",
            "SELECT 'CREATE INDEX idx_t_c ON t (c)';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting PostgreSQL CREATE INDEX THEN require CONCURRENTLY")
    void createIndexWithoutConcurrently(String sql, boolean expected) {
        List<ScriptLint> findings = createIndex.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(createIndex.getId()).isEqualTo(CreateIndexWithoutConcurrentlyLinter.ID);
        assertThat(createIndex.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders ADD CONSTRAINT fk FOREIGN KEY (c) REFERENCES t (id);|true",
            "ALTER TABLE orders ADD FOREIGN KEY (c) REFERENCES t (id);|true",
            "ALTER TABLE orders ADD CONSTRAINT ck CHECK (x > 0);|true",
            "ALTER TABLE orders ADD CHECK (x > 0);|true",
            "ALTER TABLE orders ADD CONSTRAINT fk FOREIGN KEY (c) REFERENCES t (id) NOT VALID;|false",
            "ALTER TABLE orders ADD CONSTRAINT ck CHECK (x > 0) NOT VALID;|false",
            "ALTER TABLE orders ADD CONSTRAINT uq UNIQUE (x);|false",
            "ALTER TABLE orders ALTER COLUMN x TYPE int;|false",
            "CREATE TABLE t (id int, CONSTRAINT ck CHECK (id > 0));|false",
            "SELECT 'ALTER TABLE orders ADD CONSTRAINT ck CHECK (x > 0)';|false",
    })
    @DisplayName("GIVEN SQL WHEN linting PostgreSQL FK/CHECK constraints THEN require NOT VALID")
    void constraintWithoutNotValid(String sql, boolean expected) {
        List<ScriptLint> findings = constraint.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(constraint.getId()).isEqualTo(ConstraintWithoutNotValidLinter.ID);
        assertThat(constraint.getSeverity()).isEqualTo(LintSeverity.high);
    }

    @Test
    @DisplayName("GIVEN multiple constraint actions WHEN linting THEN report each unsafe constraint")
    void constraintWithoutNotValid_multipleActions() {
        List<ScriptLint> findings = constraint.lint(
                "ALTER TABLE orders ADD CONSTRAINT ck CHECK (x > 0), "
                        + "ADD CONSTRAINT fk FOREIGN KEY (c) REFERENCES t (id) NOT VALID, "
                        + "ADD CONSTRAINT ck2 CHECK (y > 0);");

        assertThat(findings).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE t (payload json);|true",
            "ALTER TABLE t ADD COLUMN payload json;|true",
            "ALTER TABLE t ADD COLUMN payload jsonb;|false",
            "CREATE TABLE t (payload jsonb DEFAULT '{}'::jsonb);|false",
            "CREATE TABLE t (json_data jsonb);|false",
            "SELECT 'json'::text;|false",
            "SELECT data->>'json' FROM t;|false",
    })
    @DisplayName("GIVEN SQL WHEN linting PostgreSQL JSON types THEN prefer jsonb")
    void jsonInsteadOfJsonb(String sql, boolean expected) {
        List<ScriptLint> findings = json.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(json.getId()).isEqualTo(JsonInsteadOfJsonbLinter.ID);
        assertThat(json.getSeverity()).isEqualTo(LintSeverity.medium);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE t (created_at timestamp);|true",
            "CREATE TABLE t (created_at timestamp(6));|true",
            "CREATE TABLE t (created_at timestamp without time zone);|true",
            "CREATE TABLE t (created_at timestamp(6) without time zone);|true",
            "CREATE TABLE t (created_at timestamp with time zone);|false",
            "CREATE TABLE t (created_at timestamp(6) with time zone);|false",
            "CREATE TABLE t (created_at timestamptz);|false",
            "SELECT now();|false",
    })
    @DisplayName("GIVEN SQL WHEN linting PostgreSQL timestamps THEN require time zone")
    void timestampWithoutTimeZone(String sql, boolean expected) {
        List<ScriptLint> findings = timestamp.lint(sql);

        assertThat(findings).hasSize(expected ? 1 : 0);
        assertThat(timestamp.getId()).isEqualTo(TimestampWithoutTimeZoneLinter.ID);
        assertThat(timestamp.getSeverity()).isEqualTo(LintSeverity.medium);
    }
}
