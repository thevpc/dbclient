package net.thevpc.dbclient.core.session;

/** Table or view discovered through JDBC metadata. */
public record TableInfo(String catalog, String schema, String name, String type, String remarks) {
    public TableInfo {
        remarks = remarks == null ? "" : remarks;
        type = type == null ? "" : type;
    }

    public boolean view() {
        return type != null && type.toUpperCase(java.util.Locale.ROOT).contains("VIEW");
    }

    public String qualifiedName() {
        if (schema != null && !schema.isBlank()) {
            return schema + "." + name;
        }
        return name;
    }
}
