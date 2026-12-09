package io.github.bekoenig.trymigrate.database.postgresql;

import io.github.bekoenig.assertj.schemacrawler.api.SchemaCrawlerAssertions;
import io.github.bekoenig.trymigrate.core.Trymigrate;
import io.github.bekoenig.trymigrate.core.TrymigrateCleanBefore;
import io.github.bekoenig.trymigrate.core.TrymigrateWhenTarget;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateExcludeLint;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressLint;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerificationScope;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerifyLints;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateRegisterPlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateFlywayCustomizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import schemacrawler.schema.Catalog;
import schemacrawler.tools.lint.LintSeverity;

/**
 * Reference scenario for version-scoped lint allowances.
 * <p>
 * The ten migrations of the guest-registration example are applied in a single test method.
 * With {@link TrymigrateVerificationScope#EVERY_MIGRATION} every migration is a verification
 * point, so the missing primary keys of V1 and V5 have to be tolerated exactly there. Both
 * findings are fixed by the following migration (V2 and V6), so their allowances expire
 * without a gate failure.
 */
@Trymigrate
@TrymigrateVerifyLints(
        failOn = LintSeverity.high,
        scope = TrymigrateVerificationScope.EVERY_MIGRATION)
@TrymigrateExcludeLint(linterId = "schemacrawler.tools.linter.LinterRedundantIndexes")
@TrymigrateExcludeLint(linterId = "schemacrawler.tools.linter.LinterTableWithNoRemarks")
@TrymigrateExcludeLint(linterId = "schemacrawler.tools.linter.LinterTableWithNoSurrogatePrimaryKey")
class ExampleGuestRegistrationLintTest {

    @TrymigrateRegisterPlugin
    private final PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("postgres:17-alpine"));

    @TrymigrateRegisterPlugin
    private final TrymigrateFlywayCustomizer flyway = configuration -> configuration
            .defaultSchema("public")
            .locations("classpath:db/migration/example/guest-registration")
            .cleanDisabled(false);

    @Test
    @TrymigrateCleanBefore
    @TrymigrateWhenTarget("latest")
    // V1 legt nur die Rohstruktur an; V2 ergänzt den Primärschlüssel.
    @TrymigrateSuppressLint(
            version = "1",
            linterId = "schemacrawler.tools.linter.LinterTableWithNoPrimaryKey",
            objectName = "(?i)public\\.guest")
    // V5 legt die Kantinenkosten ohne Schlüssel an; V6 ergänzt ihn.
    @TrymigrateSuppressLint(
            version = "5",
            linterId = "schemacrawler.tools.linter.LinterTableWithNoPrimaryKey",
            objectName = "(?i)public\\.cafeteria_cost")
    @DisplayName("GIVEN the guest-registration migrations WHEN applied to latest THEN tolerate the "
            + "missing primary keys only in V1 and V5")
    void should_applyAllMigrations(Catalog catalog) {
        SchemaCrawlerAssertions.assertThat(catalog)
                .table("public", "guest")
                .column("id").isPartOfPrimaryKey(true);

        SchemaCrawlerAssertions.assertThat(catalog)
                .table("public", "cafeteria_cost")
                .column("id").isPartOfPrimaryKey(true);
    }

}
