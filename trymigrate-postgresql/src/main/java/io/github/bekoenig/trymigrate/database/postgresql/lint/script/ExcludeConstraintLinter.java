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
 * PostgreSQL linter detecting {@code EXCLUDE} constraints added to existing tables.
 * <p>
 * Unlike {@code CHECK} and {@code FOREIGN KEY} constraints, PostgreSQL cannot add an
 * {@code EXCLUDE} constraint with {@code NOT VALID} and cannot attach a pre-built index with
 * {@code USING INDEX}. Adding one scans the existing table while holding an
 * {@code ACCESS EXCLUSIVE} lock. Build a replacement table or schedule a maintenance window
 * before adding exclusion constraints to large live tables.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE bookings
 *     ADD CONSTRAINT ex_bookings_room_period
 *     EXCLUDE USING gist (room_id WITH =, booking_period WITH &&);
 * ALTER TABLE bookings ADD EXCLUDE USING gist (room_id WITH =, booking_period WITH &&);
 * }</pre>
 * Declaring {@code EXCLUDE} inline in {@code CREATE TABLE} for a new table is accepted.
 */
public class ExcludeConstraintLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.ExcludeConstraintLinter";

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
            if (words.isEmpty() || !"ADD".equals(words.get(0))) {
                continue;
            }
            int index = 1;
            if (index < words.size() && "CONSTRAINT".equals(words.get(index))) {
                index += 2;
            }
            if (index < words.size() && "EXCLUDE".equals(words.get(index))) {
                findings.add(new ScriptLint(
                        "EXCLUDE constraint cannot be added NOT VALID and scans the table "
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
