package io.github.bekoenig.trymigrate.core.lint;

/**
 * Defines at which points of the migration timeline the lint quality gate is evaluated.
 *
 * @see TrymigrateVerifyLints
 * @see TrymigrateSuppressLint#version()
 */
public enum TrymigrateVerificationScope {

    /**
     * Verifies the schema only at the target version of each test method.
     * <p>
     * This is the default. The gate compares the lints of the current test target with the
     * lints of the previous verification point.
     */
    TEST_TARGET,

    /**
     * Verifies the schema after every migration that is applied during a test method.
     * <p>
     * The target version of the test method remains the endpoint of the run. Version-scoped
     * allowances declared via {@link TrymigrateSuppressLint#version()} apply to the
     * verification point of the named migration.
     */
    EVERY_MIGRATION

}
