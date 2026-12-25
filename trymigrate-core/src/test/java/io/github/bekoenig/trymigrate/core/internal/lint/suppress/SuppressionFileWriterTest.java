package io.github.bekoenig.trymigrate.core.internal.lint.suppress;

import io.github.bekoenig.trymigrate.core.internal.OutputPathResolver;
import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import schemacrawler.tools.lint.Lint;
import schemacrawler.tools.lint.LintSeverity;

import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SuppressionFileWriterTest {

    private static final String PROPERTY = "trymigrate.test.suppress-all.basedir";

    @TempDir
    Path tempDir;

    private SuppressionFileWriter writer;

    @BeforeEach
    void setUp() {
        System.setProperty(PROPERTY, tempDir.toString());
        writer = new SuppressionFileWriter("trymigrate/test.yml", new OutputPathResolver(PROPERTY, "out"));
    }

    @AfterEach
    void tearDown() {
        System.clearProperty(PROPERTY);
    }

    private static Lint<? extends Serializable> lint(String linterId, String objectName) {
        Lint<? extends Serializable> lint = mock();
        when(lint.getLinterId()).thenReturn(linterId);
        when(lint.getObjectName()).thenReturn(objectName);
        return lint;
    }

    private static SuppressionFile read(Path file) throws IOException {
        try (InputStream inputStream = Files.newInputStream(file)) {
            return SuppressionFile.read(file.toString(), inputStream);
        }
    }

    @Test
    @DisplayName("GIVEN collected lints WHEN written THEN the file suppresses exactly these lints per version")
    void write_roundTrip() throws IOException {
        // GIVEN
        Lint<? extends Serializable> lint10 = lint("schemacrawler.tools.linter.LinterTableWithNoRemarks", "public.orders");
        Lint<? extends Serializable> lint110 = lint("schemacrawler.tools.linter.LinterTableWithNoRemarks", "public.items");
        writer.addCatalogLints(MigrationVersion.fromVersion("1.10"), List.of(lint110));
        writer.addCatalogLints(MigrationVersion.fromVersion("1.0"), List.of(lint10));

        // WHEN
        Path actual = writer.write();

        // THEN
        assertThat(actual).isEqualTo(tempDir.resolve("out").resolve("trymigrate/test.yml"));
        SuppressionFile suppressionFile = read(actual);
        assertThat(suppressionFile.catalogPatterns(MigrationVersion.fromVersion("1.0")).matches(lint10)).isTrue();
        assertThat(suppressionFile.catalogPatterns(MigrationVersion.fromVersion("1.0")).matches(lint110)).isFalse();
        assertThat(suppressionFile.catalogPatterns(MigrationVersion.fromVersion("1.10")).matches(lint110)).isTrue();
        assertThat(suppressionFile.catalogPatterns(MigrationVersion.fromVersion("1.1")).matches(lint110)).isFalse();
        assertThat(suppressionFile.catalogPatterns(MigrationVersion.fromVersion("1.0"))
                .matches(lint("schemacrawler.tools.linter.LinterTableWithNoRemarks", "publicXorders"))).isFalse();
    }

    @Test
    @DisplayName("GIVEN duplicated lints WHEN written THEN only one entry is created and only objectName is escaped")
    void write_duplicatesAndEscaping() throws IOException {
        // GIVEN
        writer.addCatalogLints(MigrationVersion.fromVersion("1.0"), List.of(
                lint("schemacrawler.tools.linter.LinterForeignKeyWithNoIndexes", "public.orders"),
                lint("schemacrawler.tools.linter.LinterForeignKeyWithNoIndexes", "public.orders")));

        // WHEN
        Path actual = writer.write();

        // THEN
        assertThat(Files.readString(actual))
                .containsOnlyOnce("linterId")
                .contains("linterId: schemacrawler.tools.linter.LinterForeignKeyWithNoIndexes")
                .contains("objectName: public\\.orders");
    }

    @Test
    @DisplayName("GIVEN script lints WHEN written THEN the file suppresses them under script and deduplicates")
    void write_scriptLints() throws IOException {
        // GIVEN
        writer.addScriptLints(MigrationVersion.fromVersion("1.0"), List.of(
                new ScriptLintResult("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter", LintSeverity.high,
                        "DROP TABLE", "DROP TABLE legacy;"),
                new ScriptLintResult("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter", LintSeverity.high,
                        "DROP TABLE", "DROP TABLE other;"),
                new ScriptLintResult("io.github.bekoenig.trymigrate.core.lint.script.TruncateLinter", LintSeverity.high,
                        "TRUNCATE", "TRUNCATE t;")));

        // WHEN
        Path actual = writer.write();

        // THEN
        String yaml = Files.readString(actual);
        assertThat(yaml)
                .contains("\"1.0\":")
                .contains("script:")
                .contains("linterId: io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter")
                .contains("linterId: io.github.bekoenig.trymigrate.core.lint.script.TruncateLinter")
                .containsOnlyOnce("linterId: io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter")
                .doesNotContain("catalog:");
        SuppressionFile suppressionFile = read(actual);
        assertThat(suppressionFile.scriptPatterns(MigrationVersion.fromVersion("1.0"))
                .matches("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter")).isTrue();
        assertThat(suppressionFile.scriptPatterns(MigrationVersion.fromVersion("1.0"))
                .matches("io.github.bekoenig.trymigrate.core.lint.script.TruncateLinter")).isTrue();
        assertThat(suppressionFile.scriptPatterns(MigrationVersion.fromVersion("1.0"))
                .matches("io.github.bekoenig.trymigrate.core.lint.script.DmlWithoutWhereLinter")).isFalse();
    }

    @Test
    @DisplayName("GIVEN catalog and script lints of the same version WHEN written THEN both sections share the version entry")
    void write_combinedLints() throws IOException {
        // GIVEN
        MigrationVersion version = MigrationVersion.fromVersion("1.0");
        writer.addCatalogLints(version, List.of(
                lint("schemacrawler.tools.linter.LinterTableWithNoRemarks", "public.orders")));
        writer.addScriptLints(version, List.of(
                new ScriptLintResult("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter", LintSeverity.high,
                        "DROP TABLE", "DROP TABLE legacy;")));

        // WHEN
        Path actual = writer.write();

        // THEN
        String yaml = Files.readString(actual);
        assertThat(yaml)
                .contains("catalog:")
                .contains("script:")
                .containsOnlyOnce("\"1.0\":");
        SuppressionFile suppressionFile = read(actual);
        assertThat(suppressionFile.catalogPatterns(version).matches(
                lint("schemacrawler.tools.linter.LinterTableWithNoRemarks", "public.orders"))).isTrue();
        assertThat(suppressionFile.scriptPatterns(version)
                .matches("io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter")).isTrue();
    }

    @Test
    @DisplayName("GIVEN no lints WHEN written THEN an empty suppression file is created")
    void write_empty() throws IOException {
        // WHEN
        Path actual = writer.write();

        // THEN
        assertThat(actual).exists();
        assertThat(read(actual).catalogPatterns(MigrationVersion.fromVersion("1.0"))
                .matches(lint("any", "any"))).isFalse();
    }

}
