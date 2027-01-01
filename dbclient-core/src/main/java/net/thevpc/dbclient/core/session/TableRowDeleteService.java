package net.thevpc.dbclient.core.session;

import net.thevpc.dbclient.core.DbClientException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

/** Deletes rows from a table in a transaction using primary-key equality predicates. */
public final class TableRowDeleteService {
    private TableRowDeleteService() {
    }

    /**
     * Deletes the given key tuples from {@code table} in one transaction.
     * Each tuple must match the order and size of {@code pkColumns}.
     */
    public static int deleteByPrimaryKeys(JdbcSession session, TableInfo table,
                                          List<String> pkColumns, List<List<Object>> keys) throws SQLException {
        if (session == null || table == null) {
            throw new DbClientException("Session and table are required");
        }
        if (pkColumns == null || pkColumns.isEmpty()) {
            throw new DbClientException("Primary key columns are required");
        }
        if (keys == null || keys.isEmpty()) {
            return 0;
        }
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        StringBuilder sql = new StringBuilder("DELETE FROM ").append(qualified).append(" WHERE ");
        for (int i = 0; i < pkColumns.size(); i++) {
            if (i > 0) {
                sql.append(" AND ");
            }
            sql.append(session.quoteIdentifier(pkColumns.get(i))).append(" = ?");
        }
        Connection connection = session.connection();
        boolean originalAutoCommit = connection.getAutoCommit();
        if (originalAutoCommit) {
            connection.setAutoCommit(false);
        }
        int deleted = 0;
        try (PreparedStatement ps = connection.prepareStatement(sql.toString())) {
            for (List<Object> key : keys) {
                if (key == null || key.size() != pkColumns.size()) {
                    throw new DbClientException("Primary key tuple does not match column count");
                }
                for (int i = 0; i < key.size(); i++) {
                    ps.setObject(i + 1, key.get(i));
                }
                ps.addBatch();
            }
            int[] counts = ps.executeBatch();
            for (int i = 0; i < counts.length; i++) {
                if (counts[i] > 0) {
                    deleted += counts[i];
                } else if (counts[i] == java.sql.Statement.SUCCESS_NO_INFO) {
                    deleted++;
                }
            }
            if (originalAutoCommit) {
                connection.commit();
            }
        } catch (SQLException | RuntimeException e) {
            if (originalAutoCommit) {
                try {
                    connection.rollback();
                } catch (SQLException ignored) {
                }
            }
            throw e;
        } finally {
            if (originalAutoCommit) {
                try {
                    connection.setAutoCommit(true);
                } catch (SQLException ignored) {
                }
            }
        }
        return deleted;
    }
}
