package net.thevpc.dbclient.core.sql;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Named SQL parameters: {@code :name} and {@code ${name}} outside strings/comments. */
public final class SqlVariables {
    private SqlVariables() {
    }

    public static List<String> findNames(String sql) {
        Set<String> names = new LinkedHashSet<>();
        scan(sql, names, null);
        return new ArrayList<>(names);
    }

    public static String substitute(String sql, Map<String, String> values) {
        if (sql == null || values == null || values.isEmpty()) {
            return sql;
        }
        return scan(sql, null, values);
    }

    private static String scan(String sql, Set<String> names, Map<String, String> values) {
        if (sql == null) {
            return "";
        }
        StringBuilder out = values == null ? null : new StringBuilder();
        int n = sql.length();
        int i = 0;
        while (i < n) {
            char c = sql.charAt(i);
            if (c == '-' && i + 1 < n && sql.charAt(i + 1) == '-') {
                int end = sql.indexOf('\n', i);
                end = end < 0 ? n : end;
                if (out != null) {
                    out.append(sql, i, end);
                }
                i = end;
                continue;
            }
            if (c == '/' && i + 1 < n && sql.charAt(i + 1) == '*') {
                int end = sql.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                if (out != null) {
                    out.append(sql, i, end);
                }
                i = end;
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                char quote = c;
                int j = i + 1;
                while (j < n) {
                    char d = sql.charAt(j);
                    if (d == quote) {
                        if (j + 1 < n && sql.charAt(j + 1) == quote) {
                            j += 2;
                            continue;
                        }
                        j++;
                        break;
                    }
                    if (d == '\\' && quote == '\'' && j + 1 < n) {
                        j += 2;
                        continue;
                    }
                    j++;
                }
                if (out != null) {
                    out.append(sql, i, j);
                }
                i = j;
                continue;
            }
            if (c == ':' && i + 1 < n && sql.charAt(i + 1) == ':') {
                if (out != null) {
                    out.append("::");
                }
                i += 2;
                continue;
            }
            if (c == ':' && i + 1 < n && isStart(sql.charAt(i + 1))) {
                int j = i + 2;
                while (j < n && isPart(sql.charAt(j))) {
                    j++;
                }
                String name = sql.substring(i + 1, j);
                if (names != null) {
                    names.add(name);
                }
                if (out != null) {
                    out.append(literal(values.get(name)));
                }
                i = j;
                continue;
            }
            if (c == '$' && i + 1 < n && sql.charAt(i + 1) == '{') {
                int end = sql.indexOf('}', i + 2);
                if (end > i + 2) {
                    String name = sql.substring(i + 2, end).trim();
                    if (isIdentifier(name)) {
                        if (names != null) {
                            names.add(name);
                        }
                        if (out != null) {
                            out.append(literal(values.get(name)));
                        }
                        i = end + 1;
                        continue;
                    }
                }
            }
            if (out != null) {
                out.append(c);
            }
            i++;
        }
        return out == null ? sql : out.toString();
    }

    private static boolean isStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static boolean isIdentifier(String s) {
        if (s.isEmpty() || !isStart(s.charAt(0))) {
            return false;
        }
        for (int i = 1; i < s.length(); i++) {
            if (!isPart(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    public static String literal(String raw) {
        if (raw == null) {
            return "NULL";
        }
        String v = raw.trim();
        if (v.equalsIgnoreCase("null")) {
            return "NULL";
        }
        if (v.equalsIgnoreCase("true") || v.equalsIgnoreCase("false")) {
            return v.toUpperCase(java.util.Locale.ROOT);
        }
        if (v.matches("[-+]?\\d+(\\.\\d+)?([eE][-+]?\\d+)?")) {
            return v;
        }
        return "'" + raw.replace("'", "''") + "'";
    }
}
