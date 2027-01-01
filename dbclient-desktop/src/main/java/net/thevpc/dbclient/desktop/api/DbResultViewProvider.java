package net.thevpc.dbclient.desktop.api;

import net.thevpc.dbclient.core.plugin.DbIdentified;
import net.thevpc.dbclient.core.plugin.DbOrdered;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;

import javax.swing.JComponent;

/** Extension point adding custom result visualization tabs for query results. */
public interface DbResultViewProvider extends DbIdentified, DbOrdered {
    String label();

    default boolean supports(QueryResultSet result) {
        return result != null && result.hasResultSet();
    }

    JComponent createView(DbShell shell, JdbcSession session, QueryResultSet result);
}
