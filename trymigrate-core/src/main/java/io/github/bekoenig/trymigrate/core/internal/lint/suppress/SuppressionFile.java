package io.github.bekoenig.trymigrate.core.internal.lint.suppress;

import io.github.bekoenig.trymigrate.core.internal.lint.LintPattern;
import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationVersion;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLWriteFeature;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Suppression file of {@link io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressAll}, structured by
 * migration version and lint origin ({@code catalog} and {@code script}).
 */
public class SuppressionFile {

    static final String DEFAULT_OBJECT_NAME = LintPattern.DEFAULT_OBJECT_NAME;

    static final YAMLMapper MAPPER = YAMLMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(YAMLWriteFeature.WRITE_DOC_START_MARKER)
            .enable(YAMLWriteFeature.MINIMIZE_QUOTES)
            .enable(YAMLWriteFeature.ALWAYS_QUOTE_NUMBERS_AS_STRINGS)
            .enable(YAMLWriteFeature.INDENT_ARRAYS_WITH_INDICATOR)
            .build();

    private static final TypeReference<LinkedHashMap<String, VersionSection>> CONTENT_TYPE = new TypeReference<>() {
    };

    private final Map<MigrationVersion, LintPatterns> catalogPatterns;
    private final Map<MigrationVersion, LintPatterns> scriptPatterns;

    SuppressionFile(Map<MigrationVersion, LintPatterns> catalogPatterns,
                    Map<MigrationVersion, LintPatterns> scriptPatterns) {
        this.catalogPatterns = catalogPatterns;
        this.scriptPatterns = scriptPatterns;
    }

    /**
     * Loads the suppression file from the classpath.
     *
     * @param resource classpath location
     * @return the suppression file, or empty if the resource does not exist
     */
    public static Optional<SuppressionFile> load(String resource) {
        ClassLoader classLoader = Objects.requireNonNullElse(
                Thread.currentThread().getContextClassLoader(), SuppressionFile.class.getClassLoader());

        try (InputStream inputStream = classLoader.getResourceAsStream(resource)) {
            if (inputStream == null) {
                return Optional.empty();
            }
            return Optional.of(read(resource, inputStream));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read suppression file '" + resource + "': " + e.getMessage(), e);
        }
    }

    static SuppressionFile read(String resource, InputStream inputStream) {
        try {
            String content = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            if (content.isBlank()) {
                return new SuppressionFile(Map.of(), Map.of());
            }
            return parse(resource, MAPPER.readValue(content, CONTENT_TYPE));
        } catch (IOException | JacksonException e) {
            throw new IllegalStateException("Failed to read suppression file '" + resource + "': " + e.getMessage(), e);
        }
    }

    private static SuppressionFile parse(String resource, Map<String, VersionSection> content) {
        Map<MigrationVersion, LintPatterns> catalogPatterns = new HashMap<>();
        Map<MigrationVersion, LintPatterns> scriptPatterns = new HashMap<>();
        if (content == null) {
            return new SuppressionFile(catalogPatterns, scriptPatterns);
        }

        content.forEach((version, section) -> {
            MigrationVersion migrationVersion = parseVersion(resource, version);
            List<Entry> catalogEntries = section == null || section.catalog() == null ? List.of() : section.catalog();
            catalogPatterns.put(migrationVersion, new LintPatterns(catalogEntries.stream()
                    .map(entry -> toLintPattern(resource, version, entry))
                    .toList()));

            List<ScriptEntry> scriptEntries = section == null || section.script() == null ? List.of() : section.script();
            scriptPatterns.put(migrationVersion, new LintPatterns(scriptEntries.stream()
                    .map(entry -> toScriptPattern(resource, version, entry))
                    .toList()));
        });
        return new SuppressionFile(catalogPatterns, scriptPatterns);
    }

    private static MigrationVersion parseVersion(String resource, String version) {
        try {
            return MigrationVersion.fromVersion(version);
        } catch (FlywayException e) {
            throw new IllegalStateException("Invalid migration version '" + version + "' in suppression file '"
                    + resource + "'", e);
        }
    }

    private static LintPattern toLintPattern(String resource, String version, Entry entry) {
        String linterId = requireLinterId(resource, version, entry == null ? null : entry.linterId());
        return new LintPattern(linterId,
                Objects.requireNonNullElse(entry.objectName(), DEFAULT_OBJECT_NAME));
    }

    private static LintPattern toScriptPattern(String resource, String version, ScriptEntry entry) {
        String linterId = requireLinterId(resource, version, entry == null ? null : entry.linterId());
        return new LintPattern(linterId, DEFAULT_OBJECT_NAME);
    }

    private static String requireLinterId(String resource, String version, String linterId) {
        if (linterId == null || linterId.isBlank()) {
            throw new IllegalStateException("Missing linterId for an entry of version '" + version
                    + "' in suppression file '" + resource + "'");
        }
        return linterId;
    }

    /**
     * Returns the patterns of suppressed catalog lints for the given migration version.
     *
     * @param migrationVersion version which introduced the lints
     * @return suppressed lint patterns, empty if the version is not listed
     */
    public LintPatterns catalogPatterns(MigrationVersion migrationVersion) {
        return catalogPatterns.getOrDefault(migrationVersion, LintPatterns.EMPTY);
    }

    /**
     * Returns the patterns of suppressed script lints for the given migration version.
     *
     * @param migrationVersion version which introduced the lints
     * @return suppressed lint patterns, empty if the version is not listed
     */
    public LintPatterns scriptPatterns(MigrationVersion migrationVersion) {
        return scriptPatterns.getOrDefault(migrationVersion, LintPatterns.EMPTY);
    }

    record VersionSection(List<Entry> catalog, List<ScriptEntry> script) {
    }

    record Entry(String linterId, String objectName) {
    }

    record ScriptEntry(String linterId) {
    }

}
