package io.github.bekoenig.trymigrate.core.plugin.customize;

import schemacrawler.tools.lint.LintSeverity;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Plugin interface for fluent configuration of script and statement linters.
 * <p>
 * Script linters (see {@link TrymigrateStatementLinter} and {@link TrymigrateScriptLinter}) are
 * active by default after registration. This configurer allows disabling individual linters,
 * overriding their severity, and passing custom rule parameters.
 * <p>
 * Register this configurer locally via
 * {@link io.github.bekoenig.trymigrate.core.plugin.TrymigrateRegisterPlugin}, or make it globally
 * discoverable by implementing {@link io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin}
 * as well.
 * <p>
 * <b>Example:</b>
 * <pre>{@code
 * @TrymigrateRegisterPlugin
 * private final TrymigrateScriptLintersConfigurer scriptLinterConfig = config -> config
 *     .disable("com.example.NoUpdateLinter")
 *     .configure("com.example.RequiredWhereLinter")
 *         .severity(LintSeverity.critical)
 *         .config(Map.of("allowTruncate", false));
 * }</pre>
 *
 * @see TrymigrateStatementLinter
 * @see TrymigrateScriptLinter
 */
public interface TrymigrateScriptLintersConfigurer
        extends Consumer<TrymigrateScriptLintersConfigurer.TrymigrateScriptLintersConfiguration> {

    /**
     * Entry point for the fluent script linter configuration DSL.
     */
    interface TrymigrateScriptLintersConfiguration {

        /**
         * Configures a specific script linter by its ID.
         *
         * @param linterId the globally unique ID of the linter to configure
         * @return a configuration interface for the specific linter
         */
        TrymigrateScriptLinterConfiguration configure(String linterId);

        /**
         * Completely disables a specific script linter.
         *
         * @param linterId the globally unique ID of the linter to disable
         * @return the configuration root for further chaining
         */
        TrymigrateScriptLintersConfiguration disable(String linterId);

        /**
         * Discards any existing configuration for a script linter and starts fresh.
         *
         * @param linterId the globally unique ID of the linter to reconfigure
         * @return a configuration interface for the specific linter
         */
        TrymigrateScriptLinterConfiguration reconfigure(String linterId);

        /**
         * Fluent DSL for configuring a specific script linter instance.
         */
        interface TrymigrateScriptLinterConfiguration extends TrymigrateScriptLintersConfiguration {

            /**
             * Overrides the default severity of this linter.
             *
             * @param severity the new severity level
             * @return this configuration instance
             */
            TrymigrateScriptLinterConfiguration severity(LintSeverity severity);

            /**
             * Passes custom configuration parameters to this linter. The parameters are provided to
             * {@link TrymigrateStatementLinter#configure(Map)} before linting starts.
             *
             * @param config a map of configuration keys and values
             * @return this configuration instance
             */
            TrymigrateScriptLinterConfiguration config(Map<String, Object> config);

        }

    }

}
