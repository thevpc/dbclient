package net.thevpc.dbclient.core;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.plugin.CoreDbPlugin;
import net.thevpc.dbclient.core.plugin.DbClientContext;
import net.thevpc.dbclient.core.plugin.DbClientRegistry;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.spi.DbDriverManager;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Opt-in live database smoke tests. They are skipped unless a JDBC URL is supplied through
 * system properties or environment variables:
 *
 * <pre>
 * -Ddbclient.it.postgresql.url=jdbc:postgresql://localhost:5432/test
 * -Ddbclient.it.postgresql.user=postgres -Ddbclient.it.postgresql.password=secret
 * </pre>
 *
 * Environment variable form: {@code DBCLIENT_IT_<DRIVER>_URL}, {@code _USER}, {@code _PASSWORD}.
 * Supported driver ids: postgresql, mysql, mariadb, sqlite, sqlserver, oracle, derby, hsqldb.
 */
class LiveDatabaseIntegrationTest {
    @BeforeAll
    static void nuts() {
        System.setProperty("nuts.keychain.backend", "none");
        Nuts.require();
    }

    @ParameterizedTest
    @ValueSource(strings = {"postgresql", "mysql", "mariadb", "sqlite", "sqlserver", "oracle", "derby", "hsqldb"})
    void liveSelectOne(String driverId) throws Exception {
        String url = setting(driverId, "url");
        assumeTrue(url != null && !url.isBlank(),
                "Set -Ddbclient.it." + driverId + ".url or DBCLIENT_IT_" + driverId.toUpperCase() + "_URL to enable");
        String user = setting(driverId, "user");
        String password = setting(driverId, "password");
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("it-" + driverId, "IT " + driverId, driverId,
                url, user == null ? "" : user, password == null ? "" : password, true, false, "blue");
        String sql = driverId.equals("oracle") ? "select 1 from dual" : "select 1";
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var batch = session.executeScript(sql, 10, 15);
            assertTrue(batch.success(), batch::error);
            assertTrue(batch.lastResult().hasResultSet());
            assertTrue(batch.lastResult().rowCount() >= 1);
            assertTrue(session.tables() != null);
        }
    }

    private static String setting(String driverId, String key) {
        String sys = System.getProperty("dbclient.it." + driverId + "." + key);
        if (sys != null && !sys.isBlank()) {
            return sys;
        }
        return System.getenv("DBCLIENT_IT_" + driverId.toUpperCase() + "_" + key.toUpperCase());
    }
}
