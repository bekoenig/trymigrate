package io.github.bekoenig.trymigrate.core.plugin.customize;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateRegisterPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

/**
 * Plugin interface for linting individual SQL migration statements.
 * <p>
 * Statement linters inspect the SQL statements executed by Flyway. The statements are collected by a
 * Flyway callback and linted after the corresponding migration has been applied successfully. They
 * participate in the quality gate configured by
 * {@link io.github.bekoenig.trymigrate.core.lint.TrymigrateVerifyLints}, including
 * {@link io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressLint},
 * {@link io.github.bekoenig.trymigrate.core.lint.TrymigrateExcludeLint}, and the suppression file
 * of {@link io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressAll}.
 * <p>
 * <b>IDs and Severity:</b>
 * Each linter declares a globally unique {@link #getId() ID} and its {@link #getSeverity() severity}.
 * IDs are shared with SchemaCrawler catalog linters, so a script linter must not reuse an existing
 * catalog linter ID.
 * <p>
 * <b>Registration:</b>
 * Register a linter locally via {@link TrymigrateRegisterPlugin} or globally via Java SPI. For global
 * discovery, the implementation must also implement {@link TrymigratePlugin}.
 * <p>
 * <b>Script Linters:</b>
 * If a linter needs to inspect all statements together (for example to detect duplicates across
 * statements), implement {@link TrymigrateScriptLinter} instead. In that case only
 * {@link TrymigrateScriptLinter#lint(List)} is invoked.
 * <p>
 * <b>Example:</b>
 * <pre>{@code
 * @TrymigrateRegisterPlugin
 * private final TrymigrateStatementLinter noUpdate = new TrymigrateStatementLinter() {
 *     public String getId() { return "com.example.NoUpdate"; }
 *     public LintSeverity getSeverity() { return LintSeverity.high; }
 *     public List<ScriptLint> lint(String sql) {
 *         return sql.stripLeading().toUpperCase().startsWith("UPDATE")
 *                 ? List.of(new ScriptLint("UPDATE statement is not allowed"))
 *                 : List.of();
 *     }
 * };
 * }</pre>
 *
 * @see TrymigrateScriptLinter
 * @see ScriptLint
 * @see TrymigrateLintersConfigurer
 * @see TrymigrateScriptLintersConfigurer
 */
public interface TrymigrateStatementLinter {

    /**
     * Returns the globally unique ID of this linter.
     * <p>
     * The ID is used for configuration, quality gate messages, and suppression matching. It must be
     * unique across both catalog linters and script linters.
     *
     * @return linter ID
     */
    String getId();

    /**
     * Returns the severity of findings produced by this linter.
     *
     * @return lint severity
     */
    LintSeverity getSeverity();

    /**
     * Lints a single SQL migration statement.
     *
     * @param sql the SQL statement as provided by Flyway
     * @return findings for the statement, or an empty list if the statement is accepted
     */
    List<ScriptLint> lint(String sql);

    /**
     * Applies custom configuration parameters to this linter.
     * <p>
     * The parameters are supplied via
     * {@link TrymigrateScriptLintersConfigurer.TrymigrateScriptLintersConfiguration.TrymigrateScriptLinterConfiguration#config(java.util.Map)}.
     * The default implementation ignores all parameters.
     *
     * @param config custom configuration parameters
     */
    default void configure(java.util.Map<String, Object> config) {
        // default: no parameters
    }

}
