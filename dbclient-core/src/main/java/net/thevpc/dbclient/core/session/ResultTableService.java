package net.thevpc.dbclient.core.session;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.sql.SchemaDdlGenerator;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Writes an in-memory query result into a new database table. */
public final class ResultTableService {
    public record SaveReport(int rows, String tableName) {
    }

    private ResultTableService() {
    }

    public static SaveReport saveResultAsTable(JdbcSession session, String tableName,
                                               QueryResultSet result, boolean dropIfExists) throws SQLException {
        if (session == null || result == null) {
            throw new DbClientException("Session and result are required");
        }
        if (tableName == null || tableName.isBlank()) {
            throw new DbClientException("Target table name is required");
        }
        if (result.columnCount() == 0) {
            throw new DbClientException("Result has no columns");
        }
        String target = tableName.trim();
        TableInfo existing = findExisting(session, target);
        if (existing != null) {
            if (!dropIfExists) {
                throw new DbClientException("Table '" + target + "' already exists");
            }
            String dropSql = SchemaDdlGenerator.dropSql(session, existing);
            QueryBatch dropBatch = session.executeScript(dropSql, 10, 60);
            if (!dropBatch.success()) {
                throw new DbClientException("Cannot drop existing table '" + target + "': " + dropBatch.error());
            }
        }
        List<String> columnNames = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<String> columnTypes = new ArrayList<>();
        for (int i = 0; i < result.columnCount(); i++) {
            ResultColumn rc = result.columns().get(i);
            String base = rc.label() == null || rc.label().isBlank() ? rc.name() : rc.label();
            if (base == null || base.isBlank()) {
                base = "column_" + (i + 1);
            }
            String name = base.trim();
            String key = name.toLowerCase(Locale.ROOT);
            int suffix = 2;
            while (seen.contains(key)) {
                name = base.trim() + "_" + suffix++;
                key = name.toLowerCase(Locale.ROOT);
            }
            seen.add(key);
            columnNames.add(name);
            columnTypes.add(sqlType(rc));
        }
        String qualified = session.quoteQualified(target);
        StringBuilder ddl = new StringBuilder("CREATE TABLE ").append(qualified).append(" (\n");
        for (int i = 0; i < columnNames.size(); i++) {
            if (i > 0) {
                ddl.append(",\n");
            }
            ddl.append("  ").append(session.quoteIdentifier(columnNames.get(i)))
                    .append(' ').append(columnTypes.get(i));
        }
        ddl.append("\n)");
        QueryBatch create = session.executeScript(ddl.toString(), 10, 60);
        if (!create.success()) {
            throw new DbClientException("Cannot create table '" + target + "': " + create.error());
        }
        StringBuilder insert = new StringBuilder("INSERT INTO ").append(qualified).append(" (");
        for (int i = 0; i < columnNames.size(); i++) {
            if (i > 0) {
                insert.append(", ");
            }
            insert.append(session.quoteIdentifier(columnNames.get(i)));
        }
        insert.append(") VALUES (");
        for (int i = 0; i < columnNames.size(); i++) {
            if (i > 0) {
                insert.append(", ");
            }
            insert.append('?');
        }
        insert.append(')');
        boolean autoCommit = session.connection().getAutoCommit();
        if (autoCommit) {
            session.connection().setAutoCommit(false);
        }
        int count = 0;
        try (PreparedStatement ps = session.connection().prepareStatement(insert.toString())) {
            for (Object[] row : result.rows()) {
                for (int c = 0; c < result.columnCount(); c++) {
                    Object v = c < row.length ? row[c] : null;
                    if (v == null) {
                        int type = c < result.columns().size() && result.columns().get(c).jdbcType() > 0
                                ? result.columns().get(c).jdbcType() : Types.VARCHAR;
                        ps.setNull(c + 1, type);
                    } else {
                        ps.setObject(c + 1, v);
                    }
                }
                ps.addBatch();
                count++;
                if (count % 500 == 0) {
                    ps.executeBatch();
                }
            }
            ps.executeBatch();
            if (autoCommit) {
                session.connection().commit();
            }
        } catch (SQLException e) {
            if (autoCommit) {
                try {
                    session.connection().rollback();
                } catch (SQLException ignored) {
                }
            }
            throw e;
        } finally {
            if (autoCommit) {
                try {
                    session.connection().setAutoCommit(true);
                } catch (SQLException ignored) {
                }
            }
        }
        return new SaveReport(count, target);
    }

    private static TableInfo findExisting(JdbcSession session, String tableName) {
        for (TableInfo t : session.tables()) {
            if (t.name().equalsIgnoreCase(tableName) || t.qualifiedName().equalsIgnoreCase(tableName)) {
                return t;
            }
        }
        return null;
    }

    private static String sqlType(ResultColumn rc) {
        int jdbc = rc.jdbcType();
        int precision = rc.precision();
        int scale = rc.scale();
        String typeName = rc.typeName() == null ? "" : rc.typeName().trim();
        try {
            return switch (jdbc) {
                case Types.INTEGER -> "INTEGER";
                case Types.BIGINT -> "BIGINT";
                case Types.SMALLINT -> "SMALLINT";
                case Types.TINYINT -> "SMALLINT";
                case Types.DECIMAL, Types.NUMERIC ->
                        precision > 0 ? "DECIMAL(" + precision + "," + Math.max(0, scale) + ")" : "DECIMAL(38,10)";
                case Types.DOUBLE, Types.FLOAT, Types.REAL -> "DOUBLE";
                case Types.BOOLEAN, Types.BIT -> "BOOLEAN";
                case Types.DATE -> "DATE";
                case Types.TIME, Types.TIME_WITH_TIMEZONE -> "TIME";
                case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> "TIMESTAMP";
                case Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY ->
                        precision > 0 ? "VARBINARY(" + precision + ")" : "VARBINARY";
                case Types.CHAR, Types.VARCHAR, Types.LONGVARCHAR, Types.NCHAR, Types.NVARCHAR, Types.LONGNVARCHAR ->
                        precision > 0 ? "VARCHAR(" + Math.min(precision, 100000) + ")" : "VARCHAR(4000)";
                case Types.CLOB, Types.NCLOB -> "CLOB";
                case Types.BLOB -> "BLOB";
                default -> typeName.isEmpty() || typeName.equalsIgnoreCase("UNKNOWN")
                        ? "VARCHAR(4000)" : typeName;
            };
        } catch (RuntimeException e) {
            return "VARCHAR(4000)";
        }
    }
}
