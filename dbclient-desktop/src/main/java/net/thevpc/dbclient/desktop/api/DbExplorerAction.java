package net.thevpc.dbclient.desktop.api;

import net.thevpc.dbclient.core.plugin.DbIdentified;
import net.thevpc.dbclient.core.plugin.DbOrdered;

/** Extension point for context-menu actions on a table/view in the schema explorer. */
public interface DbExplorerAction extends DbIdentified, DbOrdered {
    String label();

    default String iconKey() {
        return "table";
    }

    default boolean isEnabled(DbActionContext context) {
        return context != null && context.table() != null;
    }

    void run(DbActionContext context);
}
