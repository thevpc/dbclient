package net.thevpc.dbclient.desktop.api;

import net.thevpc.dbclient.core.plugin.DbIdentified;
import net.thevpc.dbclient.core.plugin.DbOrdered;

/** Extension point for global Tools/command contributions visible in the main window. */
public interface DbWorkspaceAction extends DbIdentified, DbOrdered {
    String label();

    default String iconKey() {
        return "plug";
    }

    default String description() {
        return "";
    }

    default boolean isEnabled(DbActionContext context) {
        return true;
    }

    void run(DbActionContext context);
}
