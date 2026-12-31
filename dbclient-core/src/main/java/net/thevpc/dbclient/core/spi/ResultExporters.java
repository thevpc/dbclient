package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.temporal.TemporalAccessor;
import java.util.Base64;
import java.util.List;

/** Built-in result exporters (CSV, TSV, JSON, SQL INSERT). */
public final class ResultExporters {
    private ResultExporters() {
    }

    public static List<DbResultExporter> builtins() {
        return List.of(new CsvExporter("csv", "CSV (comma separated)", "csv", ","),
                new CsvExporter("tsv", "TSV (tab separated)", "tsv", "\t"),
                new JsonExporter(), new SqlInsertExporter());
    }

    private static final class CsvExporter implements DbResultExporter {
        private final String id;
        private final String label;
        private final String ext;
        private final String sep;

        private CsvExporter(String id, String label, String ext, String sep) {
            this.id = id;
            this.label = label;
            this.ext = ext;
            this.sep = sep;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String label() {
            return label;
        }

        @Override
        public String fileExtension() {
            return ext;
        }

        @Override
        public int order() {
            return 10;
        }

        @Override
        public void export(QueryResultSet result, Path target) throws IOException {
            try (BufferedWriter w = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
                List<ResultColumn> cols = result.columns();
                for (int c = 0; c < cols.size(); c++) {
                    if (c > 0) {
                        w.write(sep);
                    }
                    w.write(csv(cols.get(c).label(), sep));
                }
                w.write("\n");
                for (Object[] row : result.rows()) {
                    for (int c = 0; c < cols.size(); c++) {
                        if (c > 0) {
                            w.write(sep);
                        }
                        Object v = c < row.length ? row[c] : null;
                        w.write(csv(valueText(v), sep));
                    }
                    w.write("\n");
                }
            }
        }
    }

    private static final class JsonExporter implements DbResultExporter {
        @Override
        public String id() {
            return "json";
        }

        @Override
        public String label() {
            return "JSON array";
        }

        @Override
        public String fileExtension() {
            return "json";
        }

        @Override
        public int order() {
            return 30;
        }

        @Override
        public void export(QueryResultSet result, Path target) throws IOException {
            List<ResultColumn> cols = result.columns();
            StringBuilder sb = new StringBuilder();
            sb.append("[\n");
            for (int r = 0; r < result.rows().size(); r++) {
                Object[] row = result.rows().get(r);
                sb.append("  {");
                for (int c = 0; c < cols.size(); c++) {
                    if (c > 0) {
                        sb.append(", ");
                    }
                    sb.append(json(cols.get(c).label())).append(": ");
                    Object v = c < row.length ? row[c] : null;
                    if (v == null) {
                        sb.append("null");
                    } else if (v instanceof Number || v instanceof Boolean) {
                        sb.append(v);
                    } else if (v instanceof byte[] bytes) {
                        sb.append(json(Base64.getEncoder().encodeToString(bytes)));
                    } else {
                        sb.append(json(valueText(v)));
                    }
                }
                sb.append("}");
                if (r + 1 < result.rows().size()) {
                    sb.append(',');
                }
                sb.append('\n');
            }
            sb.append("]\n");
            Files.writeString(target, sb.toString(), StandardCharsets.UTF_8);
        }
    }

    private static final class SqlInsertExporter implements DbResultExporter {
        @Override
        public String id() {
            return "sql";
        }

        @Override
        public String label() {
            return "SQL INSERT statements";
        }

        @Override
        public String fileExtension() {
            return "sql";
        }

        @Override
        public int order() {
            return 40;
        }

        @Override
        public void export(QueryResultSet result, Path target) throws IOException {
            List<ResultColumn> cols = result.columns();
            String table = cols.isEmpty() || cols.get(0).tableName() == null || cols.get(0).tableName().isBlank()
                    ? "result_rows" : cols.get(0).tableName();
            StringBuilder sb = new StringBuilder();
            for (Object[] row : result.rows()) {
                sb.append("INSERT INTO ").append(table).append(" (");
                for (int c = 0; c < cols.size(); c++) {
                    if (c > 0) {
                        sb.append(", ");
                    }
                    sb.append(cols.get(c).name());
                }
                sb.append(") VALUES (");
                for (int c = 0; c < cols.size(); c++) {
                    if (c > 0) {
                        sb.append(", ");
                    }
                    Object v = c < row.length ? row[c] : null;
                    sb.append(sqlValue(v));
                }
                sb.append(");\n");
            }
            Files.writeString(target, sb.toString(), StandardCharsets.UTF_8);
        }
    }

    private static String valueText(Object v) {
        if (v == null) {
            return "";
        }
        if (v instanceof byte[] bytes) {
            return "0x" + hex(bytes);
        }
        if (v instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime().toString().replace('T', ' ');
        }
        if (v instanceof java.sql.Date d) {
            return d.toLocalDate().toString();
        }
        if (v instanceof java.sql.Time t) {
            return t.toLocalTime().toString();
        }
        if (v instanceof TemporalAccessor) {
            return v.toString();
        }
        return String.valueOf(v);
    }

    private static String csv(String s, String sep) {
        if (s == null) {
            return "";
        }
        boolean quote = s.contains(sep) || s.contains("\"") || s.contains("\n") || s.contains("\r");
        if (!quote) {
            return s;
        }
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private static String json(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    private static String sqlValue(Object v) {
        if (v == null) {
            return "NULL";
        }
        if (v instanceof Number || v instanceof Boolean) {
            return String.valueOf(v);
        }
        if (v instanceof byte[] bytes) {
            return "X'" + hex(bytes) + "'";
        }
        return "'" + valueText(v).replace("'", "''") + "'";
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02X", b));
        }
        return sb.toString();
    }
}
