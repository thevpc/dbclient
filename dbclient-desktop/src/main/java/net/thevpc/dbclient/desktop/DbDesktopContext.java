package net.thevpc.dbclient.desktop;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.plugin.DbClientContext;
import net.thevpc.dbclient.core.plugin.DbClientRegistry;

/** Desktop services available to plugins during {@code initDesktop}. */
public final class DbDesktopContext {
    private final DbClientContext core;

    public DbDesktopContext(DbClientContext core) {
        this.core = core;
    }

    public DbClientRegistry registry() {
        return core.registry();
    }

    public DbClientContext core() {
        return core;
    }

    public DbConfig config() {
        return core.config();
    }
}
