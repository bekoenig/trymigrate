package io.github.bekoenig.trymigrate.core.internal.migrate.callback;

import io.github.bekoenig.trymigrate.core.internal.lint.LintPatterns;
import io.github.bekoenig.trymigrate.core.internal.lint.LintProcessor;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Collects executed migration statements via Flyway callbacks and hands them to the script lint
 * processor after each successful migration.
 */
public class ScriptLinter implements Callback {

    private final LintProcessor lintProcessor;
    private final LintPatterns suppressedLintPatterns;
    private List<String> statements = new ArrayList<>();

    public ScriptLinter(LintProcessor lintProcessor, LintPatterns suppressedLintPatterns) {
        this.lintProcessor = lintProcessor;
        this.suppressedLintPatterns = suppressedLintPatterns;
    }

    @Override
    public boolean supports(Event event, Context context) {
        return event == Event.BEFORE_EACH_MIGRATE
                || event == Event.BEFORE_EACH_MIGRATE_STATEMENT
                || event == Event.AFTER_EACH_MIGRATE
                || event == Event.AFTER_EACH_MIGRATE_ERROR;
    }

    @Override
    public boolean canHandleInTransaction(Event event, Context context) {
        return false;
    }

    @Override
    public void handle(Event event, Context context) {
        if (event == Event.BEFORE_EACH_MIGRATE) {
            statements = new ArrayList<>();
        } else if (event == Event.BEFORE_EACH_MIGRATE_STATEMENT) {
            if (Objects.nonNull(context.getStatement())) {
                statements.add(context.getStatement().getSql());
            }
        } else if (event == Event.AFTER_EACH_MIGRATE) {
            MigrationVersion version = context.getMigrationInfo().getVersion();
            lintProcessor.lintScript(version, List.copyOf(statements), suppressedLintPatterns);
            statements = new ArrayList<>();
        } else if (event == Event.AFTER_EACH_MIGRATE_ERROR) {
            statements = new ArrayList<>();
        }
    }

    @Override
    public String getCallbackName() {
        return getClass().getSimpleName();
    }

}
