package net.thevpc.dbclient.core.model;

import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;

import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/** Converts query history entries into a tabular result for export. */
public final class QueryHistoryExportService {
    private QueryHistoryExportService() {
    }

    public static QueryResultSet toResultSet(List<DbQueryHistoryEntry> entries) {
        List<ResultColumn> cols = List.of(
                new ResultColumn("Time", "Time", "VARCHAR", Types.VARCHAR, 0, 0, true, null),
                new ResultColumn("Connection", "Connection", "VARCHAR", Types.VARCHAR, 0, 0, true, null),
                new ResultColumn("Duration ms", "Duration ms", "BIGINT", Types.BIGINT, 0, 0, true, null),
                new ResultColumn("Success", "Success", "BOOLEAN", Types.BOOLEAN, 0, 0, true, null),
                new ResultColumn("SQL", "SQL", "VARCHAR", Types.VARCHAR, 0, 0, true, null));
        List<Object[]> rows = new ArrayList<>();
        if (entries != null) {
            for (DbQueryHistoryEntry e : entries) {
                rows.add(new Object[]{
                        e.timestamp() == null ? "" : e.timestamp().toString(),
                        e.connectionName() == null ? "" : e.connectionName(),
                        e.durationMs(),
                        e.success(),
                        e.sql() == null ? "" : e.sql()
                });
            }
        }
        return QueryResultSet.rows("Query history", cols, rows, false, 0);
    }
}
