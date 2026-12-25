package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import schemacrawler.tools.lint.LintSeverity;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Default DDL linter detecting identifiers that exceed the maximum length that can be stored
 * without silent truncation or rejection.
 * <p>
 * The default limit is 63 bytes, matching PostgreSQL's {@code NAMEDATALEN - 1} limit. MySQL and
 * MariaDB allow 64 characters, while DB2, Oracle, and SQL Server allow 128; using a single portable
 * limit avoids migrations that fail or silently truncate object names on one of the supported
 * databases. Use the {@code maxLength} configuration parameter to raise the limit when targeting a
 * single database family with longer identifiers.
 * <p>
 * Examples that are flagged (with the default limit):
 * <pre>{@code
 * CREATE TABLE customer_order_fulfillment_adjustment_history (id bigint);
 * ALTER TABLE orders ADD COLUMN international_shipping_delivery_confirmation_code text;
 * CREATE INDEX idx_order_items_fulfillment_adjustment_history_order_id ON order_items (order_id);
 * }</pre>
 * Identifiers are measured in UTF-8 bytes, so multibyte names reach the limit sooner.
 */
public class IdentifierTooLongLinter implements TrymigrateStatementLinter, TrymigratePlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.core.lint.script.IdentifierTooLongLinter";

    /**
     * Configuration key for the maximum identifier length in UTF-8 bytes.
     */
    public static final String CONFIG_MAX_LENGTH = "maxLength";

    private static final int DEFAULT_MAX_LENGTH = 63;
    private static final Set<String> DDL_KEYWORDS = Set.of(
            "CREATE", "ALTER", "DROP", "RENAME", "COMMENT", "GRANT", "REVOKE", "TRUNCATE");

    private int maxLength = DEFAULT_MAX_LENGTH;

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.medium;
    }

    @Override
    public void configure(Map<String, Object> config) {
        if (config == null) {
            return;
        }
        Object value = config.get(CONFIG_MAX_LENGTH);
        if (value != null) {
            int parsed = parseInt(value);
            if (parsed > 0) {
                maxLength = parsed;
            }
        }
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        String masked = SqlStatementText.maskCommentsAndStrings(sql);
        String statement = SqlStatementText.stripTrailingTerminator(masked);
        String keyword = SqlStatementText.firstStatementKeyword(
                SqlStatementText.normalize(statement));
        if (keyword == null || !DDL_KEYWORDS.contains(keyword)) {
            return List.of();
        }

        Set<String> seen = new LinkedHashSet<>();
        List<ScriptLint> findings = new ArrayList<>();
        scanIdentifiers(statement, seen, findings);
        return findings;
    }

    private void scanIdentifiers(String sql, Set<String> seen, List<ScriptLint> findings) {
        int index = 0;
        int length = sql.length();
        while (index < length) {
            char current = sql.charAt(index);
            if (current == '"' || current == '`' || current == '[') {
                int end = skipQuotedIdentifier(sql, index);
                String value = SqlStatementText.unquoteIdentifier(sql.substring(index, end));
                addIfTooLong(value, seen, findings);
                index = end;
                continue;
            }
            if (current == '#' && index + 1 < length
                    && (Character.isLetter(sql.charAt(index + 1)) || sql.charAt(index + 1) == '#')) {
                int end = scanUnquotedIdentifier(sql, index + 1);
                if (end > index + 1) {
                    addIfTooLong(sql.substring(index, end), seen, findings);
                    index = end;
                    continue;
                }
            }
            if (Character.isLetter(current) || current == '_') {
                int end = scanUnquotedIdentifier(sql, index);
                addIfTooLong(sql.substring(index, end), seen, findings);
                index = end;
                continue;
            }
            index++;
        }
    }

    private void addIfTooLong(String identifier, Set<String> seen, List<ScriptLint> findings) {
        int bytes = identifier.getBytes(StandardCharsets.UTF_8).length;
        if (bytes <= maxLength || !seen.add(identifier)) {
            return;
        }
        findings.add(new ScriptLint("Identifier '" + identifier + "' is " + bytes
                + " bytes long; maximum supported length is " + maxLength + " bytes"));
    }

    private static int skipQuotedIdentifier(String sql, int start) {
        char open = sql.charAt(start);
        char close = open == '[' ? ']' : open;
        int index = start + 1;
        while (index < sql.length()) {
            if (sql.charAt(index) == close) {
                if (index + 1 < sql.length() && sql.charAt(index + 1) == close) {
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            index++;
        }
        return sql.length();
    }

    private static int scanUnquotedIdentifier(String sql, int start) {
        int index = start;
        while (index < sql.length()) {
            char part = sql.charAt(index);
            if (!Character.isLetterOrDigit(part) && part != '_' && part != '$' && part != '#') {
                break;
            }
            index++;
        }
        return index;
    }

    private static int parseInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

}
