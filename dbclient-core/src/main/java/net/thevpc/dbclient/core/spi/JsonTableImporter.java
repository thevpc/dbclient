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
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Built-in importer for JSON arrays of objects or arrays. */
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
        String text = Files.readString(file, StandardCharsets.UTF_8);
        NElement root = NElementReader.ofJson().read(text);
        if (!root.isArray()) {
            throw new DbClientException("JSON import expects a top-level array");
        }
        List<NElement> items = root.asArray().get().children();
        if (items.isEmpty()) {
            return 0;
        }
        List<TableColumn> meta = session.columns(table);
        if (meta.isEmpty()) {
            throw new DbClientException("Cannot determine target columns for table '" + table + "'");
        }
        boolean objects = items.get(0).isObject();
        List<List<String>> records = new ArrayList<>();
        if (objects) {
            for (NElement item : items) {
                if (!item.isObject()) {
                    continue;
                }
                Map<String, NElement> fields = new HashMap<>();
                for (NElement child : item.asObject().get().children()) {
                    if (child.isSimplePair()) {
                        String key = child.asPair().get().key().asStringValue().orElse("");
                        fields.put(key.toUpperCase(Locale.ROOT), child.asPair().get().value());
                    } else if (child.isObject() && child.asObject().get().name().isPresent()) {
                        fields.put(child.asObject().get().name().get().toUpperCase(Locale.ROOT), child);
                    }
                }
                List<String> row = new ArrayList<>();
                for (TableColumn col : meta) {
                    row.add(elementText(fields.get(col.name().toUpperCase(Locale.ROOT))));
                }
                records.add(row);
            }
        } else {
            for (NElement item : items) {
                List<String> row = new ArrayList<>();
                if (item.isArray()) {
                    List<NElement> cells = item.asArray().get().children();
                    for (int i = 0; i < meta.size(); i++) {
                        row.add(i < cells.size() ? elementText(cells.get(i)) : "");
                    }
                } else {
                    row.add(elementText(item));
                }
                records.add(row);
            }
        }
        return CsvImporter.importRecords(session, table, records, false, true);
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
