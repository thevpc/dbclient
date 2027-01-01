package net.thevpc.dbclient.core.session;

import net.thevpc.dbclient.core.DbClientException;

import java.math.BigDecimal;
import java.sql.Types;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Compares rows of two tables (possibly in different databases) by key columns and produces
 * added / removed / changed row differences. Rows are matched by primary key when available;
 * otherwise by all common columns (or an explicit key column list).
 */
public final class TableCompareService {
    public enum Change {
        ADDED, REMOVED, CHANGED, UNCHANGED
    }

    public record FieldChange(String column, String left, String right) {
    }

    public record RowDiff(Change change, String keyText, Map<String, String> key, List<FieldChange> fields) {
    }

    public record CompareReport(List<String> keyColumns, List<String> columns, List<RowDiff> diffs,
                                int added, int removed, int changed, int unchanged) {
        public int totalDifferences() {
            return added + removed + changed;
        }
    }

    private TableCompareService() {
    }

    public static CompareReport compareTables(JdbcSession leftSession, TableInfo leftTable,
                                              JdbcSession rightSession, TableInfo rightTable) {
        return compareTables(leftSession, leftTable, rightSession, rightTable, null, 50_000);
    }

    public static CompareReport compareTables(JdbcSession leftSession, TableInfo leftTable,
                                              JdbcSession rightSession, TableInfo rightTable,
                                              List<String> requestedKeys, int maxRows) {
        if (leftSession == null || rightSession == null || leftTable == null || rightTable == null) {
            throw new DbClientException("Both tables and their sessions are required for comparison");
        }
        List<TableColumn> leftMeta = leftSession.columns(leftTable.catalog(), leftTable.schema(), leftTable.name());
        List<TableColumn> rightMeta = rightSession.columns(rightTable.catalog(), rightTable.schema(), rightTable.name());
        Map<String, TableColumn> rightCols = new LinkedHashMap<>();
        for (TableColumn c : rightMeta) {
            rightCols.put(c.name().toLowerCase(Locale.ROOT), c);
        }
        List<TableColumn> common = new ArrayList<>();
        for (TableColumn c : leftMeta) {
            if (rightCols.containsKey(c.name().toLowerCase(Locale.ROOT))) {
                common.add(c);
            }
        }
        if (common.isEmpty()) {
            throw new DbClientException("Tables have no columns in common");
        }
        List<String> keyColumns;
        if (requestedKeys != null && !requestedKeys.isEmpty()) {
            keyColumns = new ArrayList<>();
            for (String k : requestedKeys) {
                String match = common.stream().map(TableColumn::name)
                        .filter(n -> n.equalsIgnoreCase(k)).findFirst().orElse(null);
                if (match == null) {
                    throw new DbClientException("Key column not found in both tables: " + k);
                }
                keyColumns.add(match);
            }
        } else {
            keyColumns = common.stream().filter(TableColumn::primaryKey).map(TableColumn::name).toList();
            if (keyColumns.isEmpty()) {
                keyColumns = common.stream().map(TableColumn::name).toList();
            }
        }
        List<String> columns = common.stream().map(TableColumn::name).toList();
        QueryResultSet left = fetch(leftSession, leftTable, maxRows);
        QueryResultSet right = fetch(rightSession, rightTable, maxRows);

        Map<String, Integer> leftIdx = indexColumns(left);
        Map<String, Integer> rightIdx = indexColumns(right);
        List<String> keyCols = keyColumns;
        Map<String, Deque<Object[]>> rightByKey = new LinkedHashMap<>();
        for (Object[] row : right.rows()) {
            String key = keyOf(row, rightIdx, keyCols);
            rightByKey.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(row);
        }

        List<RowDiff> diffs = new ArrayList<>();
        int added = 0;
        int removed = 0;
        int changed = 0;
        int unchanged = 0;

        for (Object[] lrow : left.rows()) {
            String key = keyOf(lrow, leftIdx, keyCols);
            Deque<Object[]> matches = rightByKey.get(key);
            if (matches == null || matches.isEmpty()) {
                removed++;
                Map<String, String> keyMap = keyMap(lrow, leftIdx, keyCols);
                List<FieldChange> fields = new ArrayList<>();
                for (String col : columns) {
                    String lv = value(lrow, leftIdx.get(col.toLowerCase(Locale.ROOT)));
                    if (lv != null) {
                        fields.add(new FieldChange(col, lv, ""));
                    }
                }
                if (fields.isEmpty()) {
                    fields.add(new FieldChange("*", "", ""));
                }
                diffs.add(new RowDiff(Change.REMOVED, displayKey(keyMap), keyMap, fields));
                continue;
            }
            Object[] rrow = matches.removeFirst();
            List<FieldChange> fields = new ArrayList<>();
            for (String col : columns) {
                String lv = value(lrow, leftIdx.get(col.toLowerCase(Locale.ROOT)));
                String rv = value(rrow, rightIdx.get(col.toLowerCase(Locale.ROOT)));
                if (!sameValue(lv, rv)) {
                    fields.add(new FieldChange(col, lv == null ? "" : lv, rv == null ? "" : rv));
                }
            }
            if (fields.isEmpty()) {
                unchanged++;
            } else {
                changed++;
                diffs.add(new RowDiff(Change.CHANGED, displayKey(keyMap(lrow, leftIdx, keyCols)),
                        keyMap(lrow, leftIdx, keyCols), fields));
            }
        }
        for (Map.Entry<String, Deque<Object[]>> e : rightByKey.entrySet()) {
            for (Object[] rrow : e.getValue()) {
                added++;
                Map<String, String> keyMap = keyMap(rrow, rightIdx, keyCols);
                List<FieldChange> fields = new ArrayList<>();
                for (String col : columns) {
                    String rv = value(rrow, rightIdx.get(col.toLowerCase(Locale.ROOT)));
                    if (rv != null) {
                        fields.add(new FieldChange(col, "", rv));
                    }
                }
                if (fields.isEmpty()) {
                    fields.add(new FieldChange("*", "", ""));
                }
                diffs.add(new RowDiff(Change.ADDED, displayKey(keyMap), keyMap, fields));
            }
        }
        return new CompareReport(List.copyOf(keyCols), columns, diffs, added, removed, changed, unchanged);
    }

