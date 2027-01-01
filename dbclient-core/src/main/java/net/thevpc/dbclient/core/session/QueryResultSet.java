package net.thevpc.dbclient.core.session;

import java.util.List;

/** Result of one executed SQL statement: either a result grid or an update count. */
public final class QueryResultSet {
    private final String statement;
    private final boolean resultSet;
    private final List<ResultColumn> columns;
    private final List<Object[]> rows;
    private final int updateCount;
    private final boolean truncated;
    private final long durationMs;
    private final String message;

    private QueryResultSet(String statement, boolean resultSet, List<ResultColumn> columns,
                           List<Object[]> rows, int updateCount, boolean truncated,
                           long durationMs, String message) {
        this.statement = statement;
        this.resultSet = resultSet;
        this.columns = columns == null ? List.of() : List.copyOf(columns);
        this.rows = rows == null ? List.of() : List.copyOf(rows);
        this.updateCount = updateCount;
        this.truncated = truncated;
        this.durationMs = durationMs;
        this.message = message;
    }

    public static QueryResultSet rows(String statement, List<ResultColumn> columns,
                                      List<Object[]> rows, boolean truncated, long durationMs) {
        return new QueryResultSet(statement, true, columns, rows, -1, truncated, durationMs, null);
    }

    public static QueryResultSet update(String statement, int updateCount, long durationMs) {
        String msg = updateCount < 0 ? "Statement executed successfully" : updateCount + " row(s) affected";
        return new QueryResultSet(statement, false, List.of(), List.of(), updateCount, false, durationMs, msg);
    }

    public static QueryResultSet failure(String statement, String error, long durationMs) {
        return new QueryResultSet(statement, false, List.of(), List.of(), -1, false, durationMs, error);
    }

    public String statement() {
        return statement;
    }

    public boolean hasResultSet() {
        return resultSet;
    }

    public List<ResultColumn> columns() {
        return columns;
    }

    public List<Object[]> rows() {
        return rows;
    }

    public int rowCount() {
        return rows.size();
    }

    public int columnCount() {
        return columns.size();
    }

    public int updateCount() {
        return updateCount;
    }

    public boolean truncated() {
        return truncated;
    }

    public long durationMs() {
        return durationMs;
    }

    public String message() {
        return message;
    }

    public Object value(int row, int col) {
        Object[] r = rows.get(row);
        return col >= 0 && col < r.length ? r[col] : null;
    }

    /** Returns a new result containing only the selected column indexes (with all rows). */
    public QueryResultSet withColumns(int[] columnIndexes) {
        if (columnIndexes == null || columnIndexes.length == 0) {
            return new QueryResultSet(statement, resultSet, List.of(), List.of(), updateCount, truncated, durationMs, message);
        }
        java.util.List<ResultColumn> newColumns = new java.util.ArrayList<>();
        for (int i : columnIndexes) {
            if (i >= 0 && i < columns.size()) {
                newColumns.add(columns.get(i));
            }
        }
        java.util.List<Object[]> newRows = new java.util.ArrayList<>(rows.size());
        for (Object[] row : rows) {
            Object[] copy = new Object[newColumns.size()];
            for (int c = 0; c < columnIndexes.length && c < newColumns.size(); c++) {
                int idx = columnIndexes[c];
                if (idx >= 0 && idx < row.length) {
                    copy[c] = row[idx];
                }
            }
            newRows.add(copy);
        }
        return new QueryResultSet(statement, resultSet, newColumns, newRows, updateCount, truncated, durationMs, message);
    }

    /** Returns a new result containing only the given row indexes, preserving their order. */
    public QueryResultSet subset(int[] rowIndexes) {
        if (rowIndexes == null || rowIndexes.length == 0) {
            return new QueryResultSet(statement, resultSet, columns, List.of(), updateCount, truncated, durationMs, message);
        }
        List<Object[]> selected = new java.util.ArrayList<>(rowIndexes.length);
        for (int index : rowIndexes) {
            if (index >= 0 && index < rows.size()) {
                selected.add(rows.get(index));
            }
        }
        return new QueryResultSet(statement, resultSet, columns, selected, updateCount, truncated, durationMs, message);
    }
}
