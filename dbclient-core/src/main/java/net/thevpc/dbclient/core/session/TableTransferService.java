package net.thevpc.dbclient.core.session;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.sql.SchemaDdlGenerator;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Copies rows between tables/connections with column-name mapping and batched prepared statements. */
public final class TableTransferService {
    public record CopyReport(int rows, boolean createdTarget) {
    }

    private TableTransferService() {
    }

    public static CopyReport copyTable(JdbcSession source, TableInfo sourceTable,
                                       JdbcSession target, String targetTableName,
                                       boolean createIfMissing) throws SQLException {
        return copyTable(source, sourceTable, target, targetTableName, createIfMissing, null);
    }

    public static CopyReport copyTable(JdbcSession source, TableInfo sourceTable,
                                       JdbcSession target, String targetTableName,
                                       boolean createIfMissing, String whereClause) throws SQLException {
        if (source == null || target == null || sourceTable == null) {
            throw new DbClientException("Missing source/target session or table");
        }
        String targetName = targetTableName == null ? "" : targetTableName.trim();
        if (targetName.isEmpty()) {
            throw new DbClientException("Target table name is required");
        }
        List<TableColumn> sourceCols = source.columns(sourceTable.catalog(), sourceTable.schema(), sourceTable.name());
        if (sourceCols.isEmpty()) {
            throw new DbClientException("Source table has no columns");
        }
        boolean created = false;
        TableInfo targetTable = findTable(target, targetName);
        if (targetTable == null) {
            if (!createIfMissing) {
                throw new DbClientException("Target table '" + targetName + "' does not exist");
            }
            createTargetTable(source, target, sourceCols, targetName);
            created = true;
            targetTable = findTable(target, targetName);
        }
        List<TableColumn> targetCols = targetTable != null
                ? target.columns(targetTable.catalog(), targetTable.schema(), targetTable.name())
                : target.columns(targetName);
        if (targetCols.isEmpty()) {
            throw new DbClientException("Target table '" + targetName + "' has no columns");
        }
        Map<String, Integer> targetIndex = new HashMap<>();
        for (int i = 0; i < targetCols.size(); i++) {
            targetIndex.put(targetCols.get(i).name().toUpperCase(Locale.ROOT), i);
        }
        List<Integer> srcIdx = new ArrayList<>();
        List<TableColumn> tgtCols = new ArrayList<>();
        for (int i = 0; i < sourceCols.size(); i++) {
            Integer ti = targetIndex.get(sourceCols.get(i).name().toUpperCase(Locale.ROOT));
            if (ti != null) {
                srcIdx.add(i);
                tgtCols.add(targetCols.get(ti));
            }
        }
        if (srcIdx.isEmpty()) {
            throw new DbClientException("Source and target tables have no column names in common");
        }
        String sourceQualified = (sourceTable.schema() == null || sourceTable.schema().isBlank() ? ""
                : source.quoteIdentifier(sourceTable.schema()) + ".")
                + source.quoteIdentifier(sourceTable.name());
        String targetQualified = targetTable == null ? quoteQualified(target, targetName)
                : (targetTable.schema() == null || targetTable.schema().isBlank() ? ""
                : target.quoteIdentifier(targetTable.schema()) + ".")
                + target.quoteIdentifier(targetTable.name());
        StringBuilder insert = new StringBuilder("INSERT INTO ").append(targetQualified).append(" (");
        for (int i = 0; i < tgtCols.size(); i++) {
            if (i > 0) {
                insert.append(", ");
            }
            insert.append(target.quoteIdentifier(tgtCols.get(i).name()));
        }
        insert.append(") VALUES (");
        for (int i = 0; i < tgtCols.size(); i++) {
            if (i > 0) {
                insert.append(", ");
            }
            insert.append('?');
        }
        insert.append(')');

        boolean originalAutoCommit = target.connection().getAutoCommit();
        if (originalAutoCommit) {
            target.connection().setAutoCommit(false);
        }
        int count = 0;
        String where = whereClause == null ? "" : whereClause.trim();
        while (where.endsWith(";")) {
            where = where.substring(0, where.length() - 1).trim();
        }
        String selectSql = "SELECT * FROM " + sourceQualified + (where.isEmpty() ? "" : " WHERE " + where);
        try (Statement select = source.connection().createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
             ResultSet rs = select.executeQuery(selectSql);
             PreparedStatement ps = target.connection().prepareStatement(insert.toString())) {
            try {
                select.setFetchSize(500);
            } catch (SQLException ignored) {
            }
            int batch = 0;
            while (rs.next()) {
                for (int i = 0; i < srcIdx.size(); i++) {
                    int sourceColumn = srcIdx.get(i) + 1;
                    Object v = rs.getObject(sourceColumn);
                    if (v == null) {
                        ps.setNull(i + 1, tgtCols.get(i).jdbcType());
                    } else if (v instanceof java.sql.Clob clob) {
                        long len = clob.length();
                        ps.setString(i + 1, len <= 1_000_000 ? clob.getSubString(1, (int) len) : clob.getSubString(1, 1_000_000));
                    } else if (v instanceof java.sql.Blob blob) {
                        long len = blob.length();
                        ps.setBytes(i + 1, len <= 10_000_000 ? blob.getBytes(1, (int) len) : new byte[0]);
                    } else {
                        ps.setObject(i + 1, v);
                    }
                }
                ps.addBatch();
                count++;
                batch++;
                if (batch >= 500) {
                    ps.executeBatch();
                    batch = 0;
                }
            }
            if (batch > 0) {
                ps.executeBatch();
            }
            if (originalAutoCommit) {
                target.connection().commit();
            }
            return new CopyReport(count, created);
        } catch (SQLException e) {
            if (originalAutoCommit) {
                try {
                    target.connection().rollback();
                } catch (SQLException ignored) {
                }
            }
            throw e;
        } finally {
            if (originalAutoCommit) {
                try {
                    target.connection().setAutoCommit(true);
                } catch (SQLException ignored) {
                }
            }
        }
    }

