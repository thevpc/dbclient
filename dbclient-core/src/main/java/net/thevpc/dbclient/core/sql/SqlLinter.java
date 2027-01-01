package net.thevpc.dbclient.core.sql;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fast, dialect-aware static checks over SQL scripts. The linter deliberately focuses on
 * high-signal issues that can be detected from the text alone (no server round-trip):
 * unbalanced parentheses/quotes/comments, risky DML without WHERE, SELECT *, trailing commas,
 * duplicate aliases, JOIN without ON, and common dialect mismatches.
 */
public final class SqlLinter {
    public enum Severity {
        ERROR, WARNING, INFO
    }

    public record Issue(Severity severity, int line, int column, String code, String message) {
        @Override
        public String toString() {
            return severity + " [" + code + "] line " + line + ":" + column + " - " + message;
        }
    }

    private SqlLinter() {
    }

    public static List<Issue> lint(String sql) {
        return lint(sql, DbDialects.generic());
    }

    public static List<Issue> lint(String sql, DbDialect dialect) {
        List<Issue> issues = new ArrayList<>();
        if (sql == null || sql.isBlank()) {
            return issues;
        }
        DbDialect d = dialect == null ? DbDialects.generic() : dialect;
        checkBalance(sql, issues);
        if (d.id().equals("sqlserver") && sql.matches("(?is).*\\blimit\\s+\\d+.*")) {
            issues.add(issue(sql, sql.toUpperCase(Locale.ROOT).indexOf("LIMIT"), Severity.ERROR, "dialect-limit",
                    "LIMIT is not supported by SQL Server; use TOP or OFFSET/FETCH instead."));
        }
        if ((d.id().equals("mysql") || d.id().equals("mariadb")) && sql.matches("(?is).*\\bfetch\\s+first\\s+.*")) {
            issues.add(issue(sql, sql.toUpperCase(Locale.ROOT).indexOf("FETCH"), Severity.WARNING, "dialect-fetch",
                    "FETCH FIRST is not supported by MySQL/MariaDB; use LIMIT instead."));
        }
        if (d.id().equals("postgresql") && sql.matches("(?is).*`[^`]+`.*")) {
            issues.add(issue(sql, sql.indexOf('`'), Severity.ERROR, "dialect-backtick",
                    "Backtick identifiers are not valid in PostgreSQL; use double quotes."));
        }
        for (SqlScriptSplitter.StatementSpan span : SqlScriptSplitter.scan(sql, d)) {
            checkStatement(span, sql, issues);
        }
        issues.sort(java.util.Comparator.comparingInt(Issue::line).thenComparingInt(Issue::column));
        return issues;
    }

