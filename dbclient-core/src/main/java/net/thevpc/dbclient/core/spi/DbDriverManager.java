package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.plugin.DbClientRegistry;
import net.thevpc.dbclient.core.plugin.DbPluginLoader;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.artifact.NClasspathEntry;
import net.thevpc.nuts.artifact.NId;
import net.thevpc.nuts.reflect.NClassLoader;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Resolves JDBC drivers. Bundled drivers are instantiated from the classpath; everything else is
 * resolved on demand by Nuts from the Maven coordinates declared by the {@link DbDriverProvider}.
 */
public final class DbDriverManager implements AutoCloseable {
    private static final Object SOCKS_PROXY_LOCK = new Object();
    private final DbClientRegistry registry;
    private volatile ConnectionPool pool;
    private volatile int poolSize;
    private volatile long poolIdleMillis = 120_000L;

    public DbDriverManager(DbClientRegistry registry) {
        this.registry = registry;
    }

    public void setPooling(boolean enabled, int maxIdlePerKey) {
        if (!enabled) {
            closePool();
            return;
        }
        int size = Math.max(1, maxIdlePerKey);
        if (pool == null || pool.maxIdlePerKey() != size) {
            closePool();
            pool = new ConnectionPool(size, poolIdleMillis);
            poolSize = size;
        }
    }

    public void setPoolIdleMillis(long millis) {
        this.poolIdleMillis = Math.max(1_000L, millis);
        if (pool != null) {
            closePool();
        }
    }

    public boolean poolingEnabled() {
        return pool != null;
    }

    public int poolIdleCount() {
        ConnectionPool p = pool;
        return p == null ? 0 : p.idleCount();
    }

    private void closePool() {
        ConnectionPool p = pool;
        pool = null;
        if (p != null) {
            p.close();
        }
    }

    @Override
    public void close() {
        closePool();
    }

    public List<DbDriverProvider> providers() {
        return registry.extensions(DbDriverProvider.class);
    }

    public DbDriverProvider provider(String id) {
        return registry.find(DbDriverProvider.class, id);
    }

    public Driver driver(DbDriverProvider provider) {
        if (provider == null) {
            throw new DbClientException("No JDBC driver provider selected");
        }
        String className = provider.driverClassName();
        Throwable firstError = null;
        // Prefer the provider's own loader (external plugin may bundle the driver), then app loader.
        for (ClassLoader cl : new ClassLoader[]{provider.getClass().getClassLoader(), DbDriverManager.class.getClassLoader()}) {
            if (cl == null) {
                continue;
            }
            try {
                Class<?> type = Class.forName(className, true, cl);
                return (Driver) type.getDeclaredConstructor().newInstance();
            } catch (ClassNotFoundException e) {
                firstError = firstError == null ? e : firstError;
            } catch (Throwable e) {
                throw new DbClientException("Cannot instantiate JDBC driver " + className + ": " + e.getMessage(), e);
            }
        }
        // Not on the classpath: let Nuts resolve the driver jar from Maven coordinates.
        if (!provider.mavenCoordinates().isEmpty()) {
            Nuts.require();
            for (String coordinate : provider.mavenCoordinates()) {
                try {
                    NId id = DbPluginLoader.parseCoordinate(coordinate);
                    NClassLoader cl = NClassLoader.ofPreferred(
                            "dbclient-driver-" + provider.id() + "-" + Integer.toHexString(coordinate.hashCode()),
                            DbDriverManager.class.getClassLoader(),
                            NClasspathEntry.of(id));
                    Class<?> type = cl.loadClass(className);
                    return (Driver) type.getDeclaredConstructor().newInstance();
                } catch (Throwable e) {
                    firstError = e;
                }
            }
        }
        throw new DbClientException("Cannot load JDBC driver " + className
                + (firstError == null ? "" : ": " + firstError.getMessage()), firstError);
    }

    public Connection connect(DbConnectionInfo info) throws SQLException {
        DbDriverProvider provider = provider(info.driverId());
        if (provider == null) {
            throw new DbClientException("Unknown driver provider '" + info.driverId() + "'");
        }
        if (info.url() == null || info.url().isBlank()) {
            throw new DbClientException("Connection URL is empty");
        }
        Driver d = driver(provider);
        Properties props = new Properties();
        if (info.user() != null && !info.user().isBlank()) {
            props.setProperty("user", info.user());
        }
        if (info.password() != null && !info.password().isEmpty()) {
            props.setProperty("password", info.password());
        }
        String extra = info.extraProperties();
        if (extra != null && !extra.isBlank()) {
            for (String entry : extra.split("[;\\n]+")) {
                String e = entry.trim();
                if (e.isEmpty()) {
                    continue;
                }
                int eq = e.indexOf('=');
                if (eq > 0) {
                    String key = e.substring(0, eq).trim();
                    String value = e.substring(eq + 1).trim();
                    if (!key.equalsIgnoreCase("proxy.type") && !key.equalsIgnoreCase("proxy.host")
                            && !key.equalsIgnoreCase("proxy.port") && !key.toLowerCase(java.util.Locale.ROOT).startsWith("ssh.")) {
                        if (!props.containsKey(key)) {
                            props.setProperty(key, value);
                        }
                    }
                }
            }
        }
        SshTunnel tunnel = null;
        DbConnectionInfo target = info;
        if (info.sshEnabled()) {
            tunnel = SshTunnel.open(info, provider.defaultPort());
            target = info.withUrl(tunnel.rewrittenUrl());
        }
        ConnectionPool activePool = tunnel == null ? pool : null;
        final DbConnectionInfo targetInfo = target;
        if (activePool != null) {
            String key = connectionKey(info, provider, props);
            try {
                return activePool.borrow(key, () -> connectViaProxy(d, targetInfo, props, info),
                        c -> customize(c, info));
            } catch (SQLException e) {
                throw e;
            }
        }
        Connection c;
        try {
            c = connectViaProxy(d, target, props, tunnel == null ? info : null);
        } catch (SQLException | RuntimeException e) {
            if (tunnel != null) {
                tunnel.close();
            }
            throw e;
        }
        if (c == null) {
            if (tunnel != null) {
                tunnel.close();
            }
            throw new SQLException("Driver " + provider.driverClassName() + " rejected URL: " + info.url());
        }
        customize(c, info);
        if (tunnel != null) {
            return tunneledConnection(c, tunnel);
        }
        return c;
    }

