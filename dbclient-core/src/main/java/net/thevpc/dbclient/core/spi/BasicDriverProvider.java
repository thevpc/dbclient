package net.thevpc.dbclient.core.spi;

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
        String qualified = (schema == null || schema.isBlank() ? "" : quoteIdentifier(schema) + ".")
                + quoteIdentifier(table);
        int limit = maxRows <= 0 ? 100 : maxRows;
        return switch (limitStyle) {
            case "oracle" -> "SELECT * FROM " + qualified + " FETCH FIRST " + limit + " ROWS ONLY";
            case "mssql" -> "SELECT TOP " + limit + " * FROM " + qualified;
            case "fetch" -> "SELECT * FROM " + qualified + " FETCH FIRST " + limit + " ROWS ONLY";
            default -> "SELECT * FROM " + qualified + " LIMIT " + limit;
        };
    }

    @Override
    public String quoteIdentifier(String identifier) {
        return switch (limitStyle) {
            case "mysql" -> "`" + identifier.replace("`", "``") + "`";
            default -> "\"" + identifier.replace("\"", "\"\"") + "\"";
        };
    }

    @Override
    public String explainSql(String sql) {
        return switch (limitStyle) {
            case "oracle" -> "EXPLAIN PLAN FOR " + sql;
            case "fetch" -> "EXPLAIN " + sql;
            default -> "EXPLAIN " + sql;
        };
    }
}
