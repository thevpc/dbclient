package net.thevpc.dbclient.desktop.api;

import net.thevpc.dbclient.core.plugin.DbIdentified;
import net.thevpc.dbclient.core.plugin.DbOrdered;

/** Extension point for plugin actions shown in the SQL editor toolbar. */
public interface DbSqlEditorAction extends DbIdentified, DbOrdered {
    String label();

    default String iconKey() {
        return "code";
    }

    default String description() {
        return "";
    }

    default boolean isEnabled(DbSqlActionContext context) {
        return context != null;
    }

    void run(DbSqlActionContext context);
}
