package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.sql.CsvImporter;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Map;

/** Built-in CSV table importer. */
public final class CsvTableImporter implements DbTableImporter {
    @Override
    public String id() {
        return "csv";
    }

    @Override
    public String label() {
        return "CSV / delimited text";
    }

    @Override
    public String fileExtension() {
        return "csv";
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public int importFile(JdbcSession session, String table, Path file, boolean hasHeader,
                          Map<String, Object> options) throws IOException, SQLException {
        Object d = options == null ? null : options.get("delimiter");
        char delimiter = d instanceof Character c ? c : d instanceof String s && !s.isEmpty() ? s.charAt(0) : ',';
        Object e = options == null ? null : options.get("emptyAsNull");
        boolean emptyAsNull = e instanceof Boolean b ? b : true;
        return CsvImporter.importCsv(session, table, file, hasHeader, delimiter, emptyAsNull);
    }
}
