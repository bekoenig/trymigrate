package io.github.bekoenig.trymigrate.database.postgresql.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateStatementLinter;
import io.github.bekoenig.trymigrate.database.postgresql.TrymigratePostgreSQLPlugin;
import schemacrawler.tools.lint.LintSeverity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PostgreSQL linter detecting columns that use approximate floating-point data types
 * ({@code real}, {@code double precision}, {@code float}, {@code float4}, or {@code float8}).
 * <p>
 * Binary floating-point cannot represent many decimal fractions exactly. Using it for money,
 * quantities, measurements, or business calculations introduces rounding errors that accumulate in
 * aggregates and comparisons. Prefer {@code numeric} with an explicit precision and scale for exact
 * decimal values; use floating point only for scientific or approximate measurements where that
 * trade-off is intentional.
 * <p>
 * Examples that are flagged:
 * <pre>{@code
 * CREATE TABLE invoices (id bigint, amount real);
 * ALTER TABLE measurements ADD COLUMN value double precision;
 * ALTER TABLE orders ALTER COLUMN total TYPE float8;
 * }</pre>
 * {@code numeric(12, 2)}, {@code decimal}, and {@code integer} columns are accepted.
 */
public class FloatingPointTypeLinter
        implements TrymigrateStatementLinter, TrymigratePostgreSQLPlugin {

    public static final String ID =
            "io.github.bekoenig.trymigrate.database.postgresql.lint.script.FloatingPointTypeLinter";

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
        List<ScriptLint> findings = new ArrayList<>();
        for (DataTypeSupport.TypeUsage usage : DataTypeSupport.findTypeUsages(sql)) {
            String first = usage.firstWord();
            if (!isFloatingPoint(first)) {
                continue;
            }
            String displayType = String.join(" ", usage.typeWords()).toLowerCase(Locale.ROOT);
            findings.add(new ScriptLint("Column " + usage.column()
                    + " uses approximate floating-point type " + displayType
                    + "; prefer numeric for exact values"));
        }
        return findings;
    }

    private static boolean isFloatingPoint(String typeName) {
        return "REAL".equals(typeName)
                || "DOUBLE".equals(typeName)
                || "FLOAT".equals(typeName)
                || "FLOAT4".equals(typeName)
                || "FLOAT8".equals(typeName);
    }

}
