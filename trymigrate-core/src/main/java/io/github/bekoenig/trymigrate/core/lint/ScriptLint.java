package io.github.bekoenig.trymigrate.core.lint;

import java.util.Objects;

/**
 * A finding produced by a {@link io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter}
 * for a migration statement or script.
 * <p>
 * The linter ID and severity are provided by the linter itself. A finding therefore only needs to
 * describe the violation. The statement context is supplied by trymigrate for statement-based linters.
 *
 * @param message human-readable description of the finding
 * @see io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter
 * @see io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateScriptLinter
 */
public record ScriptLint(String message) {

    /**
     * Creates a finding with the given message.
     *
     * @param message human-readable description of the finding
     */
    public ScriptLint {
        Objects.requireNonNull(message, "message must not be null");
    }

}
