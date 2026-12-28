package io.github.bekoenig.trymigrate.testkit;

import io.github.bekoenig.trymigrate.core.plugin.TrymigratePlugin;

import java.util.Objects;

/**
 * Describes a database module for shared architecture and linter contract tests.
 * <p>
 * The package name is the root package of the module's production classes. The plugin marker is
 * the module-specific interface that extends {@link TrymigratePlugin} and is used by SPI discovery
 * to isolate the module's plugins.
 *
 * @param packageName the root package of the database module
 * @param pluginMarker the module's marker interface extending {@link TrymigratePlugin}
 */
public record DatabaseModule(String packageName, Class<? extends TrymigratePlugin> pluginMarker) {

    /**
     * Creates a module descriptor and validates its mandatory values.
     *
     * @param packageName the root package of the database module
     * @param pluginMarker the module's marker interface extending {@link TrymigratePlugin}
     */
    public DatabaseModule {
        Objects.requireNonNull(packageName, "packageName must not be null");
        Objects.requireNonNull(pluginMarker, "pluginMarker must not be null");
        if (packageName.isBlank()) {
            throw new IllegalArgumentException("packageName must not be blank");
        }
    }

}
