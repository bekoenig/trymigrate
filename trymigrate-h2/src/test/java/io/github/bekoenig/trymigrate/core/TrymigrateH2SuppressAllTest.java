package io.github.bekoenig.trymigrate.core;

import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressAll;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerifyLints;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateRegisterPlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateFlywayCustomizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.LintSeverity;
import schemacrawler.tools.lint.Lints;

import static org.assertj.core.api.Assertions.assertThat;

@Trymigrate
@TrymigrateVerifyLints(failOn = LintSeverity.medium)
@TrymigrateSuppressAll("suppress-all/h2-example.suppressions.yml")
class TrymigrateH2SuppressAllTest {

    @TrymigrateRegisterPlugin
    private final TrymigrateFlywayCustomizer flywayCustomizer = configuration -> configuration
            .defaultSchema("EXAMPLE_SCHEMA")
            .dataSource("jdbc:h2:mem:suppressall;DB_CLOSE_DELAY=-1", null, null)
            .locations("classpath:db/migration/example/h2");

    @Test
    @TrymigrateWhenTarget("1.0")
    @DisplayName("GIVEN a suppression file WHEN migrated THEN listed lints pass the quality gate and remain visible")
    void initial(Lints lints) {
        assertThat(lints)
                .anyMatch(x -> x.getLinterId().equals("schemacrawler.tools.linter.LinterTableWithBadlyNamedColumns"));
    }

}
