package io.github.bekoenig.trymigrate.core.internal.lint.suppress;

import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintResult;
import org.flywaydb.core.api.MigrationVersion;
import schemacrawler.tools.lint.Lint;

import java.io.Serializable;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * State of {@link io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressAll} for a test class: either an
 * existing suppression file is applied, or a missing one is generated.
 */
public class SuppressAll {

    public static final SuppressAll NONE = new SuppressAll(null, null, null);

    private final String resource;
    private final SuppressionFile suppressionFile;
    private final SuppressionFileWriter suppressionFileWriter;

    SuppressAll(String resource, SuppressionFile suppressionFile, SuppressionFileWriter suppressionFileWriter) {
        this.resource = resource;
        this.suppressionFile = suppressionFile;
        this.suppressionFileWriter = suppressionFileWriter;
    }

    public static SuppressAll of(String resource) {
        return SuppressionFile.load(resource)
                .map(suppressionFile -> new SuppressAll(resource, suppressionFile, null))
                .orElseGet(() -> new SuppressAll(resource, null, new SuppressionFileWriter(resource)));
    }

    public String resource() {
        return resource;
    }

    /**
     * @return {@code true} if the suppression file is missing and has to be generated
     */
    public boolean isGenerating() {
        return suppressionFileWriter != null;
    }

    public LintPatterns catalogPatterns(MigrationVersion migrationVersion) {
        return suppressionFile == null ? LintPatterns.EMPTY : suppressionFile.catalogPatterns(migrationVersion);
    }

    public LintPatterns scriptPatterns(MigrationVersion migrationVersion) {
        return suppressionFile == null ? LintPatterns.EMPTY : suppressionFile.scriptPatterns(migrationVersion);
    }

    /**
     * Adds the catalog lints to the generated suppression file and writes it.
     *
     * @param lintsByOrigin lints grouped by the migration version which introduced them
     * @return path of the written file
     */
    public Path generate(Map<MigrationVersion, List<Lint<? extends Serializable>>> lintsByOrigin) {
        return generate(lintsByOrigin, Map.of());
    }

    /**
     * Adds the catalog and script lints to the generated suppression file and writes it.
     *
     * @param catalogLintsByOrigin catalog lints grouped by the migration version which introduced them
     * @param scriptLintsByOrigin  script lints grouped by the migration version which introduced them
     * @return path of the written file
     */
    public Path generate(Map<MigrationVersion, List<Lint<? extends Serializable>>> catalogLintsByOrigin,
                         Map<MigrationVersion, List<ScriptLintResult>> scriptLintsByOrigin) {
        catalogLintsByOrigin.forEach(suppressionFileWriter::addCatalogLints);
        scriptLintsByOrigin.forEach(suppressionFileWriter::addScriptLints);
        return suppressionFileWriter.write();
    }

}
