package io.github.bekoenig.trymigrate.testkit;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import org.junit.jupiter.api.DynamicTest;

import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

/**
 * Shared architecture rules for database modules.
 * <p>
 * The rules enforce that public API classes stay independent of internal implementation packages,
 * that module plugins implement the module-specific marker interface, and that all concrete module
 * plugins are registered for Java SPI discovery.
 */
public final class ModuleArchitectureTests {

    private static final String CORE_INTERNAL_PACKAGE =
            "io.github.bekoenig.trymigrate.core.internal..";

    private ModuleArchitectureTests() {
    }

    /**
     * Creates dynamic architecture tests for the given database module.
     *
     * @param module the database module to check
     * @return dynamic tests enforcing the shared module architecture rules
     */
    public static Stream<DynamicTest> dynamicTests(DatabaseModule module) {
        Objects.requireNonNull(module, "module must not be null");
        JavaClasses classes = importModuleClasses(module);
        return Stream.of(
                dynamicTest("public API does not depend on internal packages",
                        () -> publicApiIsolation(module).check(classes)),
                dynamicTest("plugins are public and implement the module marker interface",
                        () -> pluginMarkerConformance(module).check(classes)),
                dynamicTest("script linters are public and implement the module marker interface",
                        () -> scriptLinterConformance(module).check(classes)),
                dynamicTest("module plugins are registered for SPI discovery",
                        () -> assertSpiRegistrations(module, classes)));
    }

    static ArchRule publicApiIsolation(DatabaseModule module) {
        String modulePackage = module.packageName();
        return ArchRuleDefinition.noClasses()
                .that().resideInAPackage(modulePackage + "..")
                .and().resideOutsideOfPackage(modulePackage + ".internal..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        modulePackage + ".internal..",
                        CORE_INTERNAL_PACKAGE)
                .as("[%s] public API must not depend on internal packages".formatted(modulePackage));
    }

    static ArchRule pluginMarkerConformance(DatabaseModule module) {
        return ArchRuleDefinition.classes()
                .that().resideInAPackage(module.packageName() + "..")
                .and().areAssignableTo(TrymigratePlugin.class)
                .should().bePublic()
                .andShould().beAssignableTo(module.pluginMarker())
                .as("[%s] plugins must be public and implement %s".formatted(
                        module.packageName(), module.pluginMarker().getSimpleName()));
    }

    static ArchRule scriptLinterConformance(DatabaseModule module) {
        return ArchRuleDefinition.classes()
                .that().resideInAPackage(module.packageName() + "..")
                .and().areAssignableTo(TrymigrateStatementLinter.class)
                .should().bePublic()
                .andShould().beAssignableTo(module.pluginMarker())
                .as("[%s] script linters must be public and implement %s".formatted(
                        module.packageName(), module.pluginMarker().getSimpleName()))
                .allowEmptyShould(true);
    }

    private static JavaClasses importModuleClasses(DatabaseModule module) {
        return new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(module.packageName());
    }

    private static void assertSpiRegistrations(DatabaseModule module, JavaClasses classes) {
        Set<String> registered = ServiceLoader.load(TrymigratePlugin.class).stream()
                .map(provider -> provider.type().getName())
                .collect(Collectors.toSet());
        Set<String> expected = classes.stream()
                .filter(type -> !type.isInterface())
                .filter(type -> !type.getModifiers().contains(JavaModifier.ABSTRACT))
                .filter(type -> type.isAssignableTo(TrymigratePlugin.class))
                .map(JavaClass::getName)
                .collect(Collectors.toSet());

        assertThat(registered)
                .as("SPI registrations for module %s", module.packageName())
                .containsAll(expected);
    }

}
