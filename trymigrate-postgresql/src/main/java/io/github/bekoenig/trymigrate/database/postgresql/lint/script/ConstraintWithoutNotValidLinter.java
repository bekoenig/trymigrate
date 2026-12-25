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
 * PostgreSQL linter detecting {@code FOREIGN KEY} and {@code CHECK} constraints added without
 * {@code NOT VALID}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE orders ADD CONSTRAINT fk_customer FOREIGN KEY (customer_id) REFERENCES customers (id);
 * ALTER TABLE orders ADD CONSTRAINT ck_total CHECK (total >= 0);
 * }</pre>
 * Adding {@code NOT VALID} prevents the finding until the constraint is validated separately.
 */
public class ConstraintWithoutNotValidLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.ConstraintWithoutNotValidLinter";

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
        Matcher matcher = ALTER_TABLE.matcher(masked);
        if (!matcher.matches()) {
            return List.of();
        }
        List<ScriptLint> findings = new ArrayList<>();
        for (String action : SqlStatementText.splitTopLevel(matcher.group(1), ',')) {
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
            String type = words.get(index);
            boolean foreignKey = "FOREIGN".equals(type)
                    && index + 1 < words.size() && "KEY".equals(words.get(index + 1));
            boolean check = "CHECK".equals(type);
            if ((foreignKey || check) && !SqlStatementText.hasTopLevelPhrase(normalized, "NOT", "VALID")) {
                findings.add(new ScriptLint((foreignKey ? "FOREIGN KEY" : "CHECK")
                        + " constraint without NOT VALID"));
            }
        }
        return findings;
    }

}
