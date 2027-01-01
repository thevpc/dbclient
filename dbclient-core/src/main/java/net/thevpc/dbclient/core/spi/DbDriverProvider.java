package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.plugin.DbIdentified;
import net.thevpc.dbclient.core.plugin.DbOrdered;
import net.thevpc.dbclient.core.sql.DbDialect;
import net.thevpc.dbclient.core.sql.DbDialects;

import java.util.List;

/**
 * Extension point describing a JDBC driver. Plugins contribute providers; the driver jar itself
 * is either already on the classpath or resolved on demand by Nuts from {@link #mavenCoordinates()}.
 */
public interface DbDriverProvider extends DbIdentified, DbOrdered {
    @Override
    String id();

    String name();

    String driverClassName();

    /** Maven/Nuts coordinates of the JDBC driver jar; empty when already bundled. */
    default List<String> mavenCoordinates() {
        return List.of();
    }

    default String category() {
        return "Embedded";
    }

    default int defaultPort() {
        return 0;
    }

    /** Example connection URL shown in the connection dialog. */
    String sampleUrl();

    /** URL template with {@code {host}}, {@code {port}} and {@code {database}} placeholders. */
    default String urlTemplate() {
        return sampleUrl();
    }

    default String buildUrl(String host, int port, String database) {
        String h = host == null || host.isBlank() ? "localhost" : host.trim();
        String p = port <= 0 ? Integer.toString(defaultPort()) : Integer.toString(port);
        String d = database == null ? "" : database.trim();
        return urlTemplate().replace("{host}", h).replace("{port}", p).replace("{database}", d);
    }

    /** Database dialect: keywords, functions, quoting, explain plans and metadata rules. */
    default DbDialect dialect() {
        return DbDialects.forProvider(id(), "limit");
    }

    default String quoteIdentifier(String identifier) {
        return dialect().quoteIdentifier(identifier);
    }

    default String previewSql(String schema, String table, int maxRows) {
        return dialect().previewSql(schema, table, maxRows);
    }

    default String quoteString(String value) {
        return "'" + value.replace("'", "''") + "'";
    }

    /** Statement used to explain a query on this database. */
    default String explainSql(String sql) {
        return dialect().explainSql(sql);
    }
}
