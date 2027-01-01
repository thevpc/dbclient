package net.thevpc.dbclient.core.session;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.spi.DbDriverManager;
import net.thevpc.dbclient.core.sql.DbDialect;
import net.thevpc.dbclient.core.sql.DbDialects;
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
import java.util.Map;
import java.util.Set;

/** One live JDBC connection with query and metadata helpers. */
public final class JdbcSession implements AutoCloseable {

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
        List<String> statements = SqlScriptSplitter.split(script, dialect());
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

    public DbDialect dialect() {
        var p = provider();
        return p == null ? DbDialects.generic() : p.dialect();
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
        List<ResultColumn> columns = readColumns(md);
        List<Object[]> rows = new ArrayList<>();
        boolean truncated = false;
        while (rs.next()) {
            if (maxRows > 0 && rows.size() >= maxRows) {
                truncated = true;
                break;
            }
            rows.add(readRow(rs, count));
        }
        return QueryResultSet.rows(stmt, columns, rows, truncated, elapsedMs(start));
    }

    static List<ResultColumn> readColumns(ResultSetMetaData md) throws SQLException {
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
        return columns;
    }

    static Object[] readRow(ResultSet rs, int count) throws SQLException {
        Object[] row = new Object[count];
        for (int i = 1; i <= count; i++) {
            row[i - 1] = normalizeValue(rs.getObject(i));
        }
        return row;
    }

