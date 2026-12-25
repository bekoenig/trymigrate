package io.github.bekoenig.trymigrate.core.plugin.customize;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;

import java.util.List;

/**
 * Plugin interface for linting all statements of a migration script together.
 * <p>
 * This interface extends {@link TrymigrateStatementLinter}. When a linter implements this interface,
 * trymigrate invokes only {@link #lint(List)} with all statements of the migration in execution order.
 * The single-statement method is not called separately. A convenient default implementation of
 * {@link #lint(String)} delegates to this aggregate method.
 * <p>
 * <b>Example:</b>
 * <pre>{@code
 * @TrymigrateRegisterPlugin
 * private final TrymigrateScriptLinter noDuplicateDrops = new TrymigrateScriptLinter() {
 *     public String getId() { return "com.example.NoDuplicateDrops"; }
 *     public LintSeverity getSeverity() { return LintSeverity.medium; }
 *     public List<ScriptLint> lint(List<String> statements) {
 *         long drops = statements.stream().filter(sql -> sql.toUpperCase().contains("DROP TABLE")).count();
 *         return drops > 1
 *                 ? List.of(new ScriptLint("More than one DROP TABLE in a single migration"))
 *                 : List.of();
 *     }
 * };
 * }</pre>
 *
 * @see TrymigrateStatementLinter
 * @see ScriptLint
 * @see TrymigrateScriptLintersConfigurer
 */
public interface TrymigrateScriptLinter extends TrymigrateStatementLinter {

    /**
     * Lints all SQL statements of a migration script in execution order.
     *
     * @param statements the SQL statements as provided by Flyway
     * @return findings for the migration script, or an empty list if the script is accepted
     */
    List<ScriptLint> lint(List<String> statements);

    /**
     * Lints a single SQL statement by delegating to {@link #lint(List)}.
     * <p>
     * trymigrate does not invoke this method directly for implementations of this interface, but the
     * default keeps the inherited single-statement contract usable.
     *
     * @param sql the SQL statement as provided by Flyway
     * @return findings for the statement
     */
    @Override
    default List<ScriptLint> lint(String sql) {
        return lint(List.of(sql));
    }

}
