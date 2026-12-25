package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting {@code DROP ... CASCADE} and {@code ALTER ... DROP ... CASCADE}
 * statements. Cascading deletes defined by foreign keys ({@code ON DELETE CASCADE} or
 * {@code ON UPDATE CASCADE}) are not reported.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * DROP TABLE customers CASCADE;
 * ALTER TABLE orders DROP COLUMN customer_id CASCADE;
 * DROP TABLE customers CASCADE CONSTRAINTS;
 * }</pre>
 */
public class DropCascadeLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID = "io.github.bekoenig.trymigrate.core.lint.script.DropCascadeLinter";

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + SqlStatementText.QUALIFIED_IDENTIFIER + "\\s+([\\s\\S]+)$",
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
        String normalized = SqlStatementText.normalize(statement);
        String keyword = SqlStatementText.firstStatementKeyword(normalized);
        boolean dropsCascade = false;
        if ("DROP".equals(keyword)) {
            dropsCascade = hasCascadeNotOnDelete(normalized);
        } else if ("ALTER".equals(keyword)) {
            Matcher alterTable = ALTER_TABLE.matcher(statement);
            if (alterTable.matches()) {
                for (String action : SqlStatementText.splitTopLevel(alterTable.group(1), ',')) {
                    String normalizedAction = SqlStatementText.normalize(action);
                    if (SqlStatementText.hasTopLevelKeyword(normalizedAction, "DROP")
                            && hasCascadeNotOnDelete(normalizedAction)) {
                        dropsCascade = true;
                        break;
                    }
                }
            }
        }
        if (dropsCascade) {
            return List.of(new ScriptLint("Destructive statement: DROP ... CASCADE"));
        }
        return List.of();
    }

    private static boolean hasCascadeNotOnDelete(String normalizedSql) {
        List<String> words = SqlStatementText.tokenize(normalizedSql).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        for (int index = 0; index < words.size(); index++) {
            if ("CASCADE".equals(words.get(index))) {
                String previous = index > 0 ? words.get(index - 1) : "";
                if (!"DELETE".equals(previous) && !"UPDATE".equals(previous)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String stripTrailingTerminator(String sql) {
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

}
