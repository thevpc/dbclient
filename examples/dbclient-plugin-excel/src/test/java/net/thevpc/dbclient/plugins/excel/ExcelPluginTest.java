package net.thevpc.dbclient.plugins.excel;

import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Types;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExcelPluginTest {
    @Test
    void exportsXlsxWorkbook() throws Exception {
        List<ResultColumn> cols = List.of(
                new ResultColumn("ID", "ID", "INTEGER", Types.INTEGER, 10, 0, false, "PEOPLE"),
                new ResultColumn("NAME", "NAME", "VARCHAR", Types.VARCHAR, 50, 0, true, "PEOPLE"));
        List<Object[]> rows = List.of(new Object[]{1, "Ada"}, new Object[]{2, null});
        QueryResultSet result = QueryResultSet.rows("select * from people", cols, rows, false, 4);
        Path out = Files.createTempFile("dbclient-excel-", ".xlsx");
        new ExcelPlugin.XlsxExporter().export(result, out);
        assertTrue(Files.size(out) > 1000);
        try (InputStream in = Files.newInputStream(out); XSSFWorkbook wb = new XSSFWorkbook(in)) {
            var sheet = wb.getSheet("Result");
            assertNotNull(sheet);
            assertEquals("ID", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("NAME", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals(1.0, sheet.getRow(1).getCell(0).getNumericCellValue());
            assertEquals("Ada", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals(2.0, sheet.getRow(2).getCell(0).getNumericCellValue());
            assertEquals(org.apache.poi.ss.usermodel.CellType.BLANK, sheet.getRow(2).getCell(1).getCellType());
        }
        assertEquals("xlsx", new ExcelPlugin.XlsxExporter().fileExtension());
        assertEquals("dbclient.plugin.excel", new ExcelPlugin().id());
    }

    @Test
    void importsXlsxIntoH2Table() throws Exception {
        // build a small workbook
        Path in = Files.createTempFile("dbclient-excel-import-", ".xlsx");
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            var sheet = wb.createSheet("Data");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("ID");
            header.createCell(1).setCellValue("NAME");
            var r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue(1);
            r1.createCell(1).setCellValue("Ada");
            var r2 = sheet.createRow(2);
            r2.createCell(0).setCellValue(2);
            r2.createCell(1).setCellValue("Linus");
            try (var out = Files.newOutputStream(in)) {
                wb.write(out);
            }
        }
        var registry = new net.thevpc.dbclient.core.plugin.DbClientRegistry();
        new net.thevpc.dbclient.core.plugin.CoreDbPlugin().init(
                new net.thevpc.dbclient.core.plugin.DbClientContext(registry, new net.thevpc.dbclient.core.config.DbConfig(null)));
        var dm = new net.thevpc.dbclient.core.spi.DbDriverManager(registry);
        var info = new net.thevpc.dbclient.core.model.DbConnectionInfo("xlsxh2", "H2", "h2",
                "jdbc:h2:mem:dbclient_xlsx_test;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (var session = net.thevpc.dbclient.core.session.JdbcSession.open(info, dm)) {
            var setup = session.executeScript("create table people(id int primary key, name varchar(50))", 10, 10);
            assertTrue(setup.success(), setup::error);
            int count = new ExcelPlugin.XlsxImporter().importFile(session, "PUBLIC.PEOPLE", in, true, java.util.Map.of());
            assertEquals(2, count);
            var q = session.executeScript("select name from people order by id", 10, 10);
            assertTrue(q.success(), q::error);
            assertEquals(2, q.lastResult().rowCount());
            assertEquals("Ada", q.lastResult().value(0, 0));
            assertEquals("Linus", q.lastResult().value(1, 0));
        }
    }
}
