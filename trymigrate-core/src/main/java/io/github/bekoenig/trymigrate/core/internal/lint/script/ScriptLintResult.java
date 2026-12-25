package io.github.bekoenig.trymigrate.core.internal.lint.script;

import schemacrawler.tools.lint.LintSeverity;

/**
 * Internal representation of a finding produced by a script/statement linter.
 *
 * @param linterId  ID of the producing linter
 * @param severity  severity of the producing linter
 * @param message   human-readable finding message
 * @param statement the original statement, or {@code null} for script-level findings
 */
public record ScriptLintResult(String linterId, LintSeverity severity, String message, String statement) {

}
