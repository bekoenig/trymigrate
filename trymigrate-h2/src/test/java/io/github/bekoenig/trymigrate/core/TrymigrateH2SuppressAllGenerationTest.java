package io.github.bekoenig.trymigrate.core;

import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressAll;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerifyLints;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateRegisterPlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateFlywayCustomizer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.platform.testkit.engine.EngineTestKit;
import schemacrawler.tools.lint.LintSeverity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;
import static org.junit.platform.testkit.engine.EventConditions.event;
import static org.junit.platform.testkit.engine.EventConditions.finishedWithFailure;
import static org.junit.platform.testkit.engine.TestExecutionResultConditions.instanceOf;
import static org.junit.platform.testkit.engine.TestExecutionResultConditions.message;

class TrymigrateH2SuppressAllGenerationTest {

    private static final String PROPERTY_BASEDIR = "trymigrate.suppress-all.basedir";

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        System.setProperty(PROPERTY_BASEDIR, tempDir.toString());
    }

    @AfterEach
    void tearDown() {
        System.clearProperty(PROPERTY_BASEDIR);
    }

    @Test
    @DisplayName("GIVEN a missing suppression file WHEN migrated THEN the test fails and the suppression file is generated")
    void missingSuppressionFile() throws IOException {
        // WHEN
        EngineTestKit.engine("junit-jupiter")
                .selectors(selectClass(MissingSuppressionFile.class))
                .execute()
                .testEvents()
                .assertThatEvents()
                .haveExactly(1, event(finishedWithFailure(
                        instanceOf(AssertionError.class),
                        message(m -> m.contains("'suppress-all/missing.suppressions.yml'")
                                && m.contains("was not found on the classpath")))));

        // THEN
        Path suppressionFile = tempDir.resolve("trymigrate-suppress-all/suppress-all/missing.suppressions.yml");
        assertThat(suppressionFile).exists();
        assertThat(Files.readString(suppressionFile))
                .contains("\"1.0\":")
                .contains("linterId: schemacrawler.tools.linter.LinterTableWithBadlyNamedColumns")
                .contains("objectName: SUPPRESSALLGEN\\.EXAMPLE_SCHEMA\\.TAB1");
    }

    @Trymigrate
    @TrymigrateVerifyLints(failOn = LintSeverity.medium)
    @TrymigrateSuppressAll("suppress-all/missing.suppressions.yml")
    static class MissingSuppressionFile {

        @TrymigrateRegisterPlugin
        private final TrymigrateFlywayCustomizer flywayCustomizer = configuration -> configuration
                .defaultSchema("EXAMPLE_SCHEMA")
                .dataSource("jdbc:h2:mem:suppressallgen;DB_CLOSE_DELAY=-1", null, null)
                .locations("classpath:db/migration/example/h2");

        @Test
        @TrymigrateWhenTarget("1.0")
        void initial() {
        }

    }

}
