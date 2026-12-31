package net.thevpc.dbclient.core.session;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Searches text columns across all user tables of a session (bounded by maxHits). */
public final class DataSearchService {
    public record Hit(String schema, String table, String column, String value, TableInfo tableInfo) {
    }

    private DataSearchService() {
    }

    public static List<Hit> search(JdbcSession session, String text, int maxHits) {
        return search(session, text, null, maxHits);
    }

    public static List<Hit> search(JdbcSession session, String text, String tableFilter, int maxHits) {
        List<Hit> hits = new ArrayList<>();
        if (text == null || text.isBlank() || maxHits <= 0) {
            return hits;
        }
        String pattern = "%" + text.toLowerCase(Locale.ROOT) + "%";
        for (TableInfo table : session.tables()) {
            if (hits.size() >= maxHits) {
                break;
            }
            if (tableFilter != null && !tableFilter.isBlank()
                    && !table.name().toLowerCase(Locale.ROOT).contains(tableFilter.toLowerCase(Locale.ROOT))) {
                continue;
            }
            List<TableColumn> columns;
            try {
                columns = session.columns(table.catalog(), table.schema(), table.name());
            } catch (RuntimeException e) {
                continue;
            }
            for (TableColumn col : columns) {
                if (hits.size() >= maxHits) {
                    break;
                }
                if (!isTextType(col.jdbcType())) {
                    continue;
                }
                String colSql = session.quoteIdentifier(col.name());
                String qualified = (table.schema() == null || table.schema().isBlank()
                        ? "" : session.quoteIdentifier(table.schema()) + ".")
                        + session.quoteIdentifier(table.name());
                String sql = "SELECT " + colSql + " FROM " + qualified
                        + " WHERE LOWER(CAST(" + colSql + " AS VARCHAR(4000))) LIKE ?";
                int remaining = maxHits - hits.size();
                try (PreparedStatement ps = session.connection().prepareStatement(sql)) {
                    ps.setString(1, pattern);
                    ps.setMaxRows(remaining);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next() && hits.size() < maxHits) {
                            Object v = rs.getObject(1);
                            if (v != null) {
                                hits.add(new Hit(table.schema(), table.name(), col.name(), String.valueOf(v), table));
                            }
                        }
                    }
                } catch (SQLException ignored) {
                    // some columns/tables are not searchable (permissions, unusual types, ...)
                }
            }
        }
        return hits;
    }

    private static boolean isTextType(int jdbcType) {
        return switch (jdbcType) {
            case Types.CHAR, Types.VARCHAR, Types.LONGVARCHAR, Types.NCHAR, Types.NVARCHAR,
                 Types.LONGNVARCHAR, Types.CLOB, Types.NCLOB -> true;
            default -> false;
        };
    }
}
