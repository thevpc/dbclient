package net.thevpc.dbclient.core.sql;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lightweight SQL formatter that never rewrites string literals or comments. */
public final class SqlFormatter {
    private static final Set<String> KEYWORDS = Set.of(
            "SELECT", "FROM", "WHERE", "JOIN", "LEFT", "RIGHT", "FULL", "INNER", "OUTER", "CROSS",
            "ON", "GROUP", "ORDER", "BY", "HAVING", "LIMIT", "OFFSET", "UNION", "ALL", "INSERT",
            "INTO", "VALUES", "UPDATE", "SET", "DELETE", "CREATE", "TABLE", "VIEW", "INDEX", "ALTER",
            "DROP", "DISTINCT", "AS", "AND", "OR", "NOT", "NULL", "IS", "IN", "EXISTS", "BETWEEN",
            "LIKE", "CASE", "WHEN", "THEN", "ELSE", "END", "PRIMARY", "KEY", "FOREIGN", "REFERENCES",
            "DEFAULT", "CONSTRAINT", "UNIQUE", "CHECK", "WITH", "RECURSIVE", "ASC", "DESC", "RETURNING",
            "USING", "INTERSECT", "EXCEPT", "TRUNCATE", "REPLACE", "PRAGMA", "EXPLAIN", "ANALYZE",
            "GRANT", "REVOKE", "COMMIT", "ROLLBACK", "BEGIN", "TRANSACTION", "IF", "CASCADE", "RESTRICT",
            "TOP", "FETCH", "FIRST", "NEXT", "ROWS", "ONLY", "OVER", "PARTITION", "WINDOW"
    );
    private static final Set<String> BREAK_BEFORE = Set.of(
            "FROM", "WHERE", "GROUP", "ORDER", "HAVING", "LIMIT", "OFFSET", "UNION", "JOIN",
            "LEFT", "RIGHT", "FULL", "INNER", "CROSS", "OUTER", "SET", "VALUES", "RETURNING",
            "INTERSECT", "EXCEPT"
    );
    private static final Set<String> NO_SPACE_BEFORE_PAREN = Set.of(
            "SELECT", "WHERE", "AND", "OR", "NOT", "IN", "ON", "VALUES", "SET", "INTO", "FROM",
            "JOIN", "BY", "AS", "CASE", "WHEN", "THEN", "ELSE", "RETURNING", "USING", "HAVING"
    );

    private enum Kind {WORD, STRING, COMMENT, LINE_COMMENT, SYMBOL}

    private record Tok(Kind kind, String text) {
    }

    private SqlFormatter() {
    }

    public static String format(String sql) {
        if (sql == null || sql.isBlank()) {
            return "";
        }
        List<Tok> tokens = tokenize(sql);
        StringBuilder out = new StringBuilder();
        int paren = 0;
        String prevWord = null;
        Kind prevKind = null;
        boolean atLineStart = true;
        for (Tok t : tokens) {
            if (t.kind == Kind.LINE_COMMENT) {
                newline(out);
                trimTrailing(out);
                out.append(t.text());
                newline(out);
                atLineStart = true;
                prevWord = null;
                prevKind = null;
                continue;
            }
            if (t.kind == Kind.COMMENT) {
                if (!atLineStart) {
                    space(out);
                }
                out.append(t.text());
                space(out);
                prevKind = t.kind;
                atLineStart = false;
                continue;
            }
            if (t.kind == Kind.WORD) {
                String upper = t.text().toUpperCase(Locale.ROOT);
                boolean keyword = KEYWORDS.contains(upper);
                String text = keyword ? upper : t.text();
                if (keyword && BREAK_BEFORE.contains(upper) && !atLineStart && paren == 0) {
                    newline(out);
                } else if (needsSpace(out, prevKind, prevWord, t)) {
                    space(out);
                }
                out.append(text);
                atLineStart = false;
                prevWord = keyword ? upper : null;
                prevKind = Kind.WORD;
            } else if (t.kind == Kind.STRING) {
                if (needsSpace(out, prevKind, prevWord, t)) {
                    space(out);
                }
                out.append(t.text());
                atLineStart = false;
                prevWord = null;
                prevKind = Kind.STRING;
            } else {
                String s = t.text();
                switch (s) {
                    case "(" -> {
                        if (needsSpaceBeforeParen(out, prevKind, prevWord)) {
                            space(out);
                        }
                        out.append('(');
                        paren++;
                        atLineStart = false;
                    }
                    case ")" -> {
                        trimTrailing(out);
                        out.append(')');
                        paren = Math.max(0, paren - 1);
                        atLineStart = false;
                    }
                    case ",", ";" -> {
                        trimTrailing(out);
                        out.append(s);
                        if (s.equals(";")) {
                            newline(out);
                        } else {
                            space(out);
                        }
                        atLineStart = s.equals(";");
                    }
                    case "." -> {
                        trimTrailing(out);
                        out.append('.');
                        atLineStart = false;
                    }
                    default -> {
                        if (needsSpace(out, prevKind, prevWord, t)) {
                            space(out);
                        }
                        out.append(s);
                        if (!s.equals("::")) {
                            space(out);
                        }
                        atLineStart = false;
                    }
                }
                prevWord = null;
                prevKind = Kind.SYMBOL;
            }
        }
        String result = out.toString().stripTrailing();
        result = result.replaceAll("[ \\t]+\\n", "\n");
        return result;
    }

