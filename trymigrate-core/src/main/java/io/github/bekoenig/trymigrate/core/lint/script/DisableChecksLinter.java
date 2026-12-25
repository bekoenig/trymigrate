package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Default linter detecting statements that disable database integrity checks or constraints.
 * <p>
 * MySQL/MariaDB {@code SET FOREIGN_KEY_CHECKS = 0} and {@code SET UNIQUE_CHECKS = 0}, PostgreSQL
 * {@code SET session_replication_role = replica}, H2/HSQLDB referential integrity disabled, SQL
 * Server {@code NOCHECK CONSTRAINT}/ {@code WITH NOCHECK ADD}, and Oracle
 * {@code DISABLE CONSTRAINT} suppress validation globally or for a table. Migrations that rely on
 * them can leave orphaned rows, duplicate keys, or unvalidated constraints that the database
 * silently stops enforcing for later sessions and application traffic.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * SET FOREIGN_KEY_CHECKS = 0;
 * SET SESSION UNIQUE_CHECKS = 0;
 * SET session_replication_role = 'replica';
 * SET REFERENTIAL_INTEGRITY FALSE;
 * ALTER TABLE orders NOCHECK CONSTRAINT ALL;
 * ALTER TABLE orders WITH NOCHECK ADD CONSTRAINT fk_orders_customer
 *     FOREIGN KEY (customer_id) REFERENCES customers (id);
 * ALTER TABLE orders DISABLE CONSTRAINT fk_orders_customer;
 * }</pre>
 * Re-enabling checks or validating constraints with {@code ENABLE CONSTRAINT},
 * {@code CHECK CONSTRAINT}, and ordinary {@code ADD CONSTRAINT} statements is accepted.
 */
public class DisableChecksLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.DisableChecksLinter";

    private static final Pattern MYSQL_DISABLE_CHECKS = Pattern.compile(
            "^\\s*SET\\s+(?:(?:SESSION|GLOBAL|LOCAL)\\s+)?"
                    + "(?:@@(?:SESSION\\.|GLOBAL\\.)?)?"
                    + "(FOREIGN_KEY_CHECKS|UNIQUE_CHECKS)\\s*(?:=|:=)\\s*"
                    + "'?(?:0|OFF|FALSE)'?(?:\\s*;)?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern POSTGRES_DISABLE_CHECKS = Pattern.compile(
            "^\\s*SET\\s+(?:(?:SESSION|LOCAL)\\s+)?session_replication_role\\s*"
                    + "(?:=|TO)\\s*'?REPLICA'?(?:\\s*;)?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern SQLSERVER_DISABLE_CHECK = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+[\\s\\S]+\\bNOCHECK\\s+CONSTRAINT\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern SQLSERVER_NOCHECK_ADD = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+[\\s\\S]+\\bWITH\\s+NOCHECK\\s+ADD\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern H2_HSQL_REFERENTIAL_INTEGRITY = Pattern.compile(
            "^\\s*SET\\s+(?:DATABASE\\s+)?REFERENTIAL(?:\\s+|_)INTEGRITY\\s+"
                    + "(?:FALSE|OFF|0)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern ORACLE_DISABLE_CONSTRAINT = Pattern.compile(
            "^\\s*ALTER\\s+TABLE\\s+[\\s\\S]+\\bDISABLE\\s+"
                    + "(?:CONSTRAINT|PRIMARY\\s+KEY|UNIQUE|CHECK|FOREIGN\\s+KEY)\\b",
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
        String statement = SqlStatementText.stripTrailingTerminator(
                SqlStatementText.stripComments(sql));
        if (statement.isBlank()) {
            return List.of();
        }
        if (MYSQL_DISABLE_CHECKS.matcher(statement).matches()) {
            return List.of(new ScriptLint(
                    "Disabling FOREIGN_KEY_CHECKS/UNIQUE_CHECKS lets invalid data bypass integrity checks"));
        }
        if (POSTGRES_DISABLE_CHECKS.matcher(statement).matches()) {
            return List.of(new ScriptLint(
                    "session_replication_role = replica disables triggers, foreign keys, and constraint checks"));
        }
        if (H2_HSQL_REFERENTIAL_INTEGRITY.matcher(statement).find()) {
            return List.of(new ScriptLint(
                    "Disabling referential integrity lets invalid references bypass foreign key checks"));
        }
        if (SQLSERVER_DISABLE_CHECK.matcher(statement).find()) {
            return List.of(new ScriptLint(
                    "NOCHECK CONSTRAINT disables constraint enforcement on the table"));
        }
        if (SQLSERVER_NOCHECK_ADD.matcher(statement).find()) {
            return List.of(new ScriptLint(
                    "WITH NOCHECK ADD skips validation of existing rows for the new constraint"));
        }
        if (ORACLE_DISABLE_CONSTRAINT.matcher(statement).find()) {
            return List.of(new ScriptLint(
                    "DISABLE CONSTRAINT disables constraint enforcement on the table"));
        }
        return List.of();
    }

}
