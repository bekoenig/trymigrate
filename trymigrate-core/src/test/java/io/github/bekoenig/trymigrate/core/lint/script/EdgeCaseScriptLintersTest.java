package io.github.bekoenig.trymigrate.core.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EdgeCaseScriptLintersTest {

    private final AddColumnNotNullWithoutDefaultLinter addColumnNotNull =
            new AddColumnNotNullWithoutDefaultLinter();
    private final AlterColumnTypeLinter alterColumnType = new AlterColumnTypeLinter();
    private final BanDuplicateColumnAssignmentsLinter duplicateColumnAssignments =
            new BanDuplicateColumnAssignmentsLinter();
    private final DmlTautologicalWhereLinter tautologicalWhere = new DmlTautologicalWhereLinter();
    private final DmlWithoutWhereLinter dmlWithoutWhere = new DmlWithoutWhereLinter();
    private final DropTableOrColumnLinter dropTableOrColumn = new DropTableOrColumnLinter();
    private final TransactionControlLinter transactionControl = new TransactionControlLinter();
    private final UnnamedConstraintLinter unnamedConstraint = new UnnamedConstraintLinter();
    private final GrantAllOrPublicLinter grantAllOrPublic = new GrantAllOrPublicLinter();
    private final DynamicSqlLinter dynamicSql = new DynamicSqlLinter();

    @Test
    @DisplayName("GIVEN multiline DDL with comments between keywords WHEN linting THEN still detect findings")
    void commentsBetweenKeywordsAndMultilineDdl() {
        List<ScriptLint> addFindings = addColumnNotNull.lint(
                "-- migration\nALTER /* guard */ TABLE \"app\".\"customers\"\n"
                        + "  ADD /* column */ COLUMN \"status\" varchar(20)\n  NOT NULL;");
        List<ScriptLint> typeFindings = alterColumnType.lint(
                "ALTER /* c */ TABLE \"app\".\"orders\"\n"
                        + "  ALTER /* c */ COLUMN \"total\"\n"
                        + "  SET /* c */ DATA /* c */ TYPE\n  numeric(12, 2);");
        List<ScriptLint> unnamedFindings = unnamedConstraint.lint(
                "ALTER TABLE orders\n  ADD /* c */ UNIQUE /* c */ (order_number);");

        assertThat(addFindings).hasSize(1);
        assertThat(typeFindings).hasSize(1);
        assertThat(typeFindings.get(0).message()).contains("ALTER COLUMN total TYPE numeric(12, 2)");
        assertThat(unnamedFindings).hasSize(1);
        assertThat(unnamedFindings.get(0).message()).contains("UNIQUE");
    }

    @Test
    @DisplayName("GIVEN keywords only inside comments, strings, or quoted identifiers WHEN linting THEN ignore them")
    void keywordContentInCommentsAndQuotedText() {
        String commented = "/* DROP TABLE legacy;\n"
                + "   ALTER TABLE customers ADD COLUMN status int NOT NULL;\n"
                + "*/\n"
                + "-- ALTER TABLE customers DROP COLUMN status;\n"
                + "SELECT 'DROP TABLE legacy;', \"DROP TABLE quoted\", `DROP COLUMN`, [DROP TABLE bracket];";

        assertThat(dropTableOrColumn.lint(commented)).isEmpty();
        assertThat(addColumnNotNull.lint(commented)).isEmpty();
        assertThat(unnamedConstraint.lint(commented)).isEmpty();
    }

    @Test
    @DisplayName("GIVEN nested block comment WHEN linting destructive statements THEN ignore nested comment content")
    void nestedBlockComment() {
        String sql = "/* outer /* inner */ DROP TABLE legacy; */ SELECT 1;";

        assertThat(dropTableOrColumn.lint(sql)).isEmpty();
    }

    @Test
    @DisplayName("GIVEN doubled quote escapes in strings WHEN linting THEN do not end literal early")
    void doubledQuoteInStrings() {
        String sql = "SELECT 'it''s DROP TABLE legacy; ALTER TABLE t ADD COLUMN x int NOT NULL' AS note;";

        assertThat(dropTableOrColumn.lint(sql)).isEmpty();
        assertThat(addColumnNotNull.lint(sql)).isEmpty();
    }

    @Test
    @DisplayName("GIVEN dollar-quoted function body with DDL WHEN linting THEN ignore body content")
    void dollarQuotedFunctionBody() {
        String sql = "CREATE FUNCTION f() RETURNS void LANGUAGE plpgsql AS $body$\n"
                + "BEGIN\n"
                + "  EXECUTE 'DROP TABLE legacy';\n"
                + "END\n"
                + "$body$;";

        assertThat(dropTableOrColumn.lint(sql)).isEmpty();
        assertThat(dynamicSql.lint(sql)).isEmpty();
    }

    @Test
    @DisplayName("GIVEN duplicate assignments with quoted identifiers and escaped quotes WHEN linting THEN report duplicate")
    void duplicateAssignmentsWithQuotesAndStrings() {
        List<ScriptLint> findings = duplicateColumnAssignments.lint(
                "UPDATE \"app\".\"customers\"\n"
                        + "SET \"status\" = 'active, blocked',\n"
                        + "    \"status\" = 'it''s blocked'\n"
                        + "WHERE \"id\" = 1;");

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("status").contains("UPDATE");
    }

    @Test
    @DisplayName("GIVEN multiline DML and comments WHEN linting tautological or missing WHERE THEN detect correctly")
    void multilineDmlAndWhereHandling() {
        List<ScriptLint> tautological = tautologicalWhere.lint(
                "UPDATE customers\n"
                        + "SET status = 'archived'\n"
                        + "WHERE (\n  NOT /* comment */ FALSE\n);");
        List<ScriptLint> deleteTautological = tautologicalWhere.lint(
                "DELETE FROM orders\nWHERE /* comment */ 1 = 1; -- trailing");
        List<ScriptLint> missingWhere = dmlWithoutWhere.lint(
                "UPDATE customers\nSET status = 'archived';");

        assertThat(tautological).hasSize(1);
        assertThat(deleteTautological).hasSize(1);
        assertThat(missingWhere).hasSize(1);
        assertThat(tautologicalWhere.lint(
                "UPDATE customers SET note = 'WHERE 1 = 1' WHERE id = 1;")).isEmpty();
        assertThat(dmlWithoutWhere.lint(
                "UPDATE customers SET note = 'WHERE 1 = 1' WHERE id = 1;")).isEmpty();
    }

    @Test
    @DisplayName("GIVEN procedural blocks and comments WHEN linting transaction control THEN only flag transactions")
    void transactionControlProceduralBlocks() {
        assertThat(transactionControl.lint("BEGIN /* explicit */;")).hasSize(1);
        assertThat(transactionControl.lint("-- BEGIN;\nSELECT 1;")).isEmpty();
        assertThat(transactionControl.lint(
                "BEGIN\n/* sql server */ TRY\nSELECT 1;\nEND TRY\n"
                        + "BEGIN CATCH\nSELECT 2;\nEND CATCH;")).isEmpty();
        assertThat(transactionControl.lint(
                "BEGIN\n/* atomic */ ATOMIC\nSELECT 1;\nEND;")).isEmpty();
        assertThat(transactionControl.lint(
                "SELECT 'BEGIN; COMMIT;';")).isEmpty();
    }

    @Test
    @DisplayName("GIVEN comments and quoted literals in grants WHEN linting THEN distinguish privileges and roles")
    void grantParsingWithCommentsAndStrings() {
        assertThat(grantAllOrPublic.lint(
                "GRANT /* not all */ SELECT ON orders TO app_user;")).isEmpty();
        assertThat(grantAllOrPublic.lint(
                "GRANT SELECT ON orders TO /* public */ app_user;")).isEmpty();
        assertThat(grantAllOrPublic.lint(
                "GRANT SELECT ON orders TO \"PUBLIC\";")).isEmpty();
        assertThat(grantAllOrPublic.lint(
                "GRANT /* c */ SELECT ON orders TO public;")).hasSize(1);
    }

}
