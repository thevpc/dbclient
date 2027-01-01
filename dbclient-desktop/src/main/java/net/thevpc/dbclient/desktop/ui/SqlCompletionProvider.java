package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.sql.DbDialect;
import net.thevpc.dbclient.core.sql.DbDialects;
import org.fife.ui.autocomplete.BasicCompletion;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.DefaultCompletionProvider;

import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DB-aware SQL completion provider: dialects supply keywords/functions; metadata supplies
 * schemas/tables/columns; the current statement text supplies table aliases and clause context.
 */
public final class SqlCompletionProvider extends DefaultCompletionProvider {
    public record TableDef(String schema, String name, List<String> columns) {
    }

    private static final Pattern TABLE_REF = Pattern.compile(
            "(?i)\\b(FROM|JOIN|UPDATE|INTO)\\s+([`\"\\[]?[A-Za-z0-9_$]+[`\"\\]]?(?:\\s*\\.\\s*[`\"\\[]?[A-Za-z0-9_$]+[`\"\\]]?)?)"
                    + "(?:\\s+(?:AS\\s+)?([`\"\\[]?[A-Za-z0-9_$]+[`\"\\]]?))?");
    private static final Pattern TRAILING_IDENT = Pattern.compile("([`\"\\[]?)([A-Za-z0-9_$]+)[`\"\\]]?$");
    private static final Set<String> NOT_ALIAS = Set.of(
            "WHERE", "ON", "USING", "JOIN", "LEFT", "RIGHT", "FULL", "INNER", "OUTER", "CROSS",
            "NATURAL", "GROUP", "ORDER", "HAVING", "LIMIT", "OFFSET", "UNION", "SET", "VALUES",
            "RETURNING", "INTO", "FROM", "AND", "OR", "SELECT", "INSERT", "UPDATE", "DELETE",
            "CREATE", "ALTER", "DROP", "TABLE", "VIEW", "AS", "WITH", "LATERAL", "FETCH", "FOR",
            "CONNECT", "START", "EXPLAIN"
    );
    private static final Set<String> TABLE_CONTEXT = Set.of(
            "FROM", "JOIN", "INTO", "UPDATE", "TABLE", "VIEW", "TRUNCATE", "DESCRIBE", "DESC", "EXPLAIN"
    );

    private volatile DbDialect dialect = DbDialects.generic();
    private volatile List<TableDef> tables = List.of();

    public void setMetadata(DbDialect dialect, List<TableDef> tables) {
        this.dialect = dialect == null ? DbDialects.generic() : dialect;
        this.tables = tables == null ? List.of() : List.copyOf(tables);
    }

    public void clearSchemaItems() {
        this.tables = List.of();
    }

    public DbDialect dialect() {
        return dialect;
    }

    @Override
    protected boolean isValidChar(char ch) {
        return Character.isLetterOrDigit(ch) || ch == '_' || ch == '$';
    }

    @Override
    protected List<Completion> getCompletionsImpl(JTextComponent comp) {
        List<Completion> result = new ArrayList<>();
        String text;
        try {
            text = comp.getDocument().getText(0, comp.getCaretPosition());
        } catch (BadLocationException e) {
            return result;
        }
        String typed = getAlreadyEnteredText(comp);
        String before = typed.isEmpty() ? text : text.substring(0, Math.max(0, text.length() - typed.length()));
        String stmt = currentStatement(before);

        String prefix = trailingObjectPrefix(before);
        if (prefix != null) {
            addPrefixCompletions(result, prefix, typed, stmt);
            return result;
        }

        Map<String, TableDef> scoped = referencedTables(stmt);
        boolean tableContext = isTableContext(before);
        if (tableContext) {
            addTableCompletions(result, typed);
            return result;
        }

        Set<String> seen = new LinkedHashSet<>();
        if (scoped.isEmpty()) {
            addWords(result, seen, dialect.keywords(), "SQL keyword", typed);
            addWords(result, seen, dialect.functions(), "SQL function", typed);
            addTableCompletions(result, seen, typed);
        } else {
            addWords(result, seen, dialect.keywords(), "SQL keyword", typed);
            addWords(result, seen, dialect.functions(), "SQL function", typed);
            Set<String> cols = new LinkedHashSet<>();
            for (TableDef td : new LinkedHashSet<>(scoped.values())) {
                for (String c : td.columns()) {
                    cols.add(c);
                }
            }
            for (String c : cols) {
                add(result, seen, c, "Column", typed);
            }
        }
        return result;
    }

