package io.github.bekoenig.trymigrate.database.sqlserver.lint.script;

import io.github.bekoenig.trymigrate.core.lint.ScriptLint;
import io.github.bekoenig.trymigrate.core.lint.script.AddColumnNotNullWithoutDefaultLinter;
import io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter;
import io.github.bekoenig.trymigrate.core.lint.script.AlterTableRenameLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DisableChecksLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DmlTautologicalWhereLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropConstraintLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropNotNullLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropOtherObjectLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter;
import io.github.bekoenig.trymigrate.core.lint.script.DynamicSqlLinter;
import io.github.bekoenig.trymigrate.core.lint.script.MissingSchemaQualificationLinter;
import io.github.bekoenig.trymigrate.core.lint.script.TransactionControlLinter;
import io.github.bekoenig.trymigrate.core.lint.script.UnnamedConstraintLinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DialectScriptLintersTest {

    private final AddColumnNotNullWithoutDefaultLinter addColumnNotNull =
            new AddColumnNotNullWithoutDefaultLinter();
    private final AlterColumnTypeLinter alterColumnType = new AlterColumnTypeLinter();
    private final AlterTableRenameLinter alterTableRename = new AlterTableRenameLinter();
    private final DisableChecksLinter disableChecks = new DisableChecksLinter();
    private final DmlTautologicalWhereLinter tautologicalWhere = new DmlTautologicalWhereLinter();
    private final DropConstraintLinter dropConstraint = new DropConstraintLinter();
    private final DropNotNullLinter dropNotNull = new DropNotNullLinter();
    private final DropOtherObjectLinter dropOtherObject = new DropOtherObjectLinter();
    private final DropTableOrColumnLinter dropTableOrColumn = new DropTableOrColumnLinter();
    private final DynamicSqlLinter dynamicSql = new DynamicSqlLinter();
    private final MissingSchemaQualificationLinter missingSchemaQualification =
            new MissingSchemaQualificationLinter();
    private final TransactionControlLinter transactionControl = new TransactionControlLinter();
    private final UnnamedConstraintLinter unnamedConstraint = new UnnamedConstraintLinter();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE [dbo].[customers] ADD status varchar(20) NOT NULL;|true",
            "ALTER TABLE customers ADD COLUMN id bigint IDENTITY(1, 1) NOT NULL;|false",
            "ALTER TABLE #orders ADD COLUMN status varchar(20) NOT NULL;|true",
            "ALTER TABLE ##orders ADD COLUMN status varchar(20) NOT NULL;|true",
            "CREATE TABLE [dbo].[new_table] (id int);|false",
    })
    @DisplayName("GIVEN SQL Server SQL WHEN linting NOT NULL additions THEN support brackets and identity")
    void addColumnNotNullWithoutDefault(String sql, boolean expected) {
        if (sql.startsWith("CREATE TABLE")) {
            assertThat(addColumnNotNull.lint(List.of(
                    sql, "ALTER TABLE new_table ADD COLUMN extra int NOT NULL;"))).isEmpty();
        } else {
            assertThat(addColumnNotNull.lint(List.of(sql))).hasSize(expected ? 1 : 0);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE [dbo].[orders] ALTER COLUMN total DECIMAL(12, 2) NOT NULL;|1",
            "ALTER TABLE orders ALTER COLUMN total DECIMAL(12, 2) NULL;|1",
            "ALTER TABLE orders ALTER COLUMN total SET NOT NULL;|0",
    })
    @DisplayName("GIVEN SQL Server SQL WHEN linting column types THEN detect implicit ALTER COLUMN types")
    void alterColumnType(String sql, int expected) {
        assertThat(alterColumnType.lint(sql)).hasSize(expected);
    }

    @Test
    @DisplayName("GIVEN SQL Server SQL WHEN linting allowed types THEN match normalized target types")
    void alterColumnType_allowedTypes() {
        AlterColumnTypeLinter configured = new AlterColumnTypeLinter();
        configured.configure(Map.of(AlterColumnTypeLinter.CONFIG_ALLOWED_TYPES, "varchar, decimal"));

        assertThat(configured.lint(
                "ALTER TABLE [dbo].[orders] ALTER COLUMN total VARCHAR(200) NULL;")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN total DECIMAL(12, 2) NOT NULL;")).isEmpty();
        assertThat(configured.lint(
                "ALTER TABLE orders ALTER COLUMN total DATE NOT NULL;")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE [dbo].[customers] ALTER COLUMN email NVARCHAR(255) NULL;|true",
            "ALTER TABLE customers ALTER COLUMN email NVARCHAR(255) NOT NULL;|false",
            "ALTER TABLE customers ALTER COLUMN email VARCHAR(255) NULL;|true",
            "ALTER TABLE customers ALTER COLUMN email VARCHAR(255) NOT NULL;|false",
    })
    @DisplayName("GIVEN SQL Server SQL WHEN linting relaxed nullability THEN detect implicit NULL changes")
    void dropNotNull(String sql, boolean expected) {
        assertThat(dropNotNull.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @Test
    @DisplayName("GIVEN SQL Server bracketed identifiers WHEN dropping NOT NULL THEN format column")
    void dropNotNull_bracketedIdentifierMessage() {
        List<ScriptLint> findings = dropNotNull.lint(
                "ALTER TABLE [dbo].[My Table] ALTER COLUMN [Email] NVARCHAR(255) NULL;");

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("dbo.My Table.Email");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE [dbo].[orders] DROP CONSTRAINT [fk_orders_customer];|true",
            "ALTER TABLE orders DROP CONSTRAINT fk_orders_customer;|true",
    })
    @DisplayName("GIVEN SQL Server bracketed SQL WHEN linting constraint removal THEN detect drops")
    void dropConstraint(String sql, boolean expected) {
        assertThat(dropConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP TABLE [dbo].[legacy];|true",
            "ALTER TABLE [dbo].[orders] DROP COLUMN [legacy_name];|true",
            "DROP VIEW [dbo].[v_orders];|false",
            "ALTER TABLE [dbo].[orders] DROP CONSTRAINT [ck_total];|false",
    })
    @DisplayName("GIVEN SQL Server brackets WHEN linting destructive drops THEN support quoted identifiers")
    void dropTableOrColumn(String sql, boolean expected) {
        assertThat(dropTableOrColumn.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DROP VIEW [dbo].[v_orders];|true",
            "DROP SYNONYM legacy_orders;|true",
            "DROP TABLE legacy;|false",
    })
    @DisplayName("GIVEN SQL Server DROP forms WHEN linting other objects THEN detect brackets and synonyms")
    void dropOtherObject(String sql, boolean expected) {
        assertThat(dropOtherObject.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders WITH CHECK ADD CHECK (total >= 0);|true",
            "ALTER TABLE orders WITH NOCHECK ADD CONSTRAINT ck_total CHECK (total >= 0);|false",
            "ALTER TABLE orders WITH CHECK ADD CONSTRAINT ck_total CHECK (total >= 0);|false",
            "ALTER TABLE [dbo].[orders] ADD CONSTRAINT [ck_total] CHECK ([total] >= 0);|false",
    })
    @DisplayName("GIVEN SQL Server WITH CHECK/NOCHECK WHEN linting unnamed constraints THEN classify")
    void unnamedConstraint(String sql, boolean expected) {
        assertThat(unnamedConstraint.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EXEC sp_rename 'dbo.customers', 'clients';|true",
            "EXECUTE sys.sp_rename 'dbo.customers', 'clients';|true",
            "ALTER TABLE [dbo].[customers] RENAME COLUMN email TO email_address;|true",
            "EXEC some_procedure;|false",
            "SELECT 'EXEC sp_rename';|false",
    })
    @DisplayName("GIVEN SQL Server renames WHEN linting THEN detect sp_rename and bracketed renames")
    void alterTableRename(String sql, boolean expected) {
        assertThat(alterTableRename.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "BEGIN TRAN;|true",
            "BEGIN TRANSACTION;|true",
            "BEGIN TRY SELECT 1; END TRY BEGIN CATCH SELECT 2; END CATCH;|false",
            "BEGIN TRY SELECT 1; END TRY|false",
            "COMMIT;|true",
    })
    @DisplayName("GIVEN SQL Server SQL WHEN linting transaction control THEN detect TRAN and ignore TRY blocks")
    void transactionControl(String sql, boolean expected) {
        assertThat(transactionControl.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EXEC sp_executesql N'ALTER TABLE orders ADD COLUMN note varchar(100)';|true",
            "EXECUTE('SELECT 1');|true",
            "SELECT 'EXEC sp_executesql N''SELECT 1''';|false",
    })
    @DisplayName("GIVEN SQL Server dynamic SQL WHEN linting THEN detect EXEC and EXECUTE")
    void dynamicSql(String sql, boolean expected) {
        assertThat(dynamicSql.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DELETE FROM [dbo].[orders] WHERE TRUE;|true",
            "DELETE FROM [dbo].[orders] WHERE [id] = 1;|false",
    })
    @DisplayName("GIVEN SQL Server brackets WHEN linting tautological WHERE THEN detect unbounded DML")
    void dmlTautologicalWhere(String sql, boolean expected) {
        assertThat(tautologicalWhere.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE orders NOCHECK CONSTRAINT ALL;|true",
            "ALTER TABLE [dbo].[orders] NOCHECK CONSTRAINT [fk_orders_customer];|true",
            "ALTER TABLE orders WITH NOCHECK ADD CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES customers (id);|true",
            "ALTER TABLE orders WITH CHECK ADD CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES customers (id);|false",
            "ALTER TABLE orders CHECK CONSTRAINT ALL;|false",
    })
    @DisplayName("GIVEN SQL Server SQL WHEN linting disabled checks THEN detect NOCHECK forms")
    void disableChecks(String sql, boolean expected) {
        assertThat(disableChecks.lint(sql)).hasSize(expected ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CREATE TABLE [orders] (id int);|true",
            "CREATE TABLE [app].[orders] (id int);|false",
            "ALTER TABLE [dbo].[orders] ADD status varchar(20);|false",
            "CREATE INDEX [ix_orders] ON [dbo].[orders] (id);|false",
            "CREATE TABLE #orders (id bigint);|false",
            "CREATE TABLE ##orders (id bigint);|false",
    })
    @DisplayName("GIVEN SQL Server brackets and temp tables WHEN linting qualification THEN handle both")
    void missingSchemaQualification(String sql, boolean expected) {
        assertThat(missingSchemaQualification.lint(sql)).hasSize(expected ? 1 : 0);
    }

}
