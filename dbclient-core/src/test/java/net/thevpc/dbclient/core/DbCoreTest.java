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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DbCoreTest {
    @BeforeAll
    static void nuts() {
        System.setProperty("nuts.keychain.backend", "none");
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
        cfg.resultLayout("right");
        cfg.connectionPooling(true);
        cfg.connectionPoolSize(6);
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
        assertTrue(Files.readString(file).contains("nuts\\:v1\\:default"));
        assertEquals("c1", reload.lastConnectionId());
        assertEquals(List.of("net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0"), reload.pluginCoordinates());
        assertEquals("dark", reload.theme());
        assertEquals("right", reload.resultLayout());
        assertTrue(reload.connectionPooling());
        assertEquals(6, reload.connectionPoolSize());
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
            assertEquals(6, exporters.size());
            Path dir = Files.createTempDirectory("dbclient-export-");
            Path csv = dir.resolve("out.csv");
            registry.find(DbResultExporter.class, "csv").export(rows, csv);
            String csvText = Files.readString(csv);
            assertTrue(csvText.startsWith("ID,NAME"));
            assertTrue(csvText.contains("1,Ada"));
            Path csvCustom = dir.resolve("out_custom.csv");
            registry.find(DbResultExporter.class, "csv").export(rows.withColumns(new int[]{1}), csvCustom,
                    java.util.Map.of("includeHeader", false, "nullText", "N/A", "delimiter", ";"));
            String csvCustomText = Files.readString(csvCustom);
            assertFalse(csvCustomText.startsWith("NAME"));
            assertTrue(csvCustomText.contains("Ada"));
            Path json = dir.resolve("out.json");
            registry.find(DbResultExporter.class, "json").export(rows, json);
            String jsonText = Files.readString(json);
            assertTrue(jsonText.contains("\"NAME\": \"Linus\""));
            assertTrue(session.executeScript("create table people_json_copy(id int primary key, name varchar(50))", 10, 10).success());
            int jsonImported = new net.thevpc.dbclient.core.spi.JsonTableImporter()
                    .importFile(session, "PUBLIC.PEOPLE_JSON_COPY", json, true, java.util.Map.of());
            assertEquals(2, jsonImported);
            var jsonQuery = session.executeScript("select name from people_json_copy order by id", 10, 10);
            assertTrue(jsonQuery.success(), jsonQuery::error);
            assertEquals("Ada", jsonQuery.lastResult().value(0, 0));
            Path sql = dir.resolve("out.sql");
            registry.find(DbResultExporter.class, "sql").export(rows, sql);
            assertTrue(Files.readString(sql).startsWith("INSERT INTO"));
            Path xml = dir.resolve("out.xml");
            registry.find(DbResultExporter.class, "xml").export(rows, xml);
            String xmlText = Files.readString(xml);
            assertTrue(xmlText.startsWith("<?xml"));
            assertTrue(xmlText.contains("<NAME>Ada</NAME>"));
            Path tson = dir.resolve("out.tson");
            registry.find(DbResultExporter.class, "tson").export(rows, tson);
            String tsonText = Files.readString(tson);
            assertTrue(tsonText.contains("rows"));
            assertTrue(tsonText.contains("Ada"));
            var tsonRoot = net.thevpc.nuts.elem.NElementReader.ofTson().read(tsonText).asObject().get();
            assertEquals(2, tsonRoot.get("rows").get().asArray().get().children().size());
            assertEquals("Ada", tsonRoot.get("rows").get().asArray().get().children().get(0)
                    .asArray().get().children().get(1).asStringValue().get());
            assertTrue(session.executeScript("create table people_copy(id int primary key, name varchar(50))", 10, 10).success());
            int tsonImported = net.thevpc.dbclient.core.spi.TsonTableImporter.class
                    .getDeclaredConstructor().newInstance()
                    .importFile(session, "PUBLIC.PEOPLE_COPY", tson, true, java.util.Map.of());
            assertEquals(2, tsonImported);
            var tsonQuery = session.executeScript("select name from people_copy order by id", 10, 10);
            assertTrue(tsonQuery.success(), tsonQuery::error);
            assertEquals("Ada", tsonQuery.lastResult().value(0, 0));
            assertEquals("Linus", tsonQuery.lastResult().value(1, 0));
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
    void dialectsDriveQuotingExplainPreviewAndScriptSplitting() {
        var pg = net.thevpc.dbclient.core.sql.DbDialects.get("postgresql");
        assertEquals("\"users\"", pg.quoteIdentifier("users"));
        assertTrue(pg.previewSql("public", "users", 10).endsWith("LIMIT 10"));
        assertTrue(pg.explainSql("select 1").startsWith("EXPLAIN"));
        assertTrue(pg.supportsSchemas());
        var mysql = net.thevpc.dbclient.core.sql.DbDialects.get("mysql");
        assertEquals("`users`", mysql.quoteIdentifier("users"));
        assertTrue(mysql.supportsDelimiterDirective());
        var mssql = net.thevpc.dbclient.core.sql.DbDialects.get("sqlserver");
        assertEquals("[users]", mssql.quoteIdentifier("users"));
        assertTrue(mssql.previewSql("dbo", "users", 5).startsWith("SELECT TOP 5"));
        assertFalse(mssql.supportsExplain());
        assertTrue(mssql.supportsGoBatch());
        var oracle = net.thevpc.dbclient.core.sql.DbDialects.get("oracle");
        assertTrue(oracle.previewSql("HR", "EMP", 5).contains("FETCH FIRST 5 ROWS ONLY"));
        assertTrue(oracle.explainSql("select 1").startsWith("EXPLAIN PLAN FOR"));
        var sqlite = net.thevpc.dbclient.core.sql.DbDialects.get("sqlite");
        assertTrue(sqlite.explainSql("select 1").startsWith("EXPLAIN QUERY PLAN"));
        assertFalse(net.thevpc.dbclient.core.sql.DbDialects.get("derby").supportsExplain());

        assertEquals(2, SqlScriptSplitter.split("select 1\nGO\nselect 2", mssql).size());
        assertEquals(1, SqlScriptSplitter.split("select 1\nGO\nselect 2").size());
        List<String> mysqlParts = SqlScriptSplitter.split(
                "DELIMITER //\nCREATE PROCEDURE p() BEGIN SELECT 1; END//\nDELIMITER ;\nSELECT 2", mysql);
        assertEquals(2, mysqlParts.size());
        assertTrue(mysqlParts.get(0).contains("CREATE PROCEDURE"));
        assertEquals("SELECT 2", mysqlParts.get(1));
        var span = SqlScriptSplitter.statementAt("select 1; select 2;", 14, pg);
        assertNotNull(span);
        assertTrue(span.sql().toLowerCase().startsWith("select 2"));

        String formatted = SqlFormatter.format(
                "select count(*) as cnt from users u left join org o on o.id=u.org_id", pg);
        assertTrue(formatted.contains("LEFT JOIN"));
        assertFalse(formatted.contains("LEFT\nJOIN"));
        assertTrue(formatted.contains("COUNT(*)"));
    }

    @Test
    void cursorPagesRowsAndUpdatesWork() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("h2cur", "Cursor H2", "h2",
                "jdbc:h2:mem:dbclient_cursor_test;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            QueryBatch setup = session.executeScript("""
                    create table nums(id int primary key);
                    insert into nums values (1),(2),(3),(4),(5);
                    """, 100, 10);
            assertTrue(setup.success(), setup::error);
            try (var cursor = session.openCursor("select id from nums order by id", 10, 2)) {
                var p1 = cursor.fetch(2);
                assertEquals(2, p1.rowCount());
                assertTrue(p1.truncated());
                assertEquals(1, p1.value(0, 0));
                var p2 = cursor.fetch(2);
                assertEquals(2, p2.rowCount());
                assertTrue(p2.truncated());
                assertEquals(3, p2.value(0, 0));
                var p3 = cursor.fetch(2);
                assertEquals(1, p3.rowCount());
                assertFalse(p3.truncated());
                assertEquals(5, p3.value(0, 0));
                assertTrue(cursor.isClosed());
            }
            var u = session.executeScript("update nums set id = id where id = 1", 10, 10);
            assertTrue(u.success());
            assertEquals(1, u.lastResult().updateCount());
            var sub = u.lastResult().subset(new int[]{0});
            assertEquals(0, sub.rowCount());
        }
    }

    @Test
    void openTabsAndAdvancedConnectionSettingsPersist() throws Exception {
        Path dir = Files.createTempDirectory("dbclient-workspace-");
        Path file = dir.resolve("dbclient.properties");
        DbConfig cfg = new DbConfig(file);
        DbConnectionInfo info = new DbConnectionInfo("adv", "Advanced", "postgresql",
                "jdbc:postgresql://db:5432/app", "u", "p", false, true, "red",
                15, "SERIALIZABLE", "sslmode=require;ssl=true",
                "bastion", 2222, "ops", "ssh-secret", 15432, "~/.ssh/id_rsa", "key-pass");
        cfg.saveConnection(info);
        cfg.addRecentFile("/tmp/a.sql");
        cfg.saveOpenTabs(List.of(new DbConfig.OpenTab("Query 1", "select 1", "/tmp/a.sql", "adv")));
        DbConfig reload = new DbConfig(file);
        DbConnectionInfo r = reload.connection("adv");
        assertNotNull(r);
        assertEquals(15, r.loginTimeoutSeconds());
        assertEquals("SERIALIZABLE", r.isolation());
        assertEquals("sslmode=require;ssl=true", r.extraProperties());
        assertTrue(r.sshEnabled());
        assertTrue(r.displayLabel().contains("[SSH bastion]"));
        assertTrue(r.routeLabel().contains("bastion"));
        assertEquals("bastion", r.sshHost());
        assertEquals(2222, r.sshPort());
        assertEquals("ops", r.sshUser());
        assertEquals("ssh-secret", r.sshPassword());
        assertEquals(15432, r.sshLocalPort());
        assertEquals("~/.ssh/id_rsa", r.sshKeyPath());
        assertEquals("key-pass", r.sshKeyPassphrase());
        assertFalse(Files.readString(file).contains("ssh-secret"));
        assertFalse(Files.readString(file).contains("key-pass"));
        assertEquals(List.of("/tmp/a.sql"), reload.recentFiles());
        List<DbConfig.OpenTab> tabs = reload.loadOpenTabs();
        assertEquals(1, tabs.size());
        assertEquals("Query 1", tabs.get(0).title());
        assertEquals("select 1", tabs.get(0).sql());
        assertEquals("/tmp/a.sql", tabs.get(0).filePath());
        assertEquals("adv", tabs.get(0).connectionId());
    }

    @Test
    void tableTransferCopiesRowsAndCreatesTarget() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("htx", "Transfer H2", "h2",
                "jdbc:h2:mem:dbclient_transfer_test;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            QueryBatch setup = session.executeScript("""
                    create table src_items(id int primary key, name varchar(50), extra varchar(20));
                    insert into src_items values (1,'A','x'),(2,'B','y'),(3,'C','z');
                    """, 100, 10);
            assertTrue(setup.success(), setup::error);
            TableInfo src = session.tables().stream().filter(t -> t.name().equalsIgnoreCase("SRC_ITEMS")).findFirst().orElseThrow();
            var report = net.thevpc.dbclient.core.session.TableTransferService.copyTable(
                    session, src, session, "dst_items", true);
            assertEquals(3, report.rows());
            assertTrue(report.createdTarget());
            var q = session.executeScript("select name from \"dst_items\" order by id", 10, 10);
            assertTrue(q.success(), q::error);
            assertEquals(3, q.lastResult().rowCount());
            assertEquals("A", q.lastResult().value(0, 0));
            // existing target with subset columns: map by name
            session.executeScript("create table dst_partial(name varchar(50))", 10, 10);
            var report2 = net.thevpc.dbclient.core.session.TableTransferService.copyTable(
                    session, src, session, "dst_partial", false);
            assertEquals(3, report2.rows());
            var q2 = session.executeScript("select count(*) from dst_partial", 10, 10);
            assertEquals(3L, ((Number) q2.lastResult().value(0, 0)).longValue());
        }
    }

    @Test
    void sqlVariablesSubstituteOutsideStringsAndComments() {
        String sql = "select ':notme', :id, ${name}, :id from t -- :ignored\nwhere x = :score";
        assertEquals(List.of("id", "name", "score"),
                net.thevpc.dbclient.core.sql.SqlVariables.findNames(sql));
        String out = net.thevpc.dbclient.core.sql.SqlVariables.substitute(sql,
                java.util.Map.of("id", "42", "name", "O'Reilly", "score", "3.5"));
        assertTrue(out.contains("':notme'"));
        assertTrue(out.contains("42"));
        assertTrue(out.contains("'O''Reilly'"));
        assertTrue(out.contains("-- :ignored"));
        assertTrue(out.contains("3.5"));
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

    @Test
    void resultAggregatorGroupsAndPivots() {
        List<net.thevpc.dbclient.core.session.ResultColumn> cols = List.of(
                new net.thevpc.dbclient.core.session.ResultColumn("dept", "dept", "VARCHAR", java.sql.Types.VARCHAR, 20, 0, true, null),
                new net.thevpc.dbclient.core.session.ResultColumn("region", "region", "VARCHAR", java.sql.Types.VARCHAR, 20, 0, true, null),
                new net.thevpc.dbclient.core.session.ResultColumn("amount", "amount", "INTEGER", java.sql.Types.INTEGER, 10, 0, true, null));
        List<Object[]> rows = List.of(
                new Object[]{"A", "east", 10},
                new Object[]{"A", "west", 20},
                new Object[]{"B", "east", 5},
                new Object[]{"A", "east", 15});
        QueryResultSet source = QueryResultSet.rows("select dept, region, amount from t", cols, rows, false, 4);
        QueryResultSet grouped = net.thevpc.dbclient.core.session.ResultAggregator.group(
                source, new int[]{0}, 2, net.thevpc.dbclient.core.session.ResultAggregator.Function.SUM);
        assertEquals(2, grouped.rowCount());
        assertEquals(2, grouped.columnCount());
        assertEquals("dept", grouped.columns().get(0).label());
        assertEquals("SUM(amount)", grouped.columns().get(1).label());
        assertEquals("A", grouped.value(0, 0));
        assertEquals(45L, ((Number) grouped.value(0, 1)).longValue());
        assertEquals("B", grouped.value(1, 0));
        assertEquals(5L, ((Number) grouped.value(1, 1)).longValue());

        QueryResultSet distinct = net.thevpc.dbclient.core.session.ResultAggregator.group(
                source, new int[]{0}, 1, net.thevpc.dbclient.core.session.ResultAggregator.Function.COUNT_DISTINCT);
        assertEquals(2L, ((Number) distinct.value(0, 1)).longValue());
        assertEquals(1L, ((Number) distinct.value(1, 1)).longValue());

        QueryResultSet pivot = net.thevpc.dbclient.core.session.ResultAggregator.pivot(
                source, new int[]{0}, 1, 2, net.thevpc.dbclient.core.session.ResultAggregator.Function.SUM);
        assertEquals(3, pivot.columnCount());
        assertEquals("east", pivot.columns().get(1).label());
        assertEquals("west", pivot.columns().get(2).label());
        assertEquals(2, pivot.rowCount());
        assertEquals(25L, ((Number) pivot.value(0, 1)).longValue());
        assertEquals(20L, ((Number) pivot.value(0, 2)).longValue());
        assertEquals(5L, ((Number) pivot.value(1, 1)).longValue());
        assertNull(pivot.value(1, 2));

        QueryResultSet count = net.thevpc.dbclient.core.session.ResultAggregator.group(
                source, new int[]{0}, 2, net.thevpc.dbclient.core.session.ResultAggregator.Function.COUNT, "rows");
        assertEquals("rows", count.columns().get(1).label());
        assertEquals(3L, ((Number) count.value(0, 1)).longValue());
    }

    @Test
    void sqlLinterFindsCommonIssues() {
        var selectStar = net.thevpc.dbclient.core.sql.SqlLinter.lint(
                "select * from users u join orders o on u.id = o.user_id where u.id = 1");
        assertTrue(selectStar.stream().anyMatch(i -> i.code().equals("select-star") && i.severity() == net.thevpc.dbclient.core.sql.SqlLinter.Severity.INFO));
        var deleteNoWhere = net.thevpc.dbclient.core.sql.SqlLinter.lint("delete from users");
        assertTrue(deleteNoWhere.stream().anyMatch(i -> i.code().equals("dml-without-where")));
        var updateNoWhere = net.thevpc.dbclient.core.sql.SqlLinter.lint("update users set name = 'x'");
        assertTrue(updateNoWhere.stream().anyMatch(i -> i.code().equals("dml-without-where")));
        var paren = net.thevpc.dbclient.core.sql.SqlLinter.lint("select count(1 from t");
        assertTrue(paren.stream().anyMatch(i -> i.code().equals("unbalanced-paren") && i.severity() == net.thevpc.dbclient.core.sql.SqlLinter.Severity.ERROR));
        var trailing = net.thevpc.dbclient.core.sql.SqlLinter.lint("select a, from t");
        assertTrue(trailing.stream().anyMatch(i -> i.code().equals("trailing-comma")));
        var join = net.thevpc.dbclient.core.sql.SqlLinter.lint("select a.id from a join b where a.id = 1");
        assertTrue(join.stream().anyMatch(i -> i.code().equals("join-without-on")));
        var pg = net.thevpc.dbclient.core.sql.SqlLinter.lint("select `name` from users",
                net.thevpc.dbclient.core.sql.DbDialects.get("postgresql"));
        assertTrue(pg.stream().anyMatch(i -> i.code().equals("dialect-backtick")));
        var clean = net.thevpc.dbclient.core.sql.SqlLinter.lint(
                "select u.id, u.name from users u join orders o on o.user_id = u.id where u.id = 1");
        assertTrue(clean.isEmpty(), clean::toString);
    }

    @Test
    void nativeDumpPlansAvoidPasswordsInArgumentsAndH2RoundTrips() throws Exception {
        DbConnectionInfo pg = new DbConnectionInfo("pg1", "Postgres", "postgresql",
                "jdbc:postgresql://db.example:5433/sales?ssl=true", "alice", "s3cr3t", true, false, "blue");
        var dump = net.thevpc.dbclient.core.session.NativeDbTools.dumpPlan(pg, Path.of("/tmp/sales.sql"));
        assertTrue(dump.program().endsWith("pg_dump"), dump.program());
        assertTrue(dump.args().contains("db.example"));
        assertTrue(dump.args().contains("5433"));
        assertTrue(dump.args().contains("sales"));
        assertFalse(dump.args().stream().anyMatch(a -> a.contains("s3cr3t")));
        assertEquals("s3cr3t", dump.env().get("PGPASSWORD"));
        var restore = net.thevpc.dbclient.core.session.NativeDbTools.restorePlan(pg, Path.of("/tmp/sales.sql"));
        assertTrue(restore.program().endsWith("psql"), restore.program());
        assertFalse(restore.args().stream().anyMatch(a -> a.contains("s3cr3t")));
        assertEquals("s3cr3t", restore.env().get("PGPASSWORD"));

        DbConnectionInfo mysql = new DbConnectionInfo("my1", "MySQL", "mysql",
                "jdbc:mysql://localhost:3307/shop", "root", "p@ss", true, false, "blue");
        var mplan = net.thevpc.dbclient.core.session.NativeDbTools.dumpPlan(mysql, Path.of("/tmp/shop.sql"));
        assertTrue(mplan.program().contains("mysqldump") || mplan.program().contains("mariadb-dump"));
        assertFalse(mplan.args().stream().anyMatch(a -> a.contains("p@ss")));
        assertEquals("p@ss", mplan.env().get("MYSQL_PWD"));
        assertTrue(mplan.args().contains("--result-file=/tmp/shop.sql"));

        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hdump", "H2 Dump", "h2",
                "jdbc:h2:mem:dbclient_dump_test;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        Path dumpFile = Files.createTempDirectory("dbclient-h2-dump-").resolve("backup.sql");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("""
                    create table dump_items(id int primary key, label varchar(50));
                    insert into dump_items values (1, 'one'), (2, 'two');
                    """, 10, 10);
            assertTrue(setup.success(), setup::error);
            String out = net.thevpc.dbclient.core.session.NativeDbTools.dump(session, dumpFile);
            assertTrue(Files.isRegularFile(dumpFile));
            assertTrue(out.contains("SCRIPT TO"), out);
            var clear = session.executeScript("drop table dump_items", 10, 10);
            assertTrue(clear.success(), clear::error);
            String restored = net.thevpc.dbclient.core.session.NativeDbTools.restore(session, dumpFile);
            assertTrue(restored.contains("RUNSCRIPT"), restored);
            var verify = session.executeScript("select label from dump_items order by id", 10, 10);
            assertTrue(verify.success(), verify::error);
            assertEquals(2, verify.lastResult().rowCount());
            assertEquals("one", verify.lastResult().value(0, 0));
            assertEquals("two", verify.lastResult().value(1, 0));
            var status = net.thevpc.dbclient.core.session.NativeDbTools.status(info);
            assertTrue(status.supported());
            assertTrue(status.dumpAvailable());
            assertTrue(status.restoreAvailable());
        }
        var sqlite = new DbConnectionInfo("sq1", "SQLite", "sqlite", "jdbc:sqlite:/tmp/app.db", "", "", true, false, "blue");
        var splan = net.thevpc.dbclient.core.session.NativeDbTools.dumpPlan(sqlite, Path.of("/tmp/app.sql"));
        assertTrue(splan.args().contains("/tmp/app.db"));
        assertTrue(splan.args().contains(".dump"));
    }

    @Test
    void viewAndSequenceDdlIsAvailable() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hv", "H2 View", "h2",
                "jdbc:h2:mem:dbclient_view_test;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("""
                    create table v_src(id int, label varchar(20));
                    insert into v_src values (1, 'x');
                    create view v_items as select id, label from v_src;
                    create sequence seq_items start with 5 increment by 2;
                    """, 10, 10);
            assertTrue(setup.success(), setup::error);
            TableInfo view = session.tables().stream()
                    .filter(t -> t.name().equalsIgnoreCase("v_items") && t.view())
                    .findFirst().orElseThrow();
            String viewDdl = net.thevpc.dbclient.core.sql.SchemaDdlGenerator.generateTableDdl(session, view);
            assertTrue(viewDdl.toUpperCase(java.util.Locale.ROOT).contains("CREATE VIEW"), viewDdl);
            assertTrue(viewDdl.toUpperCase(java.util.Locale.ROOT).contains("V_ITEMS"), viewDdl);
            var seq = session.sequences().stream().filter(s -> s.name().equalsIgnoreCase("seq_items")).findFirst().orElseThrow();
            String seqDdl = net.thevpc.dbclient.core.sql.SchemaDdlGenerator.generateSequenceDdl(session, seq);
            assertTrue(seqDdl.toUpperCase(java.util.Locale.ROOT).contains("CREATE SEQUENCE"), seqDdl);
        }
    }

    @Test
    void connectionPoolReusesShortLivedSessions() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hpool", "H2 Pool", "h2",
                "jdbc:h2:mem:dbclient_pool_test;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try {
            try (JdbcSession session = JdbcSession.open(info, dm)) {
                var r = session.executeScript("create table pool_t(id int primary key); insert into pool_t values (7);", 10, 10);
                assertTrue(r.success(), r::error);
            }
            assertEquals(0, dm.poolIdleCount());
            dm.setPooling(true, 2);
            try (JdbcSession session = JdbcSession.open(info, dm)) {
                var q = session.executeScript("select id from pool_t", 10, 10);
                assertTrue(q.success(), q::error);
                assertEquals(7, ((Number) q.lastResult().value(0, 0)).intValue());
            }
            assertEquals(1, dm.poolIdleCount());
            try (JdbcSession session = JdbcSession.open(info, dm)) {
                assertEquals(0, dm.poolIdleCount());
                var r = session.executeScript("insert into pool_t values (8)", 10, 10);
                assertTrue(r.success(), r::error);
            }
            assertEquals(1, dm.poolIdleCount());
            dm.setPooling(false, 2);
            assertEquals(0, dm.poolIdleCount());
        } finally {
            dm.close();
        }
    }

    @Test
    void proxyConfigParsesAndMergesExtraProperties() {
        var cfg = net.thevpc.dbclient.core.config.DbProxyConfig.parse(
                "sslmode=require;proxy.type=socks5;proxy.host=127.0.0.1;proxy.port=1080");
        assertTrue(cfg.enabled());
        assertTrue(cfg.isSocks());
        assertEquals("127.0.0.1", cfg.host());
        assertEquals(1080, cfg.port());
        String merged = net.thevpc.dbclient.core.config.DbProxyConfig.merge(
                "sslmode=require;proxy.type=http;proxy.host=old;proxy.port=1", "socks5", "proxy.lan", 9050);
        assertTrue(merged.contains("sslmode=require"));
        assertTrue(merged.contains("proxy.type=socks5"));
        assertTrue(merged.contains("proxy.host=proxy.lan"));
        assertTrue(merged.contains("proxy.port=9050"));
        assertFalse(merged.contains("proxy.lan;proxy.port=1"));
        String cleared = net.thevpc.dbclient.core.config.DbProxyConfig.merge(
                "sslmode=require;proxy.type=http;proxy.host=x;proxy.port=1", "none", "", 0);
        assertEquals("sslmode=require", cleared);
        assertFalse(net.thevpc.dbclient.core.config.DbProxyConfig.parse(
                "proxy.type=socks5;proxy.host=;proxy.port=0").enabled());
    }

    @Test
    void pluginCatalogLoadsBundledAndCustomEntries() throws Exception {
        var bundled = net.thevpc.dbclient.core.plugin.DbPluginCatalog.load();
        assertTrue(bundled.stream().anyMatch(e -> e.id().equals("hello")));
        assertTrue(bundled.stream().anyMatch(e -> e.coordinate().contains("dbclient-plugin-excel")));
        Path custom = Files.createTempFile("dbclient-catalog-", ".tsv");
        Files.writeString(custom, """
                # custom catalog
                custom\tCustom Plugin\tcom.acme:custom-plugin:2.0.0\tTesting\tA custom catalog entry
                bad line without tabs
                """);
        var merged = net.thevpc.dbclient.core.plugin.DbPluginCatalog.load(custom);
        assertTrue(merged.stream().anyMatch(e -> e.id().equals("custom") && e.coordinate().equals("com.acme:custom-plugin:2.0.0")));
        assertTrue(merged.stream().anyMatch(e -> e.id().equals("hello")));
    }

    @Test
    void csvPreviewEncodingAndColumnMappingImport() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("himpmap", "H2 Import Map", "h2",
                "jdbc:h2:mem:dbclient_import_map;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        Path csv = Files.createTempFile("dbclient-import-map-", ".csv");
        Files.writeString(csv, "Prénom;Nom;Ignored\nÉlodie;Durand;x\nLinus;Torvalds;y\n",
                java.nio.charset.Charset.forName("ISO-8859-1"));
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("create table mapped_people(first_name varchar(50), last_name varchar(50))", 10, 10);
            assertTrue(setup.success(), setup::error);
            var importer = new net.thevpc.dbclient.core.spi.CsvTableImporter();
            Map<String, Object> previewOptions = new java.util.HashMap<>();
            previewOptions.put("delimiter", ';');
            previewOptions.put("encoding", "ISO-8859-1");
            var preview = importer.preview(csv, true, previewOptions, 5);
            assertNotNull(preview);
            assertEquals(List.of("Prénom", "Nom", "Ignored"), preview.sourceColumns());
            assertEquals(2, preview.rows().size());
            assertEquals("Élodie", preview.rows().get(0).get(0));

            Map<String, Object> options = new java.util.HashMap<>(previewOptions);
            Map<Integer, String> mapping = new java.util.LinkedHashMap<>();
            mapping.put(0, "first_name");
            mapping.put(1, "last_name");
            options.put("columnMapping", mapping);
            int count = importer.importFile(session, "PUBLIC.MAPPED_PEOPLE", csv, true, options);
            assertEquals(2, count);
            var q = session.executeScript("select first_name, last_name from mapped_people order by first_name", 10, 10);
            assertTrue(q.success(), q::error);
            assertEquals("Linus", q.lastResult().value(0, 0));
            assertEquals("Torvalds", q.lastResult().value(0, 1));
            assertEquals("Élodie", q.lastResult().value(1, 0));
            assertEquals("Durand", q.lastResult().value(1, 1));

            // duplicate target mapping is rejected clearly
            Map<Integer, String> bad = new java.util.LinkedHashMap<>();
            bad.put(0, "first_name");
            bad.put(1, "first_name");
            assertThrows(RuntimeException.class, () -> net.thevpc.dbclient.core.sql.CsvImporter.importRecords(
                    session, "PUBLIC.MAPPED_PEOPLE", List.of(List.of("A", "B")), false, true, bad));
        }
    }

    @Test
    void resultColumnStatistics() {
        List<net.thevpc.dbclient.core.session.ResultColumn> cols = List.of(
                new net.thevpc.dbclient.core.session.ResultColumn("id", "id", "INTEGER", java.sql.Types.INTEGER, 10, 0, false, null),
                new net.thevpc.dbclient.core.session.ResultColumn("name", "name", "VARCHAR", java.sql.Types.VARCHAR, 20, 0, true, null),
                new net.thevpc.dbclient.core.session.ResultColumn("amount", "amount", "DECIMAL", java.sql.Types.DECIMAL, 10, 2, true, null),
                new net.thevpc.dbclient.core.session.ResultColumn("note", "note", "VARCHAR", java.sql.Types.VARCHAR, 20, 0, true, null));
        List<Object[]> rows = List.of(
                new Object[]{1, "Ada", new java.math.BigDecimal("10.5"), null},
                new Object[]{2, "", new java.math.BigDecimal("20.5"), "x"},
                new Object[]{3, "Ada", null, "y"},
                new Object[]{4, null, new java.math.BigDecimal("5.25"), null});
        QueryResultSet result = QueryResultSet.rows("select * from t", cols, rows, false, 2);
        List<net.thevpc.dbclient.core.session.ResultStatistics.ColumnStats> stats =
                net.thevpc.dbclient.core.session.ResultStatistics.compute(result);
        assertEquals(4, stats.size());
        var id = stats.get(0);
        assertTrue(id.numeric());
        assertEquals(4, id.nonNullCount());
        assertEquals(0, id.nullCount());
        assertEquals(4, id.distinctCount());
        assertEquals("1", id.min());
        assertEquals("4", id.max());
        assertEquals(0, new java.math.BigDecimal("10").compareTo(id.sum()));
        assertEquals(0, new java.math.BigDecimal("2.5").compareTo(id.avg()));
        var name = stats.get(1);
        assertFalse(name.numeric());
        assertEquals(3, name.nonNullCount());
        assertEquals(1, name.nullCount());
        assertEquals(2, name.distinctCount());
        assertEquals("", name.min());
        assertEquals("Ada", name.max());
        assertNull(name.sum());
        var amount = stats.get(2);
        assertTrue(amount.numeric());
        assertEquals(3, amount.nonNullCount());
        assertEquals(1, amount.nullCount());
        assertEquals(0, new java.math.BigDecimal("36.25").compareTo(amount.sum()));
        assertEquals(0, new java.math.BigDecimal("36.25").divide(new java.math.BigDecimal("3"), java.math.MathContext.DECIMAL64)
                .compareTo(amount.avg()));
        var note = stats.get(3);
        assertEquals(2, note.nonNullCount());
        assertEquals(2, note.nullCount());
        assertEquals(2, note.distinctCount());
        assertFalse(note.numeric());
    }

    @Test
    void exportersHonorEncodingOption() throws Exception {
        List<net.thevpc.dbclient.core.session.ResultColumn> cols = List.of(
                new net.thevpc.dbclient.core.session.ResultColumn("Prénom", "Prénom", "VARCHAR", java.sql.Types.VARCHAR, 30, 0, true, null));
        List<Object[]> rows = new java.util.ArrayList<>();
        rows.add(new Object[]{"Élodie"});
        QueryResultSet result = QueryResultSet.rows("select 1", cols, rows, false, 1);
        var csv = net.thevpc.dbclient.core.spi.ResultExporters.builtins().stream()
                .filter(e -> e.id().equals("csv")).findFirst().orElseThrow();
        Path latin1 = Files.createTempFile("dbclient-export-", ".csv");
        csv.export(result, latin1, Map.of("encoding", "ISO-8859-1"));
        byte[] bytes = Files.readAllBytes(latin1);
        String decoded = new String(bytes, java.nio.charset.Charset.forName("ISO-8859-1"));
        assertTrue(decoded.contains("Prénom"));
        assertTrue(decoded.contains("Élodie"));
        // UTF-8 would encode É as two bytes; Latin-1 must encode it as one 0xC9 byte
        assertTrue(decoded.contains("É"));
        boolean hasUtf8C3 = false;
        for (byte b : bytes) {
            if ((b & 0xFF) == 0xC3) {
                hasUtf8C3 = true;
                break;
            }
        }
        assertFalse(hasUtf8C3);

        var xml = net.thevpc.dbclient.core.spi.ResultExporters.builtins().stream()
                .filter(e -> e.id().equals("xml")).findFirst().orElseThrow();
        Path xmlOut = Files.createTempFile("dbclient-export-", ".xml");
        xml.export(result, xmlOut, Map.of("encoding", "UTF-16"));
        String xmlText = Files.readString(xmlOut, java.nio.charset.StandardCharsets.UTF_16);
        assertTrue(xmlText.contains("encoding=\"UTF-16\""));
        assertTrue(xmlText.contains("Élodie"));
    }

    @Test
    void tableCompareFindsAddedRemovedAndChangedRows() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hcmp", "H2 Compare", "h2",
                "jdbc:h2:mem:dbclient_compare_test;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("""
                    create table cmp_left(id int primary key, name varchar(30), amount int);
                    create table cmp_right(id int primary key, name varchar(30), amount int);
                    insert into cmp_left values (1,'A',10),(2,'B',20),(3,'C',30);
                    insert into cmp_right values (1,'A',10),(2,'B',25),(4,'D',40);
                    """, 10, 10);
            assertTrue(setup.success(), setup::error);
            TableInfo left = session.tables().stream().filter(t -> t.name().equalsIgnoreCase("CMP_LEFT")).findFirst().orElseThrow();
            TableInfo right = session.tables().stream().filter(t -> t.name().equalsIgnoreCase("CMP_RIGHT")).findFirst().orElseThrow();
            var report = net.thevpc.dbclient.core.session.TableCompareService.compareTables(session, left, session, right);
            assertEquals(1, report.added());
            assertEquals(1, report.removed());
            assertEquals(1, report.changed());
            assertEquals(1, report.unchanged());
            assertEquals(3, report.totalDifferences());
            assertEquals(List.of("ID"), report.keyColumns());
            assertEquals(List.of("ID", "NAME", "AMOUNT"), report.columns());
            var changed = report.diffs().stream().filter(d -> d.change() == net.thevpc.dbclient.core.session.TableCompareService.Change.CHANGED)
                    .findFirst().orElseThrow();
            assertEquals("ID=2", changed.keyText());
            assertEquals("AMOUNT", changed.fields().get(0).column());
            assertEquals("20", changed.fields().get(0).left());
            assertEquals("25", changed.fields().get(0).right());
            QueryResultSet diff = net.thevpc.dbclient.core.session.TableCompareService.toResultSet(report);
            assertEquals(5, diff.columnCount());
            assertEquals(7, diff.rowCount());
            assertTrue(diff.rows().stream().anyMatch(r -> "REMOVED".equals(r[0]) && "C".equals(r[3])));
            assertTrue(diff.rows().stream().anyMatch(r -> "ADDED".equals(r[0]) && "D".equals(r[4])));
            assertTrue(diff.rows().stream().anyMatch(r -> "CHANGED".equals(r[0]) && "25".equals(r[4])));
        }
    }

    @Test
    void jsonAndTsonImportSupportPreviewAndColumnMapping() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hjsmap", "H2 JSON Map", "h2",
                "jdbc:h2:mem:dbclient_json_map;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        Path json = Files.createTempFile("dbclient-json-map-", ".json");
        Files.writeString(json, "[{\"name\":\"Ada\",\"id\":1,\"extra\":\"x\"},{\"name\":\"Linus\",\"id\":2,\"extra\":\"y\"}]");
        Path tson = Files.createTempFile("dbclient-tson-map-", ".tson");
        Files.writeString(tson, "{ columns: [\"name\", \"id\", \"extra\"], rows: [[\"Grace\", 3, \"z\"], [\"Alan\", 4, \"w\"]] }");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("create table json_people(person_name varchar(40), person_id int)", 10, 10);
            assertTrue(setup.success(), setup::error);
            var jsonImporter = new net.thevpc.dbclient.core.spi.JsonTableImporter();
            var preview = jsonImporter.preview(json, false, Map.of(), 10);
            assertNotNull(preview);
            assertEquals(List.of("name", "id", "extra"), preview.sourceColumns());
            assertEquals(2, preview.rows().size());
            Map<String, Object> opts = new java.util.HashMap<>();
            Map<Integer, String> mapping = new java.util.LinkedHashMap<>();
            mapping.put(0, "person_name");
            mapping.put(1, "person_id");
            opts.put("columnMapping", mapping);
            assertEquals(2, jsonImporter.importFile(session, "PUBLIC.JSON_PEOPLE", json, false, opts));

            var tsonImporter = new net.thevpc.dbclient.core.spi.TsonTableImporter();
            var tpreview = tsonImporter.preview(tson, false, Map.of(), 10);
            assertNotNull(tpreview);
            assertEquals(List.of("name", "id", "extra"), tpreview.sourceColumns());
            assertEquals(2, tpreview.rows().size());
            assertEquals(2, tsonImporter.importFile(session, "PUBLIC.JSON_PEOPLE", tson, false, opts));
            var q = session.executeScript("select person_id, person_name from json_people order by person_id", 10, 10);
            assertTrue(q.success(), q::error);
            assertEquals(4, q.lastResult().rowCount());
            assertEquals("Ada", q.lastResult().value(0, 1));
            assertEquals("Grace", q.lastResult().value(2, 1));
        }
    }

    @Test
    void schemaDdlExportsTablesViewsAndSequences() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hschema", "H2 Schema DDL", "h2",
                "jdbc:h2:mem:dbclient_schema_ddl;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("""
                    create table product(id int primary key, name varchar(40));
                    create view product_names as select name from product;
                    create sequence product_seq start with 10;
                    create index idx_product_name on product(name);
                    """, 10, 10);
            assertTrue(setup.success(), setup::error);
            String ddl = net.thevpc.dbclient.core.sql.SchemaDdlGenerator.generateSchemaDdl(session, "PUBLIC");
            assertTrue(ddl.contains("CREATE TABLE"), ddl);
            assertTrue(ddl.contains("CREATE VIEW"), ddl);
            assertTrue(ddl.contains("CREATE SEQUENCE"), ddl);
            assertTrue(ddl.contains("CREATE INDEX"), ddl);
            assertTrue(ddl.contains("PRODUCT"), ddl);
            int tablePos = ddl.indexOf("CREATE TABLE");
            int viewPos = ddl.indexOf("CREATE VIEW");
            assertTrue(tablePos >= 0 && viewPos > tablePos, "tables before views");
            assertTrue(ddl.contains("-- dbclient schema DDL (PUBLIC)"));
        }
    }

    @Test
    void xmlImportSupportsPreviewAndColumnMapping() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hxmlmap", "H2 XML Map", "h2",
                "jdbc:h2:mem:dbclient_xml_map;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        Path xml = Files.createTempFile("dbclient-xml-map-", ".xml");
        Files.writeString(xml, """
                <?xml version="1.0" encoding="UTF-8"?>
                <result>
                  <row><name>Ada</name><id>1</id><extra>x</extra></row>
                  <row><name>Linus</name><id>2</id><extra>y</extra></row>
                </result>
                """);
        Path records = Files.createTempFile("dbclient-xml-records-", ".xml");
        Files.writeString(records, """
                <items>
                  <item><name>Grace</name><id>3</id></item>
                  <item><name>Alan</name><id>4</id></item>
                </items>
                """);
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("create table xml_people(person_name varchar(40), person_id int)", 10, 10);
            assertTrue(setup.success(), setup::error);
            var importer = new net.thevpc.dbclient.core.spi.XmlTableImporter();
            var preview = importer.preview(xml, false, Map.of(), 10);
            assertNotNull(preview);
            assertEquals(List.of("name", "id", "extra"), preview.sourceColumns());
            assertEquals(2, preview.rows().size());
            assertEquals("Ada", preview.rows().get(0).get(0));
            Map<String, Object> opts = new java.util.HashMap<>();
            Map<Integer, String> mapping = new java.util.LinkedHashMap<>();
            mapping.put(0, "person_name");
            mapping.put(1, "person_id");
            opts.put("columnMapping", mapping);
            assertEquals(2, importer.importFile(session, "PUBLIC.XML_PEOPLE", xml, false, opts));
            var rpreview = importer.preview(records, false, Map.of(), 10);
            assertNotNull(rpreview);
            assertEquals(2, rpreview.rows().size());
            assertEquals(2, importer.importFile(session, "PUBLIC.XML_PEOPLE", records, false, opts));
            var q = session.executeScript("select person_id, person_name from xml_people order by person_id", 10, 10);
            assertTrue(q.success(), q::error);
            assertEquals(4, q.lastResult().rowCount());
            assertEquals("Ada", q.lastResult().value(0, 1));
            assertEquals("Grace", q.lastResult().value(2, 1));
            var registered = foundXmlImporter(registry);
            assertNotNull(registered);
        }
    }

    private static net.thevpc.dbclient.core.spi.DbTableImporter foundXmlImporter(
            net.thevpc.dbclient.core.plugin.DbClientRegistry registry) {
        return registry.extensions(net.thevpc.dbclient.core.spi.DbTableImporter.class).stream()
                .filter(i -> i.id().equals("xml")).findFirst().orElse(null);
    }

    @Test
    void schemaCompareFindsMissingExtraAndChangedColumns() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo leftInfo = new DbConnectionInfo("hscmp1", "H2 Schema Left", "h2",
                "jdbc:h2:mem:dbclient_schema_cmp_left;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        DbConnectionInfo rightInfo = new DbConnectionInfo("hscmp2", "H2 Schema Right", "h2",
                "jdbc:h2:mem:dbclient_schema_cmp_right;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession left = JdbcSession.open(leftInfo, dm);
             JdbcSession right = JdbcSession.open(rightInfo, dm)) {
            var lsetup = left.executeScript("""
                    create table same_table(id int primary key, name varchar(30), old_col int);
                    create table missing_table(id int primary key);
                    """, 10, 10);
            assertTrue(lsetup.success(), lsetup::error);
            var rsetup = right.executeScript("""
                    create table same_table(id int primary key, name varchar(80), new_col int);
                    create table extra_table(id int primary key);
                    """, 10, 10);
            assertTrue(rsetup.success(), rsetup::error);
            var report = net.thevpc.dbclient.core.session.SchemaCompareService.compareSchemas(left, right, "PUBLIC");
            assertEquals(1, report.missingObjects());
            assertEquals(1, report.extraObjects());
            assertEquals(1, report.changedObjects());
            assertEquals(0, report.unchangedObjects());
            assertEquals(2, report.comparedObjects());
            var diffs = report.diffs();
            assertTrue(diffs.stream().anyMatch(d -> d.change() == net.thevpc.dbclient.core.session.SchemaCompareService.Change.MISSING_IN_TARGET
                    && d.objectName().equalsIgnoreCase("missing_table")));
            assertTrue(diffs.stream().anyMatch(d -> d.change() == net.thevpc.dbclient.core.session.SchemaCompareService.Change.MISSING_IN_SOURCE
                    && d.objectName().equalsIgnoreCase("extra_table")));
            assertTrue(diffs.stream().anyMatch(d -> d.objectName().equalsIgnoreCase("same_table")
                    && "TYPE".equals(d.kind()) && d.left() != null && d.left().contains("30")
                    && d.right() != null && d.right().contains("80")));
            assertTrue(diffs.stream().anyMatch(d -> d.objectName().equalsIgnoreCase("same_table")
                    && "COLUMN".equals(d.kind()) && d.detail().toLowerCase(java.util.Locale.ROOT).contains("old_col")));
            assertTrue(diffs.stream().anyMatch(d -> d.objectName().equalsIgnoreCase("same_table")
                    && "COLUMN".equals(d.kind()) && d.detail().toLowerCase(java.util.Locale.ROOT).contains("new_col")));
            QueryResultSet grid = net.thevpc.dbclient.core.session.SchemaCompareService.toResultSet(report);
            assertEquals(6, grid.columnCount());
            assertTrue(grid.rowCount() >= 4);
        }
    }

    @Test
    void filterPresetsPersistAndReplaceByName() throws Exception {
        Path file = Files.createTempDirectory("dbclient-filters-").resolve("dbclient.properties");
        DbConfig cfg = new DbConfig(file);
        cfg.addFilterPreset("Active", "status = 1");
        cfg.addFilterPreset("Names", "name like 'A%'");
        cfg.addFilterPreset("Active", "status = 2");
        List<DbConfig.FilterPreset> list = new DbConfig(file).filterPresets();
        assertEquals(2, list.size());
        assertEquals("Active", list.get(0).name());
        assertEquals("status = 2", list.get(0).filter());
        assertEquals("Names", list.get(1).name());
        cfg.removeFilterPreset("Active");
        assertEquals(1, new DbConfig(file).filterPresets().size());
        assertEquals("Names", new DbConfig(file).filterPresets().get(0).name());
    }

    @Test
    void dataSearchSupportsMatchModesAndEscapedWildcards() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hsearch", "H2 Search", "h2",
                "jdbc:h2:mem:dbclient_search_modes;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("""
                    create table people(id int primary key, name varchar(40));
                    insert into people values (1,'Ada'),(2,'Adam'),(3,'Grace'),(4,'100%');
                    """, 10, 10);
            assertTrue(setup.success(), setup::error);
            var contains = net.thevpc.dbclient.core.session.DataSearchService.search(session, "ada", null, 20,
                    net.thevpc.dbclient.core.session.DataSearchService.MatchMode.CONTAINS);
            assertEquals(2, contains.size());
            var exact = net.thevpc.dbclient.core.session.DataSearchService.search(session, "ada", null, 20,
                    net.thevpc.dbclient.core.session.DataSearchService.MatchMode.EXACT);
            assertEquals(1, exact.size());
            assertEquals("Ada", exact.get(0).value());
            var starts = net.thevpc.dbclient.core.session.DataSearchService.search(session, "ada", null, 20,
                    net.thevpc.dbclient.core.session.DataSearchService.MatchMode.STARTS_WITH);
            assertEquals(2, starts.size());
            var ends = net.thevpc.dbclient.core.session.DataSearchService.search(session, "ace", null, 20,
                    net.thevpc.dbclient.core.session.DataSearchService.MatchMode.ENDS_WITH);
            assertEquals(1, ends.size());
            assertEquals("Grace", ends.get(0).value());
            var percent = net.thevpc.dbclient.core.session.DataSearchService.search(session, "%", null, 20,
                    net.thevpc.dbclient.core.session.DataSearchService.MatchMode.CONTAINS);
            assertEquals(1, percent.size());
            assertEquals("100%", percent.get(0).value());
            var filtered = net.thevpc.dbclient.core.session.DataSearchService.search(session, "a", "peo", 20,
                    net.thevpc.dbclient.core.session.DataSearchService.MatchMode.CONTAINS);
            assertTrue(filtered.size() >= 3);
        }
    }

    @Test
    void removeSingleHistoryEntryKeepsOtherHistory() throws Exception {
        Path file = Files.createTempDirectory("dbclient-hist-").resolve("dbclient.properties");
        DbConfig cfg = new DbConfig(file);
        var first = new DbQueryHistoryEntry("H2", "select 1", java.time.Instant.ofEpochMilli(1000), 5, true);
        var second = new DbQueryHistoryEntry("H2", "select 2", java.time.Instant.ofEpochMilli(2000), 6, true);
        cfg.addHistory(first);
        cfg.addHistory(second);
        assertEquals(2, cfg.history().size());
        cfg.removeHistoryEntry(second);
        List<DbQueryHistoryEntry> remaining = new DbConfig(file).history();
        assertEquals(1, remaining.size());
        assertEquals("select 1", remaining.get(0).sql());
    }

    @Test
    void createAndDropIndexDdlExecute() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hidx", "H2 Index", "h2",
                "jdbc:h2:mem:dbclient_index_ddl;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("create table indexed_t(id int primary key, a varchar(30), b int)", 10, 10);
            assertTrue(setup.success(), setup::error);
            TableInfo t = session.tables().stream().filter(x -> x.name().equalsIgnoreCase("INDEXED_T")).findFirst().orElseThrow();
            String create = net.thevpc.dbclient.core.sql.SchemaDdlGenerator.createIndexSql(
                    session, t, "idx_indexed_ab", List.of("A", "B"), true);
            assertTrue(create.toUpperCase().contains("CREATE UNIQUE INDEX"));
            var r = session.executeScript(create, 10, 10);
            assertTrue(r.success(), r::error);
            assertTrue(session.indexes(t).stream().anyMatch(i -> i.name().equalsIgnoreCase("idx_indexed_ab") && i.unique()));
            String drop = net.thevpc.dbclient.core.sql.SchemaDdlGenerator.dropIndexSql(session, t, "idx_indexed_ab");
            var d = session.executeScript(drop, 10, 10);
            assertTrue(d.success(), d::error);
            assertFalse(session.indexes(t).stream().anyMatch(i -> i.name().equalsIgnoreCase("idx_indexed_ab")));
            String auto = net.thevpc.dbclient.core.sql.SchemaDdlGenerator.createIndexSql(
                    session, t, "", List.of("A"), false);
            assertTrue(auto.toUpperCase().contains("IDX_INDEXED_T_A"), auto);
        }
    }

    @Test
    void createAndDropForeignKeyDdlExecute() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hfk", "H2 FK", "h2",
                "jdbc:h2:mem:dbclient_fk_ddl;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("""
                    create table fk_parent(id int primary key, code varchar(20) unique);
                    create table fk_child(id int primary key, parent_id int, parent_code varchar(20));
                    """, 10, 10);
            assertTrue(setup.success(), setup::error);
            TableInfo parent = session.tables().stream().filter(t -> t.name().equalsIgnoreCase("FK_PARENT")).findFirst().orElseThrow();
            TableInfo child = session.tables().stream().filter(t -> t.name().equalsIgnoreCase("FK_CHILD")).findFirst().orElseThrow();
            String create = net.thevpc.dbclient.core.sql.SchemaDdlGenerator.createForeignKeySql(
                    session, child, "fk_child_parent", List.of("PARENT_ID"), parent, List.of("ID"), "CASCADE", "NO ACTION");
            assertTrue(create.contains("FOREIGN KEY"), create);
            assertTrue(create.contains("ON DELETE CASCADE"), create);
            var r = session.executeScript(create, 10, 10);
            assertTrue(r.success(), r::error);
            var fks = session.foreignKeys(child);
            assertTrue(fks.stream().anyMatch(f -> f.name().equalsIgnoreCase("fk_child_parent")
                    && f.refTable().equalsIgnoreCase("FK_PARENT")
                    && f.deleteRule().equalsIgnoreCase("CASCADE")), fks::toString);
            String drop = net.thevpc.dbclient.core.sql.SchemaDdlGenerator.dropForeignKeySql(session, child, "fk_child_parent");
            assertTrue(drop.toUpperCase().contains("DROP CONSTRAINT"));
            var d = session.executeScript(drop, 10, 10);
            assertTrue(d.success(), d::error);
            assertFalse(session.foreignKeys(child).stream().anyMatch(f -> f.name().equalsIgnoreCase("fk_child_parent")));
        }
    }

    @Test
    void deleteRowsByPrimaryKeyInTransaction() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hdel", "H2 Delete", "h2",
                "jdbc:h2:mem:dbclient_row_delete;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("""
                    create table del_simple(id int primary key, name varchar(30));
                    insert into del_simple values (1,'A'),(2,'B'),(3,'C');
                    create table del_comp(a int, b int, note varchar(20), primary key (a, b));
                    insert into del_comp values (1,1,'x'),(1,2,'y'),(2,1,'z');
                    """, 10, 10);
            assertTrue(setup.success(), setup::error);
            TableInfo simple = session.tables().stream().filter(t -> t.name().equalsIgnoreCase("DEL_SIMPLE")).findFirst().orElseThrow();
            int deleted = net.thevpc.dbclient.core.session.TableRowDeleteService.deleteByPrimaryKeys(
                    session, simple, List.of("ID"), List.of(List.of(1), List.of(3)));
            assertEquals(2, deleted);
            var q = session.executeScript("select id from del_simple order by id", 10, 10);
            assertEquals(1, q.lastResult().rowCount());
            assertEquals(2, ((Number) q.lastResult().value(0, 0)).intValue());
            TableInfo comp = session.tables().stream().filter(t -> t.name().equalsIgnoreCase("DEL_COMP")).findFirst().orElseThrow();
            int d2 = net.thevpc.dbclient.core.session.TableRowDeleteService.deleteByPrimaryKeys(
                    session, comp, List.of("A", "B"), List.of(List.of(1, 2)));
            assertEquals(1, d2);
            var q2 = session.executeScript("select count(*) from del_comp", 10, 10);
            assertEquals(2L, ((Number) q2.lastResult().value(0, 0)).longValue());
        }
    }

    @Test
    void valueDistributionCountsAndOrdersValues() {
        List<net.thevpc.dbclient.core.session.ResultColumn> cols = List.of(
                new net.thevpc.dbclient.core.session.ResultColumn("name", "name", "VARCHAR", java.sql.Types.VARCHAR, 20, 0, true, null),
                new net.thevpc.dbclient.core.session.ResultColumn("amount", "amount", "DECIMAL", java.sql.Types.DECIMAL, 10, 2, true, null));
        List<Object[]> rows = List.of(
                new Object[]{"Ada", new java.math.BigDecimal("1.0")},
                new Object[]{"Ada", new java.math.BigDecimal("1.00")},
                new Object[]{"", new java.math.BigDecimal("2.5")},
                new Object[]{null, null});
        QueryResultSet result = QueryResultSet.rows("select * from t", cols, rows, false, 1);
        var nameDist = net.thevpc.dbclient.core.session.ResultStatistics.valueDistribution(result, 0, 10);
        assertEquals(3, nameDist.size());
        assertEquals("Ada", nameDist.get(0).value());
        assertEquals(2, nameDist.get(0).count());
        assertTrue(nameDist.stream().anyMatch(v -> v.value() == null && v.count() == 1));
        assertTrue(nameDist.stream().anyMatch(v -> "".equals(v.value()) && v.count() == 1));
        var amountDist = net.thevpc.dbclient.core.session.ResultStatistics.valueDistribution(result, 1, 10);
        assertEquals(3, amountDist.size());
        assertEquals(2, amountDist.get(0).count());
        assertEquals("1", amountDist.get(0).value());
        assertEquals(1, net.thevpc.dbclient.core.session.ResultStatistics.valueDistribution(result, 0, 1).size());
        assertTrue(net.thevpc.dbclient.core.session.ResultStatistics.valueDistribution(result, 5, 10).isEmpty());
    }

    @Test
    void schemaSearchFindsTablesColumnsAndSequences() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hfind", "H2 Find", "h2",
                "jdbc:h2:mem:dbclient_schema_search;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("""
                    create table customer_account(id int primary key, customer_name varchar(50), balance int);
                    create view customer_summary as select id, customer_name from customer_account;
                    create sequence customer_seq start with 1;
                    """, 10, 10);
            assertTrue(setup.success(), setup::error);
            var hits = net.thevpc.dbclient.core.session.SchemaSearchService.search(session, "customer", 200);
            assertTrue(hits.stream().anyMatch(h -> h.kind() == net.thevpc.dbclient.core.session.SchemaSearchService.Kind.TABLE
                    && h.name().equalsIgnoreCase("customer_account")));
            assertTrue(hits.stream().anyMatch(h -> h.kind() == net.thevpc.dbclient.core.session.SchemaSearchService.Kind.VIEW
                    && h.name().equalsIgnoreCase("customer_summary")));
            assertTrue(hits.stream().anyMatch(h -> h.kind() == net.thevpc.dbclient.core.session.SchemaSearchService.Kind.COLUMN
                    && h.name().equalsIgnoreCase("customer_name")
                    && h.table().equalsIgnoreCase("customer_account")));
            var seqHits = net.thevpc.dbclient.core.session.SchemaSearchService.search(session, "seq", 200);
            assertTrue(seqHits.stream().anyMatch(h -> h.kind() == net.thevpc.dbclient.core.session.SchemaSearchService.Kind.SEQUENCE
                    && h.name().equalsIgnoreCase("customer_seq")));
            assertTrue(net.thevpc.dbclient.core.session.SchemaSearchService.search(session, "customer", 1).size() == 1);
        }
    }

    @Test
    void connectionProfilesExportImportRoundTrip() throws Exception {
        DbConnectionInfo a = new DbConnectionInfo("c1", "Prod PG", "postgresql",
                "jdbc:postgresql://prod:5432/app", "app", "dbsecret", false, true, "red",
                15, "READ_COMMITTED", "sslmode=require",
                "bastion", 2222, "ops", "sshsecret", 15432, "~/.ssh/id_ed25519", "keypass");
        DbConnectionInfo b = new DbConnectionInfo("c2", "Local H2", "h2",
                "jdbc:h2:mem:profile_test", "sa", "pw", true, false, "green");
        Path file = Files.createTempDirectory("dbclient-profiles-").resolve("profiles.json");
        net.thevpc.dbclient.core.config.ConnectionProfileService.exportConnections(List.of(a, b), file, true);
        List<DbConnectionInfo> imported = net.thevpc.dbclient.core.config.ConnectionProfileService.importConnections(file);
        assertEquals(2, imported.size());
        DbConnectionInfo ra = imported.get(0);
        assertEquals("c1", ra.id());
        assertEquals("Prod PG", ra.name());
        assertEquals("postgresql", ra.driverId());
        assertEquals("jdbc:postgresql://prod:5432/app", ra.url());
        assertEquals("app", ra.user());
        assertEquals("dbsecret", ra.password());
        assertFalse(ra.autoCommit());
        assertTrue(ra.readOnly());
        assertEquals("red", ra.colorTag());
        assertEquals(15, ra.loginTimeoutSeconds());
        assertEquals("READ_COMMITTED", ra.isolation());
        assertEquals("sslmode=require", ra.extraProperties());
        assertEquals("bastion", ra.sshHost());
        assertEquals(2222, ra.sshPort());
        assertEquals("ops", ra.sshUser());
        assertEquals("sshsecret", ra.sshPassword());
        assertEquals(15432, ra.sshLocalPort());
        assertEquals("~/.ssh/id_ed25519", ra.sshKeyPath());
        assertEquals("keypass", ra.sshKeyPassphrase());
        assertEquals("pw", imported.get(1).password());

        Path noSecrets = Files.createTempDirectory("dbclient-profiles-").resolve("nos.txt");
        net.thevpc.dbclient.core.config.ConnectionProfileService.exportConnections(List.of(a), noSecrets, false);
        DbConnectionInfo redacted = net.thevpc.dbclient.core.config.ConnectionProfileService.importConnections(noSecrets).get(0);
        assertEquals("", redacted.password());
        assertEquals("", redacted.sshPassword());
        assertEquals("", redacted.sshKeyPassphrase());
        assertEquals("c1", redacted.id());

        Path cfgFile = Files.createTempDirectory("dbclient-profiles-cfg-").resolve("dbclient.properties");
        DbConfig cfg = new DbConfig(cfgFile);
        cfg.saveConnection(b);
        int count = net.thevpc.dbclient.core.config.ConnectionProfileService.importIntoConfig(cfg, imported);
        assertEquals(2, count);
        assertTrue(cfg.connections().stream().anyMatch(c -> c.id().equals("c1")));
        DbConnectionInfo bAfter = cfg.connection("c2");
        assertEquals("Local H2", bAfter.name());
        // conflicting id/url gets a fresh id instead of overwriting
        DbConnectionInfo conflict = new DbConnectionInfo("c1", "Other DB", "h2", "jdbc:h2:mem:other", "sa", "", true, false, "blue");
        net.thevpc.dbclient.core.config.ConnectionProfileService.importIntoConfig(cfg, List.of(conflict));
        assertEquals(3, cfg.connections().size());
        assertEquals("jdbc:postgresql://prod:5432/app", cfg.connection("c1").url());
    }

    @Test
    void saveResultAsTableCreatesAndReplacesTable() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hsave", "H2 Save Result", "h2",
                "jdbc:h2:mem:dbclient_save_result;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        List<net.thevpc.dbclient.core.session.ResultColumn> cols = List.of(
                new net.thevpc.dbclient.core.session.ResultColumn("ID", "ID", "INTEGER", java.sql.Types.INTEGER, 10, 0, false, null),
                new net.thevpc.dbclient.core.session.ResultColumn("Name", "Name", "VARCHAR", java.sql.Types.VARCHAR, 50, 0, true, null),
                new net.thevpc.dbclient.core.session.ResultColumn("Amount", "Amount", "DECIMAL", java.sql.Types.DECIMAL, 10, 2, true, null));
        List<Object[]> rows = List.of(
                new Object[]{1, "Ada", new java.math.BigDecimal("10.50")},
                new Object[]{2, null, new java.math.BigDecimal("20.25")});
        QueryResultSet result = QueryResultSet.rows("select * from src", cols, rows, false, 1);
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var report = net.thevpc.dbclient.core.session.ResultTableService.saveResultAsTable(
                    session, "PUBLIC.SAVED_RESULT", result, false);
            assertEquals(2, report.rows());
            var q = session.executeScript("select \"ID\", \"Name\", \"Amount\" from saved_result order by \"ID\"", 10, 10);
            assertTrue(q.success(), q::error);
            assertEquals(2, q.lastResult().rowCount());
            assertEquals("Ada", q.lastResult().value(0, 1));
            assertNull(q.lastResult().value(1, 1));
            assertEquals(0, new java.math.BigDecimal("20.25").compareTo(
                    new java.math.BigDecimal(String.valueOf(q.lastResult().value(1, 2)))));
            assertThrows(RuntimeException.class, () -> net.thevpc.dbclient.core.session.ResultTableService.saveResultAsTable(
                    session, "PUBLIC.SAVED_RESULT", result, false));
            List<Object[]> replacementRows = new java.util.ArrayList<>();
            replacementRows.add(new Object[]{"only"});
            QueryResultSet replacement = QueryResultSet.rows("select 1", List.of(
                    new net.thevpc.dbclient.core.session.ResultColumn("X", "X", "VARCHAR", java.sql.Types.VARCHAR, 10, 0, true, null)),
                    replacementRows, false, 1);
            var r2 = net.thevpc.dbclient.core.session.ResultTableService.saveResultAsTable(
                    session, "PUBLIC.SAVED_RESULT", replacement, true);
            assertEquals(1, r2.rows());
            var q2 = session.executeScript("select X from saved_result", 10, 10);
            assertTrue(q2.success(), q2::error);
            assertEquals("only", q2.lastResult().value(0, 0));
        }
    }

    @Test
    void dataSearchHitsConvertToResultSet() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("hsearchgrid", "H2 Search Grid", "h2",
                "jdbc:h2:mem:dbclient_search_grid;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("create table search_people(name varchar(40)); insert into search_people values ('Ada'),('Linus');", 10, 10);
            assertTrue(setup.success(), setup::error);
            var hits = net.thevpc.dbclient.core.session.DataSearchService.search(session, "Ada", null, 20);
            assertEquals(1, hits.size());
            QueryResultSet rs = net.thevpc.dbclient.core.session.DataSearchService.toResultSet(hits);
            assertEquals(4, rs.columnCount());
            assertEquals(1, rs.rowCount());
            assertEquals("PUBLIC", rs.value(0, 0));
            assertEquals("SEARCH_PEOPLE", rs.value(0, 1));
            assertEquals("NAME", rs.value(0, 2));
            assertEquals("Ada", rs.value(0, 3));
        }
    }

    @Test
    void chartSeriesBuildsAndAggregatesValues() {
        List<net.thevpc.dbclient.core.session.ResultColumn> cols = List.of(
                new net.thevpc.dbclient.core.session.ResultColumn("dept", "dept", "VARCHAR", java.sql.Types.VARCHAR, 20, 0, true, null),
                new net.thevpc.dbclient.core.session.ResultColumn("amount", "amount", "DECIMAL", java.sql.Types.DECIMAL, 10, 2, true, null));
        List<Object[]> rows = List.of(
                new Object[]{"A", new java.math.BigDecimal("10")},
                new Object[]{"B", new java.math.BigDecimal("5")},
                new Object[]{"A", new java.math.BigDecimal("7.5")},
                new Object[]{"C", "not-a-number"},
                new Object[]{null, new java.math.BigDecimal("2")});
        QueryResultSet result = QueryResultSet.rows("select * from t", cols, rows, false, 1);
        var summed = net.thevpc.dbclient.core.session.ResultChartService.buildSeries(result, 0, 1, true, 10);
        assertEquals(3, summed.size());
        assertEquals("A", summed.get(0).label());
        assertEquals(0, new java.math.BigDecimal("17.5").compareTo(summed.get(0).value()));
        assertEquals("B", summed.get(1).label());
        assertEquals("NULL", summed.get(2).label());
        var raw = net.thevpc.dbclient.core.session.ResultChartService.buildSeries(result, 0, 1, false, 2);
        assertEquals(2, raw.size());
        assertEquals("A", raw.get(0).label());
        assertEquals("B", raw.get(1).label());
        assertTrue(net.thevpc.dbclient.core.session.ResultChartService.looksNumeric(result, 1));
        assertFalse(net.thevpc.dbclient.core.session.ResultChartService.looksNumeric(result, 0));
    }

    @Test
    void queryHistoryExportsToTabularResult() {
        var e1 = new DbQueryHistoryEntry("Prod", "select 1", java.time.Instant.ofEpochMilli(1000), 12, true);
        var e2 = new DbQueryHistoryEntry("Dev", "bad sql", java.time.Instant.ofEpochMilli(2000), 5, false);
        QueryResultSet rs = net.thevpc.dbclient.core.model.QueryHistoryExportService.toResultSet(List.of(e1, e2));
        assertEquals(5, rs.columnCount());
        assertEquals(2, rs.rowCount());
        assertEquals("Prod", rs.value(0, 1));
        assertEquals(12L, ((Number) rs.value(0, 2)).longValue());
        assertEquals(Boolean.TRUE, rs.value(0, 3));
        assertEquals("bad sql", rs.value(1, 4));
        assertEquals(Boolean.FALSE, rs.value(1, 3));
    }

    @Test
    void tableTransferHonorsWhereFilter() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        new CoreDbPlugin().init(new DbClientContext(registry, new DbConfig(null)));
        DbDriverManager dm = new DbDriverManager(registry);
        DbConnectionInfo info = new DbConnectionInfo("htxwhere", "Transfer Where H2", "h2",
                "jdbc:h2:mem:dbclient_transfer_where;DB_CLOSE_DELAY=-1", "sa", "", true, false, "blue");
        try (JdbcSession session = JdbcSession.open(info, dm)) {
            var setup = session.executeScript("""
                    create table tw_src(id int primary key, amount int);
                    insert into tw_src values (1, 5), (2, 15), (3, 25);
                    """, 10, 10);
            assertTrue(setup.success(), setup::error);
            TableInfo src = session.tables().stream().filter(t -> t.name().equalsIgnoreCase("TW_SRC")).findFirst().orElseThrow();
            var report = net.thevpc.dbclient.core.session.TableTransferService.copyTable(
                    session, src, session, "tw_dst", true, "amount > 10;");
            assertEquals(2, report.rows());
            assertTrue(report.createdTarget());
            var q = session.executeScript("select count(*) from \"tw_dst\"", 10, 10);
            assertTrue(q.success(), q::error);
            assertEquals(2L, ((Number) q.lastResult().value(0, 0)).longValue());
        }
    }
}
