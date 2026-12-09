package io.github.bekoenig.trymigrate.core.internal.lifecycle;

import io.github.bekoenig.trymigrate.core.internal.StoreSupport;
import io.github.bekoenig.trymigrate.core.internal.catalog.CatalogFactory;
import io.github.bekoenig.trymigrate.core.internal.database.DatabaseDecorator;
import io.github.bekoenig.trymigrate.core.internal.lint.*;
import io.github.bekoenig.trymigrate.core.internal.migrate.MigrateProcessor;
import io.github.bekoenig.trymigrate.core.internal.plugin.PluginDiscovery;
import io.github.bekoenig.trymigrate.core.internal.plugin.PluginRegistry;
import io.github.bekoenig.trymigrate.core.internal.plugin.PluginRegistryFactory;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerifyLints;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerificationScope;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateExcludeLint;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateDiscoverPlugins;
import io.github.bekoenig.trymigrate.core.plugin.customize.*;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.migration.JavaMigration;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestInstancePostProcessor;
import org.junit.platform.commons.support.AnnotationSupport;
import org.junit.platform.commons.support.HierarchyTraversalMode;
import org.junit.platform.commons.support.ReflectionSupport;
 import schemacrawler.tools.command.lint.options.LintOptions;
import schemacrawler.tools.command.lint.options.LintOptionsBuilder;
import schemacrawler.tools.lint.LintSeverity;

import java.lang.reflect.AnnotatedElement;
import java.util.List;
import java.util.Optional;

public class MigrateInitializer implements TestInstancePostProcessor {

    @Override
    public void postProcessTestInstance(Object o, ExtensionContext extensionContext) {
        TrymigrateDiscoverPlugins discoverPlugins = AnnotationSupport.findAnnotation(o.getClass(),
                TrymigrateDiscoverPlugins.class).orElseThrow();

        PluginRegistry pluginRegistry = new PluginRegistryFactory().create(o, new PluginDiscovery().discover(
                discoverPlugins.origin(), discoverPlugins.exclude()));

        CatalogFactory catalogFactory = new CatalogFactory(
                pluginRegistry.allReservedOrder(TrymigrateCatalogCustomizer.class));

        Optional<TrymigrateVerifyLints> verifyLints = AnnotationSupport.findAnnotation(o.getClass(),
                TrymigrateVerifyLints.class);
        LintSeverity failOn = verifyLints.map(TrymigrateVerifyLints::failOn).orElse(null);
        TrymigrateVerificationScope verificationScope = verifyLints
                .map(TrymigrateVerifyLints::scope)
                .orElse(TrymigrateVerificationScope.TEST_TARGET);
        validateScopeForVersionedSuppressions(o.getClass(), verificationScope);

        LintProcessor lintProcessor = new LintProcessor(
                excludedLintPatterns(o.getClass()),
                pluginRegistry.allReservedOrder(TrymigrateLintersConfigurer.class),
                new LintsHistory(),
                pluginRegistry.all(TrymigrateLintsReporter.class),
                buildLintOptions(pluginRegistry.all(TrymigrateLintOptionsCustomizer.class)),
                new LintsVerifier(failOn)
        );

        MigrateProcessor migrateProcessor = new MigrateProcessor(
                new DatabaseDecorator(pluginRegistry.findOne(TrymigrateDatabase.class).orElse(null)),
                pluginRegistry.allReservedOrder(TrymigrateFlywayCustomizer.class),
                pluginRegistry.all(Callback.class),
                pluginRegistry.all(JavaMigration.class),
                pluginRegistry.all(TrymigrateDataLoader.class),
                pluginRegistry.all(TrymigrateCatalogExporter.class),
                catalogFactory,
                lintProcessor,
                verificationScope);
        StoreSupport.putMigrateProcessor(extensionContext, migrateProcessor);
    }

    static void validateScopeForVersionedSuppressions(Class<?> testClass,
                                                      TrymigrateVerificationScope scope) {
        if (scope == TrymigrateVerificationScope.EVERY_MIGRATION) {
            return;
        }
        boolean hasVersionedSuppression = ReflectionSupport.findMethods(
                        testClass, method -> true, HierarchyTraversalMode.TOP_DOWN).stream()
                .flatMap(method -> AnnotationSupport.findRepeatableAnnotations(
                        method, TrymigrateSuppressLint.class).stream())
                .anyMatch(suppression ->
                        !TrymigrateSuppressLint.ANY_VERSION.equals(suppression.version()));
        if (hasVersionedSuppression) {
            throw new IllegalStateException("Versioned @TrymigrateSuppressLint requires "
                    + "@TrymigrateVerifyLints(scope = TrymigrateVerificationScope.EVERY_MIGRATION).");
        }
    }

    private LintPatterns excludedLintPatterns(AnnotatedElement annotatedElement) {
        return new LintPatterns(AnnotationSupport.findRepeatableAnnotations(
                        annotatedElement, TrymigrateExcludeLint.class).stream()
                .map(x -> new LintPattern(x.linterId(), x.objectName())).toList());
    }

    private LintOptions buildLintOptions(List<TrymigrateLintOptionsCustomizer> customizers) {
        LintOptionsBuilder lintOptionsBuilder = LintOptionsBuilder.builder().noInfo();
        customizers.forEach(x -> x.accept(lintOptionsBuilder));
        return lintOptionsBuilder.build();
    }

}
