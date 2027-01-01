package net.thevpc.dbclient.plugins.excel;

import net.thevpc.dbclient.core.plugin.DbClientContext;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import net.thevpc.dbclient.core.spi.DbResultExporter;
import net.thevpc.dbclient.core.spi.DbTableImporter;
import net.thevpc.dbclient.core.spi.ImportPreview;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.sql.CsvImporter;
import net.thevpc.dbclient.desktop.DbDesktopContext;
import net.thevpc.dbclient.desktop.api.DbDesktopPlugin;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** External plugin extending dbclient with an Excel XLSX result exporter. */
public final class ExcelPlugin implements DbDesktopPlugin {
    @Override
    public String id() {
        return "dbclient.plugin.excel";
    }

    @Override
    public String name() {
        return "Excel Export";
    }

    @Override
    public String version() {
        return "1.0.0";
    }

    @Override
    public String description() {
        return "Exports query results to Microsoft Excel XLSX workbooks (Apache POI)";
    }

    @Override
    public void init(DbClientContext context) {
        context.registry().register(DbResultExporter.class, new XlsxExporter());
        context.registry().register(DbTableImporter.class, new XlsxImporter());
    }

    @Override
    public void initDesktop(DbDesktopContext context) {
    }

    public static final class XlsxExporter implements DbResultExporter {
        @Override
        public String id() {
            return "xlsx";
        }

        @Override
        public String label() {
            return "Excel Workbook";
        }

        @Override
        public String fileExtension() {
            return "xlsx";
        }

        @Override
        public int order() {
            return 20;
        }

        @Override
        public void export(QueryResultSet result, Path target) throws IOException {
            try (XSSFWorkbook workbook = new XSSFWorkbook()) {
                Sheet sheet = workbook.createSheet("Result");
                CellStyle headerStyle = workbook.createCellStyle();
                Font bold = workbook.createFont();
                bold.setBold(true);
                headerStyle.setFont(bold);
                Row header = sheet.createRow(0);
                List<ResultColumn> cols = result.columns();
                for (int c = 0; c < cols.size(); c++) {
                    Cell cell = header.createCell(c);
                    cell.setCellValue(cols.get(c).label());
                    cell.setCellStyle(headerStyle);
                }
                for (int r = 0; r < result.rowCount(); r++) {
                    Row row = sheet.createRow(r + 1);
                    for (int c = 0; c < cols.size(); c++) {
                        Object v = result.value(r, c);
                        Cell cell = row.createCell(c);
                        if (v == null) {
                            cell.setBlank();
                        } else if (v instanceof Number n) {
                            cell.setCellValue(n.doubleValue());
                        } else if (v instanceof Boolean b) {
                            cell.setCellValue(b);
                        } else if (v instanceof byte[] bytes) {
                            cell.setCellValue("<" + bytes.length + " bytes>");
                        } else if (v instanceof Timestamp ts) {
                            cell.setCellValue(ts.toLocalDateTime().toString().replace('T', ' '));
                        } else if (v instanceof TemporalAccessor) {
                            cell.setCellValue(v.toString());
                        } else {
                            cell.setCellValue(String.valueOf(v));
                        }
                    }
                }
                for (int c = 0; c < cols.size(); c++) {
                    try {
                        sheet.autoSizeColumn(c);
                    } catch (RuntimeException ignored) {
                    }
                }
                sheet.createFreezePane(0, 1);
                try (OutputStream out = Files.newOutputStream(target)) {
                    workbook.write(out);
                }
            }
        }
    }

    /** Imports the first worksheet of an XLSX/XLS workbook into an existing table. */
    public static final class XlsxImporter implements DbTableImporter {
        @Override
        public String id() {
            return "xlsx";
        }

        @Override
        public String label() {
            return "Excel Workbook (XLSX / XLS)";
        }

        @Override
        public String fileExtension() {
            return "xlsx";
        }

        @Override
        public List<String> fileExtensions() {
            return List.of("xlsx", "xls");
        }

        @Override
        public int order() {
            return 20;
        }

        @Override
        public int importFile(JdbcSession session, String table, Path file, boolean hasHeader,
                              Map<String, Object> options) throws IOException, SQLException {
            List<List<String>> records = readRecords(file);
            if (records.isEmpty()) {
                return 0;
            }
            return CsvImporter.importRecords(session, table, records, hasHeader, true, mapping(options));
        }

        @Override
        public ImportPreview preview(Path file, boolean hasHeader, Map<String, Object> options, int maxRows)
                throws IOException {
            List<List<String>> records = readRecords(file);
            int width = records.isEmpty() ? 0 : records.get(0).size();
            List<String> columns = new ArrayList<>();
            int start = 0;
            if (hasHeader && !records.isEmpty()) {
                for (int i = 0; i < width; i++) {
                    String h = i < records.get(0).size() ? records.get(0).get(i).trim() : "";
                    columns.add(h.isEmpty() ? "Column " + (i + 1) : h);
                }
                start = 1;
            } else {
                for (int i = 0; i < width; i++) {
                    columns.add("Column " + (i + 1));
                }
            }
            List<List<String>> rows = new ArrayList<>();
            for (int r = start; r < records.size() && rows.size() < (maxRows <= 0 ? 25 : maxRows); r++) {
                rows.add(records.get(r));
            }
            return new ImportPreview(columns, rows);
        }

        private static List<List<String>> readRecords(Path file) throws IOException {
            List<List<String>> records = new ArrayList<>();
            try (InputStream in = Files.newInputStream(file); Workbook workbook = WorkbookFactory.create(in)) {
                if (workbook.getNumberOfSheets() == 0) {
                    return records;
                }
                Sheet sheet = workbook.getSheetAt(0);
                DataFormatter formatter = new DataFormatter();
                FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
                int maxCols = 0;
                for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        records.add(new ArrayList<>());
                        continue;
                    }
                    int cols = row.getLastCellNum();
                    maxCols = Math.max(maxCols, cols);
                    List<String> values = new ArrayList<>(Math.max(0, cols));
                    for (int c = 0; c < cols; c++) {
                        Cell cell = row.getCell(c);
                        values.add(cell == null ? "" : formatter.formatCellValue(cell, evaluator));
                    }
                    records.add(values);
                }
                if (maxCols == 0) {
                    return records;
                }
                for (List<String> rec : records) {
                    while (rec.size() < maxCols) {
                        rec.add("");
                    }
                }
            }
            return records;
        }

        private static Map<Integer, String> mapping(Map<String, Object> options) {
            Object raw = options == null ? null : options.get("columnMapping");
            if (!(raw instanceof Map<?, ?> map) || map.isEmpty()) {
                return null;
            }
            Map<Integer, String> out = new java.util.LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) {
                    continue;
                }
                try {
                    int idx = e.getKey() instanceof Number n ? n.intValue() : Integer.parseInt(e.getKey().toString().trim());
                    String target = e.getValue().toString().trim();
                    if (idx >= 0 && !target.isEmpty()) {
                        out.put(idx, target);
                    }
                } catch (RuntimeException ignored) {
                }
            }
            return out.isEmpty() ? null : out;
        }
    }
}
