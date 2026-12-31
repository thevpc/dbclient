package net.thevpc.dbclient.desktop.api;

import net.thevpc.dbclient.core.plugin.DbClientPlugin;
import net.thevpc.dbclient.desktop.DbDesktopContext;

/**
 * A plugin that contributes desktop UI capabilities. {@link #init(net.thevpc.dbclient.core.plugin.DbClientContext)}
 * runs first for headless extensions; {@link #initDesktop(DbDesktopContext)} then registers UI
 * actions, explorer contributions and result exporters.
 */
public interface DbDesktopPlugin extends DbClientPlugin {
    void initDesktop(DbDesktopContext context);
}
