package io.github.bekoenig.trymigrate.core.internal.lint.catalog;

import org.flywaydb.core.api.MigrationVersion;
import schemacrawler.tools.lint.Lint;
import schemacrawler.tools.lint.Lints;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class LintsHistory {

    private final Map<MigrationVersion, Lints> lints;
    private final List<MigrationVersion> order;

    public LintsHistory() {
        this.lints = new HashMap<>();
        this.order = new ArrayList<>();

        put(MigrationVersion.EMPTY, new Lints(List.of()));
    }

    protected void put(MigrationVersion migrationVersion, Lints lints) {
        this.lints.put(migrationVersion, lints);
        this.order.add(migrationVersion);
    }

    public boolean isAnalysed(MigrationVersion migrationVersion) {
        return lints.containsKey(migrationVersion);
    }

    public Lints getLints(MigrationVersion migrationVersion) {
        return lints.get(migrationVersion);
    }

    public MigrationVersion getLastAnalyzedVersion() {
        return order.get(order.size() - 1);
    }

    public Lints diffLints(MigrationVersion source, MigrationVersion target) {
        Lints beforeMigrate = getLints(source);
        Lints afterMigrate = getLints(target);

        return new Lints(afterMigrate.getLints().stream()
                // drop known lints
                .filter(l -> !beforeMigrate.getLints().contains(l))
                .toList());
    }

    public Lints diffNewLints(MigrationVersion migrationVersion, Lints lints) {
        MigrationVersion lastAnalyzedVersion = getLastAnalyzedVersion();
        put(migrationVersion, lints);
        return diffLints(lastAnalyzedVersion, migrationVersion);
    }

    /**
     * Groups the lints of {@link #diffLints(MigrationVersion, MigrationVersion)} by the migration version which
     * introduced them, i.e. the first analysed version after {@code source} containing the lint. Lints without
     * a known origin are assigned to {@code target}.
     */
    public Map<MigrationVersion, List<Lint<? extends Serializable>>> diffLintsByOrigin(MigrationVersion source,
                                                                                        MigrationVersion target) {
        int targetIndex = order.lastIndexOf(target);
        int sourceIndex = targetIndex < 0 ? -1 : order.subList(0, targetIndex).lastIndexOf(source);
        List<MigrationVersion> candidates = sourceIndex < 0
                ? List.of(target)
                : order.subList(sourceIndex + 1, targetIndex + 1);

        Map<MigrationVersion, List<Lint<? extends Serializable>>> lintsByOrigin = new LinkedHashMap<>();
        for (Lint<? extends Serializable> lint : diffLints(source, target).getLints()) {
            MigrationVersion origin = candidates.stream()
                    .filter(version -> getLints(version).getLints().contains(lint))
                    .findFirst()
                    .orElse(target);
            lintsByOrigin.computeIfAbsent(origin, x -> new ArrayList<>()).add(lint);
        }
        return lintsByOrigin;
    }

}
