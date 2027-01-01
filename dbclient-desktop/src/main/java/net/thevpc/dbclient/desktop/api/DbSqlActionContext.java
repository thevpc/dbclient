package net.thevpc.dbclient.desktop.api;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;

/** Context passed to SQL editor plugin actions. */
public record DbSqlActionContext(
        DbShell shell,
        JdbcSession session,
        String connectionId,
        String sql,
        String selectedSql,
        QueryResultSet result
) {
}
