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

/** Built-in importer for TSON result files exported by dbclient (rows as arrays). */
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
        String text = Files.readString(file, StandardCharsets.UTF_8);
        NElement root = NElementReader.ofTson().read(text);
        List<List<String>> records = new ArrayList<>();
        NElement rowsEl = root.isObject() ? root.asObject().get().get("rows").orNull() : null;
        if (rowsEl != null && rowsEl.isArray()) {
            for (NElement rowEl : rowsEl.asArray().get().children()) {
                List<String> values = new ArrayList<>();
                if (rowEl.isArray()) {
                    for (NElement cell : rowEl.asArray().get().children()) {
                        if (cell == null || cell.isNull()) {
                            values.add("");
                        } else if (cell.isAnyString() || cell.isName()) {
                            values.add(cell.asStringValue().orElse(""));
                        } else {
                            values.add(cell.toString());
                        }
                    }
                } else {
                    values.add(rowEl.toString());
                }
                records.add(values);
            }
        }
        return CsvImporter.importRecords(session, table, records, false, true);
    }
}
