package io.github.bekoenig.trymigrate.core.internal.lifecycle;

import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressLint;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerificationScope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MigrateInitializerTest {

    @Test
    @DisplayName("GIVEN a versioned suppression with every-migration scope WHEN validating THEN accept")
    void shouldAcceptVersionedSuppressionWithEveryMigrationScope() {
        // WHEN / THEN
        assertThatCode(() -> MigrateInitializer.validateScopeForVersionedSuppressions(
                VersionedSuppressionTest.class,
                TrymigrateVerificationScope.EVERY_MIGRATION))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN a versioned suppression with test-target scope WHEN validating THEN reject")
    void shouldRejectVersionedSuppressionWithTestTargetScope() {
        // WHEN / THEN
        assertThatThrownBy(() -> MigrateInitializer.validateScopeForVersionedSuppressions(
                VersionedSuppressionTest.class,
                TrymigrateVerificationScope.TEST_TARGET))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("EVERY_MIGRATION");
    }

    @Test
    @DisplayName("GIVEN a plain suppression with test-target scope WHEN validating THEN accept")
    void shouldAcceptPlainSuppressionWithTestTargetScope() {
        // WHEN / THEN
        assertThatCode(() -> MigrateInitializer.validateScopeForVersionedSuppressions(
                PlainSuppressionTest.class,
                TrymigrateVerificationScope.TEST_TARGET))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("GIVEN a wildcard suppression with test-target scope WHEN validating THEN accept")
    void shouldAcceptWildcardSuppressionWithTestTargetScope() {
        // WHEN / THEN
        assertThatCode(() -> MigrateInitializer.validateScopeForVersionedSuppressions(
                WildcardSuppressionTest.class,
                TrymigrateVerificationScope.TEST_TARGET))
                .doesNotThrowAnyException();
    }

    static class VersionedSuppressionTest {

        @Test
        @TrymigrateSuppressLint(version = "1", linterId = "my.linter", objectName = "my_table")
        void shouldRun() {
        }
    }

    static class PlainSuppressionTest {

        @Test
        @TrymigrateSuppressLint(linterId = "my.linter", objectName = "my_table")
        void shouldRun() {
        }
    }

    static class WildcardSuppressionTest {

        @Test
        @TrymigrateSuppressLint(
                version = TrymigrateSuppressLint.ANY_VERSION,
                linterId = "my.linter",
                objectName = "my_table")
        void shouldRun() {
        }
    }

}
