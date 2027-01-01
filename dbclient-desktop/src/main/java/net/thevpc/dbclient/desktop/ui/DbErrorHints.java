package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.sql.DbDialect;

/** Maps common database error messages to actionable hints. */
public final class DbErrorHints {
    private DbErrorHints() {
    }

    public static String hint(String message, DbDialect dialect) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String m = message.toLowerCase(java.util.Locale.ROOT);
        String d = dialect == null ? "" : dialect.id();
        if (m.contains("column") && (m.contains("not found") || m.contains("unknown column")
                || m.contains("does not exist") || m.contains("invalid column"))) {
            return "Check column/alias names; use Ctrl+Space completion and verify quoted identifiers (dialect: " + d + ").";
        }
        if ((m.contains("relation") || m.contains("table") || m.contains("view"))
                && (m.contains("does not exist") || m.contains("not found") || m.contains("unknown table")
                || m.contains("doesn't exist"))) {
            return "Check table/schema name and the connection's current schema/search_path.";
        }
        if (m.contains("password authentication failed") || m.contains("access denied")
                || m.contains("authentication failed") || m.contains("login failed")) {
            return "Check database username/password; for SSH-tunneled connections verify the SSH host/user/key too.";
        }
        if (m.contains("connection refused") || m.contains("communications link failure")
                || m.contains("connection timed out") || m.contains("could not connect")
                || m.contains("no route to host")) {
            return "Check host/port, firewall, or enable the SSH tunnel (and verify the DB is listening on the remote side).";
        }
        if (m.contains("syntax error") || m.contains("parse exception") || m.contains("unexpected token")) {
            return "Verify SQL syntax for " + (d.isEmpty() ? "the active dialect" : d) + "; use Format SQL (Shift+Ctrl+F).";
        }
        if (m.contains("duplicate key") || m.contains("unique constraint") || m.contains("unique violation")) {
            return "A row with the same primary/unique key already exists.";
        }
        if (m.contains("foreign key") || m.contains("referential integrity")) {
            return "A referenced row is missing or a child row still references this row.";
        }
        if (m.contains("permission denied") || m.contains("not authorized") || m.contains("insufficient privilege")) {
            return "The database user lacks privileges for this operation.";
        }
        if (m.contains("database") && (m.contains("does not exist") || m.contains("unknown database"))) {
            return "Check the database name in the JDBC URL.";
        }
        return null;
    }
}