    /** Flattens the report into a result grid: change, key, column name, left value and right value. */
    public static QueryResultSet toResultSet(CompareReport report) {
        List<ResultColumn> columns = List.of(
                column("Change", Types.VARCHAR),
                column("Key", Types.VARCHAR),
                column("Column", Types.VARCHAR),
                column("Left", Types.VARCHAR),
                column("Right", Types.VARCHAR));
        List<Object[]> rows = new ArrayList<>();
        if (report != null) {
            for (RowDiff diff : report.diffs()) {
                for (FieldChange fc : diff.fields()) {
                    rows.add(new Object[]{diff.change().name(), diff.keyText(), fc.column(), fc.left(), fc.right()});
                }
            }
        }
        return QueryResultSet.rows("Table comparison", columns, rows, false, 0);
    }

    private static ResultColumn column(String label, int jdbcType) {
        return new ResultColumn(label, label, "VARCHAR", jdbcType, 0, 0, true, null);
    }

    private static QueryResultSet fetch(JdbcSession session, TableInfo table, int maxRows) {
        String qualified = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        QueryBatch batch = session.executeScript("SELECT * FROM " + qualified,
                maxRows <= 0 ? 0 : maxRows, 120);
        if (!batch.success()) {
            throw new DbClientException("Cannot read table " + table.qualifiedName() + ": " + batch.error());
        }
        return batch.lastResult();
    }

    private static Map<String, Integer> indexColumns(QueryResultSet rs) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < rs.columnCount(); i++) {
            ResultColumn col = rs.columns().get(i);
            if (col.label() != null) {
                out.putIfAbsent(col.label().toLowerCase(Locale.ROOT), i);
            }
            if (col.name() != null) {
                out.putIfAbsent(col.name().toLowerCase(Locale.ROOT), i);
            }
        }
        return out;
    }

    private static String keyOf(Object[] row, Map<String, Integer> idx, List<String> keyColumns) {
        StringBuilder sb = new StringBuilder();
        for (String k : keyColumns) {
            Integer i = idx.get(k.toLowerCase(Locale.ROOT));
            String v = value(row, i);
            sb.append(v == null ? "\u0000" : "V" + canonicalText(v)).append('\u001f');
        }
        return sb.toString();
    }

    private static Map<String, String> keyMap(Object[] row, Map<String, Integer> idx, List<String> keyColumns) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String k : keyColumns) {
            Integer i = idx.get(k.toLowerCase(Locale.ROOT));
            out.put(k, value(row, i));
        }
        return out;
    }

    private static String displayKey(Map<String, String> key) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : key.entrySet()) {
            if (sb.length() > 0) {
                sb.append(" | ");
            }
            sb.append(e.getKey()).append('=').append(e.getValue() == null ? "NULL" : e.getValue());
        }
        return sb.toString();
    }

    private static String value(Object[] row, Integer index) {
        if (index == null || index < 0 || index >= row.length) {
            return null;
        }
        Object v = row[index];
        if (v == null) {
            return null;
        }
        if (v instanceof byte[] bytes) {
            return "0x" + java.util.HexFormat.of().formatHex(bytes);
        }
        if (v instanceof Number n) {
            BigDecimal bd = number(n);
            if (bd != null) {
                return bd.stripTrailingZeros().toPlainString();
            }
        }
        if (v instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime().toString().replace('T', ' ');
        }
        if (v instanceof java.sql.Date d) {
            return d.toLocalDate().toString();
        }
        if (v instanceof java.sql.Time t) {
            return t.toLocalTime().toString();
        }
        return String.valueOf(v);
    }

    private static String canonicalText(String value) {
        BigDecimal bd = number(value);
        if (bd != null) {
            return bd.stripTrailingZeros().toPlainString();
        }
        return value;
    }

    private static boolean sameValue(String a, String b) {
        if (a == null || b == null) {
            return a == b;
        }
        if (a.equals(b)) {
            return true;
        }
        BigDecimal na = number(a);
        BigDecimal nb = number(b);
        return na != null && nb != null && na.compareTo(nb) == 0;
    }

    private static BigDecimal number(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number n) {
            try {
                return new BigDecimal(n.toString());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        String s = value.toString().trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
