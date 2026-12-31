package net.thevpc.dbclient.core;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.model.DbQueryHistoryEntry;
import net.thevpc.dbclient.core.plugin.CoreDbPlugin;
import net.thevpc.dbclient.core.plugin.DbClientContext;
import net.thevpc.dbclient.core.plugin.DbClientPlugin;
import net.thevpc.dbclient.core.plugin.DbClientRegistry;
import net.thevpc.dbclient.core.plugin.DbPluginLoader;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryBatch;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.spi.DbDriverManager;
import net.thevpc.dbclient.core.spi.DbDriverProvider;
import net.thevpc.dbclient.core.spi.DbResultExporter;
import net.thevpc.dbclient.core.sql.SqlFormatter;
import net.thevpc.dbclient.core.sql.SqlScriptSplitter;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DbCoreTest {
    @BeforeAll
    static void nuts() {
        Nuts.require();
    }

    @Test
    void configPersistsConnectionsHistoryAndPlugins() throws Exception {
        Path dir = Files.createTempDirectory("dbclient-config-");
        Path file = dir.resolve("dbclient.properties");
        DbConfig cfg = new DbConfig(file);
        DbConnectionInfo info = new DbConnectionInfo("c1", "Local H2", "h2", "jdbc:h2:mem:cfg",
                "sa", "s3cr3t", false, true, "green");
        cfg.saveConnection(info);
        cfg.lastConnectionId("c1");
        cfg.addHistory(new DbQueryHistoryEntry("Local H2", "select 1", Instant.ofEpochMilli(1000), 12, true));
        cfg.addHistory(new DbQueryHistoryEntry("Local H2", "select * from t", Instant.ofEpochMilli(2000), 30, false));
        cfg.addPluginCoordinate("net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0");
        cfg.theme("dark");
        cfg.editorFontSize(16);
        cfg.maxRows(500);

        DbConfig reload = new DbConfig(file);
        List<DbConnectionInfo> connections = reload.connections();
        assertEquals(1, connections.size());
        DbConnectionInfo r = connections.get(0);
        assertEquals("c1", r.id());
        assertEquals("Local H2", r.name());
        assertEquals("h2", r.driverId());
        assertEquals("jdbc:h2:mem:cfg", r.url());
        assertEquals("sa", r.user());
        assertEquals("s3cr3t", r.password());
        assertFalse(r.autoCommit());
        assertTrue(r.readOnly());
        assertEquals("green", r.colorTag());
        assertFalse(Files.readString(file).contains("s3cr3t"));
        assertTrue(Files.exists(dir.resolve("dbclient.properties.key")));
        assertEquals("c1", reload.lastConnectionId());
        assertEquals(List.of("net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0"), reload.pluginCoordinates());
        assertEquals("dark", reload.theme());
        assertEquals(16, reload.editorFontSize());
        assertEquals(500, reload.maxRows());

        List<DbQueryHistoryEntry> history = reload.history();
        assertEquals(2, history.size());
        assertEquals("select * from t", history.get(0).sql());
        assertFalse(history.get(0).success());
        assertEquals("select 1", history.get(1).sql());

        reload.deleteConnection("c1");
        assertTrue(new DbConfig(file).connections().isEmpty());
        reload.clearHistory();
        assertTrue(new DbConfig(file).history().isEmpty());
    }

    @Test
    void sqlSplitterHandlesQuotesCommentsAndDollarQuotes() {
        String script = """
                -- leading comment with ; semicolon
                select 'a;b' as x; /* block ; comment */ insert into t values (1);
                """;
        List<String> parts = SqlScriptSplitter.split(script);
        assertEquals(2, parts.size());
        assertTrue(parts.get(0).contains("select 'a;b' as x"));
        assertTrue(parts.get(1).contains("insert into t values (1)"));
        assertEquals(2, SqlScriptSplitter.split("select $$a; b$$ as v; select 1").size());
        assertEquals(0, SqlScriptSplitter.split("-- only a comment\n/* and block */").size());
        assertEquals(2, SqlScriptSplitter.split("select \"a;b\" from t; select `c;d`").size());
        assertEquals(0, SqlScriptSplitter.split("   ").size());
    }

    @Test
    void sqlFormatterUppercasesKeywordsAndKeepsLiterals() {
        String formatted = SqlFormatter.format("select a, b as total from users where name = 'from where; select' order by a desc");
        assertTrue(formatted.contains("SELECT"));
        assertTrue(formatted.contains("FROM"));
        assertTrue(formatted.contains("WHERE"));
        assertTrue(formatted.contains("ORDER BY"));
        assertTrue(formatted.contains("'from where; select'"));
        assertTrue(formatted.contains("\nFROM"));
        assertTrue(formatted.contains("\nWHERE"));
        assertTrue(formatted.contains("\nORDER BY"));
    }

    @Test
    void h2SessionExecutesMetadataAndExports() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        DbConfig config = new DbConfig(null);
        CoreDbPlugin plugin = new CoreDbPlugin();
        plugin.init(new DbClientContext(registry, config));
        DbDriverManager dm = new DbDriverManager(registry);
        List<DbDriverProvider> providers = dm.providers();
        assertTrue(providers.size() >= 8);
        assertNotNull(dm.provider("h2"));
        assertNotNull(dm.provider("postgresql"));
        assertEquals("jdbc:postgresql://db.local:5433/app", dm.provider("postgresql").buildUrl("db.local", 5433, "app"));

        DbConnectionInfo info = new DbConnectionInfo("h2test", "Test H2", "h2",
                "jdbc:h2:mem:dbclient_test;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            QueryBatch batch = session.executeScript("""
                    drop table if exists people;
                    create table people(id int primary key, name varchar(50) not null);
                    insert into people values (1, 'Ada'), (2, 'Linus');
                    select * from people order by id;
                    """, 100, 10);
            assertTrue(batch.success(), batch::error);
            assertEquals(4, batch.statementCount());
            QueryResultSet rows = batch.lastResult();
            assertNotNull(rows);
            assertTrue(rows.hasResultSet());
            assertEquals(2, rows.rowCount());
            assertEquals(2, rows.columnCount());
            assertEquals("ID", rows.columns().get(0).label().toUpperCase());
            assertEquals("Ada", rows.value(0, 1));
            assertEquals("Linus", rows.value(1, 1));
            assertEquals(2, batch.totalRows());

            QueryBatch truncated = session.executeScript("select * from people order by id", 1, 10);
            assertTrue(truncated.success());
            assertEquals(1, truncated.lastResult().rowCount());
            assertTrue(truncated.lastResult().truncated());

            QueryBatch update = session.executeScript("update people set name = 'Grace' where id = 1", 100, 10);
            assertTrue(update.success());
            assertEquals(1, update.lastResult().updateCount());

            QueryBatch failure = session.executeScript("select * from table_that_does_not_exist", 100, 10);
            assertFalse(failure.success());
            assertNotNull(failure.error());
            assertEquals(1, failure.results().size());
            assertEquals(-1, failure.results().get(0).updateCount());

            List<TableInfo> tables = session.tables();
            TableInfo people = tables.stream().filter(t -> t.name().equalsIgnoreCase("PEOPLE")).findFirst().orElseThrow();
            assertFalse(people.view());
            List<TableColumn> columns = session.columns(people.catalog(), people.schema(), people.name());
            assertEquals(2, columns.size());
            assertTrue(columns.get(0).primaryKey());
            assertEquals("ID", columns.get(0).name().toUpperCase());
            assertFalse(columns.get(1).nullable());
            assertNotNull(session.productName());

            // built-in exporters
            List<DbResultExporter> exporters = registry.extensions(DbResultExporter.class);
            assertEquals(4, exporters.size());
            Path dir = Files.createTempDirectory("dbclient-export-");
            Path csv = dir.resolve("out.csv");
            registry.find(DbResultExporter.class, "csv").export(rows, csv);
            String csvText = Files.readString(csv);
            assertTrue(csvText.startsWith("ID,NAME"));
            assertTrue(csvText.contains("1,Ada"));
            Path json = dir.resolve("out.json");
            registry.find(DbResultExporter.class, "json").export(rows, json);
            String jsonText = Files.readString(json);
            assertTrue(jsonText.contains("\"NAME\": \"Linus\""));
            Path sql = dir.resolve("out.sql");
            registry.find(DbResultExporter.class, "sql").export(rows, sql);
            assertTrue(Files.readString(sql).startsWith("INSERT INTO"));
        }
    }

    @Test
    void csvImportDataSearchSubsetAndExplainWork() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("h2csv", "CSV H2", "h2",
                "jdbc:h2:mem:dbclient_csv_test;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            QueryBatch setup = session.executeScript(
                    "create table items(id int primary key, name varchar(50), note varchar(100))", 100, 10);
            assertTrue(setup.success(), setup::error);
            Path dir = Files.createTempDirectory("dbclient-csv-");
            Path csv = dir.resolve("items.csv");
            Files.writeString(csv, "id,name,note\n1,Ada,\"line1\nline2\"\n2,Linus,\"quoted \"\"value\"\"\"\n3,Grace,\n");
            int imported = net.thevpc.dbclient.core.sql.CsvImporter.importCsv(
                    session, "PUBLIC.ITEMS", csv, true, ',', true);
            assertEquals(3, imported);
            QueryBatch q = session.executeScript("select id, name, note from items order by id", 100, 10);
            assertTrue(q.success(), q::error);
            assertEquals(3, q.lastResult().rowCount());
            assertEquals("line1\nline2", q.lastResult().value(0, 2));
            assertEquals("quoted \"value\"", q.lastResult().value(1, 2));
            assertNull(q.lastResult().value(2, 2));

            QueryResultSet subset = q.lastResult().subset(new int[]{2, 0});
            assertEquals(2, subset.rowCount());
            assertEquals("Grace", subset.value(0, 1));
            assertEquals("Ada", subset.value(1, 1));

            List<net.thevpc.dbclient.core.session.DataSearchService.Hit> hits =
                    net.thevpc.dbclient.core.session.DataSearchService.search(session, "linus", 10);
            assertEquals(1, hits.size());
            assertEquals("NAME", hits.get(0).column().toUpperCase());
            assertEquals("Linus", hits.get(0).value());

            String explain = session.provider().explainSql("select * from items");
            assertTrue(explain.toLowerCase().startsWith("explain"));
            QueryBatch plan = session.executeScript(explain, 100, 10);
            assertTrue(plan.success(), plan::error);
        }
    }

    @Test
    void pluginLoaderDiscoversBuiltinCoreAndParsesCoordinates() {
        DbPluginLoader.LoadResult loaded = DbPluginLoader.load(List.of());
        assertTrue(loaded.loaded().stream().anyMatch(p -> p.plugin() instanceof CoreDbPlugin));
        assertTrue(loaded.loaded().stream().allMatch(p -> p.source().equals("built-in")));
        assertEquals("net.thevpc.dbclient.examples:dbclient-plugin-hello#1.0.0",
                DbPluginLoader.parseCoordinate("net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0").toString());
        assertEquals("net.thevpc.dbclient.examples:dbclient-plugin-hello#1.0.0",
                DbPluginLoader.parseCoordinate("net.thevpc.dbclient.examples:dbclient-plugin-hello#1.0.0").toString());
    }
}