    private static boolean needsSpaceBeforeParen(StringBuilder out, Kind prevKind, String prevWord) {
        if (out.isEmpty() || prevKind == null) {
            return false;
        }
        char last = out.charAt(out.length() - 1);
        if (Character.isWhitespace(last) || last == '(' || last == '.') {
            return false;
        }
        if (prevKind == Kind.WORD) {
            return prevWord != null && NO_SPACE_BEFORE_PAREN.contains(prevWord);
        }
        return false;
    }

    private static boolean needsSpace(StringBuilder out, Kind prevKind, String prevWord, Tok t) {
        if (out.isEmpty()) {
            return false;
        }
        char last = out.charAt(out.length() - 1);
        if (Character.isWhitespace(last) || last == '(' || last == '.') {
            return false;
        }
        if (t.kind == Kind.SYMBOL) {
            String s = t.text();
            if (s.equals(")") || s.equals(",") || s.equals(";") || s.equals(".")) {
                return false;
            }
        }
        if (t.kind == Kind.WORD && last == '.') {
            return false;
        }
        return true;
    }

    private static void space(StringBuilder out) {
        if (!out.isEmpty() && !Character.isWhitespace(out.charAt(out.length() - 1))) {
            out.append(' ');
        }
    }

    private static void newline(StringBuilder out) {
        trimTrailing(out);
        if (!out.isEmpty() && out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
    }

    private static void trimTrailing(StringBuilder out) {
        while (!out.isEmpty() && (out.charAt(out.length() - 1) == ' ' || out.charAt(out.length() - 1) == '\t')) {
            out.setLength(out.length() - 1);
        }
    }

    private static List<Tok> tokenize(String sql) {
        List<Tok> tokens = new ArrayList<>();
        int n = sql.length();
        int i = 0;
        while (i < n) {
            char c = sql.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '-' && i + 1 < n && sql.charAt(i + 1) == '-') {
                int end = sql.indexOf('\n', i);
                if (end < 0) {
                    end = n;
                }
                tokens.add(new Tok(Kind.LINE_COMMENT, sql.substring(i, end).stripTrailing()));
                i = end;
                continue;
            }
            if (c == '/' && i + 1 < n && sql.charAt(i + 1) == '*') {
                int end = sql.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                tokens.add(new Tok(Kind.COMMENT, sql.substring(i, end)));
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
                    if (d == '\\' && j + 1 < n) {
                        j += 2;
                        continue;
                    }
                    j++;
                }
                tokens.add(new Tok(Kind.STRING, sql.substring(i, j)));
                i = j;
                continue;
            }
            if (Character.isLetterOrDigit(c) || c == '_' || c == '$') {
                int j = i + 1;
                while (j < n && (Character.isLetterOrDigit(sql.charAt(j)) || sql.charAt(j) == '_' || sql.charAt(j) == '$')) {
                    j++;
                }
                tokens.add(new Tok(Kind.WORD, sql.substring(i, j)));
                i = j;
                continue;
            }
            if (c == ':' && i + 1 < n && sql.charAt(i + 1) == ':') {
                tokens.add(new Tok(Kind.SYMBOL, "::"));
                i += 2;
                continue;
            }
            tokens.add(new Tok(Kind.SYMBOL, String.valueOf(c)));
            i++;
        }
        return tokens;
    }
}
