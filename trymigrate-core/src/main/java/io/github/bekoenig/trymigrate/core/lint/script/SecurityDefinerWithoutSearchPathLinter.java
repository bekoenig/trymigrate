package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Default linter detecting PostgreSQL-style {@code SECURITY DEFINER} routines without a fixed
 * {@code search_path}.
 * <p>
 * Example that is flagged:
 * <pre>{@code
 * CREATE FUNCTION run_as_owner() RETURNS void
 * LANGUAGE plpgsql SECURITY DEFINER AS $$ BEGIN NULL; END $$;
 * }</pre>
 * Declaring {@code SET search_path = pg_catalog, public} on the same statement is accepted.
 * MySQL/MariaDB {@code SQL SECURITY DEFINER} clauses are not reported because they do not use a
 * {@code search_path}.
 */
public class SecurityDefinerWithoutSearchPathLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.SecurityDefinerWithoutSearchPathLinter";

    private static final Pattern FIXED_SEARCH_PATH = Pattern.compile(
            "\\bSET\\s+search_path\\s*(?:=|TO)\\s*\\S+", Pattern.CASE_INSENSITIVE);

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
        if (!SqlStatementText.hasTopLevelPhrase(normalized, "SECURITY", "DEFINER")
                || isMySqlSqlSecurityDefiner(normalized)) {
            return List.of();
        }
        if (!FIXED_SEARCH_PATH.matcher(normalized).find()) {
            return List.of(new ScriptLint("Security issue: SECURITY DEFINER without fixed search_path"));
        }
        return List.of();
    }

    private static boolean isMySqlSqlSecurityDefiner(String normalized) {
        List<String> words = SqlStatementText.tokenize(normalized).stream()
                .filter(token -> token.depth() == 0 && token.word())
                .map(token -> token.text().toUpperCase(Locale.ROOT))
                .toList();
        for (int index = 0; index + 2 < words.size(); index++) {
            if ("SQL".equals(words.get(index))
                    && "SECURITY".equals(words.get(index + 1))
                    && "DEFINER".equals(words.get(index + 2))) {
                boolean postgresLanguageSql = index > 0 && "LANGUAGE".equals(words.get(index - 1));
                if (!postgresLanguageSql) {
                    return true;
                }
            }
        }
        return false;
    }

}
