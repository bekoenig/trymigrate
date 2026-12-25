package io.github.bekoenig.trymigrate.core.internal.migrate.callback;

import io.github.bekoenig.trymigrate.core.internal.lint.LintPattern;
import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.internal.lint.LintProcessor;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.flywaydb.core.api.callback.Statement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ScriptLinterTest {

    private final LintProcessor lintProcessor = mock();
    private final LintPatterns suppressedLintPatterns = new LintPatterns(List.of(
            new LintPattern("test.Script", ".*")));
    private final ScriptLinter callback = new ScriptLinter(lintProcessor, suppressedLintPatterns);

    @Test
    @DisplayName("GIVEN statement and migration events WHEN handled THEN collect statements and lint after migration")
    void shouldCollectAndLintAfterMigration() {
        // GIVEN
        MigrationVersion version = MigrationVersion.fromVersion("1.0");
        Statement first = mock();
        Statement second = mock();
        when(first.getSql()).thenReturn("CREATE TABLE a (id INT);");
        when(second.getSql()).thenReturn("DROP TABLE a;");

        Context beginContext = context(version, null);
        Context firstContext = context(version, first);
        Context secondContext = context(version, second);
        Context afterContext = context(version, null);

        // WHEN
        callback.handle(Event.BEFORE_EACH_MIGRATE, beginContext);
        callback.handle(Event.BEFORE_EACH_MIGRATE_STATEMENT, firstContext);
        callback.handle(Event.BEFORE_EACH_MIGRATE_STATEMENT, secondContext);
        callback.handle(Event.AFTER_EACH_MIGRATE, afterContext);

        // THEN
        verify(lintProcessor).lintScript(version, List.of("CREATE TABLE a (id INT);", "DROP TABLE a;"), suppressedLintPatterns);
    }

    @Test
    @DisplayName("GIVEN a failed migration WHEN handled THEN discard collected statements")
    void shouldDiscardStatementsOnError() {
        // GIVEN
        MigrationVersion version = MigrationVersion.fromVersion("1.0");
        Statement statement = mock();
        when(statement.getSql()).thenReturn("DROP TABLE a;");
        Context beginContext = context(version, null);
        Context statementContext = context(version, statement);
        Context errorContext = context(version, null);

        // WHEN
        callback.handle(Event.BEFORE_EACH_MIGRATE, beginContext);
        callback.handle(Event.BEFORE_EACH_MIGRATE_STATEMENT, statementContext);
        callback.handle(Event.AFTER_EACH_MIGRATE_ERROR, errorContext);
        callback.handle(Event.AFTER_EACH_MIGRATE, context(version, null));

        // THEN
        verify(lintProcessor).lintScript(version, List.of(), suppressedLintPatterns);
    }

    @Test
    @DisplayName("GIVEN callback WHEN checking supported events THEN support statement and migration lifecycle events")
    void shouldSupportEvents() {
        assertThat(callback.supports(Event.BEFORE_EACH_MIGRATE, null)).isTrue();
        assertThat(callback.supports(Event.BEFORE_EACH_MIGRATE_STATEMENT, null)).isTrue();
        assertThat(callback.supports(Event.AFTER_EACH_MIGRATE, null)).isTrue();
        assertThat(callback.supports(Event.AFTER_EACH_MIGRATE_ERROR, null)).isTrue();
        assertThat(callback.supports(Event.AFTER_MIGRATE, null)).isFalse();
        assertThat(callback.canHandleInTransaction(Event.AFTER_EACH_MIGRATE, null)).isFalse();
    }

    private static Context context(MigrationVersion version, Statement statement) {
        Context context = mock();
        MigrationInfo migrationInfo = mock();
        when(migrationInfo.getVersion()).thenReturn(version);
        when(context.getMigrationInfo()).thenReturn(migrationInfo);
        when(context.getStatement()).thenReturn(statement);
        return context;
    }

}
