package net.thevpc.dbclient.core.session;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.spi.DbDriverManager;
import net.thevpc.dbclient.core.sql.SqlScriptSplitter;

import java.sql.Array;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLXML;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** One live JDBC connection with query and metadata helpers. */
public final class JdbcSession implements AutoCloseable {
    private static final Set<String> SYSTEM_SCHEMAS = Set.of(
            "INFORMATION_SCHEMA", "PG_CATALOG", "PG_TOAST", "SYS", "SYSTEM", "SYSIBM", "SYSADMIN",
            "SQLJ", "MYSQL", "PERFORMANCE_SCHEMA", "SYSMAN", "CTXSYS", "XDB", "WKSYS", "OUTLN"
    );

    private final DbConnectionInfo info;
    private final Connection connection;
    private final DbDriverManager driverManager;
    private volatile Statement currentStatement;
    private volatile boolean cancelled;
    private volatile boolean closed;

    private JdbcSession(DbConnectionInfo info, Connection connection, DbDriverManager driverManager) {
        this.info = info;
        this.connection = connection;
        this.driverManager = driverManager;
    }

    public static JdbcSession open(DbConnectionInfo info, DbDriverManager driverManager) {
        try {
            Connection c = driverManager.connect(info);
            return new JdbcSession(info, c, driverManager);
        } catch (SQLException e) {
            throw new DbClientException("Cannot connect to " + info.name() + ": " + e.getMessage(), e);
        }
    }

    public DbConnectionInfo info() {
        return info;
    }

    public Connection connection() {
        return connection;
    }

    public boolean isClosed() {
        try {
            return closed || connection.isClosed();
        } catch (SQLException e) {
            return true;
        }
    }

    public boolean autoCommit() {
        try {
            return connection.getAutoCommit();
        } catch (SQLException e) {
            return true;
        }
    }

    public void setAutoCommit(boolean value) throws SQLException {
        connection.setAutoCommit(value);
    }

    public boolean readOnly() {
        try {
            return connection.isReadOnly();
        } catch (SQLException e) {
            return false;
        }
    }

    public void commit() throws SQLException {
        connection.commit();
    }

    public void rollback() throws SQLException {
        connection.rollback();
    }

    /** Executes all statements in a script, stopping at the first SQL error. */
    public synchronized QueryBatch executeScript(String script, int maxRows, int timeoutSeconds) {
        long batchStart = System.nanoTime();
        List<QueryResultSet> results = new ArrayList<>();
        List<String> statements = SqlScriptSplitter.split(script);
        String error = null;
        cancelled = false;
        for (String stmt : statements) {
            long start = System.nanoTime();
            if (isClosed()) {
                error = "Connection is closed";
                results.add(QueryResultSet.failure(stmt, error, elapsedMs(start)));
                break;
            }
            try {
                results.add(executeStatement(stmt, maxRows, timeoutSeconds));
            } catch (SQLException e) {
                String msg = message(e);
                results.add(QueryResultSet.failure(stmt, msg, elapsedMs(start)));
                error = cancelled ? "Query cancelled" : msg;
                break;
            } catch (RuntimeException e) {
                String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                results.add(QueryResultSet.failure(stmt, msg, elapsedMs(start)));
                error = msg;
                break;
            }
        }
        return new QueryBatch(script, results, error == null, error, elapsedMs(batchStart));
    }

    private QueryResultSet executeStatement(String stmt, int maxRows, int timeoutSeconds) throws SQLException {
        long start = System.nanoTime();
        try (Statement statement = connection.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            currentStatement = statement;
            if (timeoutSeconds > 0) {
                try {
                    statement.setQueryTimeout(timeoutSeconds);
                } catch (SQLException ignored) {
                }
            }
            boolean hasResult = statement.execute(stmt);
            if (hasResult) {
                try (ResultSet rs = statement.getResultSet()) {
                    return readResultSet(stmt, rs, maxRows, start);
                }
            }
            int updateCount = statement.getUpdateCount();
            return QueryResultSet.update(stmt, updateCount, elapsedMs(start));
        } finally {
            currentStatement = null;
        }
    }

