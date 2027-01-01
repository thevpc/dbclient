package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.sql.CsvImporter;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Built-in importer for JSON arrays of objects or arrays, with preview and column mapping. */
public final class JsonTableImporter implements DbTableImporter {
    @Override
    public String id() {
        return "json";
    }

    @Override
    public String label() {
        return "JSON";
    }

    @Override
    public String fileExtension() {
        return "json";
    }

    @Override
    public int order() {
        return 25;
    }

    @Override
    public int importFile(JdbcSession session, String table, Path file, boolean hasHeader,
                          Map<String, Object> options) throws IOException, SQLException {
        Parsed parsed = parse(file);
        if (parsed.rows.isEmpty()) {
            return 0;
        }
        Map<Integer, String> mapping = CsvTableImporter.columnMapping(options);
        if (mapping != null) {
            return CsvImporter.importRecords(session, table, parsed.rows, false, true, mapping);
        }
        List<TableColumn> meta = session.columns(table);
        if (meta.isEmpty()) {
            throw new DbClientException("Cannot determine target columns for table '" + table + "'");
        }
        if (parsed.objects) {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            NElement root = NElementReader.ofJson().read(text);
            List<NElement> items = root.asArray().get().children();
            List<List<String>> records = new ArrayList<>();
            for (NElement item : items) {
                if (!item.isObject()) {
                    continue;
                }
                Map<String, NElement> fields = objectFields(item);
                List<String> row = new ArrayList<>();
                for (TableColumn col : meta) {
                    row.add(elementText(fields.get(col.name().toUpperCase(Locale.ROOT))));
                }
                records.add(row);
            }
            return CsvImporter.importRecords(session, table, records, false, true);
        }
        return CsvImporter.importRecords(session, table, parsed.rows, false, true);
    }

    @Override
    public ImportPreview preview(Path file, boolean hasHeader, Map<String, Object> options, int maxRows) throws IOException {
        Parsed parsed = parse(file);
        int limit = maxRows <= 0 ? 25 : maxRows;
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < parsed.rows.size() && rows.size() < limit; i++) {
            rows.add(parsed.rows.get(i));
        }
        return new ImportPreview(parsed.columns, rows);
    }

    private record Parsed(boolean objects, List<String> columns, List<List<String>> rows) {
    }

    private static Parsed parse(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        NElement root = NElementReader.ofJson().read(text);
        if (!root.isArray()) {
            throw new DbClientException("JSON import expects a top-level array");
        }
        List<NElement> items = root.asArray().get().children();
        if (items.isEmpty()) {
            return new Parsed(false, List.of(), List.of());
        }
        boolean objects = items.get(0).isObject();
        if (objects) {
            Map<String, Integer> keys = new LinkedHashMap<>();
            List<Map<String, NElement>> objectRows = new ArrayList<>();
            for (NElement item : items) {
                if (!item.isObject()) {
                    continue;
                }
                Map<String, NElement> fields = objectFields(item);
                objectRows.add(fields);
                for (String key : fields.keySet()) {
                    keys.putIfAbsent(key, keys.size());
                }
            }
            List<String> columns = new ArrayList<>();
            // keep original key spelling from first object occurrence
            List<String> original = new ArrayList<>();
            for (NElement item : items) {
                if (!item.isObject()) {
                    continue;
                }
                for (String key : objectFieldNames(item)) {
                    if (!original.contains(key)) {
                        original.add(key);
                        columns.add(key);
                    }
                }
            }
            List<List<String>> rows = new ArrayList<>();
            for (Map<String, NElement> fields : objectRows) {
                List<String> row = new ArrayList<>();
                for (String col : columns) {
                    row.add(elementText(fields.get(col.toUpperCase(Locale.ROOT))));
                }
                rows.add(row);
            }
            return new Parsed(true, columns, rows);
        }
        int width = 0;
        for (NElement item : items) {
            if (item.isArray()) {
                width = Math.max(width, item.asArray().get().children().size());
            } else {
                width = Math.max(width, 1);
            }
        }
        List<String> columns = new ArrayList<>();
        for (int i = 0; i < width; i++) {
            columns.add("Column " + (i + 1));
        }
        List<List<String>> rows = new ArrayList<>();
        for (NElement item : items) {
            List<String> row = new ArrayList<>();
            if (item.isArray()) {
                List<NElement> cells = item.asArray().get().children();
                for (int i = 0; i < width; i++) {
                    row.add(i < cells.size() ? elementText(cells.get(i)) : "");
                }
            } else {
                row.add(elementText(item));
                while (row.size() < width) {
                    row.add("");
                }
            }
            rows.add(row);
        }
        return new Parsed(false, columns, rows);
    }

    private static List<String> objectFieldNames(NElement item) {
        List<String> names = new ArrayList<>();
        for (NElement child : item.asObject().get().children()) {
            if (child.isSimplePair()) {
                names.add(child.asPair().get().key().asStringValue().orElse(""));
            } else if (child.isObject() && child.asObject().get().name().isPresent()) {
                names.add(child.asObject().get().name().get());
            }
        }
        return names;
    }

    private static Map<String, NElement> objectFields(NElement item) {
        Map<String, NElement> fields = new HashMap<>();
        for (NElement child : item.asObject().get().children()) {
            if (child.isSimplePair()) {
                String key = child.asPair().get().key().asStringValue().orElse("");
                fields.put(key.toUpperCase(Locale.ROOT), child.asPair().get().value());
            } else if (child.isObject() && child.asObject().get().name().isPresent()) {
                fields.put(child.asObject().get().name().get().toUpperCase(Locale.ROOT), child);
            }
        }
        return fields;
    }

    private static String elementText(NElement e) {
        if (e == null || e.isNull()) {
            return "";
        }
        if (e.isAnyString() || e.isName()) {
            return e.asStringValue().orElse("");
        }
        return e.toString();
    }
}
