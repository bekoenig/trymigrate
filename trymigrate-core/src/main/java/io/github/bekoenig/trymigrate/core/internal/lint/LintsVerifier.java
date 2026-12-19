package io.github.bekoenig.trymigrate.core.internal.lint;

import io.github.bekoenig.trymigrate.core.internal.lint.suppress.SuppressAll;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateExcludeLint;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressAll;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateLintersConfigurer;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateRegisterPlugin;
import org.flywaydb.core.api.MigrationVersion;
import schemacrawler.tools.lint.Lint;
import schemacrawler.tools.lint.LintSeverity;

import java.io.Serializable;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

public class LintsVerifier {

    private final LintSeverity failOn;
    private final SuppressAll suppressAll;

    public LintsVerifier(LintSeverity failOn) {
        this(failOn, SuppressAll.NONE);
    }

    public LintsVerifier(LintSeverity failOn, SuppressAll suppressAll) {
        this.failOn = failOn;
        this.suppressAll = suppressAll;
    }

    private boolean isDisabled() {
        return Objects.isNull(failOn);
    }

    public void verify(Map<MigrationVersion, List<Lint<? extends Serializable>>> lintsByOrigin,
                       LintPatterns suppressedLintPatterns) {
        if (isDisabled()) {
            return;
        }

        Map<MigrationVersion, List<Lint<? extends Serializable>>> exceededLints = new TreeMap<>();
        lintsByOrigin.forEach((version, lints) -> {
            List<Lint<? extends Serializable>> exceeded = suppressedLintPatterns
                    .dropMatching(lints.stream())
                    .filter(x -> hasOrExceedsSeverity(x, failOn))
                    .toList();
            if (!exceeded.isEmpty()) {
                exceededLints.put(version, exceeded);
            }
        });

        if (exceededLints.isEmpty()) {
            return;
        }

        if (suppressAll.isGenerating()) {
            Path suppressionFile = suppressAll.generate(exceededLints);
            throw new AssertionError(MessageFormat.format("""
                    Suppression file ''{0}'' of @{1} was not found on the classpath.
                    
                    A suppression file with all lints exceeding the quality threshold ({2}) was written to:
                      {3}
                    
                    Review it, fix what should be fixed, remove those entries and copy the file to your
                    test resources (e.g. src/test/resources/{0}).
                    """,
                    suppressAll.resource(),
                    TrymigrateSuppressAll.class.getSimpleName(),
                    failOn.name(),
                    suppressionFile));
        }

        Map<MigrationVersion, List<Lint<? extends Serializable>>> remainingLints = new TreeMap<>();
        exceededLints.forEach((version, lints) -> {
            List<Lint<? extends Serializable>> remaining = suppressAll.catalogPatterns(version)
                    .dropMatching(lints.stream())
                    .toList();
            if (!remaining.isEmpty()) {
                remainingLints.put(version, remaining);
            }
        });

        if (remainingLints.isEmpty()) {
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
                For accepted lints of the entire test class:
                  Use @{3} at the class level and list them by migration version in a suppression file
                For general or partial rejection of this rule:
                  Use @{4} at the class level to exclude this rule for the entire test class
                
                Note: If you want to customize the lint profile (e.g. severity, affected database objects, ...), add
                a field annotated with @{5} to test class or a custom plugin and implement a {6}
                """,
                failOn.name(),
                remainingLints.entrySet().stream()
                        .flatMap(e -> e.getValue().stream()
                                .map(x -> "[" + e.getKey() + "] " + x.getLinterId() + ": " + x))
                        .collect(Collectors.joining(System.lineSeparator())),
                TrymigrateSuppressLint.class.getSimpleName(),
                TrymigrateSuppressAll.class.getSimpleName(),
                TrymigrateExcludeLint.class.getSimpleName(),
                TrymigrateRegisterPlugin.class.getSimpleName(),
                TrymigrateLintersConfigurer.class.getSimpleName()));
    }

    protected static boolean hasOrExceedsSeverity(Lint<? extends Serializable> lint, LintSeverity threshold) {
        return lint.getSeverity().ordinal() >= threshold.ordinal();
    }

}
