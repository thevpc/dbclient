package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import net.thevpc.nuts.elem.NArrayElementBuilder;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementFormatter;
import net.thevpc.nuts.elem.NElementWriter;
import net.thevpc.nuts.elem.NObjectElementBuilder;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.temporal.TemporalAccessor;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Built-in result exporters (CSV, TSV, JSON, SQL INSERT). */
public final class ResultExporters {
    private ResultExporters() {
    }

    public static List<DbResultExporter> builtins() {
        return List.of(new CsvExporter("csv", "CSV (comma separated)", "csv", ","),
                new CsvExporter("tsv", "TSV (tab separated)", "tsv", "\t"),
                new JsonExporter(), new XmlExporter(), new TsonExporter(), new SqlInsertExporter());
    }

    /** Resolves the text encoding option ({@code encoding}) or defaults to UTF-8. */
    public static Charset charset(Map<String, Object> options) {
        Object enc = options == null ? null : options.get("encoding");
        if (enc == null || enc.toString().isBlank()) {
            return StandardCharsets.UTF_8;
        }
        return Charset.forName(enc.toString().trim());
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
            export(result, target, java.util.Map.of());
        }

        @Override
        public void export(QueryResultSet result, Path target, java.util.Map<String, Object> options) throws IOException {
            String separator = options != null && options.get("delimiter") instanceof String d && !d.isEmpty()
                    ? d : sep;
            boolean includeHeader = !(options != null && options.get("includeHeader") instanceof Boolean b && !b);
            String nullText = options != null && options.get("nullText") instanceof String nt ? nt : "";
            try (BufferedWriter w = Files.newBufferedWriter(target, charset(options))) {
                List<ResultColumn> cols = result.columns();
                if (includeHeader) {
                    for (int c = 0; c < cols.size(); c++) {
                        if (c > 0) {
                            w.write(separator);
                        }
                        w.write(csv(cols.get(c).label(), separator));
                    }
                    w.write("\n");
                }
                for (Object[] row : result.rows()) {
                    for (int c = 0; c < cols.size(); c++) {
                        if (c > 0) {
                            w.write(separator);
                        }
                        Object v = c < row.length ? row[c] : null;
                        w.write(csv(v == null ? nullText : valueText(v), separator));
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
            export(result, target, Map.of());
        }

        @Override
        public void export(QueryResultSet result, Path target, Map<String, Object> options) throws IOException {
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
            Files.writeString(target, sb.toString(), charset(options));
        }
    }

    private static final class XmlExporter implements DbResultExporter {
        @Override
        public String id() {
            return "xml";
        }

        @Override
        public String label() {
            return "XML";
        }

        @Override
        public String fileExtension() {
            return "xml";
        }

        @Override
        public int order() {
            return 35;
        }

        @Override
        public void export(QueryResultSet result, Path target) throws IOException {
            export(result, target, Map.of());
        }

        @Override
        public void export(QueryResultSet result, Path target, Map<String, Object> options) throws IOException {
            Charset cs = charset(options);
            List<ResultColumn> cols = result.columns();
            StringBuilder sb = new StringBuilder();
            sb.append("<?xml version=\"1.0\" encoding=\"").append(cs.name()).append("\"?>\n<result>\n");
            for (Object[] row : result.rows()) {
                sb.append("  <row>\n");
                for (int c = 0; c < cols.size(); c++) {
                    String tag = xmlName(cols.get(c).name());
                    Object v = c < row.length ? row[c] : null;
                    sb.append("    <").append(tag).append('>');
                    if (v != null) {
                        sb.append(xml(valueText(v)));
                    }
                    sb.append("</").append(tag).append(">\n");
                }
                sb.append("  </row>\n");
            }
            sb.append("</result>\n");
            Files.writeString(target, sb.toString(), cs);
        }

        private static String xmlName(String s) {
            if (s == null || s.isBlank()) {
                return "column";
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                boolean ok = Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.';
                if (i == 0 && !(Character.isLetter(c) || c == '_')) {
                    sb.append('_');
                }
                sb.append(ok ? c : '_');
            }
            return sb.toString();
        }

        private static String xml(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    .replace("\"", "&quot;");
        }
    }

    private static final class TsonExporter implements DbResultExporter {
        @Override
        public String id() {
            return "tson";
        }

        @Override
        public String label() {
            return "TSON (Nuts structured object notation)";
        }

        @Override
        public String fileExtension() {
            return "tson";
        }

        @Override
        public int order() {
            return 36;
        }

        @Override
        public void export(QueryResultSet result, Path target) throws IOException {
            export(result, target, Map.of());
        }

        @Override
        public void export(QueryResultSet result, Path target, Map<String, Object> options) throws IOException {
            NArrayElementBuilder cols = NElement.ofArrayBuilder();
            NArrayElementBuilder types = NElement.ofArrayBuilder();
            for (ResultColumn c : result.columns()) {
                cols.add(NElement.ofString(c.label()));
                types.add(NElement.ofString(c.displayType()));
            }
            NArrayElementBuilder rows = NElement.ofArrayBuilder();
            for (Object[] row : result.rows()) {
                NArrayElementBuilder rowEl = NElement.ofArrayBuilder();
                for (int c = 0; c < result.columnCount(); c++) {
                    Object v = c < row.length ? row[c] : null;
                    rowEl.add(tsonValue(v));
                }
                rows.add(rowEl.build());
            }
            NObjectElementBuilder root = NElement.ofObjectBuilder()
                    .set("columns", cols.build())
                    .set("types", types.build())
                    .set("rowCount", NElement.ofLong(result.rowCount()))
                    .set("truncated", NElement.ofBoolean(result.truncated()))
                    .set("rows", rows.build());
            String text = NElementWriter.ofTson()
                    .formatter(NElementFormatter.ofPretty())
                    .formatPlain(root.build());
            Files.writeString(target, text, charset(options));
        }

        private static NElement tsonValue(Object v) {
            if (v == null) {
                return NElement.ofNull();
            }
            if (v instanceof Number n) {
                return NElement.of(n);
            }
            if (v instanceof Boolean b) {
                return NElement.ofBoolean(b);
            }
            if (v instanceof byte[] bytes) {
                return NElement.ofString(Base64.getEncoder().encodeToString(bytes));
            }
            if (v instanceof java.sql.Timestamp ts) {
                return NElement.ofString(ts.toLocalDateTime().toString().replace('T', ' '));
            }
            if (v instanceof java.sql.Date d) {
                return NElement.ofString(d.toLocalDate().toString());
            }
            if (v instanceof java.sql.Time t) {
                return NElement.ofString(t.toLocalTime().toString());
            }
            if (v instanceof TemporalAccessor) {
                return NElement.ofString(v.toString());
            }
            return NElement.ofString(String.valueOf(v));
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
            export(result, target, Map.of());
        }

        @Override
        public void export(QueryResultSet result, Path target, Map<String, Object> options) throws IOException {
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
            Files.writeString(target, sb.toString(), charset(options));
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
