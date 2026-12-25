package io.github.bekoenig.trymigrate.core.internal.lifecycle;

import io.github.bekoenig.trymigrate.core.internal.StoreSupport;
import io.github.bekoenig.trymigrate.core.internal.catalog.CatalogFactory;
import io.github.bekoenig.trymigrate.core.internal.database.DatabaseDecorator;
import io.github.bekoenig.trymigrate.core.internal.lint.*;
import io.github.bekoenig.trymigrate.core.internal.lint.catalog.LinterIdCollector;
import io.github.bekoenig.trymigrate.core.internal.lint.catalog.LintsHistory;
import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintersBuilder;
import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintProcessor;
import io.github.bekoenig.trymigrate.core.internal.lint.script.ScriptLintValidator;
import io.github.bekoenig.trymigrate.core.internal.lint.suppress.SuppressAll;
import io.github.bekoenig.trymigrate.core.internal.migrate.MigrateProcessor;
import io.github.bekoenig.trymigrate.core.internal.plugin.PluginDiscovery;
import io.github.bekoenig.trymigrate.core.internal.plugin.PluginRegistry;
import io.github.bekoenig.trymigrate.core.internal.plugin.PluginRegistryFactory;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateExcludeLint;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressAll;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerifyLints;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateDiscoverPlugins;
import io.github.bekoenig.trymigrate.core.plugin.customize.*;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.migration.JavaMigration;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestInstancePostProcessor;
import org.junit.platform.commons.support.AnnotationSupport;
import schemacrawler.tools.command.lint.options.LintOptions;
import schemacrawler.tools.command.lint.options.LintOptionsBuilder;
import schemacrawler.tools.lint.LintSeverity;

import java.lang.reflect.AnnotatedElement;
import java.util.List;

public class MigrateInitializer implements TestInstancePostProcessor {

    @Override
    public void postProcessTestInstance(Object o, ExtensionContext extensionContext) {
        TrymigrateDiscoverPlugins discoverPlugins = AnnotationSupport.findAnnotation(o.getClass(),
                TrymigrateDiscoverPlugins.class).orElseThrow();

        PluginRegistry pluginRegistry = new PluginRegistryFactory().create(o, new PluginDiscovery().discover(
                discoverPlugins.origin(), discoverPlugins.exclude()));

        CatalogFactory catalogFactory = new CatalogFactory(
                pluginRegistry.allReservedOrder(TrymigrateCatalogCustomizer.class));

        LintSeverity failOn = AnnotationSupport.findAnnotation(o.getClass(),
                TrymigrateVerifyLints.class).map(TrymigrateVerifyLints::failOn).orElse(null);

        // suppression file is only relevant with an active quality gate
        SuppressAll suppressAll = failOn == null ? SuppressAll.NONE : AnnotationSupport.findAnnotation(o.getClass(),
                TrymigrateSuppressAll.class).map(x -> SuppressAll.of(x.value())).orElse(SuppressAll.NONE);

        List<TrymigrateLintersConfigurer> linterConfigurers =
                pluginRegistry.allReservedOrder(TrymigrateLintersConfigurer.class);
        List<TrymigrateStatementLinter> scriptLinters = pluginRegistry.all(TrymigrateStatementLinter.class);
        List<String> scriptLinterIds = scriptLinters.stream()
                .map(TrymigrateStatementLinter::getId)
                .toList();
        ScriptLintValidator.validateLinters(scriptLinters,
                LinterIdCollector.collect(linterConfigurers));

        ScriptLintersBuilder scriptLintersBuilder = ScriptLintersBuilder.builder();
        pluginRegistry.allReservedOrder(TrymigrateScriptLintersConfigurer.class)
                .forEach(configurer -> configurer.accept(scriptLintersBuilder));
        List<ScriptLintersBuilder.ConfiguredScriptLinter> configuredScriptLinters =
                scriptLintersBuilder.build(scriptLinters);

        LintPatterns excludedLintPatterns = excludedLintPatterns(o.getClass());
        ScriptLintValidator.validatePatterns(excludedLintPatterns, scriptLinterIds);

        LintProcessor lintProcessor = new LintProcessor(
                excludedLintPatterns,
                linterConfigurers,
                new LintsHistory(),
                pluginRegistry.all(TrymigrateLintsReporter.class),
                buildLintOptions(pluginRegistry.all(TrymigrateLintOptionsCustomizer.class)),
                new LintsVerifier(failOn, suppressAll),
                new ScriptLintProcessor(configuredScriptLinters, scriptLinterIds, excludedLintPatterns, suppressAll)
        );

        MigrateProcessor migrateProcessor = new MigrateProcessor(
                new DatabaseDecorator(pluginRegistry.findOne(TrymigrateDatabase.class).orElse(null)),
                pluginRegistry.allReservedOrder(TrymigrateFlywayCustomizer.class),
                pluginRegistry.all(Callback.class),
                pluginRegistry.all(JavaMigration.class),
                pluginRegistry.all(TrymigrateDataLoader.class),
                pluginRegistry.all(TrymigrateCatalogExporter.class),
                catalogFactory,
                lintProcessor);
        StoreSupport.putMigrateProcessor(extensionContext, migrateProcessor);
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
