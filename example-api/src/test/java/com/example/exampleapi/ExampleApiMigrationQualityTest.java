package com.example.exampleapi;

import io.github.bekoenig.trymigrate.core.Trymigrate;
import io.github.bekoenig.trymigrate.core.TrymigrateWhenTarget;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateSuppressAll;
import io.github.bekoenig.trymigrate.core.lint.TrymigrateVerifyLints;
import io.github.bekoenig.trymigrate.core.plugin.TrymigrateRegisterPlugin;
import io.github.bekoenig.trymigrate.core.plugin.customize.TrymigrateFlywayCustomizer;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import schemacrawler.schema.Catalog;
import schemacrawler.schema.Table;
import schemacrawler.tools.lint.LintSeverity;
import schemacrawler.tools.lint.Lints;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@Trymigrate
@TrymigrateVerifyLints(failOn = LintSeverity.medium)
@TrymigrateSuppressAll("trymigrate/example-api.suppressions.yml")
class ExampleApiMigrationQualityTest {

    @TrymigrateRegisterPlugin
    private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("example")
            .withUsername("example")
            .withPassword("example");

    @TrymigrateRegisterPlugin
    private final TrymigrateFlywayCustomizer flyway = configuration -> configuration
            .locations("classpath:db/migration")
            .defaultSchema("public")
            // CREATE INDEX CONCURRENTLY needs a non-transactional advisory lock.
            .configuration(Map.of("flyway.postgresql.transactional.lock", "false"));

    @Test
    @TrymigrateWhenTarget("latest")
    void should_MigrateToLatestWithFinalSchema(Catalog catalog, DataSource dataSource, Lints lints)
            throws SQLException {
    }

}
