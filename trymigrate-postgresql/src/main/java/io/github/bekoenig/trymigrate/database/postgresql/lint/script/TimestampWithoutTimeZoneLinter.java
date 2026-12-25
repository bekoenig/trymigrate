package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;
import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

/**
 * PostgreSQL linter detecting {@code timestamp} columns without time zone.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE events (created_at timestamp);
 * ALTER TABLE events ADD COLUMN processed_at timestamp(6);
 * }</pre>
 * Using {@code timestamp with time zone} or {@code timestamptz} is accepted.
 */
public class TimestampWithoutTimeZoneLinter implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.TimestampWithoutTimeZoneLinter";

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
        List<SqlStatementText.Token> tokens = SqlStatementText.tokenize(SqlStatementText.normalize(sql));
        for (int i = 0; i < tokens.size(); i++) {
            if (!tokens.get(i).isWord("TIMESTAMP")) {
                continue;
            }
            int next = i + 1;
            if (next < tokens.size() && tokens.get(next).isSymbol("(")) {
                int baseDepth = tokens.get(next).depth();
                next++;
                while (next < tokens.size()
                        && !(tokens.get(next).isSymbol(")") && tokens.get(next).depth() == baseDepth)) {
                    next++;
                }
                if (next < tokens.size()) {
                    next++;
                }
            }
            boolean withTimeZone = next + 2 < tokens.size()
                    && tokens.get(next).isWord("WITH")
                    && tokens.get(next + 1).isWord("TIME")
                    && tokens.get(next + 2).isWord("ZONE");
            if (!withTimeZone) {
                return List.of(new ScriptLint("Use timestamp with time zone instead of timestamp without time zone"));
            }
        }
        return List.of();
    }

}