    private QueryResultSet readResultSet(String stmt, ResultSet rs, int maxRows, long start) throws SQLException {
        ResultSetMetaData md = rs.getMetaData();
        int count = md.getColumnCount();
        List<ResultColumn> columns = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            final int idx = i;
            String label = md.getColumnLabel(idx);
            if (label == null || label.isBlank()) {
                label = md.getColumnName(idx);
            }
            columns.add(new ResultColumn(
                    label,
                    md.getColumnName(idx),
                    md.getColumnTypeName(idx),
                    md.getColumnType(idx),
                    safeInt(() -> md.getPrecision(idx)),
                    safeInt(() -> md.getScale(idx)),
                    safeBool(() -> md.isNullable(idx) == ResultSetMetaData.columnNullable),
                    safeString(() -> md.getTableName(idx))
            ));
        }
        List<Object[]> rows = new ArrayList<>();
        boolean truncated = false;
        while (rs.next()) {
            if (maxRows > 0 && rows.size() >= maxRows) {
                truncated = true;
                break;
            }
            Object[] row = new Object[count];
            for (int i = 1; i <= count; i++) {
                row[i - 1] = normalizeValue(rs.getObject(i));
            }
            rows.add(row);
        }
        return QueryResultSet.rows(stmt, columns, rows, truncated, elapsedMs(start));
    }

    private static Object normalizeValue(Object value) throws SQLException {
        if (value == null) {
            return null;
        }
        if (value instanceof Blob blob) {
            long len = blob.length();
            if (len <= 1_000_000) {
                return blob.getBytes(1, (int) len);
            }
            return "<BLOB " + len + " bytes>";
        }
        if (value instanceof Clob clob) {
            long len = clob.length();
            if (len <= 100_000) {
                return clob.getSubString(1, (int) len);
            }
            return clob.getSubString(1, 100_000) + "...";
        }
        if (value instanceof SQLXML xml) {
            return xml.getString();
        }
        if (value instanceof Array array) {
            try {
                Object arr = array.getArray();
                if (arr instanceof Object[] objs) {
                    return java.util.Arrays.deepToString(objs);
                }
                return String.valueOf(arr);
            } catch (SQLException e) {
                return value.toString();
            }
        }
        return value;
    }

    public void cancel() {
        cancelled = true;
        Statement s = currentStatement;
        if (s != null) {
            try {
                s.cancel();
            } catch (SQLException ignored) {
            }
        }
    }

    public List<TableInfo> tables() {
        List<TableInfo> out = new ArrayList<>();
        try {
            DatabaseMetaData md = connection.getMetaData();
            String catalog = null;
            try {
                catalog = connection.getCatalog();
            } catch (SQLException ignored) {
            }
            String schemaPattern = null;
            try {
                schemaPattern = connection.getSchema();
            } catch (Throwable ignored) {
            }
            Set<String> seen = new HashSet<>();
            try (ResultSet rs = md.getTables(catalog, schemaPattern, "%", new String[]{"TABLE", "VIEW"})) {
                while (rs.next()) {
                    String schema = rs.getString("TABLE_SCHEM");
                    if (schema != null && SYSTEM_SCHEMAS.contains(schema.toUpperCase(Locale.ROOT))) {
                        continue;
                    }
                    String name = rs.getString("TABLE_NAME");
                    if (name == null) {
                        continue;
                    }
                    String type = rs.getString("TABLE_TYPE");
                    TableInfo t = new TableInfo(rs.getString("TABLE_CAT"), schema, name, type, rs.getString("REMARKS"));
                    if (seen.add((schema + "." + name).toLowerCase(Locale.ROOT))) {
                        out.add(t);
                    }
                }
            }
            if (out.isEmpty()) {
                // some drivers ignore the current catalog/schema combination
                try (ResultSet rs = md.getTables(null, null, "%", new String[]{"TABLE", "VIEW"})) {
                    while (rs.next()) {
                        String schema = rs.getString("TABLE_SCHEM");
                        if (schema != null && SYSTEM_SCHEMAS.contains(schema.toUpperCase(Locale.ROOT))) {
                            continue;
                        }
                        String name = rs.getString("TABLE_NAME");
                        if (name == null) {
                            continue;
                        }
                        TableInfo t = new TableInfo(rs.getString("TABLE_CAT"), schema, name, rs.getString("TABLE_TYPE"), rs.getString("REMARKS"));
                        if (seen.add((schema + "." + name).toLowerCase(Locale.ROOT))) {
                            out.add(t);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            throw new DbClientException("Cannot read tables: " + e.getMessage(), e);
        }
        out.sort(Comparator.comparing((TableInfo t) -> t.schema() == null ? "" : t.schema())
                .thenComparing(TableInfo::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    public List<TableColumn> columns(String catalog, String schema, String table) {
        List<TableColumn> out = new ArrayList<>();
        try {
            DatabaseMetaData md = connection.getMetaData();
            Set<String> pks = new HashSet<>();
            try (ResultSet pk = md.getPrimaryKeys(catalog, schema, table)) {
                while (pk.next()) {
                    String col = pk.getString("COLUMN_NAME");
                    if (col != null) {
                        pks.add(col.toUpperCase(Locale.ROOT));
                    }
                }
            } catch (SQLException ignored) {
            }
            try (ResultSet rs = md.getColumns(catalog, schema, table, "%")) {
                while (rs.next()) {
                    String name = rs.getString("COLUMN_NAME");
                    if (name == null) {
                        continue;
                    }
                    boolean auto = "YES".equalsIgnoreCase(safeString(() -> rs.getString("IS_AUTOINCREMENT")));
                    int size = safeInt(() -> rs.getInt("COLUMN_SIZE"));
                    int digits = safeInt(() -> rs.getInt("DECIMAL_DIGITS"));
                    boolean nullable = safeInt(() -> rs.getInt("NULLABLE")) != DatabaseMetaData.columnNoNulls;
                    out.add(new TableColumn(
                            name,
                            safeString(() -> rs.getString("TYPE_NAME")),
                            safeInt(() -> rs.getInt("DATA_TYPE")),
                            size,
                            digits,
                            nullable,
                            safeString(() -> rs.getString("COLUMN_DEF")),
                            auto,
                            pks.contains(name.toUpperCase(Locale.ROOT)),
                            safeString(() -> rs.getString("REMARKS"))
                    ));
                }
            }
        } catch (SQLException e) {
            throw new DbClientException("Cannot read columns for " + table + ": " + e.getMessage(), e);
        }
        return out;
    }

    /** Driver provider used by this session (for quoting, previews, explain, ...). */
    public net.thevpc.dbclient.core.spi.DbDriverProvider provider() {
        return driverManager.provider(info.driverId());
    }

    public String quoteIdentifier(String identifier) {
        var p = provider();
        return p == null ? "\"" + identifier.replace("\"", "\"\"") + "\"" : p.quoteIdentifier(identifier);
    }

    public String quoteQualified(String qualified) {
        if (qualified == null) {
            return "";
        }
        String[] parts = qualified.split("\\.");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                sb.append('.');
            }
            sb.append(quoteIdentifier(parts[i].trim()));
        }
        return sb.toString();
    }

    public List<TableColumn> columns(String tableName) {
        for (TableInfo t : tables()) {
            if (t.name().equalsIgnoreCase(tableName) || t.qualifiedName().equalsIgnoreCase(tableName)) {
                return columns(t.catalog(), t.schema(), t.name());
            }
        }
        return List.of();
    }

    public String productName() {
        try {
            DatabaseMetaData md = connection.getMetaData();
            return md.getDatabaseProductName() + " " + md.getDatabaseProductVersion();
        } catch (SQLException e) {
            return info.driverId();
        }
    }

    public String userName() {
        try {
            return connection.getMetaData().getUserName();
        } catch (SQLException e) {
            return info.user();
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            connection.close();
        } catch (SQLException ignored) {
        }
    }

    private static long elapsedMs(long startNanos) {
        return Math.max(0, (System.nanoTime() - startNanos) / 1_000_000L);
    }

    private static String message(SQLException e) {
        String msg = e.getMessage();
        if (msg == null || msg.isBlank()) {
            msg = e.toString();
        }
        if (e.getSQLState() != null && !e.getSQLState().isBlank()) {
            msg = msg + " [" + e.getSQLState() + "]";
        }
        return msg;
    }

    private interface IntSupplier {
        int get() throws SQLException;
    }

    private interface BoolSupplier {
        boolean get() throws SQLException;
    }

    private interface StringSupplier {
        String get() throws SQLException;
    }

    private static int safeInt(IntSupplier s) {
        try {
            return s.get();
        } catch (SQLException e) {
            return 0;
        }
    }

    private static boolean safeBool(BoolSupplier s) {
        try {
            return s.get();
        } catch (SQLException e) {
            return true;
        }
    }

    private static String safeString(StringSupplier s) {
        try {
            return s.get();
        } catch (SQLException e) {
            return "";
        }
    }
}
