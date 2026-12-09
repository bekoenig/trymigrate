package io.github.bekoenig.trymigrate.core.internal.lifecycle;

import io.github.bekoenig.trymigrate.core.TrymigrateCleanBefore;
import io.github.bekoenig.trymigrate.core.TrymigrateGivenData;
import io.github.bekoenig.trymigrate.core.TrymigrateWhenTarget;
import io.github.bekoenig.trymigrate.core.internal.StoreSupport;
import io.github.bekoenig.trymigrate.core.internal.lint.LintPattern;
import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressLint;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.platform.commons.support.AnnotationSupport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public class MigrateExecutor implements BeforeEachCallback {

    @Override
    public void beforeEach(ExtensionContext extensionContext) {
        Optional<TrymigrateGivenData> givenData = AnnotationSupport.findAnnotation(
                extensionContext.getRequiredTestMethod(), TrymigrateGivenData.class);

        MigrationVersion target = AnnotationSupport.findAnnotation(
                        extensionContext.getRequiredTestMethod(), TrymigrateWhenTarget.class)
                .map(TrymigrateWhenTarget::value)
                .map(MigrationVersion::fromVersion)
                .orElse(null);

        if (givenData.isPresent() && target == null) {
            throw new IllegalArgumentException("@TrymigrateGivenData requires @TrymigrateWhenTarget on method "
                    + extensionContext.getRequiredTestMethod().getName());
        }

        List<String> resources = givenData
                .map(TrymigrateGivenData::value)
                .map(List::of)
                .orElse(List.of());

        boolean cleanBefore = AnnotationSupport.findAnnotation(
                        extensionContext.getRequiredTestMethod(), TrymigrateCleanBefore.class)
                .isPresent();

        List<TrymigrateSuppressLint> suppressions = AnnotationSupport.findRepeatableAnnotations(
                extensionContext.getRequiredTestMethod(), TrymigrateSuppressLint.class);

        LintPatterns allVersionLintPatterns = new LintPatterns(suppressions.stream()
                .filter(x -> TrymigrateSuppressLint.ANY_VERSION.equals(x.version()))
                .map(x -> new LintPattern(x.linterId(), x.objectName()))
                .toList());

        Map<MigrationVersion, List<LintPattern>> patternsByVersion = new HashMap<>();
        suppressions.stream()
                .filter(x -> !TrymigrateSuppressLint.ANY_VERSION.equals(x.version()))
                .forEach(suppression -> patternsByVersion
                        .computeIfAbsent(MigrationVersion.fromVersion(suppression.version()),
                                key -> new ArrayList<>())
                        .add(new LintPattern(suppression.linterId(), suppression.objectName())));

        Map<MigrationVersion, LintPatterns> suppressedLintPatternsByVersion = patternsByVersion.entrySet()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey,
                        entry -> new LintPatterns(entry.getValue())));

        StoreSupport.getMigrateProcessor(extensionContext)
                .migrate(target, resources, cleanBefore, allVersionLintPatterns,
                        suppressedLintPatternsByVersion);
    }

}
