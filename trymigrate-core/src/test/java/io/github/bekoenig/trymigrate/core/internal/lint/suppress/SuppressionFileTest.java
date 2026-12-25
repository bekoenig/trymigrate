package io.github.bekoenig.trymigrate.core.internal.lint.suppress;

import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.Lint;

import java.io.Serializable;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SuppressionFileTest {

    private static Lint<? extends Serializable> lint(String linterId, String objectName) {
        Lint<? extends Serializable> lint = mock();
        when(lint.getLinterId()).thenReturn(linterId);
        when(lint.getObjectName()).thenReturn(objectName);
        return lint;
    }

    @Test
    @DisplayName("GIVEN a missing resource WHEN loaded THEN return empty")
    void load_missing() {
        // WHEN
        Optional<SuppressionFile> actual = SuppressionFile.load("suppress-all/does-not-exist.yml");

        // THEN
        assertThat(actual).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a valid file WHEN loaded THEN entries apply only to their version")
    void load_valid() {
        // WHEN
        SuppressionFile actual = SuppressionFile.load("suppress-all/valid.yml").orElseThrow();

        // THEN
        Lint<? extends Serializable> lint = lint(
                "schemacrawler.tools.linter.LinterForeignKeyWithNoIndexes", "public.orders");
        assertThat(actual.catalogPatterns(MigrationVersion.fromVersion("1.0")).matches(lint)).isTrue();
        assertThat(actual.catalogPatterns(MigrationVersion.fromVersion("1.10")).matches(lint)).isFalse();
        assertThat(actual.catalogPatterns(MigrationVersion.fromVersion("2.0")).matches(lint)).isFalse();
    }

    @Test
    @DisplayName("GIVEN an unquoted version 1.10 WHEN loaded THEN it is not read as 1.1")
    void load_unquotedVersion() {
        // WHEN
        SuppressionFile actual = SuppressionFile.load("suppress-all/valid.yml").orElseThrow();

        // THEN
        Lint<? extends Serializable> lint = lint(
                "schemacrawler.tools.linter.LinterTableWithNoRemarks", "public.legacy_user");
        assertThat(actual.catalogPatterns(MigrationVersion.fromVersion("1.10")).matches(lint)).isTrue();
        assertThat(actual.catalogPatterns(MigrationVersion.fromVersion("1.1")).matches(lint)).isFalse();
    }

    @Test
    @DisplayName("GIVEN an entry without objectName WHEN loaded THEN any object is matched")
    void load_defaultObjectName() {
        // WHEN
        SuppressionFile actual = SuppressionFile.load("suppress-all/valid.yml").orElseThrow();

        // THEN
        Lint<? extends Serializable> lint = lint(
                "schemacrawler.tools.linter.LinterTableWithNoRemarks", "any.table");
        assertThat(actual.catalogPatterns(MigrationVersion.fromVersion("1.0")).matches(lint)).isTrue();
    }

    @Test
    @DisplayName("GIVEN an empty file WHEN loaded THEN nothing is suppressed")
    void load_empty() {
        // WHEN
        SuppressionFile actual = SuppressionFile.load("suppress-all/empty.yml").orElseThrow();

        // THEN
        assertThat(actual.catalogPatterns(MigrationVersion.fromVersion("1.0")).matches(lint("any", "any")))
                .isFalse();
    }

    @Test
    @DisplayName("GIVEN a script section WHEN loaded THEN it applies to the matching script linter of that version")
    void load_script() {
        // WHEN
        SuppressionFile actual = SuppressionFile.load("suppress-all/valid.yml").orElseThrow();

        // THEN
        assertThat(actual.scriptPatterns(MigrationVersion.fromVersion("1.0"))
                .matches("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter")).isTrue();
        assertThat(actual.scriptPatterns(MigrationVersion.fromVersion("1.0"))
                .matches("io.github.bekoenig.trymigrate.core.lint.script.TruncateLinter")).isFalse();
        assertThat(actual.scriptPatterns(MigrationVersion.fromVersion("1.10"))
                .matches("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter")).isFalse();
    }

    @Test
    @DisplayName("GIVEN a script entry without linterId WHEN loaded THEN fail with version and resource path")
    void load_missingScriptLinterId() {
        assertThatThrownBy(() -> SuppressionFile.load("suppress-all/missing-script-linter-id.yml"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("linterId")
                .hasMessageContaining("'1.0'")
                .hasMessageContaining("suppress-all/missing-script-linter-id.yml");
    }

    @Test
    @DisplayName("GIVEN an unknown section WHEN loaded THEN fail with resource path")
    void load_unknownSection() {
        assertThatThrownBy(() -> SuppressionFile.load("suppress-all/unknown-section.yml"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("suppress-all/unknown-section.yml");
    }

    @Test
    @DisplayName("GIVEN an entry without linterId WHEN loaded THEN fail with version and resource path")
    void load_missingLinterId() {
        assertThatThrownBy(() -> SuppressionFile.load("suppress-all/missing-linter-id.yml"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("linterId")
                .hasMessageContaining("'1.0'")
                .hasMessageContaining("suppress-all/missing-linter-id.yml");
    }

}
