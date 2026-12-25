package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PostgreSQL linter detecting enum changes whose ordering or stability affects deployed code:
 * {@code ALTER TYPE ... ADD VALUE} without an explicit {@code BEFORE}/{@code AFTER} position and
 * {@code ALTER TYPE ... RENAME VALUE}.
 * <p>
 * Adding an enum value without a position appends it to the end of the enum's sort order. If
 * queries, indexes, or application comparisons rely on ordering between siblings, the new value can
 * silently sort in an unexpected place. Renaming an enum label changes the stored text used by
 * deployed application versions, reports, and integrations and can break them during a rollout; add
 * a new value and migrate consumers instead.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TYPE order_status ADD VALUE 'REFUNDED';
 * ALTER TYPE order_status RENAME VALUE 'PAID' TO 'SETTLED';
 * }</pre>
 * Explicitly positioned additions are accepted:
 * <pre>{@code
 * ALTER TYPE order_status ADD VALUE 'PENDING' BEFORE 'PAID';
 * ALTER TYPE order_status ADD VALUE IF NOT EXISTS 'REFUNDED' AFTER 'CANCELLED';
 * }</pre>
 */
public class EnumValueChangeLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.EnumValueChangeLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern ALTER_TYPE = Pattern.compile(
            "^\\s*ALTER\\s+TYPE\\s+(?:IF\\s+EXISTS\\s+)?" + QUALIFIED_IDENTIFIER
                    + "\\s+([\\s\\S]+)$",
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
        Matcher alterType = ALTER_TYPE.matcher(statement);
        if (!alterType.matches()) {
            return List.of();
        }
        String action = alterType.group(1);
        String normalizedAction = SqlStatementText.normalize(action);
        List<String> words = SqlStatementText.tokenize(normalizedAction).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        if (containsSequence(words, "RENAME", "VALUE")) {
            return List.of(new ScriptLint(
                    "ALTER TYPE ... RENAME VALUE changes an existing enum label that deployed code "
                            + "and stored data may reference; add a new value instead"));
        }
        if (containsSequence(words, "ADD", "VALUE")
                && !SqlStatementText.hasTopLevelKeyword(normalizedAction, "BEFORE")
                && !SqlStatementText.hasTopLevelKeyword(normalizedAction, "AFTER")) {
            return List.of(new ScriptLint(
                    "ALTER TYPE ... ADD VALUE without BEFORE or AFTER appends the enum value at "
                            + "the end of its sort order"));
        }
        return List.of();
    }

    private static boolean containsSequence(List<String> words, String first, String second) {
        for (int index = 0; index + 1 < words.size(); index++) {
            if (first.equals(words.get(index)) && second.equals(words.get(index + 1))) {
                return true;
            }
        }
        return false;
    }

}
