package io.github.bekoenig.trymigrate.core.lint;

import java.lang.annotation.*;

/**
 * Suppresses accepted lints for the quality gate, as listed in a suppression file.
 * <p>
 * The suppression file is a YAML classpath resource structured by migration version. Each entry applies
 * only to lints introduced in that version. Like {@link TrymigrateSuppressLint}, suppressed catalog lints
 * remain visible in reports and in the injected {@link schemacrawler.tools.lint.Lints} parameter.
 * <p>
 * <b>File Format:</b>
 * <pre>{@code
 * "1.0":
 *   catalog:
 *     - linterId: schemacrawler.tools.linter.LinterForeignKeyWithNoIndexes
 *       objectName: public\.orders
 *   script:
 *     - linterId: io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter
 * "1.1":
 *   catalog:
 *     - linterId: schemacrawler.tools.linter.LinterTableWithNoRemarks
 *       objectName: public\.legacy_.*
 * }</pre>
 * Catalog entries use {@code linterId} and {@code objectName} regular expressions, with the same
 * meaning as in {@link TrymigrateSuppressLint}. {@code objectName} defaults to {@code ".*"}.
 * Script entries are listed under {@code script} and only use {@code linterId}. When the suppression
 * file exists, matching script and statement linters are skipped for the listed migration version;
 * while a missing file is being generated, all script and statement linters still execute so their
 * findings can be written.
 * <p>
 * <b>Generation:</b>
 * If the resource does not exist, the test fails and a suppression file containing all lints that would
 * fail the quality gate is written to {@code target/trymigrate-suppress-all/<value>}. Review it, fix what
 * should be fixed, remove those entries and copy the file to your test resources. Test methods without lints
 * exceeding the quality threshold pass and generate nothing. To regenerate the
 * suppression file, delete the resource and run the test again.
 * <p>
 * Has no effect without {@link TrymigrateVerifyLints}.
 * <p>
 * <b>Example:</b>
 * <pre>{@code
 * @Trymigrate
 * @TrymigrateVerifyLints(failOn = LintSeverity.medium)
 * @TrymigrateSuppressAll("trymigrate/order-schema.suppressions.yml")
 * class OrderSchemaTest {
 *
 *     @Test
 *     @TrymigrateWhenTarget("latest")
 *     void should_MigrateToLatest(Catalog catalog) {
 *         // only lints not listed in the suppression file fail the test
 *     }
 * }
 * }</pre>
 *
 * @see TrymigrateSuppressLint
 * @see TrymigrateExcludeLint
 * @see TrymigrateVerifyLints
 */
@Target({ElementType.ANNOTATION_TYPE, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
public @interface TrymigrateSuppressAll {

    /**
     * Classpath location of the suppression file, e.g. {@code "trymigrate/order-schema.suppressions.yml"}.
     *
     * @return classpath resource path
     */
    String value();

}