    private static void checkBalance(String sql, List<Issue> issues) {
        boolean single = false;
        boolean dbl = false;
        boolean lineComment = false;
        boolean blockComment = false;
        int paren = 0;
        int openLine = 1;
        int openCol = 1;
        int line = 1;
        int col = 1;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            if (c == '\n') {
                line++;
                col = 1;
                lineComment = false;
                continue;
            }
            if (lineComment) {
                col++;
                continue;
            }
            if (blockComment) {
                if (c == '*' && next == '/') {
                    blockComment = false;
                    i++;
                    col += 2;
                    continue;
                }
                col++;
                continue;
            }
            if (single) {
                if (c == '\'' && next == '\'') {
                    i++;
                    col += 2;
                    continue;
                }
                if (c == '\'') {
                    single = false;
                }
                col++;
                continue;
            }
            if (dbl) {
                if (c == '"' && next == '"') {
                    i++;
                    col += 2;
                    continue;
                }
                if (c == '"') {
                    dbl = false;
                }
                col++;
                continue;
            }
            if (c == '-' && next == '-') {
                lineComment = true;
                i++;
                col += 2;
                continue;
            }
            if (c == '/' && next == '*') {
                blockComment = true;
                i++;
                col += 2;
                continue;
            }
            if (c == '\'') {
                single = true;
            } else if (c == '"') {
                dbl = true;
            } else if (c == '(') {
                if (paren == 0) {
                    openLine = line;
                    openCol = col;
                }
                paren++;
            } else if (c == ')') {
                paren--;
                if (paren < 0) {
                    issues.add(new Issue(Severity.ERROR, line, col, "unbalanced-paren",
                            "Unexpected ')' without a matching '('."));
                    paren = 0;
                }
            }
            col++;
        }
        if (single) {
            issues.add(new Issue(Severity.ERROR, line, col, "unterminated-string",
                    "Unterminated string literal."));
        }
        if (dbl) {
            issues.add(new Issue(Severity.ERROR, line, col, "unterminated-identifier",
                    "Unterminated quoted identifier."));
        }
        if (blockComment) {
            issues.add(new Issue(Severity.ERROR, line, col, "unterminated-comment",
                    "Unterminated block comment."));
        }
        if (paren > 0) {
            issues.add(new Issue(Severity.ERROR, openLine, openCol, "unbalanced-paren",
                    "Unclosed '(' (" + paren + " still open)."));
        }
    }

    private static void checkStatement(SqlScriptSplitter.StatementSpan span, String fullScript, List<Issue> issues) {
        String raw = span.sql();
        String code = maskCommentsAndStrings(raw);
        String trimmed = code.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        int offset = span.start();
        String upper = trimmed.toUpperCase(Locale.ROOT);
        String first = upper.split("\\s+", 2)[0];
        if (upper.startsWith("SELECT") || upper.startsWith("WITH")) {
            if (code.matches("(?is).*\\bSELECT\\s+\\*\\s+FROM\\b.*")) {
                issues.add(issueAt(fullScript, raw, code.indexOf("SELECT"), Severity.INFO, "select-star",
                        "SELECT * is fragile; list the columns you need explicitly."));
            }
            if (code.matches("(?is).*,\\s*FROM\\b.*")) {
                issues.add(issueAt(fullScript, raw, code.indexOf(",", Math.max(0, code.toUpperCase(Locale.ROOT).indexOf("SELECT"))),
                        Severity.ERROR, "trailing-comma", "Trailing comma before FROM."));
            }
            checkJoinWithoutCondition(code, raw, fullScript, issues);
            checkDuplicateAliases(code, raw, fullScript, issues);
        } else if (first.equals("UPDATE") || first.equals("DELETE")) {
            if (!code.matches("(?is).*\\bWHERE\\b.*") && !upper.startsWith("DELETE") || (upper.startsWith("DELETE") && !code.matches("(?is).*\\bWHERE\\b.*"))) {
                issues.add(issueAt(fullScript, raw, 0, Severity.WARNING, "dml-without-where",
                        "This " + first + " statement has no WHERE clause and will affect every row."));
            }
            if (first.equals("UPDATE") && !code.matches("(?is).*\\bSET\\b.*")) {
                issues.add(issueAt(fullScript, raw, 0, Severity.ERROR, "update-without-set",
                        "UPDATE statement is missing a SET clause."));
            }
        } else if (first.equals("INSERT") && !code.matches("(?is).*\\bVALUES\\b.*") && !code.matches("(?is).*\\bSELECT\\b.*") && !code.matches("(?is).*\\bDEFAULT\\s+VALUES\\b.*")) {
            issues.add(issueAt(fullScript, raw, 0, Severity.WARNING, "insert-without-values",
                    "INSERT statement has no VALUES or SELECT source."));
        }
        // unclosed dollar quote for PostgreSQL
        if (raw.indexOf("$$") >= 0 && (raw.split("\\$\\$", -1).length % 2) == 0) {
            issues.add(issueAt(fullScript, raw, raw.indexOf("$$"), Severity.ERROR, "dollar-quote",
                    "Unterminated dollar-quoted string."));
        }
        int lineStarts = offset;
        if (trimmed.startsWith("--")) {
            // already handled by splitter; nothing else
        }
    }

    private static void checkJoinWithoutCondition(String code, String raw, String fullScript, List<Issue> issues) {
        String upper = code.toUpperCase(Locale.ROOT);
        int idx = 0;
        while (true) {
            int join = upper.indexOf(" JOIN ", idx);
            if (join < 0) {
                break;
            }
            int after = join + 6;
            int nextClause = nextKeyword(upper, after, new String[]{"JOIN", "WHERE", "GROUP", "ORDER", "HAVING", "LIMIT", "UNION", "OFFSET", "FETCH"});
            String segment = upper.substring(after, nextClause < 0 ? upper.length() : nextClause);
            String keyword = upper.substring(join + 1, join + 5);
            if (!keyword.equals("CROSS") && !segment.contains(" ON ") && !segment.contains(" USING(")
                    && !segment.contains(" USING (") && !segment.contains(" NATURAL")) {
                issues.add(issueAt(fullScript, raw, Math.min(join, Math.max(0, raw.length() - 1)), Severity.WARNING, "join-without-on",
                        "JOIN appears without an ON/USING condition."));
            }
            idx = after;
        }
    }

    private static int nextKeyword(String upper, int from, String[] keywords) {
        int best = -1;
        for (String keyword : keywords) {
            int p = upper.indexOf(" " + keyword, from);
            if (p >= 0 && (best < 0 || p < best)) {
                best = p;
            }
        }
        return best;
    }

    private static void checkDuplicateAliases(String code, String raw, String fullScript, List<Issue> issues) {
        java.util.Map<String, Integer> aliases = new java.util.HashMap<>();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)\\b(?:FROM|JOIN)\\s+([A-Za-z_][A-Za-z0-9_$.]*)(?:\\s+(?:AS\\s+)?([A-Za-z_][A-Za-z0-9_]*))?")
                .matcher(code);
        while (m.find()) {
            String alias = m.group(2);
            if (alias == null) {
                String table = m.group(1);
                int dot = table.lastIndexOf('.');
                alias = dot >= 0 ? table.substring(dot + 1) : table;
            }
            String lower = alias.toLowerCase(Locale.ROOT);
            if (RESERVED.contains(lower.toUpperCase(Locale.ROOT))) {
                continue;
            }
            Integer prev = aliases.putIfAbsent(lower, m.start(2) >= 0 ? m.start(2) : m.start(1));
            if (prev != null) {
                issues.add(issueAt(fullScript, raw, prev, Severity.WARNING, "duplicate-alias",
                        "Alias/table name '" + alias + "' is used more than once in the same statement."));
            }
        }
    }

    private static final java.util.Set<String> RESERVED = java.util.Set.of(
            "WHERE", "ON", "USING", "JOIN", "LEFT", "RIGHT", "FULL", "INNER", "OUTER", "CROSS",
            "NATURAL", "GROUP", "ORDER", "HAVING", "LIMIT", "OFFSET", "UNION", "SET", "VALUES",
            "RETURNING", "AND", "OR", "SELECT", "INSERT", "UPDATE", "DELETE", "LATERAL", "FETCH");

    private static String maskCommentsAndStrings(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        boolean single = false;
        boolean dbl = false;
        boolean line = false;
        boolean block = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            if (c == '\n') {
                line = false;
                out.append(c);
                continue;
            }
            if (line) {
                out.append(' ');
                continue;
            }
            if (block) {
                if (c == '*' && next == '/') {
                    block = false;
                    i++;
                    out.append("  ");
                } else {
                    out.append(c == '\n' ? '\n' : ' ');
                }
                continue;
            }
            if (single) {
                if (c == '\'' && next == '\'') {
                    i++;
                    out.append("  ");
                    continue;
                }
                if (c == '\'') {
                    single = false;
                }
                out.append(' ');
                continue;
            }
            if (dbl) {
                if (c == '"' && next == '"') {
                    i++;
                    out.append("  ");
                    continue;
                }
                if (c == '"') {
                    dbl = false;
                }
                out.append(' ');
                continue;
            }
            if (c == '-' && next == '-') {
                line = true;
                i++;
                out.append("  ");
                continue;
            }
            if (c == '/' && next == '*') {
                block = true;
                i++;
                out.append("  ");
                continue;
            }
            if (c == '\'') {
                single = true;
                out.append(' ');
                continue;
            }
            if (c == '"') {
                dbl = true;
                out.append(' ');
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    private static Issue issue(String sql, int offset, Severity severity, String code, String message) {
        if (offset < 0) {
            offset = 0;
        }
        int line = 1;
        int col = 1;
        for (int i = 0; i < offset && i < sql.length(); i++) {
            if (sql.charAt(i) == '\n') {
                line++;
                col = 1;
            } else {
                col++;
            }
        }
        return new Issue(severity, line, col, code, message);
    }

    private static Issue issueAt(String fullScript, String raw, int rawOffset, Severity severity, String code, String message) {
        int scriptOffset = fullScript.indexOf(raw);
        if (scriptOffset < 0 || rawOffset < 0) {
            return issue(fullScript, Math.max(0, scriptOffset), severity, code, message);
        }
        return issue(fullScript, scriptOffset + rawOffset, severity, code, message);
    }
}
