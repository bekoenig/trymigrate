package io.github.bekoenig.trymigrate.core.internal.migrate;

import io.github.bekoenig.trymigrate.core.internal.lint.LintPattern;
import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerificationScope;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MigrateProcessorTest {

    private static final LintPatterns PATTERNS = new LintPatterns(
            List.of(new LintPattern("my.linter", "my_table")));

    @Test
    @DisplayName("GIVEN no versioned allowances WHEN validating THEN accept any scope")
    void shouldAcceptEmptyAllowances() {
        // WHEN / THEN
        assertThatCode(() -> MigrateProcessor.validateVersionedAllowances(
                TrymigrateVerificationScope.TEST_TARGET,
                MigrationVersion.EMPTY,
                MigrationVersion.LATEST,
                Map.of()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN versioned allowances without every-migration scope WHEN validating THEN reject")
    void shouldRejectVersionedAllowancesOutsideEveryMigrationScope() {
        // WHEN / THEN
        assertThatThrownBy(() -> MigrateProcessor.validateVersionedAllowances(
                TrymigrateVerificationScope.TEST_TARGET,
                MigrationVersion.EMPTY,
                MigrationVersion.fromVersion("2"),
                Map.of(MigrationVersion.fromVersion("1"), PATTERNS)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("EVERY_MIGRATION");
    }

    @Test
    @DisplayName("GIVEN a version inside the migration step WHEN validating THEN accept")
    void shouldAcceptVersionInsideMigrationStep() {
        // WHEN / THEN
        assertThatCode(() -> MigrateProcessor.validateVersionedAllowances(
                TrymigrateVerificationScope.EVERY_MIGRATION,
                MigrationVersion.fromVersion("1"),
                MigrationVersion.fromVersion("3"),
                Map.of(MigrationVersion.fromVersion("2"), PATTERNS)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN a version at the start of the migration step WHEN validating THEN reject")
    void shouldRejectVersionAtStartOfMigrationStep() {
        // WHEN / THEN
        assertThatThrownBy(() -> MigrateProcessor.validateVersionedAllowances(
                TrymigrateVerificationScope.EVERY_MIGRATION,
                MigrationVersion.fromVersion("1"),
                MigrationVersion.fromVersion("3"),
                Map.of(MigrationVersion.fromVersion("1"), PATTERNS)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("does not apply to this migration step");
    }

    @Test
    @DisplayName("GIVEN a version beyond the migration step WHEN validating THEN reject")
    void shouldRejectVersionBeyondMigrationStep() {
        // WHEN / THEN
        assertThatThrownBy(() -> MigrateProcessor.validateVersionedAllowances(
                TrymigrateVerificationScope.EVERY_MIGRATION,
                MigrationVersion.EMPTY,
                MigrationVersion.fromVersion("2"),
                Map.of(MigrationVersion.fromVersion("3"), PATTERNS)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("does not apply to this migration step");
    }

}