    private static Connection connectViaProxy(Driver d, DbConnectionInfo target, Properties props,
                                              DbConnectionInfo proxyInfo) throws SQLException {
        net.thevpc.dbclient.core.config.DbProxyConfig proxy = proxyInfo == null
                ? net.thevpc.dbclient.core.config.DbProxyConfig.NONE
                : net.thevpc.dbclient.core.config.DbProxyConfig.parse(proxyInfo.extraProperties());
        if (proxy.isSocks()) {
            synchronized (SOCKS_PROXY_LOCK) {
                String oldHost = System.getProperty("socksProxyHost");
                String oldPort = System.getProperty("socksProxyPort");
                String oldVersion = System.getProperty("socksProxyVersion");
                try {
                    System.setProperty("socksProxyHost", proxy.host());
                    System.setProperty("socksProxyPort", Integer.toString(proxy.port()));
                    System.setProperty("socksProxyVersion", "5");
                    return connectWithTimeout(d, target, props);
                } finally {
                    restoreProp("socksProxyHost", oldHost);
                    restoreProp("socksProxyPort", oldPort);
                    restoreProp("socksProxyVersion", oldVersion);
                }
            }
        }
        if (proxy.isHttp()) {
            throw new SQLException("Direct JDBC HTTP proxy is not supported by this driver; "
                    + "use an SSH tunnel with HTTP proxy instead.");
        }
        return connectWithTimeout(d, target, props);
    }

    private static void restoreProp(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }

    private static void customize(Connection c, DbConnectionInfo info) {
        try {
            c.setAutoCommit(info.autoCommit());
        } catch (SQLException ignored) {
        }
        if (info.readOnly()) {
            try {
                c.setReadOnly(true);
            } catch (SQLException ignored) {
            }
        }
        int isolation = isolationValue(info.isolation());
        if (isolation >= 0) {
            try {
                c.setTransactionIsolation(isolation);
            } catch (SQLException ignored) {
            }
        }
    }

    private static String connectionKey(DbConnectionInfo info, DbDriverProvider provider, Properties props) {
        StringBuilder sb = new StringBuilder();
        sb.append(info.id() == null ? "" : info.id()).append('|')
                .append(info.extraProperties() == null ? "" : info.extraProperties()).append('|')
                .append(provider.id()).append('|')
                .append(info.url()).append('|')
                .append(info.autoCommit()).append('|')
                .append(info.readOnly()).append('|')
                .append(info.isolation() == null ? "" : info.isolation()).append('|');
        java.util.TreeMap<String, String> sorted = new java.util.TreeMap<>();
        for (String name : props.stringPropertyNames()) {
            sorted.put(name, props.getProperty(name));
        }
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append(';');
        }
        return sb.toString();
    }

    private static Connection tunneledConnection(Connection delegate, SshTunnel tunnel) {
        return (Connection) java.lang.reflect.Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    try {
                        if (name.equals("close") && method.getParameterCount() == 0) {
                            try {
                                return method.invoke(delegate, args);
                            } finally {
                                tunnel.close();
                            }
                        }
                        return method.invoke(delegate, args);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private static Connection connectWithTimeout(Driver d, DbConnectionInfo info, Properties props) throws SQLException {
        int timeout = info.loginTimeoutSeconds();
        if (timeout <= 0) {
            return d.connect(info.url(), props);
        }
        ExecutorService ex = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "dbclient-connect-" + info.id());
            t.setDaemon(true);
            return t;
        });
        try {
            Future<Connection> future = ex.submit(() -> d.connect(info.url(), props));
            try {
                return future.get(timeout, TimeUnit.SECONDS);
            } catch (TimeoutException te) {
                future.cancel(true);
                throw new SQLException("Connection timed out after " + timeout + " second(s)");
            } catch (ExecutionException ee) {
                Throwable cause = ee.getCause();
                if (cause instanceof SQLException se) {
                    throw se;
                }
                throw new SQLException(cause == null ? "Connection failed" : cause.getMessage(), cause);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                future.cancel(true);
                throw new SQLException("Connection interrupted", ie);
            }
        } finally {
            ex.shutdownNow();
        }
    }

    private static int isolationValue(String isolation) {
        if (isolation == null || isolation.isBlank()) {
            return -1;
        }
        return switch (isolation.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "READ_UNCOMMITTED" -> Connection.TRANSACTION_READ_UNCOMMITTED;
            case "READ_COMMITTED" -> Connection.TRANSACTION_READ_COMMITTED;
            case "REPEATABLE_READ" -> Connection.TRANSACTION_REPEATABLE_READ;
            case "SERIALIZABLE" -> Connection.TRANSACTION_SERIALIZABLE;
            default -> -1;
        };
    }

    public void testConnection(DbConnectionInfo info) throws SQLException {
        try (Connection c = connect(info)) {
            try {
                c.getMetaData().getDatabaseProductName();
            } catch (SQLException ignored) {
            }
        }
    }
}
