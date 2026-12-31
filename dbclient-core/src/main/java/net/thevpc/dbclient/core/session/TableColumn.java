package net.thevpc.dbclient.core.session;

/** Table column metadata. */
public record TableColumn(
        String name,
        String typeName,
        int jdbcType,
        int size,
        int decimalDigits,
        boolean nullable,
        String defaultValue,
        boolean autoIncrement,
        boolean primaryKey,
        String remarks
) {
}
