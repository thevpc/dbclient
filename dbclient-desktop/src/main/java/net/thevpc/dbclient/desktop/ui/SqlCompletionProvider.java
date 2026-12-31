package net.thevpc.dbclient.desktop.ui;

import org.fife.ui.autocomplete.BasicCompletion;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.DefaultCompletionProvider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** SQL completion provider: keywords, functions and schema tables/columns. */
public final class SqlCompletionProvider extends DefaultCompletionProvider {
    private static final String[] KEYWORDS = {
            "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
            "CREATE", "TABLE", "VIEW", "INDEX", "ALTER", "DROP", "TRUNCATE", "JOIN", "LEFT",
            "RIGHT", "FULL", "INNER", "OUTER", "CROSS", "ON", "GROUP", "BY", "ORDER", "HAVING",
            "LIMIT", "OFFSET", "UNION", "ALL", "DISTINCT", "AS", "AND", "OR", "NOT", "NULL", "IS",
            "IN", "EXISTS", "BETWEEN", "LIKE", "CASE", "WHEN", "THEN", "ELSE", "END", "PRIMARY",
            "KEY", "FOREIGN", "REFERENCES", "DEFAULT", "CONSTRAINT", "UNIQUE", "CHECK", "WITH",
            "RECURSIVE", "ASC", "DESC", "RETURNING", "USING", "INTERSECT", "EXCEPT", "PRAGMA",
            "EXPLAIN", "BEGIN", "COMMIT", "ROLLBACK", "TRANSACTION", "CASCADE", "RESTRICT",
            "IF", "REPLACE", "TOP", "FETCH", "FIRST", "NEXT", "ROWS", "ONLY", "OVER", "PARTITION"
    };
    private static final String[] FUNCTIONS = {
            "COUNT", "SUM", "AVG", "MIN", "MAX", "COALESCE", "NULLIF", "LOWER", "UPPER", "LENGTH",
            "SUBSTRING", "TRIM", "CONCAT", "ROUND", "ABS", "FLOOR", "CEIL", "NOW", "CURRENT_DATE",
            "CURRENT_TIME", "CURRENT_TIMESTAMP", "CAST", "CONVERT"
    };

    private List<Completion> base = List.of();
    private Set<String> schemaTables = new LinkedHashSet<>();
    private Set<String> schemaColumns = new LinkedHashSet<>();

    public SqlCompletionProvider() {
        clear();
        List<Completion> list = new ArrayList<>();
        for (String k : KEYWORDS) {
            list.add(new BasicCompletion(this, k, "SQL keyword"));
        }
        for (String f : FUNCTIONS) {
            list.add(new BasicCompletion(this, f, "SQL function"));
        }
        base = List.copyOf(list);
        completions.clear();
        completions.addAll(base);
    }

    public synchronized void setSchemaItems(Collection<String> tables, Collection<String> columns) {
        schemaTables = new LinkedHashSet<>(tables == null ? List.of() : tables);
        schemaColumns = new LinkedHashSet<>(columns == null ? List.of() : columns);
        List<Completion> list = new ArrayList<>(base);
        for (String t : schemaTables) {
            list.add(new BasicCompletion(this, t, "Table / view"));
        }
        for (String c : schemaColumns) {
            list.add(new BasicCompletion(this, c, "Column"));
        }
        completions.clear();
        completions.addAll(list);
    }

    public synchronized void clearSchemaItems() {
        setSchemaItems(List.of(), List.of());
    }
}
