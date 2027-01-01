package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.sql.CsvImporter;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.LinkedHashMap;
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
        Charset charset = charset(options);
        Map<Integer, String> mapping = columnMapping(options);
        return CsvImporter.importCsv(session, table, file, hasHeader, delimiter, emptyAsNull, charset, mapping);
    }

    @Override
    public ImportPreview preview(Path file, boolean hasHeader, Map<String, Object> options, int maxRows) throws IOException {
        Object d = options == null ? null : options.get("delimiter");
        char delimiter = d instanceof Character c ? c : d instanceof String s && !s.isEmpty() ? s.charAt(0) : ',';
        return CsvImporter.preview(file, hasHeader, delimiter, charset(options), maxRows);
    }

    static Charset charset(Map<String, Object> options) {
        Object enc = options == null ? null : options.get("encoding");
        if (enc == null || enc.toString().isBlank()) {
            return StandardCharsets.UTF_8;
        }
        try {
            return Charset.forName(enc.toString().trim());
        } catch (RuntimeException ex) {
            throw new DbClientException("Unsupported encoding: " + enc);
        }
    }

    @SuppressWarnings("unchecked")
    static Map<Integer, String> columnMapping(Map<String, Object> options) {
        Object raw = options == null ? null : options.get("columnMapping");
        if (!(raw instanceof Map<?, ?> map) || map.isEmpty()) {
            return null;
        }
        Map<Integer, String> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) {
                continue;
            }
            int idx;
            try {
                idx = e.getKey() instanceof Number n ? n.intValue() : Integer.parseInt(e.getKey().toString().trim());
            } catch (RuntimeException ex) {
                continue;
            }
            String target = e.getValue().toString().trim();
            if (idx >= 0 && !target.isEmpty()) {
                out.put(idx, target);
            }
        }
        return out.isEmpty() ? null : out;
    }
}
