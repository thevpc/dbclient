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
import java.util.Properties;

/**
 * Resolves JDBC drivers. Bundled drivers are instantiated from the classpath; everything else is
 * resolved on demand by Nuts from the Maven coordinates declared by the {@link DbDriverProvider}.
 */
public final class DbDriverManager {
    private final DbClientRegistry registry;

    public DbDriverManager(DbClientRegistry registry) {
        this.registry = registry;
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
        Connection c = d.connect(info.url(), props);
        if (c == null) {
            throw new SQLException("Driver " + provider.driverClassName() + " rejected URL: " + info.url());
        }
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
        return c;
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
