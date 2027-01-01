package net.thevpc.dbclient.core.session;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Server-side streaming cursor for one SQL statement (supports incremental fetch). */
public final class JdbcQueryCursor implements AutoCloseable {
    private final JdbcSession session;
    private final String sql;
    private final Statement statement;
    private final ResultSet resultSet;
    private final List<ResultColumn> columns;
    private final int updateCount;
    private final boolean updateOnly;
    private final long startNanos;
    private Object[] pendingRow;
    private boolean exhausted;
    private boolean closed;

    JdbcQueryCursor(JdbcSession session, String sql, Statement statement, ResultSet resultSet,
                    List<ResultColumn> columns, long startNanos) {
        this.session = session;
        this.sql = sql;
        this.statement = statement;
        this.resultSet = resultSet;
        this.columns = List.copyOf(columns);
        this.updateCount = -1;
        this.updateOnly = false;
        this.startNanos = startNanos;
    }

    private JdbcQueryCursor(JdbcSession session, String sql, int updateCount, long startNanos) {
        this.session = session;
        this.sql = sql;
        this.statement = null;
        this.resultSet = null;
        this.columns = List.of();
        this.updateCount = updateCount;
        this.updateOnly = true;
        this.startNanos = startNanos;
        this.exhausted = true;
    }

    static JdbcQueryCursor update(JdbcSession session, String sql, int updateCount, long startNanos) {
        return new JdbcQueryCursor(session, sql, updateCount, startNanos);
    }

    public boolean isUpdate() {
        return updateOnly;
    }

    public boolean isClosed() {
        return closed;
    }

    public List<ResultColumn> columns() {
        return columns;
    }

    public String sql() {
        return sql;
    }

    /** Fetches the next page of rows. The returned result's truncated flag indicates more rows remain. */
    public QueryResultSet fetch(int maxRows) throws SQLException {
        long elapsed = Math.max(0, (System.nanoTime() - startNanos) / 1_000_000L);
        if (updateOnly) {
            return QueryResultSet.update(sql, updateCount, elapsed);
        }
        if (closed) {
            return QueryResultSet.rows(sql, columns, List.of(), false, elapsed);
        }
        List<Object[]> rows = new ArrayList<>();
        int count = columns.size();
        while (!exhausted && (maxRows <= 0 || rows.size() < maxRows)) {
            if (pendingRow != null) {
                rows.add(pendingRow);
                pendingRow = null;
            } else if (resultSet.next()) {
                rows.add(JdbcSession.readRow(resultSet, count));
            } else {
                exhausted = true;
            }
        }
        boolean more = false;
        if (!exhausted && maxRows > 0 && rows.size() >= maxRows) {
            if (resultSet.next()) {
                pendingRow = JdbcSession.readRow(resultSet, count);
                more = true;
            } else {
                exhausted = true;
            }
        }
        if (exhausted && pendingRow == null) {
            closeQuietly();
        }
        return QueryResultSet.rows(sql, columns, rows, more, elapsed);
    }

    public void closeQuietly() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            if (resultSet != null) {
                resultSet.close();
            }
        } catch (SQLException ignored) {
        }
        try {
            if (statement != null) {
                statement.close();
            }
        } catch (SQLException ignored) {
        }
        if (statement != null) {
            session.releaseStatement(statement);
        }
    }

    @Override
    public void close() {
        closeQuietly();
    }
}
