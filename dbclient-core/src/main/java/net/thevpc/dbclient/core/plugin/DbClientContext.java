package net.thevpc.dbclient.core.plugin;

import net.thevpc.dbclient.core.config.DbConfig;

/** Core services available to plugins during initialization. */
public final class DbClientContext {
    private final DbClientRegistry registry;
    private final DbConfig config;

    public DbClientContext(DbClientRegistry registry, DbConfig config) {
        this.registry = registry;
        this.config = config;
    }

    public DbClientRegistry registry() {
        return registry;
    }

    public DbConfig config() {
        return config;
    }
}