    static Object normalizeValue(Object value) throws SQLException {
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

    public JdbcQueryCursor openCursor(String stmt, int timeoutSeconds, int fetchSize) throws SQLException {
        Statement statement = connection.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
        try {
            try {
                if (fetchSize > 0) {
                    statement.setFetchSize(fetchSize);
                }
            } catch (SQLException ignored) {
            }
            if (timeoutSeconds > 0) {
                try {
                    statement.setQueryTimeout(timeoutSeconds);
                } catch (SQLException ignored) {
                }
            }
            currentStatement = statement;
            long start = System.nanoTime();
            boolean hasResult = statement.execute(stmt);
            if (hasResult) {
                ResultSet rs = statement.getResultSet();
                List<ResultColumn> columns = readColumns(rs.getMetaData());
                return new JdbcQueryCursor(this, stmt, statement, rs, columns, start);
            }
            int updateCount = statement.getUpdateCount();
            try {
                statement.close();
            } catch (SQLException ignored) {
            }
            releaseStatement(statement);
            return JdbcQueryCursor.update(this, stmt, updateCount, start);
        } catch (SQLException | RuntimeException e) {
            try {
                statement.close();
            } catch (SQLException ignored) {
            }
            releaseStatement(statement);
            throw e;
        }
    }

    void releaseStatement(Statement statement) {
        if (currentStatement == statement) {
            currentStatement = null;
        }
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
            Set<String> systemSchemas = dialect().systemSchemas();
            if (!dialect().supportsSchemas()) {
                schemaPattern = null;
            }
            try (ResultSet rs = md.getTables(catalog, schemaPattern, "%", new String[]{"TABLE", "VIEW"})) {
                while (rs.next()) {
                    String schema = rs.getString("TABLE_SCHEM");
                    if (schema != null && systemSchemas.contains(schema.toUpperCase(Locale.ROOT))) {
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
                        if (schema != null && systemSchemas.contains(schema.toUpperCase(Locale.ROOT))) {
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

    public List<IndexInfo> indexes(TableInfo table) {
        Map<String, List<String[]>> grouped = new java.util.LinkedHashMap<>();
        Map<String, Boolean> unique = new java.util.HashMap<>();
        Map<String, String> types = new java.util.HashMap<>();
        try {
            DatabaseMetaData md = connection.getMetaData();
            try (ResultSet rs = md.getIndexInfo(table.catalog(), table.schema(), table.name(), false, true)) {
                while (rs.next()) {
                    short type = rs.getShort("TYPE");
                    if (type == DatabaseMetaData.tableIndexStatistic) {
                        continue;
                    }
                    String name = rs.getString("INDEX_NAME");
                    String col = rs.getString("COLUMN_NAME");
                    if (name == null || col == null) {
                        continue;
                    }
                    short ord = rs.getShort("ORDINAL_POSITION");
                    grouped.computeIfAbsent(name, k -> new ArrayList<>()).add(new String[]{String.valueOf(ord), col});
                    unique.put(name, !rs.getBoolean("NON_UNIQUE"));
                    String t = rs.getString("TYPE");
                    types.put(name, t == null ? "" : t);
                }
            }
        } catch (SQLException e) {
            return List.of();
        }
        List<IndexInfo> out = new ArrayList<>();
        for (Map.Entry<String, List<String[]>> e : grouped.entrySet()) {
            List<String[]> cols = new ArrayList<>(e.getValue());
            cols.sort(java.util.Comparator.comparingInt(a -> parseIntSafe(a[0])));
            List<String> names = new ArrayList<>();
            for (String[] c : cols) {
                names.add(c[1]);
            }
            out.add(new IndexInfo(e.getKey(), Boolean.TRUE.equals(unique.get(e.getKey())),
                    types.getOrDefault(e.getKey(), ""), names));
        }
        out.sort(java.util.Comparator.comparing(IndexInfo::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    public List<ForeignKeyInfo> foreignKeys(TableInfo table) {
        Map<String, List<String[]>> cols = new java.util.LinkedHashMap<>();
        Map<String, String> refSchema = new java.util.HashMap<>();
        Map<String, String> refTable = new java.util.HashMap<>();
        Map<String, List<String[]>> refCols = new java.util.HashMap<>();
        Map<String, String> updateRule = new java.util.HashMap<>();
        Map<String, String> deleteRule = new java.util.HashMap<>();
        try {
            DatabaseMetaData md = connection.getMetaData();
            try (ResultSet rs = md.getImportedKeys(table.catalog(), table.schema(), table.name())) {
                int seq = 0;
                while (rs.next()) {
                    String name = rs.getString("FK_NAME");
                    if (name == null || name.isBlank()) {
                        name = "FK_" + table.name() + "_" + (++seq);
                    }
                    String fkCol = rs.getString("FKCOLUMN_NAME");
                    String pkCol = rs.getString("PKCOLUMN_NAME");
                    String pkTable = rs.getString("PKTABLE_NAME");
                    if (fkCol == null || pkCol == null || pkTable == null) {
                        continue;
                    }
                    cols.computeIfAbsent(name, k -> new ArrayList<>())
                            .add(new String[]{String.valueOf(rs.getShort("KEY_SEQ")), fkCol});
                    refCols.computeIfAbsent(name, k -> new ArrayList<>())
                            .add(new String[]{String.valueOf(rs.getShort("KEY_SEQ")), pkCol});
                    refSchema.put(name, rs.getString("PKTABLE_SCHEM"));
                    refTable.put(name, pkTable);
                    updateRule.put(name, fkRule(rs.getShort("UPDATE_RULE")));
                    deleteRule.put(name, fkRule(rs.getShort("DELETE_RULE")));
                }
            }
        } catch (SQLException e) {
            return List.of();
        }
        List<ForeignKeyInfo> out = new ArrayList<>();
        for (String name : cols.keySet()) {
            List<String[]> fc = new ArrayList<>(cols.get(name));
            fc.sort(java.util.Comparator.comparingInt(a -> parseIntSafe(a[0])));
            List<String[]> rc = new ArrayList<>(refCols.get(name));
            rc.sort(java.util.Comparator.comparingInt(a -> parseIntSafe(a[0])));
            List<String> fcols = new ArrayList<>();
            List<String> rcols = new ArrayList<>();
            for (String[] a : fc) {
                fcols.add(a[1]);
            }
            for (String[] a : rc) {
                rcols.add(a[1]);
            }
            out.add(new ForeignKeyInfo(name, fcols, refSchema.get(name), refTable.get(name), rcols,
                    updateRule.get(name), deleteRule.get(name)));
        }
        out.sort(java.util.Comparator.comparing(ForeignKeyInfo::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }


    /** Best-effort view definition from information_schema/sqlite_master; null when unavailable. */
    public String viewDefinition(TableInfo view) {
        if (view == null) {
            return null;
        }
        String sqlite = querySingleString(
                "SELECT sql FROM sqlite_master WHERE type = 'view' AND name = ?", view.name());
        if (sqlite != null) {
            return sqlite;
        }
        String sql = "SELECT VIEW_DEFINITION FROM INFORMATION_SCHEMA.VIEWS WHERE TABLE_NAME = ?";
        String def = view.schema() == null || view.schema().isBlank()
                ? querySingleString(sql, view.name())
                : querySingleString(sql + " AND TABLE_SCHEMA = ?", view.name(), view.schema());
        if (def == null) {
            def = querySingleString(sql, view.name());
        }
        return def;
    }

    public String triggerDefinition(TriggerInfo trigger) {
        if (trigger == null) {
            return null;
        }
        String sqlite = querySingleString(
                "SELECT sql FROM sqlite_master WHERE type = 'trigger' AND name = ?", trigger.name());
        if (sqlite != null) {
            return sqlite;
        }
        String base = "SELECT ACTION_STATEMENT FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_NAME = ?";
        String def = trigger.schema() == null || trigger.schema().isBlank()
                ? querySingleString(base, trigger.name())
                : querySingleString(base + " AND TRIGGER_SCHEMA = ?", trigger.name(), trigger.schema());
        if (def == null) {
            def = querySingleString(base, trigger.name());
        }
        if ((def == null || def.isBlank()) && trigger.table() != null && !trigger.table().isBlank()) {
            // some drivers (H2 legacy) expose trigger source on INFORMATION_SCHEMA.TRIGGERS differently
            def = querySingleString("SELECT JAVA_CLASS FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_NAME = ?",
                    trigger.name());
            if (def != null && !def.isBlank()) {
                def = "CREATE TRIGGER " + quoteIdentifier(trigger.name())
                        + " BEFORE " + (trigger.event() == null ? "INSERT" : trigger.event())
                        + " ON " + quoteIdentifier(trigger.table()) + " CALL '" + def + "';";
            }
        }
        return def;
    }

    public String routineDefinition(RoutineInfo routine) {
        if (routine == null) {
            return null;
        }
        String base = "SELECT ROUTINE_DEFINITION FROM INFORMATION_SCHEMA.ROUTINES WHERE ROUTINE_NAME = ?";
        String def = routine.schema() == null || routine.schema().isBlank()
                ? querySingleString(base, routine.name())
                : querySingleString(base + " AND ROUTINE_SCHEMA = ?", routine.name(), routine.schema());
        if (def == null) {
            def = querySingleString(base, routine.name());
        }
        return def;
    }

    private String querySingleString(String sql, Object... params) {
        try (java.sql.PreparedStatement ps = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString(1);
                }
            }
        } catch (SQLException | RuntimeException ignored) {
        }
        return null;
    }

    public List<RoutineInfo> routines() {
        List<RoutineInfo> out = new ArrayList<>();
        Set<String> system = dialect().systemSchemas();
        Set<String> seen = new HashSet<>();
        try {
            DatabaseMetaData md = connection.getMetaData();
            try (ResultSet rs = md.getProcedures(null, null, "%")) {
                while (rs.next()) {
                    String schema = rs.getString("PROCEDURE_SCHEM");
                    String name = rs.getString("PROCEDURE_NAME");
                    if (name == null || (schema != null && system.contains(schema.toUpperCase(Locale.ROOT)))) {
                        continue;
                    }
                    if (seen.add(("P|" + schema + "." + name).toLowerCase(Locale.ROOT))) {
                        out.add(new RoutineInfo(schema, name, "PROCEDURE", rs.getString("REMARKS")));
                    }
                }
            }
        } catch (SQLException ignored) {
        }
        try {
            DatabaseMetaData md = connection.getMetaData();
            try (ResultSet rs = md.getFunctions(null, null, "%")) {
                while (rs.next()) {
                    String schema = rs.getString("FUNCTION_SCHEM");
                    String name = rs.getString("FUNCTION_NAME");
                    if (name == null || (schema != null && system.contains(schema.toUpperCase(Locale.ROOT)))) {
                        continue;
                    }
                    if (seen.add(("F|" + schema + "." + name).toLowerCase(Locale.ROOT))) {
                        out.add(new RoutineInfo(schema, name, "FUNCTION", rs.getString("REMARKS")));
                    }
                }
            }
        } catch (SQLException ignored) {
        }
        out.sort(java.util.Comparator.comparing((RoutineInfo r) -> r.schema() == null ? "" : r.schema())
                .thenComparing(RoutineInfo::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    public List<SequenceInfo> sequences() {
        List<SequenceInfo> out = new ArrayList<>();
        Set<String> system = dialect().systemSchemas();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT sequence_schema, sequence_name FROM information_schema.sequences")) {
            while (rs.next()) {
                String schema = rs.getString(1);
                String name = rs.getString(2);
                if (name != null && (schema == null || !system.contains(schema.toUpperCase(Locale.ROOT)))) {
                    out.add(new SequenceInfo(schema, name));
                }
            }
        } catch (SQLException ignored) {
        }
        out.sort(java.util.Comparator.comparing((SequenceInfo s) -> s.schema() == null ? "" : s.schema())
                .thenComparing(SequenceInfo::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    public List<TriggerInfo> triggers() {
        List<TriggerInfo> out = new ArrayList<>();
        Set<String> system = dialect().systemSchemas();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT trigger_schema, trigger_name, event_manipulation, event_object_table FROM information_schema.triggers")) {
            while (rs.next()) {
                String schema = rs.getString(1);
                String name = rs.getString(2);
                if (name == null || (schema != null && system.contains(schema.toUpperCase(Locale.ROOT)))) {
                    continue;
                }
                out.add(new TriggerInfo(schema, name, rs.getString(4), rs.getString(3)));
            }
        } catch (SQLException ignored) {
        }
        out.sort(java.util.Comparator.comparing((TriggerInfo t) -> t.schema() == null ? "" : t.schema())
                .thenComparing(TriggerInfo::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static String fkRule(short rule) {
        return switch (rule) {
            case DatabaseMetaData.importedKeyCascade -> "CASCADE";
            case DatabaseMetaData.importedKeyRestrict -> "RESTRICT";
            case DatabaseMetaData.importedKeySetNull -> "SET NULL";
            case DatabaseMetaData.importedKeySetDefault -> "SET DEFAULT";
            case DatabaseMetaData.importedKeyNoAction -> "NO ACTION";
            default -> "";
        };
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
