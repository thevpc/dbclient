package net.thevpc.dbclient.desktop.api;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.plugin.DbClientRegistry;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.TableInfo;

import java.awt.Component;

/** Services the main window exposes to UI extensions and editor panels. */
public interface DbShell {
    DbConfig config();

    DbClientRegistry registry();

    Component window();

    void status(String message);

    void openSqlEditor(String title, String sql, JdbcSession session);

    void openSqlEditor(String title, String sql, DbConnectionInfo connection);

    void showError(String title, String message, Throwable t);

    void showInfo(String title, String message);

    boolean confirm(String title, String message);

    void refreshConnections();

    void refreshResources();

    void exportResult(QueryResultSet result);

    void runTablePreview(JdbcSession session, TableInfo table);

    /** Opens an in-memory computed result (grouping, pivot, plugin view) in its own tab. */
    void openResult(String title, JdbcSession session, QueryResultSet result);

    JdbcSession ensureConnected(String connectionId);

    /** Existing live session for the connection id, or null without opening a new one. */
    JdbcSession connectedSession(String connectionId);
}
