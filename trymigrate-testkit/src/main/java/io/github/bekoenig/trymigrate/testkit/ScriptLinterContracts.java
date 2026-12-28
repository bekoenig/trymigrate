package io.github.bekoenig.trymigrate.testkit;

import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import org.junit.jupiter.api.DynamicTest;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

/**
 * Shared contract tests for production script linters.
 * <p>
 * The contract verifies that every SPI-discovered script linter in a module has metadata matching
 * its implementation class and does not report findings for neutral SQL, comments, or string and
 * quoted-identifier content. It also guards that all discovered script linter IDs are globally
 * unique.
 */
public final class ScriptLinterContracts {

    private static final List<String> NEUTRAL_SQL = List.of(
            "",
            "   \n\t",
            "-- comment only",
            "/* block comment only */",
            "; /* empty statement */",
            "SELECT 1;",
            "SELECT 'DROP TABLE customer;';",
            "/* DROP TABLE customer; */",
            "-- DROP TABLE customer;",
            "SELECT * FROM \"DROP TABLE customer\";",
            "SELECT * FROM `DROP TABLE customer`;",
            "SELECT * FROM [DROP TABLE customer];");

    private ScriptLinterContracts() {
    }

    /**
     * Discovers the script linters registered for SPI discovery inside the given module.
     *
     * @param module the database module to inspect
     * @return instantiated script linters from the module
     */
    public static List<TrymigrateStatementLinter> discoverScriptLinters(DatabaseModule module) {
        Objects.requireNonNull(module, "module must not be null");
        return ServiceLoader.load(TrymigratePlugin.class).stream()
                .map(ServiceLoader.Provider::type)
                .filter(type -> belongsToPackage(type, module.packageName()))
                .filter(TrymigrateStatementLinter.class::isAssignableFrom)
                .map(ScriptLinterContracts::instantiate)
                .toList();
    }

    /**
     * Creates dynamic contract tests for all script linters discovered in the given module.
     *
     * @param module the database module whose linters should be checked
     * @return dynamic tests enforcing the shared script linter contract
     */
    public static Stream<DynamicTest> dynamicTests(DatabaseModule module) {
        Objects.requireNonNull(module, "module must not be null");
        List<TrymigrateStatementLinter> moduleLinters = discoverScriptLinters(module);
        List<DynamicTest> tests = new ArrayList<>();
        tests.add(dynamicTest("script linter IDs are globally unique", ScriptLinterContracts::assertUniqueIds));

        for (TrymigrateStatementLinter linter : moduleLinters) {
            String name = linter.getClass().getSimpleName();
            tests.add(dynamicTest(name + " satisfies linter metadata contract", () -> assertMetadata(linter)));
            tests.add(dynamicTest(name + " ignores neutral, commented, and quoted SQL",
                    () -> assertNeutralSqlIgnored(linter)));
        }
        return tests.stream();
    }

    /**
     * Asserts the complete shared contract for a single production script linter.
     *
     * @param linter the linter instance to verify
     */
    public static void assertContract(TrymigrateStatementLinter linter) {
        assertMetadata(linter);
        assertNeutralSqlIgnored(linter);
    }

    private static void assertMetadata(TrymigrateStatementLinter linter) {
        Objects.requireNonNull(linter, "linter must not be null");
        String className = linter.getClass().getName();
        assertThat(linter.getId())
                .as("%s ID must match its implementation class name", className)
                .isEqualTo(className);
        assertThat(linter.getSeverity())
                .as("%s severity", className)
                .isNotNull();
    }

    private static void assertNeutralSqlIgnored(TrymigrateStatementLinter linter) {
        String className = linter.getClass().getName();
        for (String sql : NEUTRAL_SQL) {
            assertThat(linter.lint(sql))
                    .as("%s must ignore neutral SQL <%s>", className, sql)
                    .isEmpty();
        }
        if (linter instanceof TrymigrateScriptLinter scriptLinter) {
            assertThat(scriptLinter.lint(List.of()))
                    .as("%s must accept an empty script", className)
                    .isEmpty();
            assertThat(scriptLinter.lint(NEUTRAL_SQL))
                    .as("%s must ignore neutral statements in a script", className)
                    .isEmpty();
        }
    }

    private static void assertUniqueIds() {
        Set<String> seen = new LinkedHashSet<>();
        for (TrymigrateStatementLinter linter : discoverAllScriptLinters()) {
            assertThat(seen.add(linter.getId()))
                    .as("duplicate script linter ID <%s> from %s", linter.getId(), linter.getClass().getName())
                    .isTrue();
        }
    }

    private static List<TrymigrateStatementLinter> discoverAllScriptLinters() {
        return ServiceLoader.load(TrymigratePlugin.class).stream()
                .map(ServiceLoader.Provider::type)
                .filter(TrymigrateStatementLinter.class::isAssignableFrom)
                .map(ScriptLinterContracts::instantiate)
                .toList();
    }

    private static TrymigrateStatementLinter instantiate(Class<? extends TrymigratePlugin> type) {
        try {
            return (TrymigrateStatementLinter) type.getDeclaredConstructor().newInstance();
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException
                | NoSuchMethodException e) {
            throw new IllegalStateException("Cannot instantiate script linter " + type.getName(), e);
        }
    }

    private static boolean belongsToPackage(Class<?> type, String packageName) {
        String typePackage = type.getPackageName();
        return typePackage.equals(packageName) || typePackage.startsWith(packageName + ".");
    }

}
