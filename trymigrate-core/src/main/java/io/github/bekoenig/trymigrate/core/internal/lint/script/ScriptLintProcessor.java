package io.github.bekoenig.trymigrate.core.internal.lint.script;

import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.internal.lint.suppress.SuppressAll;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintersBuilder.ConfiguredScriptLinter;
import org.flywaydb.core.api.MigrationVersion;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Executes registered script/statement linters against migration statements and records their
 * findings per migration version.
 */
public class ScriptLintProcessor {

    private final List<ConfiguredScriptLinter> linters;
    private final List<String> registeredLinterIds;
    private final LintPatterns excludedLintPatterns;
    private final SuppressAll suppressAll;
    private final ScriptLintsHistory history = new ScriptLintsHistory();

    public ScriptLintProcessor(List<TrymigrateStatementLinter> linters, LintPatterns excludedLintPatterns) {
        this(linters.stream()
                        .map(linter -> new ConfiguredScriptLinter(linter, linter.getSeverity()))
                        .toList(),
                linters.stream().map(TrymigrateStatementLinter::getId).toList(),
                excludedLintPatterns,
                SuppressAll.NONE);
    }

    public ScriptLintProcessor(List<ConfiguredScriptLinter> linters,
                               Collection<String> registeredLinterIds,
                               LintPatterns excludedLintPatterns) {
        this(linters, registeredLinterIds, excludedLintPatterns, SuppressAll.NONE);
    }

    public ScriptLintProcessor(List<ConfiguredScriptLinter> linters,
                               Collection<String> registeredLinterIds,
                               LintPatterns excludedLintPatterns,
                               SuppressAll suppressAll) {
        this.linters = List.copyOf(linters);
        this.registeredLinterIds = List.copyOf(registeredLinterIds);
        this.excludedLintPatterns = excludedLintPatterns;
        this.suppressAll = Objects.requireNonNull(suppressAll, "suppressAll");
    }

    public List<String> linterIds() {
        return registeredLinterIds;
    }

    public void validatePatterns(LintPatterns lintPatterns) {
        ScriptLintValidator.validatePatterns(lintPatterns, linterIds());
    }

    public void lint(MigrationVersion migrationVersion, List<String> statements) {
        lint(migrationVersion, statements, LintPatterns.EMPTY);
    }

    public void lint(MigrationVersion migrationVersion, List<String> statements,
                     LintPatterns suppressedLintPatterns) {
        Objects.requireNonNull(suppressedLintPatterns, "suppressedLintPatterns");
        if (statements.isEmpty()) {
            history.put(migrationVersion, List.of());
            return;
        }

        List<String> immutableStatements = List.copyOf(statements);
        List<ScriptLintResult> results = new ArrayList<>();
        LintPatterns versionSuppressedPatterns = suppressAll.isGenerating()
                ? LintPatterns.EMPTY
                : suppressAll.scriptPatterns(migrationVersion);

        for (ConfiguredScriptLinter configured : linters) {
            TrymigrateStatementLinter linter = configured.linter();
            String linterId = linter.getId();
            if (excludedLintPatterns.matches(linterId)
                    || suppressedLintPatterns.matches(linterId)
                    || versionSuppressedPatterns.matches(linterId)) {
                continue;
            }
            LintSeverity severity = configured.severity();
            if (linter instanceof TrymigrateScriptLinter scriptLinter) {
                List<ScriptLint> findings = Objects.requireNonNull(
                        scriptLinter.lint(immutableStatements),
                        "Script linter '" + linterId + "' returned null");
                for (ScriptLint finding : findings) {
                    results.add(toResult(linter, severity, finding, null));
                }
            } else {
                for (String statement : immutableStatements) {
                    List<ScriptLint> findings = Objects.requireNonNull(
                            linter.lint(statement),
                            "Statement linter '" + linterId + "' returned null");
                    for (ScriptLint finding : findings) {
                        results.add(toResult(linter, severity, finding, statement));
                    }
                }
            }
        }

        history.put(migrationVersion, results);
    }

    private static ScriptLintResult toResult(TrymigrateStatementLinter linter, LintSeverity severity,
                                             ScriptLint finding, String statement) {
        Objects.requireNonNull(finding, "Linter '" + linter.getId() + "' returned a null finding");
        return new ScriptLintResult(linter.getId(), severity, finding.message(), statement);
    }

    public Map<MigrationVersion, List<ScriptLintResult>> lintsByOrigin(MigrationVersion source,
                                                                       MigrationVersion target) {
        return history.lintsByOrigin(source, target);
    }

}
