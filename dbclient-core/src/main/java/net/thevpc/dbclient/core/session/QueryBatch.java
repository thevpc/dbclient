package net.thevpc.dbclient.core.session;

import java.util.List;

/** Aggregate result of executing a SQL script. */
public record QueryBatch(
        String script,
        List<QueryResultSet> results,
        boolean success,
        String error,
        long durationMs
) {
    public QueryBatch {
        results = results == null ? List.of() : List.copyOf(results);
    }

    public int totalRows() {
        int n = 0;
        for (QueryResultSet r : results) {
            if (r.hasResultSet()) {
                n += r.rowCount();
            }
        }
        return n;
    }

    public int statementCount() {
        return results.size();
    }

    public QueryResultSet lastResult() {
        return results.isEmpty() ? null : results.get(results.size() - 1);
    }
}
