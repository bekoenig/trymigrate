package io.github.bekoenig.trymigrate.core.internal.lint.suppress;

import io.github.bekoenig.trymigrate.core.internal.OutputPathResolver;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import schemacrawler.tools.lint.Lint;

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
