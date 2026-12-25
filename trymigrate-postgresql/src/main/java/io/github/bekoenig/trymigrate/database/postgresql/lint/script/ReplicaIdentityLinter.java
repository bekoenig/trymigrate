package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting changes to a table's {@code REPLICA IDENTITY} setting.
 * <p>
 * {@code REPLICA IDENTITY FULL} writes all old row columns to WAL for logical replication, greatly
 * increasing WAL volume and lock sensitivity during updates; {@code NOTHING} makes changes
 * undetectable by subscribers; {@code USING INDEX} changes the key used to match rows and can
 * break replication if the index is dropped or changed. Roll out logical-replication changes
 * together with subscriber and publication changes rather than silently inside a schema migration.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE orders REPLICA IDENTITY FULL;
 * ALTER TABLE orders REPLICA IDENTITY NOTHING;
 * ALTER TABLE orders REPLICA IDENTITY USING INDEX ux_orders_order_number;
 * ALTER TABLE orders ADD COLUMN note text, REPLICA IDENTITY FULL;
 * }</pre>
 * Tables left at the default replica identity are accepted.
 */
public class ReplicaIdentityLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.ReplicaIdentityLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + QUALIFIED_IDENTIFIER + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern REPLICA_IDENTITY_ACTION = Pattern.compile(
            "^REPLICA\\s+IDENTITY\\b([\\s\\S]*)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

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
        String statement = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.maskCommentsAndStrings(sql));
        if (statement.isBlank()) {
            return List.of();
        }
        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (!alterTable.matches()) {
            return List.of();
        }
        List<ScriptLint> findings = new ArrayList<>();
        for (String action : SqlStatementText.splitTopLevel(alterTable.group(1), ',')) {
            Matcher replica = REPLICA_IDENTITY_ACTION.matcher(action.trim());
            if (!replica.matches()) {
                continue;
            }
            String mode = replica.group(1).replaceAll("\\s+", " ").trim();
            String suffix = mode.isEmpty() ? "" : " " + mode.toUpperCase(Locale.ROOT);
            findings.add(new ScriptLint(
                    "Replica identity change alters logical replication and WAL behavior: "
                            + "REPLICA IDENTITY" + suffix));
        }
        return findings;
    }

}
