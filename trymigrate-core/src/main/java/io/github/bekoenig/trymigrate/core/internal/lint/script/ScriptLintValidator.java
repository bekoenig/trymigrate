package io.github.bekoenig.trymigrate.core.internal.lint.script;

import io.github.bekoenig.trymigrate.core.internal.lint.LintPattern;
import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Validates script linter registrations and annotation patterns at test startup.
 */
public final class ScriptLintValidator {

    private ScriptLintValidator() {
    }

    public static void validateLinters(List<TrymigrateStatementLinter> scriptLinters,
                                       Set<String> catalogLinterIds) {
        Set<String> scriptLinterIds = new HashSet<>();
        for (TrymigrateStatementLinter linter : scriptLinters) {
            String linterId = linter.getId();
            if (linterId == null || linterId.isBlank()) {
                throw new IllegalStateException("Script linter '" + linter.getClass().getName()
                        + "' has no linter ID");
            }
            if (!scriptLinterIds.add(linterId)) {
                throw new IllegalStateException("Duplicate script linter ID '" + linterId + "'");
            }
            if (catalogLinterIds.contains(linterId)) {
                throw new IllegalStateException("Script linter ID '" + linterId
                        + "' collides with a catalog linter ID");
            }
        }
    }

    public static void validatePatterns(LintPatterns patterns, Collection<String> scriptLinterIds) {
        for (LintPattern pattern : patterns.patterns()) {
            Optional<String> matchingScriptLinter = scriptLinterIds.stream()
                    .filter(pattern::matches)
                    .findFirst();
            if (matchingScriptLinter.isPresent() && !LintPattern.DEFAULT_OBJECT_NAME.equals(pattern.objectName())) {
                throw new UnsupportedOperationException(
                        "objectName is not supported for script lints: linterId pattern '"
                                + pattern.linterId() + "' matches script linter '"
                                + matchingScriptLinter.get() + "', but objectName is '"
                                + pattern.objectName() + "'");
            }
        }
    }

}
