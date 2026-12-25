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
 * PostgreSQL linter detecting {@code ALTER TABLE ... ADD CONSTRAINT ... PRIMARY KEY} and
 * {@code ADD ... UNIQUE} constraints that build a new index instead of attaching an existing one
 * with {@code USING INDEX}.
 * <p>
 * Building the index inline holds a lock that blocks writes for the duration of the build. Create
 * the index with {@code CONCURRENTLY} first and then attach it.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE orders ADD CONSTRAINT pk_orders PRIMARY KEY (id);
 * ALTER TABLE orders ADD CONSTRAINT uq_orders_number UNIQUE (order_number);
 * ALTER TABLE orders ADD UNIQUE (customer_id, order_number);
 * }</pre>
 * Using an existing index is accepted:
 * <pre>{@code
 * ALTER TABLE orders ADD CONSTRAINT pk_orders PRIMARY KEY USING INDEX ux_orders_id;
 * ALTER TABLE orders ADD CONSTRAINT uq_orders_number UNIQUE USING INDEX ux_orders_number;
 * }</pre>
 */
public class ConstraintWithoutUsingIndexLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.ConstraintWithoutUsingIndexLinter";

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
            String normalized = SqlStatementText.normalize(action).trim();
            List<String> words = SqlStatementText.tokenize(normalized).stream()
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
            if (index >= words.size()) {
                continue;
            }
            String constraintType = null;
            if ("PRIMARY".equals(words.get(index))
                    && index + 1 < words.size() && "KEY".equals(words.get(index + 1))) {
                constraintType = "PRIMARY KEY";
            } else if ("UNIQUE".equals(words.get(index))) {
                constraintType = "UNIQUE";
            }
            if (constraintType == null) {
                continue;
            }
            if (!SqlStatementText.hasTopLevelPhrase(normalized, "USING", "INDEX")) {
                findings.add(new ScriptLint(constraintType
                        + " constraint without USING INDEX locks the table and builds an index"));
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
