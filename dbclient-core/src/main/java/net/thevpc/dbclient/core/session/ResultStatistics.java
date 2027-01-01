package net.thevpc.dbclient.core.session;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Client-side summary statistics for every column of a result set. */
public final class ResultStatistics {
    public record ColumnStats(
            int columnIndex,
            String label,
            String type,
            long rows,
            long nonNullCount,
            long nullCount,
            long distinctCount,
            boolean numeric,
            String min,
            String max,
            BigDecimal sum,
            BigDecimal avg) {
    }

    private ResultStatistics() {
    }

    public static List<ColumnStats> compute(QueryResultSet result) {
        if (result == null) {
            return List.of();
        }
        return compute(result.columns(), result.rows(), 0, result.columnCount());
    }

    /** Computes statistics for a subset of columns over the supplied rows. */
    public static List<ColumnStats> compute(List<ResultColumn> columns, List<Object[]> rows,
                                            int fromColumn, int toColumn) {
        List<ColumnStats> out = new ArrayList<>();
        if (columns == null) {
            return out;
        }
        int start = Math.max(0, fromColumn);
        int end = Math.min(columns.size(), toColumn <= 0 ? columns.size() : toColumn);
        List<Object[]> data = rows == null ? List.of() : rows;
        for (int c = start; c < end; c++) {
            ResultColumn column = columns.get(c);
            long nonNull = 0;
            long nulls = 0;
            boolean numeric = true;
            BigDecimal sum = BigDecimal.ZERO;
            BigDecimal minNum = null;
            BigDecimal maxNum = null;
            String minText = null;
            String maxText = null;
            Set<String> distinct = new HashSet<>();
            for (Object[] row : data) {
                Object v = c < row.length ? row[c] : null;
                if (v == null) {
                    nulls++;
                    continue;
                }
                nonNull++;
                distinct.add(canonical(v));
                BigDecimal n = number(v);
                if (n == null) {
                    numeric = false;
                } else if (numeric) {
                    sum = sum.add(n);
                    minNum = minNum == null || n.compareTo(minNum) < 0 ? n : minNum;
                    maxNum = maxNum == null || n.compareTo(maxNum) > 0 ? n : maxNum;
                }
                String text = display(v);
                if (minText == null || text.compareTo(minText) < 0) {
                    minText = text;
                }
                if (maxText == null || text.compareTo(maxText) > 0) {
                    maxText = text;
                }
            }
            if (nonNull == 0) {
                numeric = false;
            }
            String min;
            String max;
            if (numeric && minNum != null && maxNum != null) {
                min = plain(minNum);
                max = plain(maxNum);
            } else {
                min = minText;
                max = maxText;
            }
            BigDecimal sumOut = numeric ? normalize(sum) : null;
            BigDecimal avgOut = numeric && nonNull > 0
                    ? sum.divide(BigDecimal.valueOf(nonNull), MathContext.DECIMAL64).stripTrailingZeros()
                    : null;
            out.add(new ColumnStats(c, column.label(), column.displayType(), data.size(),
                    nonNull, nulls, distinct.size(), numeric, min, max, sumOut, avgOut));
        }
        return out;
    }

    private static String canonical(Object value) {
        if (value instanceof byte[] bytes) {
            return "0x" + java.util.HexFormat.of().formatHex(bytes);
        }
        if (value instanceof Number) {
            BigDecimal n = number(value);
            if (n != null) {
                return n.stripTrailingZeros().toPlainString();
            }
        }
        return String.valueOf(value);
    }

    private static String display(Object value) {
        if (value instanceof byte[] bytes) {
            return "0x" + java.util.HexFormat.of().formatHex(bytes);
        }
        if (value instanceof Number n) {
            BigDecimal bd = number(n);
            return bd == null ? String.valueOf(value) : plain(bd);
        }
        return String.valueOf(value);
    }

    private static String plain(BigDecimal value) {
        BigDecimal n = normalize(value);
        return n == null ? "" : n.toPlainString();
    }

    private static BigDecimal normalize(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }
        return stripped;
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
        if (value instanceof CharSequence cs) {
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
