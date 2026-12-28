package io.github.bekoenig.trymigrate.testkit;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.stream.Stream;

/**
 * Shared base test for database module architecture and script linter contracts.
 * <p>
 * Subclasses only supply their {@link DatabaseModule} descriptor. The inherited test factories run
 * the generalized architecture rules and script linter contract checks provided by
 * {@link ModuleArchitectureTests} and {@link ScriptLinterContracts}.
 */
public abstract class DatabaseModuleContractTest {

    /**
     * Returns the descriptor of the database module under test.
     *
     * @return the database module descriptor
     */
    protected abstract DatabaseModule module();

    /**
     * Creates the dynamic architecture tests for the module under test.
     *
     * @return dynamic architecture tests
     */
    @TestFactory
    public Stream<DynamicTest> architecture() {
        return ModuleArchitectureTests.dynamicTests(module());
    }

    /**
     * Creates the dynamic script linter contract tests for the module under test.
     *
     * @return dynamic script linter contract tests
     */
    @TestFactory
    public Stream<DynamicTest> scriptLinters() {
        return ScriptLinterContracts.dynamicTests(module());
    }

}
