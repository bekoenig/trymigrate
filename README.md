# trymigrate

![trymigrate logo](https://github.com/user-attachments/assets/4af1eea5-0056-4ff7-81c0-9063727d3ce1)

**The TDD Sandbox for Database Migrations.**
*Stop guessing if your SQL works. Start verifying it—version by version, script by script.*

[![Maven Central](https://img.shields.io/maven-central/v/io.github.bekoenig.trymigrate/trymigrate-core.svg?style=flat-square)](https://search.maven.org/artifact/io.github.bekoenig.trymigrate/trymigrate-core)
[![Build Status](https://img.shields.io/github/actions/workflow/status/bekoenig/trymigrate/build-verify.yml?branch=main&style=flat-square)](https://github.com/bekoenig/trymigrate/actions/workflows/build-verify.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg?style=flat-square)](https://opensource.org/licenses/MIT)
[![Java Support](https://img.shields.io/badge/Java-17%2B-orange.svg?style=flat-square)](https://www.oracle.com/java/technologies/javase/jdk17-archive-downloads.html)

---

## 📖 Table of Contents
- [🧐 What is trymigrate?](#-what-is-trymigrate)
- [🚀 Quick Start](#-quick-start)
- [🧪 The TDD Experience](#-the-tdd-experience)
- [🛡️ Automated Quality Gates](#-automated-quality-gates)
- [💾 Data Seeding & Scenarios](#-data-seeding--scenarios)
- [🏗️ Multi-Schema Support](#️-multi-schema-support)
- [🗄️ Database Lifecycle](#️-database-lifecycle)
- [🔌 Supported Databases](#-supported-databases)
- [📖 API Reference](#-api-reference)
- [🧩 Plugin System](#-plugin-system)
- [⚙️ Configuration](#️-configuration)
- [🤝 Contributing](#-contributing)

---

## 🧐 What is trymigrate?

Database migrations are often the most fragile part of an application. **trymigrate** turns the "black box" of SQL scripts into a testable, versioned, and linted part of your codebase. It orchestrates [Flyway](https://flywaydb.org/), [SchemaCrawler](https://www.schemacrawler.com/), and [Testcontainers](https://www.testcontainers.org/) into a seamless JUnit 5 extension.

> **Treat your schema like code.** Write a test, write the SQL, and verify the exact state of your database at any version.

---

## 📋 Prerequisites

Before you start, ensure you have the following installed:
*   **Java 17** or higher.
*   **Docker** (required by Testcontainers for orchestrating database instances).

---

## 🚀 Quick Start

1. **Add the Dependencies** (e.g., for PostgreSQL):
```xml
<dependency>
    <groupId>io.github.bekoenig.trymigrate</groupId>
    <artifactId>trymigrate-postgresql</artifactId>
    <version>${trymigrate.version}</version>
    <scope>test</scope>
</dependency>
<dependency>
    <groupId>org.testcontainers</groupId>
    <artifactId>testcontainers-postgresql</artifactId>
    <version>${testcontainers.version}</version>
    <scope>test</scope>
</dependency>
<dependency>
    <groupId>io.github.bekoenig</groupId>
    <artifactId>assertj-schemacrawler</artifactId>
    <version>${assertj-schemacrawler.version}</version>
    <scope>test</scope>
</dependency>
```

`trymigrate-postgresql` provides the extension itself together with Flyway PostgreSQL support, the JDBC driver, and SchemaCrawler integration.
`testcontainers-postgresql` and `assertj-schemacrawler` are shown separately because the example uses both APIs directly.

2. **Write Your First Test**:
```java
@Trymigrate // 1. Activate the extension
class MySchemaTest {

    // 2. Register your database container
    @TrymigrateRegisterPlugin
    final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18");

    @Test
    @TrymigrateWhenTarget("1.0") // 3. Set the target version
    void should_HaveCorrectUserTable(Catalog catalog) {
        // 4. Assert your schema state
        SchemaCrawlerAssertions.assertThat(catalog).table("public", "users").column("email").isNotNull();
    }
}
```

---

## 🧪 The TDD Experience

`trymigrate` encourages an iterative workflow. Verify that version `1.0` provides a solid foundation before evolving to `1.1`. 

### Available Parameters
Test methods can receive the following parameters automatically:

| Parameter | Type | Purpose |
| :--- | :--- | :--- |
| `Catalog` | `schemacrawler.schema.Catalog` | The full database model for structural assertions. |
| `Lints` | `schemacrawler.tools.lint.Lints` | All current catalog violations (Full State minus global excludes). |
| `DataSource` | `javax.sql.DataSource` | A live connection to the test database for data-level assertions. |

```java
@Trymigrate
@TrymigrateVerifyLints(failOn = LintSeverity.critical)
class SchemaEvolutionTest {

    // 1. Define your container (managed automatically)
    @TrymigrateRegisterPlugin
    private final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18");

    // 2. Optional: Configure Flyway (schemas, locations, etc.)
    @TrymigrateRegisterPlugin
    private final TrymigrateFlywayCustomizer flyway = config -> config
        .defaultSchema("app_schema")
        .locations("classpath:db/migration")
        .cleanDisabled(false);

    @Test
    @TrymigrateWhenTarget("1.0")
    void should_EstablishBaseline(Catalog catalog) {
        SchemaCrawlerAssertions.assertThat(catalog).table("app_schema", "users")
            .column("id").isPartOfPrimaryKey(true);
        SchemaCrawlerAssertions.assertThat(catalog).table("app_schema", "users")
            .column("email").isNotNull();
    }

    @Test
    @TrymigrateWhenTarget("1.1")
    @TrymigrateGivenData("INSERT INTO app_schema.users (id, email) VALUES (gen_random_uuid(), 'test@example.com');")
    void should_MigrateDataSafety(Catalog catalog, Lints lints) {
        // Verify migration 1.1 didn't break existing data or constraints
        SchemaCrawlerAssertions.assertThat(catalog).table("app_schema", "users").column("last_login").isNotNull();
        assertThat(lints).isEmpty(); // No new regressions
    }
}
```

---

## 🛡️ Automated Quality Gates

Every migration version is automatically inspected for architectural anti-patterns using SchemaCrawler's powerful linting engine.

*   **Verification Points & Smart Diffing:** Each test method acts as a **Verification Point**. The automated quality gate only reports **new** lints introduced since the previous Verification Point. Legacy issues are filtered out to keep your focus sharp.
*   **Complete State Visibility:** While the quality gate focuses on the delta, the injected `Lints` parameter always provides the **full current state** (minus global excludes). This allows you to verify if existing violations were fixed or transformed.

*   **Intermediate Reporting:** Even if a test method skips several migration versions (e.g., from `1.0` to `1.5`), `trymigrate` still performs linting and generates reports for every intermediate migration version. You can find these in `target/trymigrate-lint-reports/`.
*   **The Gatekeeper:** Use `@TrymigrateVerifyLints` to fail tests if new violations (e.g., missing primary keys, bad naming) exceed your severity threshold. Supported levels are: `low`, `medium`, `high`, `critical`.
*   **Script & Statement Lints:** Migration SQL statements are also checked by script/statement linters and participate in the same quality gate. Script lint findings appear only in quality-gate failure messages; they are not part of HTML/console reports or the injected `Lints` parameter.
*   **Multi-Test Efficiency:** If multiple tests target the same version, the quality gate is only checked for the **first test** (according to execution order). Subsequent tests for the same version do not need to repeat the check as the version has already been verified.

### Suppressing & Excluding
Handle legacy debt or edge cases with granular control:
*   **`@TrymigrateExcludeLint`**: Globally ignore specific rules or objects for the entire test class.
*   **`@TrymigrateSuppressLint`**: Locally allow specific lints for a single migration version without removing them from the reports.
*   **`@TrymigrateSuppressAll`**: Allow accepted lints for the entire test class, listed per migration version in a suppression file (see below).

### Accepting Lints with a Suppression File
Not every team wants a verification point per migration version. With `@TrymigrateSuppressAll`, you set up the test once, review the reported lints, fix what should be fixed and accept the rest in a YAML file:

```java
@Trymigrate
@TrymigrateVerifyLints(failOn = LintSeverity.medium)
@TrymigrateSuppressAll("trymigrate/order-schema.suppressions.yml")
class OrderSchemaTest {

    @Test
    @TrymigrateWhenTarget("latest")
    void should_MigrateToLatest(Catalog catalog) { ... }
}
```

The suppression file is structured by the migration version which **introduced** the lint. An entry only applies to lints of its version. Catalog entries use `linterId` and `objectName` regular expressions, just like in `@TrymigrateSuppressLint`. Script entries are listed under `script` and only contain a `linterId`:

```yaml
"1.0":
  catalog:
    - linterId: schemacrawler.tools.linter.LinterForeignKeyWithNoIndexes
      objectName: public\.orders
  script:
    - linterId: io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter
"1.1":
  catalog:
    - linterId: schemacrawler.tools.linter.LinterTableWithNoRemarks
      objectName: public\.legacy_.*
```

**Workflow:**
1.  Add the annotation with a classpath path that does not exist yet and run the test.
2.  The test fails and the suppression file is generated to `target/trymigrate-suppress-all/<path>`. It contains every lint that would fail the quality gate.
3.  Review the file, fix what should be fixed and remove those entries.
4.  Copy the file to your test resources (e.g. `src/test/resources/<path>`). From now on, only new lints fail the test.

To regenerate the file, delete it and run the test again. The annotation has no effect without `@TrymigrateVerifyLints`.

While the file is missing, every test method with lints exceeding the quality threshold fails and the generated file is rewritten with all lints collected so far. Test methods without such lints pass and generate nothing.

### Upgrading from 1.x
trymigrate 2.0 removes the per-step verification of 1.x:

*   `@TrymigrateVerifyLints(scope = ...)` and `TrymigrateVerificationScope` are removed. The quality gate always verifies at the target version of the test method.
*   `@TrymigrateSuppressLint(version = ...)` is removed. Suppressions apply to the annotated test method.

To accept lints of specific migration versions, replace versioned `@TrymigrateSuppressLint` annotations with a suppression file of `@TrymigrateSuppressAll`:

```java
// 1.x
@TrymigrateVerifyLints(failOn = LintSeverity.high, scope = TrymigrateVerificationScope.EVERY_MIGRATION)
class MySchemaTest {
    @Test
    @TrymigrateWhenTarget("latest")
    @TrymigrateSuppressLint(version = "1", linterId = "LinterTableWithNoPrimaryKey", objectName = "legacy_.*")
    void should_ApplyAllMigrations(Catalog catalog) { ... }
}

// 2.0
@TrymigrateVerifyLints(failOn = LintSeverity.high)
@TrymigrateSuppressAll("trymigrate/my-schema.suppressions.yml")
class MySchemaTest {
    @Test
    @TrymigrateWhenTarget("latest")
    void should_ApplyAllMigrations(Catalog catalog) { ... }
}
```

```yaml
# src/test/resources/trymigrate/my-schema.suppressions.yml
"1":
  catalog:
    - linterId: LinterTableWithNoPrimaryKey
      objectName: legacy_.*
```

Alternatively, drop the annotations and let the missing file be generated (see workflow above).

### Script & Statement Linting
In addition to catalog lints, trymigrate checks the SQL statements executed by Flyway. Statements are collected via a Flyway callback and linted after each successful migration, so script linting never prevents statements from executing. Script findings are evaluated by the quality gate using the same severity threshold as catalog lints. They appear only in quality-gate failure messages (formatted as `[version] <linterId> (<severity>): <message> (statement: ...)`); they are not included in HTML/console reports or the injected `Lints` parameter.

All built-in script and catalog linters above are active by default. Implement `TrymigrateStatementLinter` to inspect individual statements (`lint(String sql)`). Implement `TrymigrateScriptLinter` to inspect all statements of a migration together (`lint(List<String> statements)`); when a linter implements this interface, only the aggregate method is called. Each linter declares a globally unique `getId()` and a `getSeverity()` and returns a `List<ScriptLint>`.

#### Built-in Core Script Linters

| Linter ID | Severity | Detects |
| :--- | :--- | :--- |
| `io.github.bekoenig.trymigrate.core.lint.script.DropTableOrColumnLinter` | `high` | `DROP TABLE` and `ALTER TABLE ... DROP COLUMN` |
| `io.github.bekoenig.trymigrate.core.lint.script.DropOtherObjectLinter` | `medium` | `DROP` of schemas, databases, views, materialized views, foreign tables, indexes, sequences, types, domains, functions, procedures, triggers, policies, rules, aggregates, operators, extensions, publications, subscriptions, tablespaces, and similar objects |
| `io.github.bekoenig.trymigrate.core.lint.script.DropCascadeLinter` | `high` | `DROP ... CASCADE` (including `ALTER TABLE ... DROP ... CASCADE`); foreign-key `ON DELETE/UPDATE CASCADE` clauses are not reported |
| `io.github.bekoenig.trymigrate.core.lint.script.DropConstraintLinter` | `high` | `ALTER TABLE`/`ALTER DOMAIN ... DROP CONSTRAINT` and `DROP PRIMARY KEY`, `DROP FOREIGN KEY`, `DROP CHECK`, or `DROP UNIQUE` |
| `io.github.bekoenig.trymigrate.core.lint.script.TruncateLinter` | `high` | `TRUNCATE` |
| `io.github.bekoenig.trymigrate.core.lint.script.DmlWithoutWhereLinter` | `high` | `UPDATE` or `DELETE` without a top-level `WHERE` clause |
| `io.github.bekoenig.trymigrate.core.lint.script.DmlTautologicalWhereLinter` | `high` | `UPDATE` or `DELETE` whose top-level `WHERE` condition is always true (`WHERE TRUE`, `WHERE 1 = 1`, `WHERE NOT FALSE`, `NULL IS NULL`) |
| `io.github.bekoenig.trymigrate.core.lint.script.IdentifierTooLongLinter` | `medium` | DDL identifiers longer than the portable default of 63 UTF-8 bytes (configurable via `maxLength`) |
| `io.github.bekoenig.trymigrate.core.lint.script.MissingSchemaQualificationLinter` | `low` | Unqualified tables, index targets, views, and sequences in DDL; temporary tables and SQL Server `#`/`##` tables are exempt |
| `io.github.bekoenig.trymigrate.core.lint.script.CreateTableAsLinter` | `medium` | `CREATE TABLE ... AS` statements that derive columns implicitly and copy data |
| `io.github.bekoenig.trymigrate.core.lint.script.BanDuplicateColumnAssignmentsLinter` | `medium` | Duplicate column definitions in `CREATE TABLE`/`CREATE VIEW` and duplicate target columns in `UPDATE ... SET` assignments |
| `io.github.bekoenig.trymigrate.core.lint.script.BanSetSchemaLinter` | `medium` | Moving existing objects to another schema via `ALTER ... SET SCHEMA` or SQL Server `ALTER SCHEMA ... TRANSFER` |
| `io.github.bekoenig.trymigrate.core.lint.script.ExplicitLockLinter` | `high` | Explicit `LOCK TABLE`/`LOCK TABLES`, Oracle `LOCK INSTANCE`, and MySQL `FLUSH TABLES ... WITH READ LOCK`/`FOR EXPORT` statements that hold locks across the migration |
| `io.github.bekoenig.trymigrate.core.lint.script.DisableChecksLinter` | `high` | MySQL/MariaDB `FOREIGN_KEY_CHECKS`/`UNIQUE_CHECKS` disabled, H2/HSQLDB `REFERENTIAL_INTEGRITY` disabled, PostgreSQL `session_replication_role = replica`, SQL Server `NOCHECK CONSTRAINT`/`WITH NOCHECK ADD`, and Oracle `DISABLE CONSTRAINT` |
| `io.github.bekoenig.trymigrate.core.lint.script.BlockingMaintenanceLinter` | `high` | Blocking maintenance and table rewrites: `OPTIMIZE`/`REPAIR TABLE`, `ALTER TABLE ... FORCE`, `ALGORITHM=COPY`, `LOCK=SHARED/EXCLUSIVE`, `SHRINK SPACE`, `MOVE`, offline SQL Server `ALTER INDEX ... REBUILD`, and `DBCC DBREINDEX`/`INDEXDEFRAG`; SQL Server `ONLINE = ON` and Oracle `REBUILD ONLINE` are accepted |
| `io.github.bekoenig.trymigrate.core.lint.script.TooManyIndexColumnsLinter` | `low` | Non-unique indexes with more than three key columns, including SQL Server `CLUSTERED`/`NONCLUSTERED` and Oracle `BITMAP` indexes; unique, full-text, and spatial indexes are not reported |
| `io.github.bekoenig.trymigrate.core.lint.script.AlterTableRenameLinter` | `medium` | `ALTER TABLE ... RENAME` (table or column renames), `RENAME TABLE`, and SQL Server `sp_rename` |
| `io.github.bekoenig.trymigrate.core.lint.script.AddColumnNotNullWithoutDefaultLinter` | `high` | `ALTER TABLE ... ADD [COLUMN] ... NOT NULL` without a `DEFAULT`, including Oracle parenthesized `ADD (...)`; `AUTO_INCREMENT`, `IDENTITY`, `GENERATED`, and tables created earlier in the same migration script are exempt |
| `io.github.bekoenig.trymigrate.core.lint.script.TransactionControlLinter` | `high` | Transaction control statements: `BEGIN`/`BEGIN TRAN`, `START TRANSACTION`, `COMMIT`, `END`, `ROLLBACK`, `ABORT`, `SAVEPOINT`, `RELEASE SAVEPOINT`, `SET [SESSION|GLOBAL] TRANSACTION`; procedural `BEGIN ... END`/`BEGIN ATOMIC`/`BEGIN TRY` blocks are not reported |
| `io.github.bekoenig.trymigrate.core.lint.script.DropNotNullLinter` | `high` | Relaxed nullability via `ALTER [COLUMN] ... DROP NOT NULL`, MySQL/MariaDB `MODIFY`/`CHANGE ... NULL`, Oracle `MODIFY ... NULL`/`MODIFY (...)`, SQL Server/H2 implicit `ALTER COLUMN ... NULL`, and `ALTER DOMAIN ... DROP NOT NULL` |
| `io.github.bekoenig.trymigrate.core.lint.script.DropDefaultLinter` | `medium` | `DROP DEFAULT` and `SET DEFAULT NULL` on columns/domains, plus MySQL/MariaDB and Oracle `MODIFY ... DEFAULT NULL` (including parenthesized `MODIFY (...)`) |
| `io.github.bekoenig.trymigrate.core.lint.script.RenameOtherObjectLinter` | `medium` | Renaming indexes, views, materialized views, sequences, types, domains, functions, procedures, triggers, policies, schemas, and similar objects, including `RENAME INDEX`/`USER`/`TABLESPACE`/`STOGROUP` (`ALTER TABLE` renames are handled by `AlterTableRenameLinter`) |
| `io.github.bekoenig.trymigrate.core.lint.script.GrantAllOrPublicLinter` | `high` | `GRANT ALL` and/or `GRANT ... TO PUBLIC`; `GRANT SELECT ON ALL TABLES ...` is not treated as `GRANT ALL` |
| `io.github.bekoenig.trymigrate.core.lint.script.SecurityDefinerWithoutSearchPathLinter` | `high` | PostgreSQL-style `SECURITY DEFINER` without a fixed `search_path` (`SET search_path = ...` or `SET search_path TO ...`); MySQL/MariaDB `SQL SECURITY DEFINER` is not reported |
| `io.github.bekoenig.trymigrate.core.lint.script.DynamicSqlLinter` | `medium` | `DO` blocks, `EXECUTE`, `EXECUTE IMMEDIATE`, SQL Server `EXEC`, and `PREPARE` |
| `io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter` | `high` | Column type changes on standard `ALTER [COLUMN] ... [SET DATA] TYPE`, SQL Server/H2 implicit `ALTER COLUMN ... <type>`, MySQL/MariaDB `MODIFY`/`CHANGE`, and Oracle `MODIFY`/`MODIFY (...)` (potential table rewrite and lock; configurable type allowlist) |
| `io.github.bekoenig.trymigrate.core.lint.script.UnnamedConstraintLinter` | `medium` | `ALTER TABLE ... ADD` constraints without an explicit `CONSTRAINT <name>`, including MySQL/MariaDB `ADD UNIQUE KEY`, Oracle parenthesized `ADD (...)`, and SQL Server `WITH CHECK/NOCHECK ADD` (optionally also table-level constraints in `CREATE TABLE`) |

Core script linters recognize common DBMS dialects: PostgreSQL/DB2/H2/HSQLDB standard syntax, MySQL/MariaDB, Oracle, and SQL Server. Identifier parsing supports double-quoted (`"name"`), backtick-quoted (`` `name` ``), and bracket-quoted (`[name]`) names plus schema qualification, and comment handling covers `--`, `/* ... */`, and MySQL `#` line comments without confusing SQL Server `#temp`/`##temp` tables.

#### Heuristic Script Parsing Boundaries

Script linters use `io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText`, a lightweight cross-DBMS lexer rather than a full SQL parser. It safely handles the common comment, quoting, and multiline shapes used by the built-in rules, with these accepted boundaries:

- `--` and block comments are recognized in multiline statements; block comments are treated as nested even for dialects that do not nest them, and an unterminated block comment masks the remainder of the statement.
- `#` starts a line comment only at the beginning of a line (after optional whitespace) or when followed immediately by whitespace. This protects SQL Server `#temp`/`##temp` names, but an inline `SELECT 1; #comment` without a space after `#` is not recognized as a comment.
- Single-quoted strings support doubled quotes (`''`) and backslash escapes (`\'`). Because one lexer covers both standard SQL and MySQL-style strings, a standard-SQL literal ending in a backslash (for example `'C:\'`) is interpreted as escaping its closing quote and may mask the rest of the statement. Keep string literals ending in a backslash out of rule-sensitive statements.
- Double-quoted, backtick-quoted, and bracket-quoted identifiers support escaped closing delimiters (`""`, doubled backticks, and `]]`). A non-empty `[...]` sequence is treated as a quoted identifier, so array subscripts such as `arr[1]` are simplified during normalization; built-in rules target DDL shapes rather than array expressions.
- Dollar-quoted strings are masked only when a matching closing tag exists. Unclosed dollar quotes and dialect-specific forms such as Oracle `q'...'` quoting are not treated as strings.
- Flyway splits migrations into statements before linting, so each statement is analyzed independently. Cross-statement exemptions (for example tables created earlier in the same migration) compare normalized, unquoted identifiers and only cover the recognized script patterns; unusual procedural bodies or dialect extensions may require suppression or a custom linter.

Custom linters can reuse the public `SqlStatementText` helpers for the same normalization and tokenization behavior.

#### Built-in PostgreSQL Linters

PostgreSQL linters are activated automatically when the `trymigrate-postgresql` module is on the classpath (via SPI discovery through `TrymigratePostgreSQLPlugin`).

| Linter ID | Severity | Detects |
| :--- | :--- | :--- |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.CreateIndexWithoutConcurrentlyLinter` | `high` | `CREATE [UNIQUE] INDEX` without `CONCURRENTLY` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.ConstraintWithoutNotValidLinter` | `high` | `ALTER TABLE ... ADD CONSTRAINT` for `FOREIGN KEY` or `CHECK` without `NOT VALID` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.JsonInsteadOfJsonbLinter` | `medium` | Use of the `json` data type instead of `jsonb` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.TimestampWithoutTimeZoneLinter` | `medium` | `timestamp` without `WITH TIME ZONE` (`timestamptz`) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.InvalidIndexLinter` | `high` | Catalog check: invalid indexes (`pg_index.indisvalid = false`) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.UnvalidatedConstraintLinter` | `high` | Catalog check: unvalidated constraints (`pg_constraint.convalidated = false`) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.DropIndexWithoutConcurrentlyLinter` | `high` | `DROP INDEX` without `CONCURRENTLY` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.ReindexWithoutConcurrentlyLinter` | `high` | `REINDEX` without `CONCURRENTLY` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.SetNotNullWithoutSafePatternLinter` | `high` | `ALTER TABLE ... ALTER COLUMN ... SET NOT NULL` without a validated `CHECK (column IS NOT NULL)` pattern; tables created earlier in the script are exempt by default |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.ConstraintWithoutUsingIndexLinter` | `high` | `ADD PRIMARY KEY` or `ADD UNIQUE` constraints without `USING INDEX` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.VolatileDefaultLinter` | `high` | `ADD COLUMN ... DEFAULT` with common volatile functions such as `gen_random_uuid()`, `random()`, or `nextval()` on existing tables; tables created earlier in the script are exempt |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.BanMoneyTypeLinter` | `medium` | Use of the `money` data type in columns |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.BanCharFieldLinter` | `low` | Fixed-length `char(n)`/`character(n)` and `bpchar` columns; `character varying` is accepted |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.PreferIdentityLinter` | `medium` | Legacy `serial`, `bigserial`, and `smallserial` column types instead of identity columns |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.DisableTriggerLinter` | `high` | `ALTER TABLE ... DISABLE TRIGGER` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.ExcludeConstraintLinter` | `high` | `ALTER TABLE ... ADD [CONSTRAINT] ... EXCLUDE` on existing tables (`EXCLUDE` cannot be `NOT VALID` or use `USING INDEX`) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.DomainConstraintLinter` | `medium` | `CREATE DOMAIN` with a `CHECK`/`CONSTRAINT` and `ALTER DOMAIN ... ADD CHECK`/`ADD CONSTRAINT` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.TableStorageChangeLinter` | `high` | `ALTER TABLE ... SET LOGGED`, `SET UNLOGGED`, `SET ACCESS METHOD`, and `SET TABLESPACE` table rewrites |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.AddColumnRewriteLinter` | `high` | `ALTER TABLE ... ADD COLUMN` with `GENERATED ... STORED` or `GENERATED ... AS IDENTITY` on existing tables (tables created earlier in the same script are exempt) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.ConcurrentlyInTransactionLinter` | `high` | `CONCURRENTLY` operations (`CREATE`/`DROP INDEX`, `REINDEX`, `DETACH PARTITION`) inside an explicit `BEGIN`/`START TRANSACTION` block |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.VacuumFullLinter` | `high` | `VACUUM FULL` and `CLUSTER`, which rewrite tables under `ACCESS EXCLUSIVE` locks |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.UnloggedTableLinter` | `medium` | `CREATE UNLOGGED TABLE` for durable migration tables |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.DetachPartitionWithoutConcurrentlyLinter` | `high` | `ALTER TABLE ... DETACH PARTITION` without `CONCURRENTLY` or `FINALIZE` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.FloatingPointTypeLinter` | `medium` | Approximate floating-point column types (`real`, `double precision`, `float`, `float4`, `float8`) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.EnumValueChangeLinter` | `medium` | `ALTER TYPE ... ADD VALUE` without explicit `BEFORE`/`AFTER` ordering and `ALTER TYPE ... RENAME VALUE` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.PreferTextFieldLinter` | `low` | Length-limited `varchar(n)`/`character varying(n)` columns; prefer `text` with an explicit named `CHECK` constraint or domain |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.ReplicaIdentityLinter` | `medium` | `ALTER TABLE ... REPLICA IDENTITY` changes affecting logical replication and WAL volume |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.DisableAutovacuumLinter` | `medium` | Table or materialized view storage options disabling autovacuum (`autovacuum_enabled = false`/`off`/`0`, including `toast.autovacuum_enabled`) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.RobustStatementsLinter` | `low` | Non-idempotent DDL without supported `IF [NOT] EXISTS` guards (`CREATE`/`DROP` objects and `ALTER TABLE` add/drop actions) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.SecurityDefinerLinter` | `high` | Catalog check: `SECURITY DEFINER` routines without a fixed `search_path` in `pg_proc.proconfig` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.DisabledTriggerLinter` | `medium` | Catalog check: disabled triggers (`pg_trigger.tgenabled = 'D'`) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.PublicPrivilegeLinter` | `high` | Catalog check: privileges granted to `PUBLIC` on tables, views, materialized views, and foreign tables |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.UnpopulatedMaterializedViewLinter` | `high` | Catalog check: materialized views that are not populated (`pg_class.relispopulated = false`) |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.NarrowPrimaryKeyLinter` | `medium` | Catalog check: primary key columns using 16-bit `smallint` or 32-bit `integer` (`int2`/`int4`); prefer `bigint` |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.RandomUuidPrimaryKeyLinter` | `medium` | Catalog check: UUID primary keys defaulting to random UUID v4 functions (`gen_random_uuid()`, `uuid_generate_v4()`, `uuidv4()`); prefer `bigint` identity or time-ordered UUID v7/ULID |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.DisabledRowLevelSecurityLinter` | `high` | Catalog check: tables with row level security policies while row level security is disabled |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.PartitionedTableWithoutPartitionsLinter` | `high` | Catalog check: partitioned tables with no attached partitions |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.catalog.AutovacuumDisabledLinter` | `medium` | Catalog check: table or materialized view storage options disabling autovacuum (`pg_class.reloptions`) |

#### Built-in DB2 Linters

DB2 linters are activated automatically when the `trymigrate-db2` module is on the classpath (via SPI discovery through `TrymigrateDb2Plugin`).

| Linter ID | Severity | Detects |
| :--- | :--- | :--- |
| `io.github.bekoenig.trymigrate.database.db2.lint.script.ReorgPlacementLinter` | `high` | `REORG` that is not the first executable statement of a migration script. Only comments and whitespace may precede it; statements such as `SET CURRENT SCHEMA` before the call are flagged. SQL migrations via JDBC/Flyway must use `CALL SYSPROC.ADMIN_CMD('REORG ...')` because bare `REORG` is a DB2 utility command, not SQL; bare command syntax is still recognized defensively. |
| `io.github.bekoenig.trymigrate.database.db2.lint.script.RunstatsPlacementLinter` | `high` | `RUNSTATS` that is not the first executable statement of a migration script. Only comments and whitespace may precede it. SQL migrations via JDBC/Flyway must use `CALL SYSPROC.ADMIN_CMD('RUNSTATS ...')` because bare `RUNSTATS` is a DB2 utility command, not SQL; bare command syntax is still recognized defensively. |
| `io.github.bekoenig.trymigrate.database.db2.lint.script.LongVarcharLinter` | `medium` | Deprecated `LONG VARCHAR` and `LONG VARGRAPHIC` types |
| `io.github.bekoenig.trymigrate.database.db2.lint.script.SetIntegrityLinter` | `high` | `SET INTEGRITY` and constraint deactivation via `NOT ENFORCED` |
| `io.github.bekoenig.trymigrate.database.db2.lint.catalog.ReorgPendingLinter` | `high` | Catalog check: tables in `REORG_PENDING` state |
| `io.github.bekoenig.trymigrate.database.db2.lint.catalog.InoperativeIndexLinter` | `high` | Catalog check: inoperative indexes |
| `io.github.bekoenig.trymigrate.database.db2.lint.catalog.InoperativeConstraintLinter` | `high` | Catalog check: non-enforced constraints (`SYSCAT.TABCONST.ENFORCED = 'N'`) and tables with integrity pending or inoperative status (`SYSCAT.TABLES.STATUS IN ('C', 'X')`) |

For the core FK-without-index check, trymigrate uses SchemaCrawler's `schemacrawler.tools.linter.LinterForeignKeyWithNoIndexes` catalog linter (enabled in the default catalog linter set).

#### Schema & Migration Problem Coverage Inventory

The following consolidated inventory maps common data-modeling, migration-authoring, and zero-downtime problems to built-in coverage. Rules marked *SchemaCrawler* are part of the default catalog linter set and can be configured through `TrymigrateLintersConfigurer`.

| Problem area | Typical risk | Covered by |
| :--- | :--- | :--- |
| Destructive DDL and unbounded DML | Dropping tables/columns/objects, `TRUNCATE`, `DROP ... CASCADE`, or `DELETE`/`UPDATE` without `WHERE` or with a tautological `WHERE` destroys data or breaks readers | `DropTableOrColumnLinter`, `DropOtherObjectLinter`, `DropCascadeLinter`, `DropConstraintLinter`, `TruncateLinter`, `DmlWithoutWhereLinter`, `DmlTautologicalWhereLinter` |
| Breaking renames | Renaming tables, columns, indexes, views, sequences, types, triggers, or policies breaks deployed application versions | `AlterTableRenameLinter`, `RenameOtherObjectLinter` |
| Online index and maintenance operations | Blocking writes during index maintenance, running `CONCURRENTLY` inside a transaction, rewriting tables with `VACUUM FULL`/`CLUSTER`, or leaving invalid indexes | `CreateIndexWithoutConcurrentlyLinter`, `DropIndexWithoutConcurrentlyLinter`, `ReindexWithoutConcurrentlyLinter`, `InvalidIndexLinter`, `ConcurrentlyInTransactionLinter`, `VacuumFullLinter`, `DetachPartitionWithoutConcurrentlyLinter`, `BlockingMaintenanceLinter`, `ExplicitLockLinter` |
| Constraint rollout | Long table scans or blocking writes while adding/validating constraints; unvalidated constraints left behind | `ConstraintWithoutNotValidLinter`, `ConstraintWithoutUsingIndexLinter`, `UnnamedConstraintLinter`, `ExcludeConstraintLinter`, `DomainConstraintLinter`, `UnvalidatedConstraintLinter` (plus `CONSTRAINT ... NOT VALID` and `VALIDATE CONSTRAINT` patterns) |
| Nullability and defaults | Long locks or behavior changes when adding `NOT NULL`, setting `NOT NULL`, or dropping defaults/nullability | `AddColumnNotNullWithoutDefaultLinter`, `SetNotNullWithoutSafePatternLinter`, `DropNotNullLinter`, `DropDefaultLinter`, `VolatileDefaultLinter` |
| Table rewrites and type changes | Rewrites while holding strong locks from type changes, generated/identity additions, or storage changes; implicit `CREATE TABLE ... AS` definitions copy data | `AlterColumnTypeLinter`, `AddColumnRewriteLinter`, `TableStorageChangeLinter`, `CreateTableAsLinter` |
| Data type pitfalls | Fixed-length `char`, locale-dependent `money`, approximate floating-point values for exact amounts, legacy `serial`, length-limited `varchar`, `json` instead of `jsonb`, timezone-naive `timestamp`, unlogged tables | `BanCharFieldLinter`, `BanMoneyTypeLinter`, `FloatingPointTypeLinter`, `PreferIdentityLinter`, `PreferTextFieldLinter`, `JsonInsteadOfJsonbLinter`, `TimestampWithoutTimeZoneLinter`, `UnloggedTableLinter` |
| Primary key design | Narrow integer keys overflow; random UUID v4 primary keys fragment B-tree indexes | `NarrowPrimaryKeyLinter`, `RandomUuidPrimaryKeyLinter` (plus SchemaCrawler `LinterTableWithNoPrimaryKey`, `LinterTableWithNoSurrogatePrimaryKey`, `LinterTableWithIncrementingColumns`) |
| Transaction and dynamic SQL | Explicit transaction boundaries conflict with Flyway; dynamic SQL hides destructive behavior and breaks review | `TransactionControlLinter`, `DynamicSqlLinter` |
| Privilege and routine security | Over-broad grants, `PUBLIC` privileges, or `SECURITY DEFINER` without a fixed `search_path` | `GrantAllOrPublicLinter`, `SecurityDefinerWithoutSearchPathLinter`, `SecurityDefinerLinter`, `PublicPrivilegeLinter` |
| Disabled enforcement | Disabled triggers, disabled RLS, disabled constraints/checks, disabled autovacuum, or unpopulated materialized views mask integrity/performance defects; partitioned tables without partitions reject inserts | `DisableTriggerLinter`, `DisabledTriggerLinter`, `DisabledRowLevelSecurityLinter`, `DisableChecksLinter`, `DisableAutovacuumLinter`, `AutovacuumDisabledLinter`, `UnpopulatedMaterializedViewLinter`, `PartitionedTableWithoutPartitionsLinter` |
| DB2 operational safety | Misplaced `REORG`/`RUNSTATS`, deprecated types, integrity deactivation, reorg-pending objects, inoperative indexes/constraints | `ReorgPlacementLinter`, `RunstatsPlacementLinter`, `LongVarcharLinter`, `SetIntegrityLinter`, `ReorgPendingLinter`, `InoperativeIndexLinter`, `InoperativeConstraintLinter` |
| Naming, schema qualification, documentation, and index hygiene | Missing or overly long identifiers, duplicate column definitions/assignments, schema moves, schema-dependent unqualified DDL, wide non-unique indexes, non-idempotent DDL retries, missing primary keys/remarks, badly named or quoted objects, redundant indexes, nullable columns in unique indexes, missing FK indexes, empty/single-column tables | `IdentifierTooLongLinter`, `MissingSchemaQualificationLinter`, `BanDuplicateColumnAssignmentsLinter`, `BanSetSchemaLinter`, `TooManyIndexColumnsLinter`, `RobustStatementsLinter` plus SchemaCrawler defaults: `LinterTableWithNoRemarks`, `LinterTableWithBadlyNamedColumns`, `LinterTableWithQuotedNames`, `LinterRedundantIndexes`, `LinterNullColumnsInIndex`, `LinterForeignKeyWithNoIndexes`, `LinterTableEmpty`, `LinterTableWithSingleColumn` |
| Enum and logical replication evolution | Appending enum values without explicit ordering, renaming enum labels, or changing `REPLICA IDENTITY` alters sort semantics, stored labels, WAL volume, and subscriber behavior | `EnumValueChangeLinter`, `ReplicaIdentityLinter` |
| Query-level indexing anti-patterns | Functions/casts/leading wildcards on indexed columns, bad key order, or `NOT IN` with `NULL` in application queries | Not linted by migration DDL rules; enforce in code review/tests or custom linters |
| Logical data-model conventions | Missing foreign keys, soft-delete/partial-index patterns, tenant isolation policies, and storing derived values require domain decisions | Partly covered by `LinterForeignKeyMismatch`, `LinterForeignKeySelfReference`, `LinterTableCycles`, `LinterNullIntendedColumns`; otherwise reviewed manually or via custom linters |

#### Registration, IDs, and Annotations
Script/statement linters can be registered via `@TrymigrateRegisterPlugin` or Java SPI. Linter IDs are globally unique across catalog and script linters. Duplicate IDs and invalid annotation patterns fail at test startup after all linters are resolved. For script lints, `objectName` is not supported: `@TrymigrateExcludeLint` and `@TrymigrateSuppressLint` annotations matching a script linter must use the default `objectName = ".*"`; any other pattern throws `UnsupportedOperationException` at test start. Suppression files list script lints under `script` by `linterId`. A matching `@TrymigrateExcludeLint`, `@TrymigrateSuppressLint`, or existing suppression-file entry skips executing the matched script/statement linter entirely, so it cannot fail on migration scripts. Catalog linter patterns are applied to findings after crawling because they select individual objects by `objectName`.

```java
@TrymigrateRegisterPlugin
private final TrymigrateStatementLinter noTruncate = new TrymigrateStatementLinter() {
    @Override
    public String getId() {
        return "com.example.NoTruncate";
    }

    @Override
    public LintSeverity getSeverity() {
        return LintSeverity.high;
    }

    @Override
    public List<ScriptLint> lint(String sql) {
        return sql.toUpperCase().contains("TRUNCATE")
                ? List.of(new ScriptLint("TRUNCATE is not allowed"))
                : List.of();
    }
};
```

For a linter that must see the whole migration, implement `TrymigrateScriptLinter` and override `lint(List<String> statements)`. Add `TrymigratePlugin` as well if the linter should be discovered globally through Java SPI.

#### Configuring Script Linters
Register a `TrymigrateScriptLintersConfigurer` (via `@TrymigrateRegisterPlugin` or SPI) to disable built-in or custom script linters, override their severity, or pass rule parameters:

```java
@TrymigrateRegisterPlugin
private final TrymigrateScriptLintersConfigurer scriptLinterConfig = config -> config
    .disable("io.github.bekoenig.trymigrate.core.lint.script.TruncateLinter")
    .configure("io.github.bekoenig.trymigrate.core.lint.script.DmlWithoutWhereLinter")
        .severity(LintSeverity.critical)
    .configure("io.github.bekoenig.trymigrate.database.db2.lint.script.ReorgPlacementLinter")
        .config(Map.of("detectAdminCmd", false))
    .reconfigure("com.example.MyLinter")
        .severity(LintSeverity.medium);
```

| Method | Description |
| :--- | :--- |
| `configure(String linterId)` | Selects a linter for configuration and returns a fluent linter configuration. |
| `.severity(LintSeverity)` | Overrides the linter severity. |
| `.config(Map<String, Object>)` | Passes rule parameters to `TrymigrateStatementLinter.configure(Map)` before linting. |
| `disable(String linterId)` | Removes a script linter from script linting completely. |
| `reconfigure(String linterId)` | Discards any previous configuration for the linter and starts a fresh one. |

Supported linter parameters:

| Linter | Key | Type | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `io.github.bekoenig.trymigrate.database.db2.lint.script.ReorgPlacementLinter` | `detectAdminCmd` | `boolean` | `true` | Also treat `CALL SYSPROC.ADMIN_CMD('REORG ...')` as a `REORG` statement. The alias `detectAdminCommand` is accepted as well. |
| `io.github.bekoenig.trymigrate.database.db2.lint.script.RunstatsPlacementLinter` | `detectAdminCmd` | `boolean` | `true` | Also treat `CALL SYSPROC.ADMIN_CMD('RUNSTATS ...')` as a `RUNSTATS` statement. The alias `detectAdminCommand` is accepted as well. |
| `io.github.bekoenig.trymigrate.core.lint.script.IdentifierTooLongLinter` | `maxLength` | integer or numeric string | `63` | Maximum identifier length in UTF-8 bytes before the linter reports a finding. Raise it when targeting a single database family with a larger limit. |
| `io.github.bekoenig.trymigrate.core.lint.script.AlterColumnTypeLinter` | `allowedTypes` | list or comma-separated string | empty | Target data types that are allowed. Lengths/precision such as `varchar(100)`, `char(10)`, or `numeric(12, 2)` are accepted in SQL and configuration and ignored when comparing; SQL aliases such as `character varying`, `character`, and `decimal` are normalized. |
| `io.github.bekoenig.trymigrate.core.lint.script.UnnamedConstraintLinter` | `checkCreateTable` | `boolean` | `false` | Also inspect table-level constraints inside `CREATE TABLE` statements. Inline column constraints are never reported. |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.SetNotNullWithoutSafePatternLinter` | `allowedTables` | list or comma-separated string | empty | Exact table names (optionally schema-qualified) to ignore. |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.SetNotNullWithoutSafePatternLinter` | `allowedColumns` | list or comma-separated string | empty | Exact `table.column` or `schema.table.column` names to ignore. |
| `io.github.bekoenig.trymigrate.database.postgresql.lint.script.SetNotNullWithoutSafePatternLinter` | `exemptNewTables` | `boolean` | `true` | Ignore tables created earlier in the same migration script. |

### Custom Linter Configuration
For advanced needs, use `TrymigrateLintersConfigurer` to fluently configure, enable, or disable specific linters. This allows you to override default severities, restrict linters to specific naming patterns, or **register custom linter providers without SPI**:

```java
@TrymigrateRegisterPlugin
private final TrymigrateLintersConfigurer linterConfig = config -> config
    .register(new MyCustomLinterProvider()) // Register a custom linter
    .configure("schemacrawler.tools.linter.LinterTableWithNoRemarks") // Configure an existing linter
        .severity(LintSeverity.high) // Set severity to high
        .tableInclusionPattern("app_schema\\..*") // Apply only to tables starting with "APP_"
    .disable("schemacrawler.tools.linter.LinterTableSql"); // Disable a specific linter
```

**Default Linting & Scope:**
*   **Defaults:** By default, trymigrate enables a curated set of SchemaCrawler linters suitable for migration testing.
*   **Flyway History:** The Flyway schema history table is **automatically excluded** from linting to prevent false positives. However, it remains present in the `Catalog`.
*   **Schema Scope:** Linting is strictly limited to schemas **managed by Flyway**. It is not possible to extend linting to schemas outside of Flyway's control.

> [!TIP]
> You can also register custom linters via the standard Java SPI mechanism by adding your `LinterProvider` implementation to `META-INF/services/schemacrawler.tools.lint.LinterProvider`.

---

## 💾 Data Seeding & Scenarios

Testing migrations often requires more than just an empty schema. `trymigrate` allows you to seed data at specific points in the timeline to verify transformation logic or handle data-dependent constraints.

### The Role of `@TrymigrateGivenData`
This annotation seeds data **immediately before** the migration script of the target version is executed. It supports two formats by default:
*   **Raw SQL Strings:** Directly execute statements like `INSERT INTO ...`.
*   **Classpath Resources:** Provide a path to a file ending in `.sql` (e.g., `db/testdata/baseline.sql`).

Important behavior:
*   The built-in SQL loader expects a plain classpath resource path such as `db/testdata/baseline.sql`, not `classpath:db/testdata/baseline.sql`.
*   Data loading only happens if trymigrate actually migrates *to* the target version. If the database is already at or above that version, the test fails. Use `@TrymigrateCleanBefore` when you need a guaranteed fresh baseline.
*   Seeded SQL is executed directly through JDBC, outside Flyway's SQL script processing. Flyway placeholders and related script features are therefore not applied.

*   **Initial Inventory (Baseline Data):** Seed representative, production-like records into version `1.0` to verify that your `1.1` migration script correctly handles data transformations (e.g., migrating a `JSON` blob into structured columns).
*   **Scenario-based Testing:** Load specific datasets to test edge cases, such as very large tables or "dirty" data, before a `NOT NULL` or `UNIQUE` constraint is applied.

### Custom Loaders with `TrymigrateDataLoader`
While `trymigrate` handles SQL out of the box, you can implement `TrymigrateDataLoader` to support custom formats or **DBMS-specific loading mechanisms**:

```java
@TrymigrateRegisterPlugin
private final TrymigrateDataLoader postgresCopyLoader = new TrymigrateDataLoader() {
    @Override
    public boolean supports(String resource, String extension, TrymigrateDatabase database) {
        return "pgbin".equals(extension); // Trigger for .pgbin files
    }

    @Override
    public void load(String resource, Connection connection, TrymigrateDatabase database) {
        // Use the native PostgreSQL COPY API for massive speed
    }
};
```

---

## 🏗️ Multi-Schema Support

Building enterprise-grade architectures? `trymigrate` handles complex databases with multiple schemas natively:

*   **Isolated Reporting:** Reports are organized by schema for a clear audit trail.
*   **Cross-Schema Assertions:** Verify foreign keys and joins that span multiple schemas using a single injected `Catalog`.
*   **Selective Enforcement:** Enforce strict standards in new schemas while being lenient with legacy ones.

### Catalog Customization
By default, `trymigrate` uses Flyway's schema configuration (e.g., `flyway.defaultSchema` or `flyway.schemas`) to determine which schemas to crawl. You can provide custom implementations of `TrymigrateCatalogCustomizer` to override or refine this behavior.

> [!NOTE]
> The `Catalog` includes **all** discovered objects within the configured schemas, including the Flyway migration history table (e.g., `flyway_schema_history`). This differs from linting, which excludes the history table by default.

**Example:**
```java
// In your test class:
@TrymigrateRegisterPlugin
private final TrymigrateCatalogCustomizer catalogCustomizer = new TrymigrateCatalogCustomizer() {
    @Override
    public void customize(LimitOptionsBuilder builder) {
        // Override default schema selection and include only schemas starting with "APP_"
        // and exclude those starting with "SYS_" using SchemaCrawler's RegularExpressionRule.
        builder.includeSchemas(new RegularExpressionRule("APP_.*", "SYS_.*"));
    }
};
```

---

## 🗄️ Database Lifecycle

Efficiently manage your database state across test suites.

### 🐳 Testcontainers Integration
Any `JdbcDatabaseContainer` annotated with `@TrymigrateRegisterPlugin` is automatically managed:
*   **Instance Field:** The container is started before and **stopped after** the test class.
*   **Static Field:** The container is **not stopped** after the test class. It is shared across multiple test classes for maximum performance and only disposed of when the JVM exits.

### 🧼 Fresh State with `@TrymigrateCleanBefore`
The database instance is reused for all test methods within a class. Data seeded in one method remains visible in subsequent ones. Use `@TrymigrateCleanBefore` to trigger a `flyway clean` before a test starts to ensure a fresh state (especially when seeding data or testing specific versions in isolation).

> [!IMPORTANT]
> Flyway 9+ disables `clean` by default. You must set `.cleanDisabled(false)` in your `TrymigrateFlywayCustomizer` for this to work.

---

## 📖 API Reference

### Annotations
| Annotation | Scope | Purpose |
| :--- | :--- | :--- |
| `@Trymigrate` | Class | Entry point. Activates the extension. |
| `@TrymigrateWhenTarget` | Method | Sets the Flyway version to migrate to. Supports `"latest"`. |
| `@TrymigrateGivenData` | Method | Seeds SQL or custom data *before* the target migration. |
| `@TrymigrateCleanBefore` | Method | Wipes the database before the current migration version. |
| `@TrymigrateVerifyLints` | Class | Configures the quality gate severity threshold. |
| `@TrymigrateExcludeLint` | Class | Globally **drops** specific lints (hidden from reports and quality gate); matching script linters are not executed. |
| `@TrymigrateSuppressLint` | Method | Locally **allows** specific lints (visible in reports, ignored by quality gate); matching script linters are not executed for the method's migrations. |
| `@TrymigrateSuppressAll` | Class | **Allows** accepted lints listed per version in a suppression file; generates the file if missing; existing script entries skip matching script linters for that version. |
| `@TrymigrateRegisterPlugin` | Field | Registers customizers or Testcontainers. |
| `@TrymigrateDiscoverPlugins`| Class | Fine-tunes SPI-based plugin discovery. |

---

## 🧩 Plugin System

`trymigrate` is a modular engine. Extend almost every aspect through these public extension points:

| Interface | Purpose |
| :--- | :--- |
| `TrymigrateFlywayCustomizer` | Configure Flyway (locations, placeholders, schemas). |
| `TrymigrateLintersConfigurer` | Fluently configure SchemaCrawler linters (Severity, Regex). |
| `TrymigrateScriptLintersConfigurer` | Fluently configure script/statement linters (disable, severity, parameters). |
| `TrymigrateStatementLinter` | Lint individual SQL migration statements. |
| `TrymigrateScriptLinter` | Lint all statements of a migration script together. |
| `TrymigrateCatalogCustomizer` | Customize the database crawl (filter types, schemas). |
| `TrymigrateLintOptionsCustomizer` | Customize general SchemaCrawler text output options (for example database info, JDBC driver info, or unqualified names). |
| `TrymigrateCatalogExporter` | Export the final catalog (e.g., Markdown docs via SchemaCrawler Scribe). |
| `TrymigrateDataLoader` | Support custom data formats (CSV, JSON, etc.). |
| `TrymigrateDatabase` | Abstraction for custom DB lifecycle/connection. Also supports static JDBC details via `TrymigrateDatabase.of(...)`. |
| `TrymigrateLintsReporter` | Send lint results to Slack, Jira, or custom tools. |

`TrymigrateDatabase` provides Flyway's default `DataSource`. trymigrate takes the JDBC URL, username, and
password from the active `TrymigrateDatabase` and applies them to Flyway automatically. A
`TrymigrateFlywayCustomizer` can further customize or override that Flyway configuration.

### Registration & Hierarchy

Plugins can be registered in two ways:

1.  **Local Registration (`@TrymigrateRegisterPlugin`):** Register a field directly in your test class. The field can implement one of the supported extension interfaces such as `TrymigrateFlywayCustomizer`, `TrymigrateDataLoader`, `TrymigrateLintsReporter`, `Callback`, or `JavaMigration`. Local registrations have the **highest priority**.
2.  **Global Registration (Java SPI):** Register a class in `META-INF/services/io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin`. SPI-discovered plugins must implement `TrymigratePlugin` directly or through a database-specific marker interface such as `TrymigratePostgreSQLPlugin`.

Only one `TrymigrateDatabase` can be active for a test class. Registering multiple databases, whether locally, via SPI, or mixed, fails fast during plugin resolution.

For lightweight setups without a custom lifecycle implementation, register a static connection directly:

```java
@TrymigrateRegisterPlugin
private final TrymigrateDatabase database = TrymigrateDatabase.of(
        "jdbc:h2:mem:testdb1;DB_CLOSE_DELAY=-1",
        null,
        null
);
```

### Discovery & Control

Fine-tune how global plugins are discovered using `@TrymigrateDiscoverPlugins`:

*   **Selective Loading:** Use `@TrymigrateDiscoverPlugins(origin = TrymigratePostgreSQLPlugin.class)` to only load plugins belonging to a specific hierarchy (for example, PostgreSQL-specific SPI plugins).
*   **Exclusion:** Use `@TrymigrateDiscoverPlugins(exclude = {LegacyLinter.class, GenericReporter.class})` to explicitly block certain plugins or entire interface groups from being loaded.

Database-specific marker interfaces such as `TrymigratePostgreSQLPlugin` or `TrymigrateH2Plugin` are primarily useful for SPI plugins. They let you group global plugins by database family and select them with `origin`.

---

## ⚙️ Configuration

| JVM Property | Description | Default |
| :--- | :--- | :--- |
| `trymigrate.database.lifecycle.enabled` | If false, the database lifecycle (`prepare`/`dispose`) is not managed. | `true` |
| `trymigrate.database.url` | Override JDBC URL. | - |
| `trymigrate.database.user` | Override database username. | - |
| `trymigrate.database.password` | Override database password. | - |
| `trymigrate.container.db-port` | Pin host port for local debugging (e.g. `5432:5432`). | Random |
| `trymigrate.lint.report.html.skip-empty` | Only generate HTML reports if lints are found. | `true` |
| `trymigrate.lint.report.html.basedir` | Root directory for lint reports. | `target/` |
| `trymigrate.scribe.basedir` | Root directory for SchemaCrawler Scribe documentation export. | `target/` |
| `trymigrate.suppress-all.basedir` | Root directory for generated suppression files of `@TrymigrateSuppressAll`. | `target/` |

### DataSource Priority

If multiple sources provide database connection details, the following priority applies (highest to lowest):

1. **JVM Properties:** `trymigrate.database.url`, `trymigrate.database.user`, and `trymigrate.database.password` always take precedence.
2. **`TrymigrateDatabase` Plugin:** Details provided by a registered plugin (e.g., a Testcontainer or `TrymigrateDatabase.of(...)`).
3. **`TrymigrateFlywayCustomizer`:** Calls to `configuration.dataSource(...)` within a customizer are overridden if a plugin or JVM properties are defined.

---

## 🔌 Supported Databases

Trymigrate provides pre-configured modules for all major databases:

| Datenbank | Modul |
| :--- | :--- |
| DB2 | `trymigrate-db2` |
| H2 | `trymigrate-h2` |
| HSQLDB | `trymigrate-hsqldb` |
| MariaDB | `trymigrate-mariadb` |
| MySQL | `trymigrate-mysql` |
| Oracle | `trymigrate-oracle` |
| PostgreSQL | `trymigrate-postgresql` |
| SQL Server | `trymigrate-sqlserver` |
    
---

## 🤝 Contributing

We love contributions! Whether it's a bug report, a new database module, or a feature request.

> [!IMPORTANT]
> **By executing tests for enterprise modules** (e.g., DB2 or SQL Server), you programmatically accept the respective vendor's license agreements, as the test code explicitly triggers the acceptance (e.g., via `.acceptLicense()`). Ensure you are familiar with the vendor's terms before running these tests.

1.  **Fork** the repository.
2.  **Build**: `./mvnw clean install`
3.  Check [CONTRIBUTING.md](CONTRIBUTING.md) for details.

---

## ⚖️ License

Distributed under the **MIT License**. See `LICENSE` for more information.

---

*Bringing the power of TDD to the foundation of your application.*

> [!NOTE]
> This documentation was created with the support of AI to ensure clarity and technical precision.
