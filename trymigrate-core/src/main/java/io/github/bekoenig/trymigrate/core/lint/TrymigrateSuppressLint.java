package io.github.bekoenig.trymigrate.core.lint;

import java.lang.annotation.*;

/**
 * Suppresses specific lints locally for all migration versions or a single explicit migration step.
 * <p>
 * This annotation is used to "allowlist" certain schema violations that would otherwise trigger
 * a quality gate failure via {@link TrymigrateVerifyLints}. Unlike {@link TrymigrateExcludeLint},
 * these lints are <b>not</b> removed; they still appear in HTML reports and are available
 * in the injected {@link schemacrawler.tools.lint.Lints} parameter for further manual assertion.
 * <p>
 * <b>Note:</b> The Flyway migration history table is explicitly excluded by default and does not require
 * suppression.
 * <p>
 * <b>Verification Points and Multiple Tests:</b>
 * Quality gate verification is only performed the <b>first time</b> a migration version is
 * reached (based on test execution order). If you have multiple tests for the same target
 * version (e.g., to verify different data scenarios), you only need to apply this annotation
 * to the first test method. Applying it to subsequent tests for the same version will have
 * no effect, as the quality gate has already been verified for this version.
 * <p>
 * <b>Regex Support:</b>
 * Both {@link #linterId()} and {@link #objectName()} support regular expressions.
 * <p>
 * <b>Version-Scoped Allowances:</b>
 * By default, {@link #version()} is {@value #ANY_VERSION} and the allowance matches every
 * migration version. In the default {@link TrymigrateVerificationScope#TEST_TARGET} scope this
 * is the target version of the test method. With
 * {@link TrymigrateVerificationScope#EVERY_MIGRATION}, a wildcard allowance also covers every
 * intermediate migration step. Set {@link #version()} to a concrete version to bind the
 * allowance to exactly that step; repeat the annotation to tolerate a lint at several steps.
 * Version-scoped allowances require the quality gate to verify every migration, see
 * {@link TrymigrateVerificationScope#EVERY_MIGRATION}.
 * <p>
 * A version-scoped allowance is strictly limited to the named migration step: if the tolerated
 * lint still exists at the next verification point, the allowance has expired and the quality
 * gate fails. Each version must lie within the migration step of the test method, otherwise the
 * annotation is rejected as misuse.
 * <p>
 * <b>Example:</b>
 * <pre>{@code
 * @Test
 * @TrymigrateWhenTarget("1.1")
 * @TrymigrateSuppressLint(linterId = "LinterTableWithNoRemarks", objectName = "legacy_.*")
 * void should_MigrateLegacyTables(Catalog catalog, Lints lints) {
 *     // Lints for legacy_tables will not fail the test, but remain in 'lints'
 *     SchemaCrawlerAssertions.assertThat(catalog).table("legacy_user").isNotNull();
 * }
 *
 * @Test
 * @TrymigrateWhenTarget("latest")
 * @TrymigrateSuppressLint(
 *         version = "1",
 *         linterId = "LinterTableWithNoPrimaryKey",
 *         objectName = "legacy_.*")
 * void should_ApplyAllMigrations(Catalog catalog) { ... }
 * }</pre>
 *
 * @see TrymigrateVerifyLints
 * @see TrymigrateVerificationScope
 * @see TrymigrateExcludeLint
 */
@Target({ElementType.ANNOTATION_TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Repeatable(TrymigrateSuppressLint.TrymigrateSuppressLints.class)
public @interface TrymigrateSuppressLint {

    /**
     * Wildcard value for {@link #version()} that matches every migration version.
     */
    String ANY_VERSION = "*";

    /**
     * The migration version this allowance applies to.
     * <p>
     * Defaults to {@value #ANY_VERSION}, which matches every migration version. In the default
     * {@link TrymigrateVerificationScope#TEST_TARGET} scope this is the target version of the
     * test method; with {@link TrymigrateVerificationScope#EVERY_MIGRATION} it also covers every
     * intermediate migration step.
     * <p>
     * A concrete value names exactly one migration step, for example {@code "1"} tolerates the
     * lint at the verification point after V1. To tolerate a lint at several steps, repeat the
     * annotation. A version-scoped allowance requires
     * {@link TrymigrateVerificationScope#EVERY_MIGRATION} and must lie within the migration step
     * of the test method.
     *
     * @return migration version this allowance applies to, or {@value #ANY_VERSION} to match
     *         every version
     */
    String version() default ANY_VERSION;

    /**
     * The ID of the linter to suppress.
     * <p>
     * Supports regular expressions. Defaults to {@code ".*"} (match all linters).
     *
     * @return linter ID pattern
     */
    String linterId() default ".*";

    /**
     * The name of the database object (e.g., table or column) to suppress.
     * <p>
     * Supports regular expressions. Defaults to {@code ".*"} (match all objects).
     *
     * @return object name pattern
     */
    String objectName() default ".*";

    /**
     * Meta annotation to add support for repeatable usage of {@link TrymigrateSuppressLint}.
     */
    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @Documented
    @interface TrymigrateSuppressLints {

        TrymigrateSuppressLint[] value();

    }

}
