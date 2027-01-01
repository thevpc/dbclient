package net.thevpc.dbclient.core.session;

import java.util.List;

/** Metadata for one table index. */
public record IndexInfo(String name, boolean unique, String type, List<String> columns) {
    public IndexInfo {
        columns = columns == null ? List.of() : List.copyOf(columns);
    }
}
