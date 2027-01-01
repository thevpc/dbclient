package net.thevpc.dbclient.core.session;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Client-side grouping and pivot aggregation over an in-memory {@link QueryResultSet}.
 * Used by the result grid "Group / Pivot" dialog without sending another query to the server.
 */
public final class ResultAggregator {
    public enum Function {
        COUNT("COUNT"),
        COUNT_DISTINCT("COUNT DISTINCT"),
        SUM("SUM"),
        AVG("AVG"),
        MIN("MIN"),
        MAX("MAX");

        private final String label;

        Function(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private ResultAggregator() {
    }

    /** Groups rows by the given column indexes and computes one aggregate column. */
    public static QueryResultSet group(QueryResultSet source, int[] groupColumns, int valueColumn, Function function) {
        return group(source, groupColumns, valueColumn, function, null);
    }

    public static QueryResultSet group(QueryResultSet source, int[] groupColumns, int valueColumn,
                                       Function function, String alias) {
        if (source == null) {
            return QueryResultSet.rows("", List.of(), List.of(), false, 0);
        }
        Function fn = function == null ? Function.COUNT : function;
        int[] groups = validColumns(source, groupColumns);
        int value = valueColumn >= 0 && valueColumn < source.columnCount() ? valueColumn : -1;
        Map<List<Object>, Accumulator> grouped = new LinkedHashMap<>();
        for (Object[] row : source.rows()) {
            List<Object> key = new ArrayList<>(groups.length);
            for (int g : groups) {
                key.add(g < row.length ? row[g] : null);
            }
            grouped.computeIfAbsent(key, k -> new Accumulator(fn)).add(value >= 0 && value < row.length ? row[value] : null);
        }
        List<ResultColumn> columns = new ArrayList<>();
        for (int g : groups) {
            columns.add(derivedColumn(source.columns().get(g).label(), source.columns().get(g).typeName()));
        }
        String valueName = value >= 0 ? source.columns().get(value).label() : "*";
        String label = alias == null || alias.isBlank() ? fn.label() + "(" + valueName + ")" : alias;
        columns.add(derivedColumn(label, Number.class.getName()));
        List<Object[]> rows = new ArrayList<>();
        for (Map.Entry<List<Object>, Accumulator> e : grouped.entrySet()) {
            Object[] out = new Object[columns.size()];
            for (int i = 0; i < groups.length; i++) {
                out[i] = e.getKey().get(i);
            }
            out[groups.length] = e.getValue().result(fn);
            rows.add(out);
        }
        return QueryResultSet.rows(source.statement(), columns, rows, false, source.durationMs());
    }

    /**
     * Pivots rows: group columns become row keys, distinct values of {@code pivotColumn} become
     * result columns, and each cell aggregates {@code valueColumn} with {@code function}.
     */
    public static QueryResultSet pivot(QueryResultSet source, int[] groupColumns, int pivotColumn,
                                       int valueColumn, Function function) {
        if (source == null) {
            return QueryResultSet.rows("", List.of(), List.of(), false, 0);
        }
        Function fn = function == null ? Function.COUNT : function;
        int[] groups = validColumns(source, groupColumns);
        int pivot = pivotColumn >= 0 && pivotColumn < source.columnCount() ? pivotColumn : -1;
        int value = valueColumn >= 0 && valueColumn < source.columnCount() ? valueColumn : -1;
        List<String> pivotValues = new ArrayList<>();
        Set<String> pivotSeen = new LinkedHashSet<>();
        if (pivot >= 0) {
            for (Object[] row : source.rows()) {
                pivotSeen.add(cellLabel(pivot < row.length ? row[pivot] : null));
            }
            pivotValues.addAll(pivotSeen);
            pivotValues.sort(Comparator.naturalOrder());
        } else {
            pivotValues.add(fn.label() + "(" + (value >= 0 ? source.columns().get(value).label() : "*") + ")");
        }

        Map<List<Object>, Map<String, Accumulator>> matrix = new LinkedHashMap<>();
        for (Object[] row : source.rows()) {
            List<Object> key = new ArrayList<>(groups.length);
            for (int g : groups) {
                key.add(g < row.length ? row[g] : null);
            }
            String pv = pivot >= 0 ? cellLabel(pivot < row.length ? row[pivot] : null) : pivotValues.get(0);
            matrix.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .computeIfAbsent(pv, k -> new Accumulator(fn))
                    .add(value >= 0 && value < row.length ? row[value] : null);
        }

        List<ResultColumn> columns = new ArrayList<>();
        for (int g : groups) {
            columns.add(derivedColumn(source.columns().get(g).label(), source.columns().get(g).typeName()));
        }
        for (String pv : pivotValues) {
            columns.add(derivedColumn(pv, Number.class.getName()));
        }
        List<Object[]> rows = new ArrayList<>();
        for (Map.Entry<List<Object>, Map<String, Accumulator>> e : matrix.entrySet()) {
            Object[] out = new Object[columns.size()];
            for (int i = 0; i < groups.length; i++) {
                out[i] = e.getKey().get(i);
            }
            for (int i = 0; i < pivotValues.size(); i++) {
                Accumulator acc = e.getValue().get(pivotValues.get(i));
                out[groups.length + i] = acc == null ? null : acc.result(fn);
            }
            rows.add(out);
        }
        return QueryResultSet.rows(source.statement(), columns, rows, false, source.durationMs());
    }

    private static ResultColumn derivedColumn(String label, String typeName) {
        return new ResultColumn(label, label, typeName == null ? "" : typeName,
                java.sql.Types.OTHER, 0, 0, true, null);
    }

    private static int[] validColumns(QueryResultSet source, int[] indexes) {
        if (indexes == null) {
            return new int[0];
        }
        List<Integer> out = new ArrayList<>();
        for (int i : indexes) {
            if (i >= 0 && i < source.columnCount()) {
                out.add(i);
            }
        }
        int[] arr = new int[out.size()];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = out.get(i);
        }
        return arr;
    }

