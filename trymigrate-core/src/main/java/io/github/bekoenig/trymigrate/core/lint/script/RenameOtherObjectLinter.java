package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Set;

/**
 * Default linter detecting renames of schema objects other than tables and columns, such as
 * indexes, views, sequences, types, functions, triggers, and policies.
 * <p>
 * Renaming a schema object while application replicas from the previous deployment are still
 * running breaks those clients immediately. Prefer an expand/contract migration that introduces
 * the new object, dual-writes or migrates consumers, and removes the old object later.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER INDEX ux_orders_number RENAME TO ux_orders_order_number;
 * ALTER VIEW v_active_customers RENAME TO v_current_customers;
 * ALTER SEQUENCE order_number_seq RENAME TO order_seq;
 * ALTER TYPE order_state RENAME TO order_status;
 * ALTER TRIGGER trg_orders_audit ON orders RENAME TO trg_orders_history;
 * ALTER POLICY orders_owner ON orders RENAME TO orders_tenant;
 * RENAME INDEX idx_orders_number TO ux_orders_order_number;
 * RENAME USER app_user TO legacy_app_user;
 * }</pre>
 * Table renames are reported by {@link AlterTableRenameLinter}.
 */
public class RenameOtherObjectLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.RenameOtherObjectLinter";

    private static final Set<String> SINGLE_WORD_OBJECT_TYPES = Set.of(
            "INDEX", "VIEW", "SEQUENCE", "TYPE", "DOMAIN", "FUNCTION", "PROCEDURE",
            "TRIGGER", "SCHEMA", "COLLATION", "CONVERSION", "POLICY", "ROLE", "USER",
            "DATABASE", "TABLESPACE");

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.medium;
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        String normalized = SqlStatementText.normalize(sql);
        List<String> words = SqlStatementText.tokenize(normalized).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(java.util.Locale.ROOT))
                .toList();
        if (words.size() < 2) {
            return List.of();
        }

        String objectType;
        if ("ALTER".equals(words.get(0))) {
            objectType = objectType(words);
        } else if ("RENAME".equals(words.get(0)) && !"TABLE".equals(words.get(1))
                && !"MATERIALIZED".equals(words.get(1))) {
            String renamedObject = words.get(1);
            objectType = Set.of("INDEX", "USER", "TABLESPACE", "STOGROUP").contains(renamedObject)
                    ? renamedObject : null;
        } else {
            return List.of();
        }
        if (objectType == null || !SqlStatementText.hasTopLevelKeyword(normalized, "RENAME")) {
            return List.of();
        }
        String message = "ALTER".equals(words.get(0))
                ? "Breaking schema change: ALTER " + objectType + " ... RENAME"
                : "Breaking schema change: RENAME " + objectType;
        return List.of(new ScriptLint(message));
    }

    private static String objectType(List<String> words) {
        String second = words.get(1);
        // ALTER TABLE renames (tables, columns, constraints) are covered by AlterTableRenameLinter.
        if ("TABLE".equals(second)) {
            return null;
        }
        if (words.size() >= 3 && "MATERIALIZED".equals(second) && "VIEW".equals(words.get(2))) {
            return "MATERIALIZED VIEW";
        }
        if (words.size() >= 3 && "FOREIGN".equals(second) && "TABLE".equals(words.get(2))) {
            return "FOREIGN TABLE";
        }
        if (SINGLE_WORD_OBJECT_TYPES.contains(second)) {
            return second;
        }
        return null;
    }

}
