package net.thevpc.dbclient.desktop.api;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.TableInfo;

/** Context passed to plugin workspace actions. */
public record DbActionContext(
        DbShell shell,
        JdbcSession session,
        QueryResultSet result,
        TableInfo table
) {
}
