package net.thevpc.dbclient.core.sql;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Dialect-aware lightweight SQL formatter that never rewrites string literals or comments. */
public final class SqlFormatter {
    private static final Set<String> BREAK_BEFORE = Set.of(
            "FROM", "WHERE", "GROUP", "ORDER", "HAVING", "LIMIT", "OFFSET", "UNION", "JOIN",
            "LEFT", "RIGHT", "FULL", "INNER", "CROSS", "OUTER", "SET", "VALUES", "RETURNING",
            "INTERSECT", "EXCEPT", "MINUS"
    );
    private static final Set<String> JOIN_PREFIXES = Set.of(
            "LEFT", "RIGHT", "FULL", "INNER", "CROSS", "OUTER", "NATURAL"
    );
    private static final Set<String> NO_SPACE_BEFORE_PAREN = Set.of(
            "SELECT", "WHERE", "AND", "OR", "NOT", "IN", "ON", "VALUES", "SET", "INTO", "FROM",
            "JOIN", "BY", "AS", "CASE", "WHEN", "THEN", "ELSE", "RETURNING", "USING", "HAVING",
            "OVER", "PARTITION", "EXISTS", "ANY", "ALL", "SOME"
    );

    private enum Kind {WORD, STRING, COMMENT, LINE_COMMENT, SYMBOL}

    private record Tok(Kind kind, String text) {
    }

    private SqlFormatter() {
    }

    public static String format(String sql) {
        return format(sql, DbDialects.generic());
    }

    public static String format(String sql, DbDialect dialect) {
        if (sql == null || sql.isBlank()) {
            return "";
        }
        DbDialect d = dialect == null ? DbDialects.generic() : dialect;
        Set<String> keywords = new HashSet<>(d.keywords());
        Set<String> functions = new HashSet<>(d.functions());
        List<Tok> tokens = tokenize(sql);
        StringBuilder out = new StringBuilder();
        int paren = 0;
        String prevWord = null;
        Kind prevKind = null;
        boolean atLineStart = true;
        for (int ti = 0; ti < tokens.size(); ti++) {
            Tok t = tokens.get(ti);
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
                boolean keyword = keywords.contains(upper);
                boolean function = functions.contains(upper)
                        && ti + 1 < tokens.size() && tokens.get(ti + 1).kind == Kind.SYMBOL
                        && "(".equals(tokens.get(ti + 1).text());
                String text = (keyword || function) ? upper : t.text();
                boolean shouldBreak = keyword && BREAK_BEFORE.contains(upper) && !atLineStart && paren == 0;
                if (shouldBreak && upper.equals("JOIN") && prevWord != null && JOIN_PREFIXES.contains(prevWord)) {
                    shouldBreak = false;
                }
                if (shouldBreak) {
                    newline(out);
                } else if (needsSpace(out, prevKind, prevWord, t)) {
                    space(out);
                }
                out.append(text);
                atLineStart = false;
                prevWord = (keyword || function) ? upper : null;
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
        return result.replaceAll("[ \\t]+\\n", "\n");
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
            if (c == '#' && i == 0) {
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
            if (c == '\'' || c == '"' || c == '`' || c == '[' || c == '$') {
                if (c == '$') {
                    int j = i + 1;
                    while (j < n && (Character.isLetterOrDigit(sql.charAt(j)) || sql.charAt(j) == '_')) {
                        j++;
                    }
                    if (j < n && sql.charAt(j) == '$') {
                        String tag = sql.substring(i, j + 1);
                        int end = sql.indexOf(tag, j + 1);
                        end = end < 0 ? n : end + tag.length();
                        tokens.add(new Tok(Kind.STRING, sql.substring(i, end)));
                        i = end;
                        continue;
                    }
                } else {
                    char close = c == '[' ? ']' : c;
                    int j = i + 1;
                    while (j < n) {
                        char ch = sql.charAt(j);
                        if (ch == close) {
                            if (j + 1 < n && sql.charAt(j + 1) == close) {
                                j += 2;
                                continue;
                            }
                            j++;
                            break;
                        }
                        if (ch == '\\' && c == '\'' && j + 1 < n) {
                            j += 2;
                            continue;
                        }
                        j++;
                    }
                    tokens.add(new Tok(Kind.STRING, sql.substring(i, j)));
                    i = j;
                    continue;
                }
            }
            if (Character.isLetterOrDigit(c) || c == '_') {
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
