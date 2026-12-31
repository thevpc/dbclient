package net.thevpc.dbclient.core.sql;

import java.util.ArrayList;
import java.util.List;

/** Splits a SQL script into individual statements, respecting strings, comments and dollar quotes. */
public final class SqlScriptSplitter {
    private SqlScriptSplitter() {
    }

    public static List<String> split(String script) {
        List<String> out = new ArrayList<>();
        if (script == null || script.isBlank()) {
            return out;
        }
        StringBuilder current = new StringBuilder();
        boolean hasCode = false;
        int n = script.length();
        int i = 0;
        while (i < n) {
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
            if (c == '\'' || c == '"' || c == '`') {
                char quote = c;
                int j = i + 1;
                while (j < n) {
                    char d = script.charAt(j);
                    if (d == quote) {
                        if (j + 1 < n && script.charAt(j + 1) == quote) {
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
                    current.append(script, i, end);
                    hasCode = true;
                    i = end;
                    continue;
                }
            }
            if (c == ';') {
                if (hasCode) {
                    String stmt = current.toString().trim();
                    if (!stmt.isEmpty()) {
                        out.add(stmt);
                    }
                }
                current.setLength(0);
                hasCode = false;
                i++;
                continue;
            }
            if (!Character.isWhitespace(c)) {
                hasCode = true;
            }
            current.append(c);
            i++;
        }
        if (hasCode) {
            String stmt = current.toString().trim();
            if (!stmt.isEmpty()) {
                out.add(stmt);
            }
        }
        return out;
    }
}
