package io.github.bekoenig.trymigrate.core.internal.lint.suppress;

import io.github.bekoenig.trymigrate.core.internal.OutputPathResolver;
import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult;
import org.flywaydb.core.api.MigrationVersion;
import schemacrawler.tools.lint.Lint;
import tools.jackson.core.JacksonException;

import java.io.Serializable;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Collects lints failing the quality gate and writes them as a suppression file below
 * {@code target/trymigrate-suppress-all/}.
 */
public class SuppressionFileWriter {

    public static final String PROPERTY_BASEDIR = "trymigrate.suppress-all.basedir";

    private static final String REGEX_META_CHARS = "\\.[]{}()*+?^$|";

    private final String resource;
    private final OutputPathResolver pathResolver;
    private final Map<MigrationVersion, Set<SuppressionFile.Entry>> catalogEntries = new LinkedHashMap<>();
    private final Map<MigrationVersion, Set<SuppressionFile.ScriptEntry>> scriptEntries = new LinkedHashMap<>();

    public SuppressionFileWriter(String resource) {
        this(resource, new OutputPathResolver(PROPERTY_BASEDIR, "trymigrate-suppress-all"));
    }

    SuppressionFileWriter(String resource, OutputPathResolver pathResolver) {
        this.resource = resource;
        this.pathResolver = pathResolver;
    }

    /**
     * Adds catalog lints introduced by the given migration version.
     *
     * @param migrationVersion version which introduced the lints
     * @param lints            lints to add
     */
    public void addCatalogLints(MigrationVersion migrationVersion, List<Lint<? extends Serializable>> lints) {
        if (lints.isEmpty()) {
            return;
        }
        Set<SuppressionFile.Entry> entries = catalogEntries.computeIfAbsent(migrationVersion,
                x -> new LinkedHashSet<>());
        lints.forEach(lint -> entries.add(
                new SuppressionFile.Entry(lint.getLinterId(), escapeRegex(lint.getObjectName()))));
    }

    /**
     * Adds script lints introduced by the given migration version.
     *
     * @param migrationVersion version which introduced the lints
     * @param lints            script lints to add
     */
    public void addScriptLints(MigrationVersion migrationVersion, List<ScriptLintResult> lints) {
        if (lints.isEmpty()) {
            return;
        }
        Set<SuppressionFile.ScriptEntry> entries = scriptEntries.computeIfAbsent(migrationVersion,
                x -> new LinkedHashSet<>());
        lints.forEach(lint -> entries.add(new SuppressionFile.ScriptEntry(lint.linterId())));
    }

    /**
     * Writes all collected lints to the suppression file, replacing any previous content.
     *
     * @return path of the written file
     */
    public Path write() {
        Set<MigrationVersion> versions = new TreeSet<>();
        versions.addAll(catalogEntries.keySet());
        versions.addAll(scriptEntries.keySet());

        Map<String, Map<String, List<?>>> content = new LinkedHashMap<>();
        for (MigrationVersion version : versions) {
            Map<String, List<?>> section = new LinkedHashMap<>();
            Set<SuppressionFile.Entry> catalog = catalogEntries.get(version);
            if (catalog != null && !catalog.isEmpty()) {
                section.put("catalog", List.copyOf(catalog));
            }
            Set<SuppressionFile.ScriptEntry> script = scriptEntries.get(version);
            if (script != null && !script.isEmpty()) {
                section.put("script", List.copyOf(script));
            }
            content.put(version.getVersion(), section);
        }

        Path outputFile = pathResolver.resolveFile(resource);
        try {
            SuppressionFile.MAPPER.writeValue(outputFile.toFile(), content);
        } catch (JacksonException e) {
            throw new IllegalStateException("Failed to write suppression file: " + outputFile, e);
        }
        return outputFile;
    }

    static String escapeRegex(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            if (REGEX_META_CHARS.indexOf(c) >= 0) {
                escaped.append('\\');
            }
            escaped.append(c);
        }
        return escaped.toString();
    }

}
