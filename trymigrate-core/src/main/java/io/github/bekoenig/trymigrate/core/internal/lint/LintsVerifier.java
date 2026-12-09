package io.github.bekoenig.trymigrate.core.internal.lint;

import io.github.bekoenig.trymigrate.core.lint.TrymigrateExcludeLint;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateRegisterPlugin;
import org.flywaydb.core.api.MigrationVersion;
import schemacrawler.tools.lint.Lint;
import schemacrawler.tools.lint.LintSeverity;
import schemacrawler.tools.lint.Lints;

import java.io.Serializable;
import java.text.MessageFormat;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

public class LintsVerifier {

    private final LintSeverity failOn;

    public LintsVerifier(LintSeverity failOn) {
        this.failOn = failOn;
    }

    private boolean isDisabled() {
        return Objects.isNull(failOn);
    }

    public void verify(Lints lints, LintPatterns suppressedLintPatterns) {
        List<Lint<? extends Serializable>> exceededLints = exceededLints(lints, suppressedLintPatterns);

        if (exceededLints.isEmpty()) {
            return;
        }

        throw new AssertionError(MessageFormat.format("""
                Some lints have exceeded the quality threshold ({0}):
                
                {1}
                
                What can you do?
                
                For a new migration:
                  Try to improve it
                For an already applied migration, or if this rule needs to be ignored once for a valid reason:
                  Use @{2} at the method level to suppress the rule for the failing test method
                For general or partial rejection of this rule:
                  Use @{3} at the class level to exclude this rule for the entire test class
                
                Note: If you want to customize the lint profile (e.g. severity, affected database objects, ...), add
                a field annotated with @{4} to test class or a custom plugin and implement a {5}
                """,
                failOn.name(),
                exceededLints.stream()
                        .map(x -> x.getLinterId() + ": " + x)
                        .collect(Collectors.joining(System.lineSeparator())),
                TrymigrateSuppressLint.class.getSimpleName(),
                TrymigrateExcludeLint.class.getSimpleName(),
                TrymigrateRegisterPlugin.class.getSimpleName(),
                TrymigrateLintersConfigurer.class.getSimpleName()));
    }

    public void verify(MigrationVersion version, Lints lints, LintPatterns suppressedLintPatterns) {
        List<Lint<? extends Serializable>> exceededLints = exceededLints(lints, suppressedLintPatterns);

        if (exceededLints.isEmpty()) {
            return;
        }

        throw new AssertionError(MessageFormat.format("""
                Some lints have exceeded the quality threshold ({0}) at version {1}:
                
                {2}
                
                What can you do?
                
                For a new migration:
                  Try to improve it
                For an already applied migration, or if this rule needs to be ignored once for a valid reason:
                  Use @{3} with version = "{1}" to tolerate the rule for this migration step
                For general or partial rejection of this rule:
                  Use @{4} at the class level to exclude this rule for the entire test class
                
                Note: If you want to customize the lint profile (e.g. severity, affected database objects, ...), add
                a field annotated with @{5} to test class or a custom plugin and implement a {6}
                """,
                failOn.name(),
                version.getVersion(),
                exceededLints.stream()
                        .map(x -> x.getLinterId() + ": " + x)
                        .collect(Collectors.joining(System.lineSeparator())),
                TrymigrateSuppressLint.class.getSimpleName(),
                TrymigrateExcludeLint.class.getSimpleName(),
                TrymigrateRegisterPlugin.class.getSimpleName(),
                TrymigrateLintersConfigurer.class.getSimpleName()));
    }

    public void verifyNotPersisted(MigrationVersion toleratedAt, MigrationVersion current,
                                   Lint<? extends Serializable> lint) {
        if (isDisabled() || !hasOrExceedsSeverity(lint, failOn)) {
            return;
        }

        throw new AssertionError(MessageFormat.format("""
                Lint tolerated at version {0} still exists at version {1}:
                
                {2}
                
                What can you do?
                
                Fix the schema so the lint disappears
                Or use @{3} with version = "{1}" if this migration step needs the tolerance
                """,
                toleratedAt.getVersion(),
                current.getVersion(),
                lint.getLinterId() + ": " + lint,
                TrymigrateSuppressLint.class.getSimpleName()));
    }

    private List<Lint<? extends Serializable>> exceededLints(Lints lints,
                                                             LintPatterns suppressedLintPatterns) {
        if (isDisabled()) {
            return List.of();
        }
        return suppressedLintPatterns
                .dropMatching(lints.getLints().stream())
                .filter(x -> hasOrExceedsSeverity(x, failOn))
                .toList();
    }

    protected static boolean hasOrExceedsSeverity(Lint<? extends Serializable> lint, LintSeverity threshold) {
        return lint.getSeverity().ordinal() >= threshold.ordinal();
    }

}
