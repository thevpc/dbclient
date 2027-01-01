package net.thevpc.dbclient.desktop;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.spi.DbDriverManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps the live JDBC sessions keyed by connection id. */
public final class SessionManager implements AutoCloseable {
    private final DbDriverManager driverManager;
    private final Map<String, JdbcSession> sessions = new ConcurrentHashMap<>();

    public SessionManager(DbDriverManager driverManager) {
        this.driverManager = driverManager;
    }

    public JdbcSession open(DbConnectionInfo info) {
        JdbcSession existing = sessions.get(info.id());
        if (existing != null && !existing.isClosed()) {
            return existing;
        }
        synchronized (this) {
            existing = sessions.get(info.id());
            if (existing != null && !existing.isClosed()) {
                return existing;
            }
            if (existing != null) {
                existing.close();
            }
            JdbcSession created = JdbcSession.open(info, driverManager);
            sessions.put(info.id(), created);
            return created;
        }
    }

    public JdbcSession get(String connectionId) {
        if (connectionId == null) {
            return null;
        }
        JdbcSession s = sessions.get(connectionId);
        if (s != null && s.isClosed()) {
            sessions.remove(connectionId, s);
            return null;
        }
        return s;
    }

    public boolean isOpen(String connectionId) {
        return get(connectionId) != null;
    }

    public List<JdbcSession> all() {
        List<JdbcSession> out = new ArrayList<>();
        for (JdbcSession s : sessions.values()) {
            if (s != null && !s.isClosed()) {
                out.add(s);
            }
        }
        return out;
    }

    public List<String> ids() {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, JdbcSession> e : sessions.entrySet()) {
            if (e.getValue() != null && !e.getValue().isClosed()) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    public void close(String connectionId) {
        JdbcSession s = sessions.remove(connectionId);
        if (s != null) {
            s.close();
        }
    }

    public void closeAll() {
        for (String id : new ArrayList<>(sessions.keySet())) {
            close(id);
        }
    }

    @Override
    public void close() {
        closeAll();
    }
}
