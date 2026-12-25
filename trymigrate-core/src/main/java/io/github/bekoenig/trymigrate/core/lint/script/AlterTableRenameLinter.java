package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;

/**
 * Default linter detecting breaking table or column renames: {@code ALTER TABLE ... RENAME},
 * MySQL/MariaDB/DB2 {@code RENAME TABLE ... TO ...}, and SQL Server {@code EXEC sp_rename}.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * ALTER TABLE customers RENAME TO clients;
 * ALTER TABLE customers RENAME COLUMN email TO email_address;
 * RENAME TABLE customers TO clients;
 * EXEC sp_rename 'dbo.customers', 'clients';
 * }</pre>
 */
public class AlterTableRenameLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID = "io.github.bekoenig.trymigrate.core.lint.script.AlterTableRenameLinter";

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
        List<SqlStatementText.Token> tokens = SqlStatementText.tokenize(normalized);
        if (startsAlterTable(tokens) && renamesAfterTableName(tokens)) {
            return List.of(new ScriptLint("Breaking schema change: ALTER TABLE ... RENAME"));
        }
        String keyword = SqlStatementText.firstStatementKeyword(normalized);
        if ("RENAME".equals(keyword)
                && SqlStatementText.hasTopLevelPhrase(normalized, "RENAME", "TABLE")) {
            return List.of(new ScriptLint("Breaking schema change: RENAME TABLE"));
        }
        if (("EXEC".equals(keyword) || "EXECUTE".equals(keyword))
                && SqlStatementText.hasTopLevelPhrase(normalized, "SP_RENAME")) {
            return List.of(new ScriptLint("Breaking schema change: sp_rename"));
        }
        return List.of();
    }

    private static boolean startsAlterTable(List<SqlStatementText.Token> tokens) {
        List<SqlStatementText.Token> topLevel = tokens.stream()
                .filter(token -> token.depth() == 0 && token.word())
                .toList();
        return topLevel.size() >= 2
                && topLevel.get(0).isWord("ALTER")
                && topLevel.get(1).isWord("TABLE");
    }

    private static boolean renamesAfterTableName(List<SqlStatementText.Token> tokens) {
        int index = indexAfterWord(tokens, 0, "ALTER");
        if (index < 0) {
            return false;
        }
        index = indexAfterWord(tokens, index, "TABLE");
        if (index < 0) {
            return false;
        }
        // optional IF EXISTS / ONLY (PostgreSQL)
        if (index + 2 < tokens.size()
                && tokens.get(index).isWord("IF")
                && tokens.get(index + 1).isWord("EXISTS")) {
            index += 2;
        }
        if (index < tokens.size() && tokens.get(index).isWord("ONLY")) {
            index++;
        }
        // skip qualified table name: identifier (. identifier)*
        if (!skipWord(tokens, index)) {
            return false;
        }
        index = nextToken(tokens, index);
        while (index >= 0 && tokenIsSymbol(tokens, index, ".")) {
            index = nextToken(tokens, index);
            if (index < 0 || !skipWord(tokens, index)) {
                return false;
            }
            index = nextToken(tokens, index);
        }
        return index >= 0 && tokens.get(index).isWord("RENAME");
    }

    private static boolean skipWord(List<SqlStatementText.Token> tokens, int index) {
        return index >= 0 && index < tokens.size() && (tokens.get(index).word() || tokens.get(index).isSymbol("."));
    }

    private static boolean tokenIsSymbol(List<SqlStatementText.Token> tokens, int index, String symbol) {
        return index >= 0 && index < tokens.size() && tokens.get(index).isSymbol(symbol);
    }

    private static int nextToken(List<SqlStatementText.Token> tokens, int current) {
        return current + 1 < tokens.size() ? current + 1 : -1;
    }

    private static int indexAfterWord(List<SqlStatementText.Token> tokens, int start, String word) {
        for (int i = start; i < tokens.size(); i++) {
            if (tokens.get(i).depth() == 0 && tokens.get(i).isWord(word)) {
                return i + 1;
            }
        }
        return -1;
    }

}
