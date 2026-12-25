package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;

/**
 * Default linter detecting overly broad {@code GRANT ALL} privileges and grants to
 * {@code PUBLIC}. Granting a specific privilege on {@code ALL TABLES} in a schema (for example
 * {@code GRANT SELECT ON ALL TABLES IN SCHEMA app TO app_user}) is not treated as
 * {@code GRANT ALL}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * GRANT ALL PRIVILEGES ON orders TO app_user;
 * GRANT ALL ON orders TO app_user;
 * GRANT SELECT ON orders TO PUBLIC;
 * GRANT ALL ON orders TO PUBLIC;
 * }</pre>
 */
public class GrantAllOrPublicLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID = "io.github.bekoenig.trymigrate.core.lint.script.GrantAllOrPublicLinter";

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.high;
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        String normalized = SqlStatementText.normalize(sql);
        String firstKeyword = SqlStatementText.firstStatementKeyword(normalized);
        if (!"GRANT".equals(firstKeyword)) {
            return List.of();
        }
        List<String> words = SqlStatementText.tokenize(normalized).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        int onIndex = words.indexOf("ON");
        int privilegeEnd = onIndex >= 0 ? onIndex : words.size();
        boolean grantAll = words.subList(0, privilegeEnd).contains("ALL");
        boolean toPublic = SqlStatementText.hasTopLevelPhrase(normalized, "TO", "PUBLIC");
        if (grantAll && toPublic) {
            return List.of(new ScriptLint("Privilege escalation: GRANT ALL ... TO PUBLIC"));
        }
        if (grantAll) {
            return List.of(new ScriptLint("Privilege escalation: GRANT ALL"));
        }
        if (toPublic) {
            return List.of(new ScriptLint("Privilege escalation: GRANT ... TO PUBLIC"));
        }
        return List.of();
    }

}
