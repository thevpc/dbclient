package net.thevpc.dbclient.core.sql;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;

import net.thevpc.dbclient.core.spi.ImportPreview;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Imports a CSV file into an existing table using prepared-statement batches. */
public final class CsvImporter {
    private CsvImporter() {
    }

    public static int importCsv(JdbcSession session, String table, Path file,
                                boolean hasHeader, char delimiter, boolean emptyAsNull) throws IOException, SQLException {
        return importCsv(session, table, file, hasHeader, delimiter, emptyAsNull, StandardCharsets.UTF_8, null);
    }

    public static int importCsv(JdbcSession session, String table, Path file,
                                boolean hasHeader, char delimiter, boolean emptyAsNull,
                                Charset charset, Map<Integer, String> columnMapping) throws IOException, SQLException {
        List<List<String>> records = parse(readText(file, charset), delimiter);
        return importRecords(session, table, records, hasHeader, emptyAsNull, columnMapping);
    }

    /** Reads a text file honoring the requested charset and stripping a leading UTF BOM. */
    public static String readText(Path file, Charset charset) throws IOException {
        Charset cs = charset == null ? StandardCharsets.UTF_8 : charset;
        String text = Files.readString(file, cs);
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        return text;
    }

    /** Parses a delimited file and returns a small preview. */
    public static ImportPreview preview(Path file, boolean hasHeader, char delimiter, Charset charset, int maxRows)
            throws IOException {
        List<List<String>> records = parse(readText(file, charset), delimiter);
        int width = 0;
        for (List<String> rec : records) {
            width = Math.max(width, rec.size());
        }
        List<String> columns = new ArrayList<>();
        int start = 0;
        if (hasHeader && !records.isEmpty()) {
            List<String> header = records.get(0);
            for (int i = 0; i < width; i++) {
                String h = i < header.size() ? header.get(i).trim() : "";
                columns.add(h.isEmpty() ? "Column " + (i + 1) : h);
            }
            start = 1;
        } else {
            for (int i = 0; i < width; i++) {
                columns.add("Column " + (i + 1));
            }
        }
        int limit = maxRows <= 0 ? 25 : maxRows;
        List<List<String>> rows = new ArrayList<>();
        for (int r = start; r < records.size() && rows.size() < limit; r++) {
            rows.add(records.get(r));
        }
        return new ImportPreview(columns, rows);
    }

    public static int importRecords(JdbcSession session, String table, List<List<String>> records,
                                    boolean hasHeader, boolean emptyAsNull) throws SQLException {
        return importRecords(session, table, records, hasHeader, emptyAsNull, null);
    }

    public static int importRecords(JdbcSession session, String table, List<List<String>> records,
                                    boolean hasHeader, boolean emptyAsNull,
                                    Map<Integer, String> columnMapping) throws SQLException {
        if (records.isEmpty()) {
            return 0;
        }
        List<String> headers = new ArrayList<>();
        List<Integer> sourceIndexes = new ArrayList<>();
        int startRow;
        List<TableColumn> tableColumns = session.columns(table);
        if (columnMapping != null && !columnMapping.isEmpty()) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            List<Map.Entry<Integer, String>> entries = new ArrayList<>(new LinkedHashMap<>(columnMapping).entrySet());
            entries.sort(Map.Entry.comparingByKey());
            for (Map.Entry<Integer, String> e : entries) {
                int src = e.getKey() == null ? -1 : e.getKey();
                String targetName = e.getValue() == null ? "" : e.getValue().trim();
                if (src < 0 || targetName.isEmpty()) {
                    continue;
                }
                TableColumn match = tableColumns.stream()
                        .filter(c -> c.name().equalsIgnoreCase(targetName)).findFirst().orElse(null);
                String resolved = match != null ? match.name() : targetName;
                if (!seen.add(resolved.toLowerCase(Locale.ROOT))) {
                    throw new DbClientException("Target column '" + resolved + "' is mapped more than once");
                }
                sourceIndexes.add(src);
                headers.add(resolved);
            }
            startRow = hasHeader ? 1 : 0;
        } else if (hasHeader) {
            for (int i = 0; i < records.get(0).size(); i++) {
                String h = records.get(0).get(i).trim();
                TableColumn match = tableColumns.stream()
                        .filter(c -> c.name().equalsIgnoreCase(h)).findFirst().orElse(null);
                headers.add(match != null ? match.name() : h);
                sourceIndexes.add(i);
            }
            startRow = 1;
        } else {
            if (tableColumns.isEmpty()) {
                throw new DbClientException("Cannot determine columns for table '" + table + "'");
            }
            for (int i = 0; i < tableColumns.size(); i++) {
                headers.add(tableColumns.get(i).name());
                sourceIndexes.add(i);
            }
            startRow = 0;
        }
        if (headers.isEmpty()) {
            return 0;
        }
        List<Integer> types = new ArrayList<>();
        for (String h : headers) {
            TableColumn found = tableColumns.stream()
                    .filter(c -> c.name().equalsIgnoreCase(h)).findFirst().orElse(null);
            types.add(found == null ? Types.VARCHAR : found.jdbcType());
        }
        String tableSql = session.quoteQualified(table);
        StringBuilder sql = new StringBuilder("INSERT INTO ").append(tableSql).append(" (");
        for (int i = 0; i < headers.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(session.quoteIdentifier(headers.get(i)));
        }
        sql.append(") VALUES (");
        for (int i = 0; i < headers.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append('?');
        }
        sql.append(')');

