package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default linter detecting blocking table and index maintenance operations.
 * <p>
 * MySQL/MariaDB {@code OPTIMIZE TABLE}, {@code REPAIR TABLE}, {@code ALTER TABLE ... FORCE},
 * {@code ALGORITHM=COPY}, and {@code LOCK=SHARED/EXCLUSIVE}; Oracle {@code SHRINK SPACE} and
 * {@code MOVE}; and SQL Server offline {@code ALTER INDEX ... REBUILD} without
 * {@code ONLINE = ON} or legacy {@code DBCC DBREINDEX}/{@code DBCC INDEXDEFRAG} rebuild or copy
 * tables under locks that block application writes for the duration of the operation. Use online
 * online DDL or an expand/contract rollout with a replacement table instead.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * OPTIMIZE TABLE orders;
 * REPAIR TABLE orders;
 * ALTER TABLE orders FORCE;
 * ALTER TABLE orders ENGINE = InnoDB, ALGORITHM = COPY;
 * ALTER TABLE orders ENGINE = InnoDB, LOCK = SHARED;
 * ALTER TABLE orders SHRINK SPACE;
 * ALTER TABLE orders MOVE TABLESPACE fast_storage;
 * ALTER INDEX idx_orders_status ON orders REBUILD;
 * DBCC DBREINDEX ('orders');
 * }</pre>
 * Online forms such as {@code ALTER INDEX ... REBUILD WITH (ONLINE = ON)},
 * {@code ALTER INDEX ... REBUILD ONLINE}, {@code ALGORITHM=INPLACE}, and {@code LOCK=NONE} are
 * accepted.
 */
public class BlockingMaintenanceLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.BlockingMaintenanceLinter";

    private static final String IDENTIFIER = SqlStatementText.IDENTIFIER;
    private static final String QUALIFIED_IDENTIFIER = SqlStatementText.QUALIFIED_IDENTIFIER;

    private static final Pattern TABLE_MAINTENANCE = Pattern.compile(
            "^\\s*(OPTIMIZE|REPAIR)\\s+(?:(?:NO_WRITE_TO_BINLOG|LOCAL)\\s+)?TABLE\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_TABLE = Pattern.compile(
            "^\\s*ALTER\\s+(?:ONLINE\\s+)?TABLE\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALTER_TABLE_DIRECT_ACTION = Pattern.compile(
            "^\\s*ALTER\\s+(?:ONLINE\\s+)?TABLE\\s+(?:IF\\s+EXISTS\\s+)?(?:ONLY\\s+)?"
                    + QUALIFIED_IDENTIFIER + "\\s+(MOVE|SHRINK\\s+SPACE|FORCE)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ALGORITHM_COPY = Pattern.compile(
            "\\bALGORITHM\\s*(?:=\\s*)?COPY\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern BLOCKING_LOCK = Pattern.compile(
            "\\bLOCK\\s*(?:=\\s*)?(SHARED|EXCLUSIVE)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern ONLINE_OPTION = Pattern.compile(
            "\\bONLINE\\s*=\\s*ON\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern SQLSERVER_ALTER_INDEX = Pattern.compile(
            "^\\s*ALTER\\s+INDEX\\b", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern DBCC_MAINTENANCE = Pattern.compile(
            "^\\s*DBCC\\s+(DBREINDEX|INDEXDEFRAG)\\b", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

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
        String statement = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.maskCommentsAndStrings(sql));
        if (statement.isBlank()) {
            return List.of();
        }
        List<ScriptLint> findings = new ArrayList<>();

        Matcher maintenance = TABLE_MAINTENANCE.matcher(statement);
        if (maintenance.find()) {
            findings.add(new ScriptLint(maintenance.group(1).toUpperCase(Locale.ROOT)
                    + " TABLE rebuilds or repairs the table and blocks concurrent writes"));
        }

        if (ALTER_TABLE.matcher(statement).find()) {
            Matcher direct = ALTER_TABLE_DIRECT_ACTION.matcher(statement);
            if (direct.find()) {
                String action = direct.group(1).replaceAll("\\s+", " ")
                        .toUpperCase(Locale.ROOT);
                findings.add(new ScriptLint("ALTER TABLE " + action
                        + " rewrites or compacts the table and blocks concurrent writes"));
            }
            Matcher copy = ALGORITHM_COPY.matcher(statement);
            if (copy.find()) {
                findings.add(new ScriptLint(
                        "ALGORITHM=COPY copies the table and blocks concurrent writes during ALTER TABLE"));
            }
            Matcher lock = BLOCKING_LOCK.matcher(statement);
            if (lock.find()) {
                findings.add(new ScriptLint("LOCK=" + lock.group(1).toUpperCase(Locale.ROOT)
                        + " blocks concurrent writes during ALTER TABLE"));
            }
        }

        if (SQLSERVER_ALTER_INDEX.matcher(statement).find()) {
            String normalized = SqlStatementText.normalize(statement);
            if (SqlStatementText.hasTopLevelKeyword(normalized, "REBUILD")
                    && !ONLINE_OPTION.matcher(statement).find()
                    && !SqlStatementText.hasTopLevelKeyword(normalized, "ONLINE")) {
                findings.add(new ScriptLint(
                        "ALTER INDEX ... REBUILD without online mode blocks writes during index rebuild"));
            }
        }

        Matcher dbcc = DBCC_MAINTENANCE.matcher(statement);
        if (dbcc.find()) {
            findings.add(new ScriptLint("DBCC " + dbcc.group(1).toUpperCase(Locale.ROOT)
                    + " runs offline index maintenance and blocks writes"));
        }
        return findings;
    }

}
