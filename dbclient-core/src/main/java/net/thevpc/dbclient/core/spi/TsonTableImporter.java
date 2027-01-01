package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.sql.CsvImporter;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Built-in importer for TSON result files exported by dbclient, with preview and column mapping. */
public final class TsonTableImporter implements DbTableImporter {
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
        return 30;
    }

    @Override
    public int importFile(JdbcSession session, String table, Path file, boolean hasHeader,
                          Map<String, Object> options) throws IOException, SQLException {
        Parsed parsed = parse(file);
        Map<Integer, String> mapping = CsvTableImporter.columnMapping(options);
        if (mapping != null) {
            return CsvImporter.importRecords(session, table, parsed.rows, false, true, mapping);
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

    private record Parsed(List<String> columns, List<List<String>> rows) {
    }

    private static Parsed parse(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        NElement root = NElementReader.ofTson().read(text);
        List<List<String>> records = new ArrayList<>();
        NElement rowsEl = root.isObject() ? root.asObject().get().get("rows").orNull() : null;
        if (rowsEl != null && rowsEl.isArray()) {
            for (NElement rowEl : rowsEl.asArray().get().children()) {
                List<String> values = new ArrayList<>();
                if (rowEl.isArray()) {
                    for (NElement cell : rowEl.asArray().get().children()) {
                        values.add(cellText(cell));
                    }
                } else {
                    values.add(cellText(rowEl));
                }
                records.add(values);
            }
        }
        int width = 0;
        for (List<String> row : records) {
            width = Math.max(width, row.size());
        }
        List<String> columns = new ArrayList<>();
        NElement colsEl = root.isObject() ? root.asObject().get().get("columns").orNull() : null;
        if (colsEl != null && colsEl.isArray()) {
            for (NElement c : colsEl.asArray().get().children()) {
                columns.add(cellText(c));
            }
        }
        while (columns.size() < width) {
            columns.add("Column " + (columns.size() + 1));
        }
        if (columns.size() > width) {
            // trailing declared columns are still useful in the preview/mapping UI
            for (List<String> row : records) {
                while (row.size() < columns.size()) {
                    row.add("");
                }
            }
        }
        return new Parsed(columns, records);
    }

    private static String cellText(NElement cell) {
        if (cell == null || cell.isNull()) {
            return "";
        }
        if (cell.isAnyString() || cell.isName()) {
            return cell.asStringValue().orElse("");
        }
        return cell.toString();
    }
}
