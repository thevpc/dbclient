package net.thevpc.dbclient.core.session;

import java.util.List;

/** Metadata for one foreign-key constraint. */
public record ForeignKeyInfo(String name, List<String> columns, String refSchema, String refTable,
                             List<String> refColumns, String updateRule, String deleteRule) {
    public ForeignKeyInfo {
        columns = columns == null ? List.of() : List.copyOf(columns);
        refColumns = refColumns == null ? List.of() : List.copyOf(refColumns);
    }
}