    private static String cellLabel(Object value) {
        return value == null ? "(null)" : String.valueOf(value);
    }

    private static final class Accumulator {
        private long count;
        private final Set<Object> distinct = new LinkedHashSet<>();
        private BigDecimal sum = BigDecimal.ZERO;
        private boolean numeric = true;
        private Object min;
        private Object max;

        Accumulator(Function fn) {
        }

        void add(Object value) {
            if (value == null) {
                return;
            }
            count++;
            distinct.add(value instanceof byte[] b ? java.util.HexFormat.of().formatHex(b) : value);
            BigDecimal n = toNumber(value);
            if (n == null) {
                numeric = false;
            } else {
                sum = sum.add(n);
            }
            if (min == null || compare(value, min) < 0) {
                min = value;
            }
            if (max == null || compare(value, max) > 0) {
                max = value;
            }
        }

        Object result(Function fn) {
            return switch (fn) {
                case COUNT -> count;
                case COUNT_DISTINCT -> (long) distinct.size();
                case SUM -> numeric ? normalize(sum) : null;
                case AVG -> numeric && count > 0 ? sum.divide(BigDecimal.valueOf(count), MathContext.DECIMAL64).stripTrailingZeros() : null;
                case MIN -> min;
                case MAX -> max;
            };
        }

        private static Object normalize(BigDecimal value) {
            BigDecimal stripped = value.stripTrailingZeros();
            if (stripped.scale() <= 0) {
                try {
                    return stripped.longValueExact();
                } catch (ArithmeticException ignored) {
                }
            }
            return stripped;
        }

        private static BigDecimal toNumber(Object value) {
            if (value instanceof BigDecimal bd) {
                return bd;
            }
            if (value instanceof Number n) {
                return new BigDecimal(n.toString());
            }
            if (value instanceof CharSequence s) {
                try {
                    return new BigDecimal(s.toString().trim());
                } catch (NumberFormatException ignored) {
                }
            }
            return null;
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private static int compare(Object a, Object b) {
            if (a == null || b == null) {
                return Objects.equals(a, b) ? 0 : (a == null ? -1 : 1);
            }
            BigDecimal na = toNumber(a);
            BigDecimal nb = toNumber(b);
            if (na != null && nb != null) {
                return na.compareTo(nb);
            }
            if (a instanceof Comparable && a.getClass().isInstance(b)) {
                return ((Comparable) a).compareTo(b);
            }
            return String.valueOf(a).compareTo(String.valueOf(b));
        }
    }
}
