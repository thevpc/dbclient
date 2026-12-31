package net.thevpc.dbclient.core.session;

/** Column descriptor of a JDBC result set. */
public record ResultColumn(
        String label,
        String name,
        String typeName,
        int jdbcType,
        int precision,
        int scale,
        boolean nullable,
        String tableName
) {
    public String displayType() {
        if (typeName == null || typeName.isBlank()) {
            return "UNKNOWN";
        }
        if (precision > 0 && (typeName.equalsIgnoreCase("VARCHAR") || typeName.equalsIgnoreCase("CHAR")
                || typeName.equalsIgnoreCase("NUMERIC") || typeName.equalsIgnoreCase("DECIMAL"))) {
            return scale > 0 ? typeName + "(" + precision + "," + scale + ")" : typeName + "(" + precision + ")";
        }
        return typeName;
    }
}
