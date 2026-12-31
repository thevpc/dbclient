package net.thevpc.dbclient.core.model;

import java.time.Instant;

/** One executed script recorded in the query history. */
public record DbQueryHistoryEntry(
        String connectionName,
        String sql,
        Instant timestamp,
        long durationMs,
        boolean success
) {
    public String summary() {
        String flat = sql == null ? "" : sql.replaceAll("\\s+", " ").trim();
        if (flat.length() > 90) {
            flat = flat.substring(0, 87) + "...";
        }
        return flat;
    }
}