    private static TableInfo findTable(JdbcSession session, String name) {
        for (TableInfo t : session.tables()) {
            if (t.name().equalsIgnoreCase(name) || t.qualifiedName().equalsIgnoreCase(name)) {
                return t;
            }
        }
        return null;
    }

    private static void createTargetTable(JdbcSession source, JdbcSession target,
                                          List<TableColumn> sourceCols, String targetName) throws SQLException {
        StringBuilder sb = new StringBuilder("CREATE TABLE ").append(quoteQualified(target, targetName)).append(" (\n");
        List<String> pk = new ArrayList<>();
        for (int i = 0; i < sourceCols.size(); i++) {
            TableColumn c = sourceCols.get(i);
            sb.append("  ").append(target.quoteIdentifier(c.name())).append(' ').append(SchemaDdlGenerator.columnType(c));
            if (!c.nullable() && !c.primaryKey()) {
                sb.append(" NOT NULL");
            }
            if (c.primaryKey()) {
                pk.add(target.quoteIdentifier(c.name()));
            }
            if (i + 1 < sourceCols.size() || !pk.isEmpty()) {
                sb.append(',');
            }
            sb.append('\n');
        }
        if (!pk.isEmpty()) {
            sb.append("  PRIMARY KEY (").append(String.join(", ", pk)).append(")\n");
        }
        sb.append(")");
        try (Statement st = target.connection().createStatement()) {
            st.execute(sb.toString());
        }
    }

    private static String quoteQualified(JdbcSession session, String name) {
        String[] parts = name.split("\\.");
        if (parts.length == 2) {
            return session.quoteIdentifier(parts[0].trim()) + "." + session.quoteIdentifier(parts[1].trim());
        }
        return session.quoteIdentifier(name.trim());
    }
}