        boolean originalAutoCommit = session.connection().getAutoCommit();
        if (originalAutoCommit) {
            session.connection().setAutoCommit(false);
        }
        int count = 0;
        try (PreparedStatement ps = session.connection().prepareStatement(sql.toString())) {
            for (int r = startRow; r < records.size(); r++) {
                List<String> rec = records.get(r);
                if (rec.size() == 1 && rec.get(0).isEmpty()) {
                    continue;
                }
                for (int c = 0; c < headers.size(); c++) {
                    int srcIdx = sourceIndexes.get(c);
                    String raw = srcIdx >= 0 && srcIdx < rec.size() ? rec.get(srcIdx) : "";
                    if (emptyAsNull && raw.isEmpty()) {
                        ps.setNull(c + 1, types.get(c));
                    } else {
                        ps.setObject(c + 1, convert(raw, types.get(c)));
                    }
                }
                ps.addBatch();
                count++;
                if (count % 500 == 0) {
                    ps.executeBatch();
                }
            }
            ps.executeBatch();
            if (originalAutoCommit) {
                session.connection().commit();
            }
        } catch (SQLException e) {
            if (originalAutoCommit) {
                try {
                    session.connection().rollback();
                } catch (SQLException ignored) {
                }
            }
            throw e;
        } finally {
            if (originalAutoCommit) {
                try {
                    session.connection().setAutoCommit(true);
                } catch (SQLException ignored) {
                }
            }
        }
        return count;
    }

    private static Object convert(String raw, int type) {
        String v = raw.trim();
        try {
            return switch (type) {
                case Types.INTEGER, Types.SMALLINT, Types.TINYINT -> Integer.parseInt(v);
                case Types.BIGINT -> Long.parseLong(v);
                case Types.DECIMAL, Types.NUMERIC -> new BigDecimal(v);
                case Types.DOUBLE, Types.FLOAT, Types.REAL -> Double.parseDouble(v);
                case Types.BOOLEAN, Types.BIT -> v.equalsIgnoreCase("true") || v.equals("1")
                        || v.equalsIgnoreCase("yes") || v.equalsIgnoreCase("y");
                case Types.DATE -> java.sql.Date.valueOf(LocalDate.parse(v));
                case Types.TIME, Types.TIME_WITH_TIMEZONE -> java.sql.Time.valueOf(LocalTime.parse(v));
                case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> java.sql.Timestamp.valueOf(
                        LocalDateTime.parse(v.replace(' ', 'T')));
                default -> raw;
            };
        } catch (RuntimeException e) {
            return raw;
        }
    }

    /** RFC-4180-style CSV parser (quoted fields, doubled quotes, embedded newlines). */
    public static List<List<String>> parse(String text, char delimiter) {
        List<List<String>> rows = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return rows;
        }
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < n && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(c);
                }
                continue;
            }
            if (c == '"' && cell.length() == 0) {
                inQuotes = true;
            } else if (c == delimiter) {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\r' || c == '\n') {
                if (c == '\r' && i + 1 < n && text.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(cell.toString());
                cell.setLength(0);
                if (!(row.size() == 1 && row.get(0).isEmpty())) {
                    rows.add(row);
                }
                row = new ArrayList<>();
            } else {
                cell.append(c);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }
}
