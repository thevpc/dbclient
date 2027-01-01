package net.thevpc.dbclient.core.spi;

import java.lang.reflect.InvocationTargetException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Small JDBC connection pool keyed by a connection descriptor. Returned connections are
 * wrapped in a proxy whose {@code close()} releases the physical connection back to the pool
 * (rolling back uncommitted transactions) instead of closing it, so short-lived sessions can
 * be reopened without repeating the network/handshake cost.
 */
public final class ConnectionPool implements AutoCloseable {
    @FunctionalInterface
    public interface ConnectionFactory {
        Connection open() throws SQLException;
    }

    @FunctionalInterface
    public interface ConnectionCustomizer {
        void customize(Connection connection) throws SQLException;
    }

    private record Pooled(Connection raw, long lastUsedAt) {
    }

    private final int maxIdlePerKey;
    private final long maxIdleMillis;
    private final Map<String, Deque<Pooled>> idle = new ConcurrentHashMap<>();
    private volatile boolean closed;

    public ConnectionPool(int maxIdlePerKey, long maxIdleMillis) {
        this.maxIdlePerKey = Math.max(1, maxIdlePerKey);
        this.maxIdleMillis = Math.max(1_000L, maxIdleMillis);
    }

    public Connection borrow(String key, ConnectionFactory factory, ConnectionCustomizer customizer) throws SQLException {
        if (closed) {
            throw new SQLException("Connection pool is closed");
        }
        Deque<Pooled> deque = idle.computeIfAbsent(key, k -> new ArrayDeque<>());
        while (true) {
            Pooled pooled;
            synchronized (deque) {
                pooled = deque.pollFirst();
            }
            if (pooled == null) {
                break;
            }
            boolean expired = System.currentTimeMillis() - pooled.lastUsedAt() > maxIdleMillis;
            if (expired || !isUsable(pooled.raw())) {
                closeQuietly(pooled.raw());
                continue;
            }
            try {
                if (customizer != null) {
                    customizer.customize(pooled.raw());
                }
                return wrap(key, pooled.raw());
            } catch (SQLException | RuntimeException e) {
                closeQuietly(pooled.raw());
            }
        }
        Connection raw = factory.open();
        if (raw == null) {
            throw new SQLException("Driver returned no connection");
        }
        try {
            if (customizer != null) {
                customizer.customize(raw);
            }
        } catch (SQLException | RuntimeException e) {
            closeQuietly(raw);
            throw e;
        }
        return wrap(key, raw);
    }

    private Connection wrap(String key, Connection raw) {
        AtomicBoolean logicalClosed = new AtomicBoolean(false);
        return (Connection) java.lang.reflect.Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    switch (name) {
                        case "close":
                            if (method.getParameterCount() == 0) {
                                if (logicalClosed.compareAndSet(false, true)) {
                                    release(key, raw);
                                }
                                return null;
                            }
                            break;
                        case "isClosed":
                            if (method.getParameterCount() == 0) {
                                return logicalClosed.get() || raw.isClosed();
                            }
                            break;
                        case "equals":
                            if (method.getParameterCount() == 1) {
                                return proxy == args[0];
                            }
                            break;
                        case "hashCode":
                            if (method.getParameterCount() == 0) {
                                return System.identityHashCode(raw);
                            }
                            break;
                        case "toString":
                            if (method.getParameterCount() == 0) {
                                return "PooledConnection[" + raw + "]";
                            }
                            break;
                        default:
                            break;
                    }
                    if (logicalClosed.get()) {
                        throw new SQLException("Connection is closed");
                    }
                    try {
                        return method.invoke(raw, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private void release(String key, Connection raw) {
        if (closed) {
            closeQuietly(raw);
            return;
        }
        try {
            if (!raw.getAutoCommit()) {
                try {
                    raw.rollback();
                } catch (SQLException ignored) {
                }
            }
            raw.clearWarnings();
        } catch (SQLException | RuntimeException e) {
            closeQuietly(raw);
            return;
        }
        Deque<Pooled> deque = idle.computeIfAbsent(key, k -> new ArrayDeque<>());
        boolean stored = false;
        synchronized (deque) {
            if (deque.size() < maxIdlePerKey) {
                deque.addFirst(new Pooled(raw, System.currentTimeMillis()));
                stored = true;
            }
        }
        if (!stored) {
            closeQuietly(raw);
        }
    }

    private static boolean isUsable(Connection c) {
        try {
            return !c.isClosed() && c.isValid(2);
        } catch (SQLException | RuntimeException e) {
            return false;
        }
    }

    public int idleCount() {
        int total = 0;
        for (Deque<Pooled> deque : idle.values()) {
            synchronized (deque) {
                total += deque.size();
            }
        }
        return total;
    }

    public int idleCount(String key) {
        Deque<Pooled> deque = idle.get(key);
        if (deque == null) {
            return 0;
        }
        synchronized (deque) {
            return deque.size();
        }
    }

    public int maxIdlePerKey() {
        return maxIdlePerKey;
    }

    @Override
    public void close() {
        closed = true;
        for (Deque<Pooled> deque : idle.values()) {
            synchronized (deque) {
                while (!deque.isEmpty()) {
                    closeQuietly(deque.pollFirst().raw());
                }
            }
        }
        idle.clear();
    }

    private static void closeQuietly(Connection c) {
        if (c == null) {
            return;
        }
        try {
            c.close();
        } catch (SQLException | RuntimeException ignored) {
        }
    }
}