    private String currentStatement(String text) {
        int idx = lastTopLevelSemicolon(text);
        return idx >= 0 ? text.substring(idx + 1) : text;
    }

    private int lastTopLevelSemicolon(String text) {
        boolean single = false;
        boolean dbl = false;
        boolean line = false;
        int result = -1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (line) {
                if (c == '\n') {
                    line = false;
                }
                continue;
            }
            if (single) {
                if (c == '\'') {
                    single = false;
                }
                continue;
            }
            if (dbl) {
                if (c == '"') {
                    dbl = false;
                }
                continue;
            }
            if (c == '-' && i + 1 < text.length() && text.charAt(i + 1) == '-') {
                line = true;
                i++;
            } else if (c == '\'') {
                single = true;
            } else if (c == '"') {
                dbl = true;
            } else if (c == ';') {
                result = i;
            }
        }
        return result;
    }

    private boolean isTableContext(String before) {
        String trimmed = before.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("--[^\\n]*", " ").trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        if (trimmed.endsWith(",")) {
            return Pattern.compile("(?is)\\b(FROM|JOIN)\\b[^;]*,\\s*$").matcher(trimmed).find();
        }
        Matcher m = Pattern.compile("([A-Za-z]+)\\s*$").matcher(trimmed);
        if (!m.find()) {
            return false;
        }
        return TABLE_CONTEXT.contains(m.group(1).toUpperCase(Locale.ROOT));
    }

    private String trailingObjectPrefix(String before) {
        if (!before.endsWith(".")) {
            String t = before.replaceAll("[`\"\\]]+$", "").trim();
            if (!t.endsWith(".")) {
                return null;
            }
            before = t;
        }
        String left = before.substring(0, before.length() - 1).stripTrailing();
        Matcher m = TRAILING_IDENT.matcher(left);
        if (!m.find()) {
            return null;
        }
        return m.group(2);
    }

    private void addPrefixCompletions(List<Completion> result, String prefix, String typed, String stmt) {
        String p = prefix.toLowerCase(Locale.ROOT);
        Map<String, TableDef> aliases = new LinkedHashMap<>();
        for (TableDef td : tables) {
            if (td.name() != null) {
                aliases.putIfAbsent(td.name().toLowerCase(Locale.ROOT), td);
            }
            if (td.schema() != null && !td.schema().isBlank()) {
                aliases.putIfAbsent((td.schema() + "." + td.name()).toLowerCase(Locale.ROOT), td);
            }
        }
        // also resolve aliases from the current statement
        for (Map.Entry<String, TableDef> e : parseAliases(stmt).entrySet()) {
            aliases.putIfAbsent(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
        }
        TableDef direct = aliases.get(p);
        Set<String> seen = new LinkedHashSet<>();
        if (direct != null) {
            for (String c : direct.columns()) {
                add(result, seen, c, "Column of " + direct.name(), typed);
            }
            return;
        }
        // schema prefix -> tables of that schema
        for (TableDef td : tables) {
            if (td.schema() != null && td.schema().equalsIgnoreCase(prefix)) {
                add(result, seen, td.name(), "Table in " + td.schema(), typed);
                if (seen.size() > 250) {
                    break;
                }
            }
        }
    }

    private Map<String, TableDef> referencedTables(String stmt) {
        Map<String, TableDef> map = parseAliases(stmt);
        return map;
    }

    private Map<String, TableDef> parseAliases(String stmt) {
        Map<String, TableDef> out = new LinkedHashMap<>();
        if (stmt == null || stmt.isBlank()) {
            return out;
        }
        Map<String, TableDef> ctes = parseCtes(stmt);
        Matcher m = TABLE_REF.matcher(stmt);
        while (m.find()) {
            String tableToken = unquote(m.group(2));
            String aliasToken = m.group(3) == null ? null : unquote(m.group(3));
            if (aliasToken != null && NOT_ALIAS.contains(aliasToken.toUpperCase(Locale.ROOT))) {
                aliasToken = null;
            }
            TableDef td = findTable(tableToken);
            if (td == null) {
                String norm = tableToken.toLowerCase(Locale.ROOT);
                td = ctes.get(norm.contains(".") ? norm.substring(norm.lastIndexOf('.') + 1) : norm);
            }
            if (td == null) {
                continue;
            }
            out.putIfAbsent(td.name(), td);
            if (aliasToken != null) {
                out.put(aliasToken, td);
            }
        }
        return out;
    }

    private Map<String, TableDef> parseCtes(String stmt) {
        Map<String, TableDef> out = new LinkedHashMap<>();
        Matcher m = Pattern.compile("(?is)(?:\\bWITH\\b|,)\\s*([A-Za-z_][A-Za-z0-9_$]*)\\s*(?:\\([^)]*\\))?\\s+AS\\s*\\(")
                .matcher(stmt);
        while (m.find()) {
            String name = m.group(1);
            int start = m.end();
            int depth = 1;
            int i = start;
            while (i < stmt.length() && depth > 0) {
                char c = stmt.charAt(i);
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                }
                i++;
            }
            String body = i > start ? stmt.substring(start, i - 1) : "";
            List<String> cols = new ArrayList<>();
            Matcher sm = Pattern.compile("(?is)^\\s*SELECT\\s+(.*?)\\s+FROM\\b").matcher(body);
            if (sm.find()) {
                String selectList = sm.group(1);
                for (String part : selectList.split(",")) {
                    String p = part.trim();
                    int as = p.toUpperCase(Locale.ROOT).lastIndexOf(" AS ");
                    if (as > 0) {
                        cols.add(p.substring(as + 4).trim().replaceAll("[`\"\\[\\]]", ""));
                    } else {
                        String[] bits = p.split("\\s+");
                        String col = bits[bits.length - 1].replaceAll("[`\"\\[\\]]", "");
                        int dot = col.lastIndexOf('.');
                        if (dot >= 0) {
                            col = col.substring(dot + 1);
                        }
                        if (col.matches("[A-Za-z_][A-Za-z0-9_$]*")) {
                            cols.add(col);
                        }
                    }
                }
            }
            out.put(name.toLowerCase(Locale.ROOT), new TableDef(null, name, List.copyOf(cols)));
        }
        return out;
    }

    private TableDef findTable(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String norm = token.toLowerCase(Locale.ROOT);
        String last = norm.contains(".") ? norm.substring(norm.lastIndexOf('.') + 1) : norm;
        for (TableDef td : tables) {
            if (td.name() != null && td.name().equalsIgnoreCase(last)
                    && (!norm.contains(".") || (td.schema() != null
                    && norm.equals((td.schema() + "." + td.name()).toLowerCase(Locale.ROOT))))) {
                return td;
            }
        }
        for (TableDef td : tables) {
            if (td.name() != null && td.name().equalsIgnoreCase(last)) {
                return td;
            }
        }
        return null;
    }

    private static String unquote(String s) {
        if (s == null) {
            return null;
        }
        String v = s.trim();
        if (v.length() >= 2) {
            char a = v.charAt(0);
            char b = v.charAt(v.length() - 1);
            if ((a == '"' && b == '"') || (a == '`' && b == '`') || (a == '[' && b == ']')) {
                return v.substring(1, v.length() - 1).trim();
            }
        }
        return v;
    }

    private void addTableCompletions(List<Completion> result, String typed) {
        addTableCompletions(result, new LinkedHashSet<>(), typed);
    }

    private void addTableCompletions(List<Completion> result, Set<String> seen, String typed) {
        for (TableDef td : tables) {
            add(result, seen, td.name(), "Table / view", typed);
            if (td.schema() != null && !td.schema().isBlank()) {
                add(result, seen, td.schema() + "." + td.name(), "Table / view", typed);
            }
            if (result.size() > 400) {
                break;
            }
        }
    }

    private void addWords(List<Completion> result, Set<String> seen, List<String> words, String desc, String typed) {
        for (String w : words) {
            add(result, seen, w, desc, typed);
        }
    }

    private void add(List<Completion> result, Set<String> seen, String name, String desc, String typed) {
        if (name == null || name.isBlank()) {
            return;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (!seen.add(lower)) {
            return;
        }
        if (typed != null && !typed.isEmpty() && !lower.startsWith(typed.toLowerCase(Locale.ROOT))) {
            return;
        }
        result.add(new BasicCompletion(this, name, desc));
    }
}
