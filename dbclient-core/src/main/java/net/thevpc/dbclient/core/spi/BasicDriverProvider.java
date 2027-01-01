package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.sql.DbDialect;
import net.thevpc.dbclient.core.sql.DbDialects;

import java.util.List;

/** Simple value-based driver provider used by the built-in plugin and external plugins. */
public final class BasicDriverProvider implements DbDriverProvider {
    private final String id;
    private final String name;
    private final String driverClassName;
    private final List<String> mavenCoordinates;
    private final String category;
    private final int defaultPort;
    private final String sampleUrl;
    private final String urlTemplate;
    private final String limitStyle;
    private final DbDialect dialect;

    public BasicDriverProvider(String id, String name, String driverClassName, List<String> mavenCoordinates,
                               String category, int defaultPort, String sampleUrl, String urlTemplate,
                               String limitStyle) {
        this.id = id;
        this.name = name;
        this.driverClassName = driverClassName;
        this.mavenCoordinates = mavenCoordinates == null ? List.of() : List.copyOf(mavenCoordinates);
        this.category = category;
        this.defaultPort = defaultPort;
        this.sampleUrl = sampleUrl;
        this.urlTemplate = urlTemplate;
        this.limitStyle = limitStyle == null ? "limit" : limitStyle;
        this.dialect = DbDialects.forProvider(id, this.limitStyle);
    }

    @Override
    public DbDialect dialect() {
        return dialect;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String driverClassName() {
        return driverClassName;
    }

    @Override
    public List<String> mavenCoordinates() {
        return mavenCoordinates;
    }

    @Override
    public String category() {
        return category;
    }

    @Override
    public int defaultPort() {
        return defaultPort;
    }

    @Override
    public String sampleUrl() {
        return sampleUrl;
    }

    @Override
    public String urlTemplate() {
        return urlTemplate;
    }

    @Override
    public String previewSql(String schema, String table, int maxRows) {
        return dialect.previewSql(schema, table, maxRows);
    }

    @Override
    public String quoteIdentifier(String identifier) {
        return dialect.quoteIdentifier(identifier);
    }

    @Override
    public String explainSql(String sql) {
        return dialect.explainSql(sql);
    }
}
