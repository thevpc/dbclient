package net.thevpc.dbclient.desktop.ui;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Structured column filter conditions shared by the filter builder and result grid. */
public final class ResultFilter {
    public enum Operator {
        EQUALS("=", false),
        NOT_EQUALS("<>", false),
        CONTAINS("contains", false),
        NOT_CONTAINS("does not contain", false),
        STARTS_WITH("starts with", false),
        ENDS_WITH("ends with", false),
        GREATER(">", false),
        GREATER_EQUALS(">=", false),
        LESS("<", false),
        LESS_EQUALS("<=", false),
        REGEX("matches regex", false),
        IS_NULL("is null", true),
        IS_NOT_NULL("is not null", true),
        IS_EMPTY("is empty", true),
        IS_NOT_EMPTY("is not empty", true);

        private final String label;
        private final boolean unary;

        Operator(String label, boolean unary) {
            this.label = label;
            this.unary = unary;
        }

        public String label() {
            return label;
        }

        public boolean unary() {
            return unary;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public record Condition(int column, String columnLabel, Operator operator, String value) {
    }

    public record Spec(boolean matchAll, List<Condition> conditions) {
        public Spec {
            conditions = conditions == null ? List.of() : List.copyOf(conditions);
        }

        public boolean isEmpty() {
            return conditions.isEmpty();
        }
    }

    private ResultFilter() {
    }

    public static boolean matches(Object raw, Operator op, String expected) {
        if (op == null) {
            return true;
        }
        switch (op) {
            case IS_NULL:
                return raw == null;
            case IS_NOT_NULL:
                return raw != null;
            case IS_EMPTY:
                return raw != null && text(raw).isEmpty();
            case IS_NOT_EMPTY:
                return raw == null || !text(raw).isEmpty();
            default:
                break;
        }
        if (raw == null) {
            return op == Operator.NOT_EQUALS || op == Operator.NOT_CONTAINS;
        }
        String actual = text(raw);
        String exp = expected == null ? "" : expected;
        switch (op) {
            case EQUALS:
                return equalsSmart(raw, actual, exp);
            case NOT_EQUALS:
                return !equalsSmart(raw, actual, exp);
            case CONTAINS:
                return actual.toLowerCase(Locale.ROOT).contains(exp.toLowerCase(Locale.ROOT));
            case NOT_CONTAINS:
                return !actual.toLowerCase(Locale.ROOT).contains(exp.toLowerCase(Locale.ROOT));
            case STARTS_WITH:
                return actual.toLowerCase(Locale.ROOT).startsWith(exp.toLowerCase(Locale.ROOT));
            case ENDS_WITH:
                return actual.toLowerCase(Locale.ROOT).endsWith(exp.toLowerCase(Locale.ROOT));
            case GREATER:
                return compareSmart(raw, actual, exp) > 0;
            case GREATER_EQUALS:
                return compareSmart(raw, actual, exp) >= 0;
            case LESS:
                return compareSmart(raw, actual, exp) < 0;
            case LESS_EQUALS:
                return compareSmart(raw, actual, exp) <= 0;
            case REGEX:
                try {
                    return Pattern.compile(exp, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                            .matcher(actual).find();
                } catch (PatternSyntaxException e) {
                    return false;
                }
            default:
                return true;
        }
    }

    public static boolean include(Spec spec, int row, java.util.function.BiFunction<Integer, Integer, Object> valueAt,
                                  int columnCount) {
        if (spec == null || spec.isEmpty()) {
            return true;
        }
        boolean all = spec.matchAll();
        for (Condition c : spec.conditions()) {
            if (c.column() < 0 || c.column() >= columnCount) {
                continue;
            }
            boolean match = matches(valueAt.apply(row, c.column()), c.operator(), c.value());
            if (all && !match) {
                return false;
            }
            if (!all && match) {
                return true;
            }
        }
        return all;
    }

    private static boolean equalsSmart(Object raw, String actual, String expected) {
        if (raw instanceof Number || isNumeric(expected)) {
            BigDecimal a = number(raw);
            BigDecimal b = number(expected);
            if (a != null && b != null) {
                return a.compareTo(b) == 0;
            }
        }
        if (raw instanceof Boolean) {
            return actual.equalsIgnoreCase(expected.trim());
        }
        return actual.equalsIgnoreCase(expected);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compareSmart(Object raw, String actual, String expected) {
        BigDecimal a = number(raw);
        BigDecimal b = number(expected);
        if (a != null && b != null) {
            return a.compareTo(b);
        }
        if (raw instanceof Comparable && raw.getClass().isInstance(expected)) {
            try {
                return ((Comparable) raw).compareTo(expected);
            } catch (RuntimeException ignored) {
            }
        }
        return actual.compareToIgnoreCase(expected);
    }

    private static BigDecimal number(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number n) {
            return new BigDecimal(n.toString());
        }
        String s = String.valueOf(value).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean isNumeric(String s) {
        return number(s) != null;
    }

    private static String text(Object raw) {
        if (raw == null) {
            return "";
        }
        if (raw instanceof byte[] bytes) {
            return java.util.HexFormat.of().formatHex(bytes);
        }
        return String.valueOf(raw);
    }

    /** Summary suitable for a toolbar hint/tooltip. */
    public static String describe(Spec spec) {
        if (spec == null || spec.isEmpty()) {
            return "";
        }
        String joiner = spec.matchAll() ? " AND " : " OR ";
        List<String> parts = new ArrayList<>();
        for (Condition c : spec.conditions()) {
            String label = c.columnLabel() == null || c.columnLabel().isBlank()
                    ? "#" + (c.column() + 1) : c.columnLabel();
            parts.add(label + " " + c.operator().label()
                    + (c.operator().unary() ? "" : " " + c.value()));
        }
        return String.join(joiner, parts);
    }
}
