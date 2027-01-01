package net.thevpc.dbclient.core.sql;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Splits a SQL script into individual statements, respecting strings, quoted identifiers,
 * line/block comments, PostgreSQL dollar quotes, SQL Server GO batches and MySQL DELIMITER
 * directives according to the active {@link DbDialect}.
 */
public final class SqlScriptSplitter {
    public record StatementSpan(String sql, int start, int end) {
    }

    private SqlScriptSplitter() {
    }

    public static List<String> split(String script) {
        return split(script, DbDialects.generic());
    }

    public static List<String> split(String script, DbDialect dialect) {
        List<String> out = new ArrayList<>();
        for (StatementSpan span : scan(script, dialect)) {
            out.add(span.sql());
        }
        return out;
    }

    /** Returns the statement span containing (or nearest before) the caret offset. */
    public static StatementSpan statementAt(String script, int caret, DbDialect dialect) {
        List<StatementSpan> spans = scan(script, dialect);
        if (spans.isEmpty()) {
            return null;
        }
        for (StatementSpan span : spans) {
            if (caret >= span.start() && caret <= span.end()) {
                return span;
            }
        }
        StatementSpan best = spans.get(0);
        for (StatementSpan span : spans) {
            if (span.end() <= caret) {
                best = span;
            }
        }
        return best;
    }

    public static List<StatementSpan> scan(String script, DbDialect dialect) {
        List<StatementSpan> out = new ArrayList<>();
        if (script == null || script.isBlank()) {
            return out;
        }
        DbDialect d = dialect == null ? DbDialects.generic() : dialect;
        String delimiter = ";";
        StringBuilder current = new StringBuilder();
        boolean hasCode = false;
        int statementRawStart = -1;
        int n = script.length();
        int i = 0;
        while (i < n) {
            boolean atLineStart = i == 0 || script.charAt(i - 1) == '\n';
            if (atLineStart) {
                int lineEnd = script.indexOf('\n', i);
                if (lineEnd < 0) {
                    lineEnd = n;
                }
                String line = script.substring(i, lineEnd).trim();
                if (d.supportsDelimiterDirective() && line.regionMatches(true, 0, "DELIMITER", 0, 9)
                        && (line.length() == 9 || Character.isWhitespace(line.charAt(9)))) {
                    String rest = line.substring(9).trim();
                    if (!rest.isEmpty()) {
                        delimiter = rest;
                    }
                    i = lineEnd < n ? lineEnd + 1 : n;
                    continue;
                }
                if (d.supportsGoBatch() && isGoLine(line)) {
                    if (hasCode) {
                        addSpan(out, script, current, statementRawStart, i);
                    }
                    current.setLength(0);
                    hasCode = false;
                    statementRawStart = -1;
                    i = lineEnd < n ? lineEnd + 1 : n;
                    continue;
                }
            }
            char c = script.charAt(i);
            if (c == '-' && i + 1 < n && script.charAt(i + 1) == '-') {
                int end = script.indexOf('\n', i);
                if (end < 0) {
                    end = n;
                }
                current.append(script, i, end);
                i = end;
                continue;
            }
            if (c == '#') {
                int end = script.indexOf('\n', i);
                if (end < 0) {
                    end = n;
                }
                current.append(script, i, end);
                i = end;
                continue;
            }
            if (c == '/' && i + 1 < n && script.charAt(i + 1) == '*') {
                int end = script.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                current.append(script, i, end);
                i = end;
                continue;
            }
            if (c == '\'' || c == '"' || c == '`' || (c == '[' && d.quoteOpen() == '[')) {
                char close = c == '[' ? ']' : c;
                int j = i + 1;
                while (j < n) {
                    char ch = script.charAt(j);
                    if (ch == close) {
                        if (j + 1 < n && script.charAt(j + 1) == close) {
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
                if (!hasCode) {
                    statementRawStart = i;
                }
                current.append(script, i, j);
                hasCode = true;
                i = j;
                continue;
            }
            if (c == '$') {
                int j = i + 1;
                while (j < n && (Character.isLetterOrDigit(script.charAt(j)) || script.charAt(j) == '_')) {
                    j++;
                }
                if (j < n && script.charAt(j) == '$') {
                    String tag = script.substring(i, j + 1);
                    int end = script.indexOf(tag, j + 1);
                    end = end < 0 ? n : end + tag.length();
                    if (!hasCode) {
                        statementRawStart = i;
                    }
                    current.append(script, i, end);
                    hasCode = true;
                    i = end;
                    continue;
                }
            }
            if (!delimiter.isEmpty() && script.startsWith(delimiter, i)) {
                if (hasCode) {
                    addSpan(out, script, current, statementRawStart, i);
                }
                current.setLength(0);
                hasCode = false;
                statementRawStart = -1;
                i += delimiter.length();
                continue;
            }
            if (!Character.isWhitespace(c)) {
                if (!hasCode) {
                    statementRawStart = i;
                }
                hasCode = true;
            }
            current.append(c);
            i++;
        }
        if (hasCode) {
            addSpan(out, script, current, statementRawStart, n);
        }
        return out;
    }

    private static boolean isGoLine(String line) {
        if (line.length() < 2 || !line.regionMatches(true, 0, "GO", 0, 2)) {
            return false;
        }
        if (line.length() == 2) {
            return true;
        }
        if (!Character.isWhitespace(line.charAt(2))) {
            return false;
        }
        String rest = line.substring(3).trim();
        return rest.isEmpty() || rest.chars().allMatch(Character::isDigit);
    }

    private static void addSpan(List<StatementSpan> out, String script, StringBuilder current,
                                int rawStart, int rawEnd) {
        String stmt = current.toString().trim();
        if (stmt.isEmpty()) {
            return;
        }
        int start = Math.max(0, rawStart);
        int end = Math.min(script.length(), rawEnd);
        // trim leading whitespace/comments? keep span boundaries aligned with real statement text
        int idx = script.indexOf(stmt, start);
        if (idx >= 0 && idx < end + 1) {
            start = idx;
            end = idx + stmt.length();
        }
        out.add(new StatementSpan(stmt, start, Math.max(start, end)));
    }
}
