package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting table storage changes that rewrite the table or move its files
 * under strong locks: {@code SET LOGGED}, {@code SET UNLOGGED}, {@code SET ACCESS METHOD}, and
 * {@code SET TABLESPACE}.
 * <p>
 * These statements copy the table data while holding an {@code ACCESS EXCLUSIVE} lock, blocking
 * reads and writes for the duration. Plan them as explicit maintenance operations or use logical
 * replication or a blue/green copy instead of running them inline in a regular migration.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE events SET UNLOGGED;
 * ALTER TABLE events SET LOGGED;
 * ALTER TABLE events SET ACCESS METHOD columnar;
 * ALTER TABLE events SET TABLESPACE fast_storage;
 * }</pre>
 * Plain metadata-only options such as {@code SET (fillfactor = 80)} are not reported by this
 * rule.
 */
public class TableStorageChangeLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.TableStorageChangeLinter";

    private static final String IDENTIFIER =
            "(?:\"(?:[^\"]|\"\")*\"|[A-Za-z_][A-Za-z0-9_$]*)";
    private static final String QUALIFIED_IDENTIFIER =
            IDENTIFIER + "(?:\\s*\\.\\s*" + IDENTIFIER + ")*";

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + QUALIFIED_IDENTIFIER + "\\s+([\\s\\S]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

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
        String masked = SqlStatementText.maskCommentsAndStrings(sql);
        String statement = stripTrailingTerminator(masked);
        Matcher alterTable = ALTER_TABLE.matcher(statement);
        if (!alterTable.matches()) {
            return List.of();
        }

        List<ScriptLint> findings = new ArrayList<>();
        for (String action : SqlStatementText.splitTopLevel(alterTable.group(1), ',')) {
            List<String> words = SqlStatementText.tokenize(SqlStatementText.normalize(action)).stream()
                    .filter(token -> token.depth() == 0 && token.word())
                    .map(token -> token.text().toUpperCase(Locale.ROOT))
                    .toList();
            if (words.size() < 2 || !"SET".equals(words.get(0))) {
                continue;
            }
            String second = words.get(1);
            if ("LOGGED".equals(second) || "UNLOGGED".equals(second)) {
                findings.add(new ScriptLint("SET " + second
                        + " rewrites the table under an ACCESS EXCLUSIVE lock"));
            } else if ("ACCESS".equals(second)
                    && words.size() >= 3 && "METHOD".equals(words.get(2))) {
                findings.add(new ScriptLint("SET ACCESS METHOD rewrites the table "
                        + "under an ACCESS EXCLUSIVE lock"));
            } else if ("TABLESPACE".equals(second)) {
                findings.add(new ScriptLint("SET TABLESPACE moves table files "
                        + "under an ACCESS EXCLUSIVE lock"));
            }
        }
        return findings;
    }

    private static String stripTrailingTerminator(String sql) {
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

}
