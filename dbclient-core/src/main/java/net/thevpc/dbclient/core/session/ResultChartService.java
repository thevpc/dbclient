package net.thevpc.dbclient.core.session;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds simple label/value series from result rows for chart rendering. */
public final class ResultChartService {
    public record ChartPoint(String label, BigDecimal value) {
    }

    private ResultChartService() {
    }

    public static List<ChartPoint> buildSeries(QueryResultSet result, int labelColumn, int valueColumn,
                                               boolean sumDuplicates, int maxBars) {
        List<ChartPoint> out = new ArrayList<>();
        if (result == null || labelColumn < 0 || labelColumn >= result.columnCount()
                || valueColumn < 0 || valueColumn >= result.columnCount()) {
            return out;
        }
        int limit = maxBars <= 0 ? Integer.MAX_VALUE : maxBars;
        if (sumDuplicates) {
            Map<String, BigDecimal> sums = new LinkedHashMap<>();
            for (Object[] row : result.rows()) {
                String label = labelText(labelColumn < row.length ? row[labelColumn] : null);
                BigDecimal v = number(valueColumn < row.length ? row[valueColumn] : null);
                if (v == null) {
                    continue;
                }
                sums.merge(label, v, BigDecimal::add);
            }
            for (Map.Entry<String, BigDecimal> e : sums.entrySet()) {
                if (out.size() >= limit) {
                    break;
                }
                out.add(new ChartPoint(e.getKey(), e.getValue()));
            }
            return out;
        }
        for (Object[] row : result.rows()) {
            if (out.size() >= limit) {
                break;
            }
            BigDecimal v = number(valueColumn < row.length ? row[valueColumn] : null);
            if (v == null) {
                continue;
            }
            out.add(new ChartPoint(labelText(labelColumn < row.length ? row[labelColumn] : null), v));
        }
        return out;
    }

    public static boolean looksNumeric(QueryResultSet result, int column) {
        if (result == null || column < 0 || column >= result.columnCount()) {
            return false;
        }
        int jdbc = result.columns().get(column).jdbcType();
        switch (jdbc) {
            case java.sql.Types.TINYINT, java.sql.Types.SMALLINT, java.sql.Types.INTEGER,
                 java.sql.Types.BIGINT, java.sql.Types.DECIMAL, java.sql.Types.NUMERIC,
                 java.sql.Types.FLOAT, java.sql.Types.REAL, java.sql.Types.DOUBLE -> {
                return true;
            }
            default -> {
            }
        }
        int checked = 0;
        for (Object[] row : result.rows()) {
            if (column >= row.length || row[column] == null) {
                continue;
            }
            if (number(row[column]) == null) {
                return false;
            }
            checked++;
            if (checked >= 20) {
                break;
            }
        }
        return checked > 0;
    }

    private static String labelText(Object v) {
        if (v == null) {
            return "NULL";
        }
        if (v instanceof byte[] bytes) {
            return "0x" + java.util.HexFormat.of().formatHex(bytes);
        }
        return String.valueOf(v);
    }

    private static BigDecimal number(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof BigDecimal bd) {
            return bd;
        }
        if (v instanceof Number n) {
            try {
                return new BigDecimal(n.toString());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (v instanceof CharSequence cs) {
            String s = cs.toString().trim();
            if (s.isEmpty()) {
                return null;
            }
            try {
                return new BigDecimal(s);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
