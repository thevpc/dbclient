package net.thevpc.dbclient.desktop;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.plugin.DbPluginLoader;
import net.thevpc.dbclient.core.spi.DbDriverProvider;
import net.thevpc.dbclient.core.spi.DbResultExporter;
import net.thevpc.dbclient.desktop.api.DbWorkspaceAction;
import net.thevpc.dbclient.desktop.ui.DbIcons;
import net.thevpc.dbclient.desktop.ui.DbTheme;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DbDesktopTest {
    @BeforeAll
    static void nuts() {
        Nuts.require();
    }

    @Test
    void startupOptionsParseAllForms() {
        DbStartupOptions o = DbStartupOptions.parse(new String[]{
                "--theme=dark", "--scale=1.25", "--connection=dev", "--open=/tmp/a.sql",
                "--plugins=g:a:1.0,b:c:2.0", "positional"
        });
        assertEquals("dark", o.theme);
        assertEquals(1.25f, o.scale);
        assertEquals("dev", o.connection);
        assertEquals("/tmp/a.sql", o.file);
        assertEquals(List.of("g:a:1.0", "b:c:2.0"), o.plugins);
        assertEquals("positional", o.positional);
        assertFalse(o.help);
        assertTrue(DbStartupOptions.parse(new String[]{"--help"}).help);
        assertTrue(DbStartupOptions.parse(new String[]{"--version"}).version);
        assertEquals("light", DbStartupOptions.parse(new String[]{"--theme", "light"}).theme);
        assertEquals("/x", DbStartupOptions.parse(new String[]{"-o", "/x"}).file);
        assertEquals("c1", DbStartupOptions.parse(new String[]{"-c", "c1"}).connection);
        assertEquals("fr", DbStartupOptions.parse(new String[]{"--locale=fr"}).locale);
        assertEquals("ar", DbStartupOptions.parse(new String[]{"--locale", "ar"}).locale);
    }

    @Test
    void kernelDiscoversBuiltinsAndRegistersExtensions() throws Exception {
        Path file = Files.createTempDirectory("dbclient-kernel-").resolve("dbclient.properties");
        DbConfig config = new DbConfig(file);
        DbClientKernel kernel = new DbClientKernel(config, List.of());
        try {
            assertTrue(kernel.pluginCount() >= 2, "core + desktop core plugins");
            assertTrue(kernel.plugins().stream().allMatch(p -> p.source().equals("built-in")));
            var registry = kernel.registry();
            assertTrue(registry.extensions(DbDriverProvider.class).size() >= 8);
            assertTrue(registry.extensions(DbResultExporter.class).size() >= 4);
            assertNotNull(registry.find(DbDriverProvider.class, "h2"));
            assertNotNull(registry.find(DbResultExporter.class, "json"));
            assertNotNull(registry.find(DbWorkspaceAction.class, "dbclient.new-editor"));
            assertNotNull(kernel.driverManager().provider("postgresql"));
            int countBefore = kernel.pluginCount();
            kernel.reload();
            assertEquals(countBefore, kernel.pluginCount());
            assertNotNull(kernel.registry().find(DbWorkspaceAction.class, "dbclient.new-editor"));
            assertNotNull(kernel.registry().find(DbDriverProvider.class, "h2"));
            assertNotNull(kernel.registry().find(DbResultExporter.class, "csv"));

            // disable/enable + hot reload
            kernel.config().addDisabledPlugin("dbclient.desktop.core");
            kernel.reload();
            assertNull(kernel.registry().find(DbWorkspaceAction.class, "dbclient.new-editor"));
            assertTrue(kernel.warnings().stream().anyMatch(w -> w.contains("disabled")));
            kernel.config().removeDisabledPlugin("dbclient.desktop.core");
            kernel.reload();
            assertNotNull(kernel.registry().find(DbWorkspaceAction.class, "dbclient.new-editor"));
        } finally {
            kernel.close();
        }
    }

    @Test
    void completionIsDialectAndSchemaContextAware() {
        net.thevpc.dbclient.desktop.ui.SqlCompletionProvider provider =
                new net.thevpc.dbclient.desktop.ui.SqlCompletionProvider();
        var tables = List.of(
                new net.thevpc.dbclient.desktop.ui.SqlCompletionProvider.TableDef("public", "users",
                        List.of("id", "name", "email")),
                new net.thevpc.dbclient.desktop.ui.SqlCompletionProvider.TableDef("public", "orders",
                        List.of("id", "user_id", "total")));
        provider.setMetadata(net.thevpc.dbclient.core.sql.DbDialects.get("postgresql"), tables);
        java.util.function.Function<String, List<String>> complete = text -> {
            javax.swing.JTextArea area = new javax.swing.JTextArea(text);
            area.setCaretPosition(text.length());
            return provider.getCompletions(area).stream()
                    .map(org.fife.ui.autocomplete.Completion::getInputText).toList();
        };
        List<String> afterAliasDot = complete.apply("select * from users u where u.");
        assertTrue(afterAliasDot.contains("name"));
        assertFalse(afterAliasDot.contains("total"));
        List<String> afterTablePrefix = complete.apply("select * from us");
        assertTrue(afterTablePrefix.contains("users"));
        List<String> afterAliasPrefix = complete.apply("select * from users u where u.na");
        assertTrue(afterAliasPrefix.contains("name"));
        List<String> afterWhere = complete.apply("select * from users u where ");
        assertTrue(afterWhere.contains("email"));
        assertTrue(afterWhere.contains("ILIKE"));
        List<String> afterFrom = complete.apply("select * from ");
        assertTrue(afterFrom.contains("orders"));
        List<String> schemaPrefix = complete.apply("select * from public.");
        assertTrue(schemaPrefix.contains("orders"));
        List<String> cteCols = complete.apply("with my_cte as (select id, label from orders) select * from my_cte c where c.");
        assertTrue(cteCols.contains("label"));
        assertTrue(cteCols.contains("id"));
    }

    @Test
    void translationsLoadForAllSupportedLanguages() {
        try {
            for (String lang : List.of("fr", "de", "nl", "ar")) {
                net.thevpc.dbclient.desktop.ui.DbI18n.setLocale(lang);
                assertNotEquals("File", net.thevpc.dbclient.desktop.ui.DbI18n.tr("File"), lang);
                assertNotEquals("Settings", net.thevpc.dbclient.desktop.ui.DbI18n.tr("Settings"), lang);
            }
            net.thevpc.dbclient.desktop.ui.DbI18n.setLocale("ar");
            assertTrue(net.thevpc.dbclient.desktop.ui.DbI18n.isRtl());
            assertEquals("ملف", net.thevpc.dbclient.desktop.ui.DbI18n.tr("File"));
            for (String lang : List.of("fr", "de", "nl", "ar")) {
                net.thevpc.dbclient.desktop.ui.DbI18n.setLocale(lang);
                for (String key : List.of("Advanced Filter", "Group / Pivot", "Scheduled Tasks",
                        "Driver Manager", "SQL Lint", "Dump / Restore", "SQL Bookmarks",
                        "Parameterized SQL Preview", "Foreign Keys", "Catalog", "Results")) {
                    assertNotEquals(key, net.thevpc.dbclient.desktop.ui.DbI18n.tr(key),
                            lang + " missing translation for: " + key);
                }
            }
        } finally {
            net.thevpc.dbclient.desktop.ui.DbI18n.setLocale("en");
        }
    }

    @Test
    void pluginCoordinatesPersistAndMerge() throws Exception {
        Path file = Files.createTempDirectory("dbclient-plugins-").resolve("dbclient.properties");
        DbConfig cfg = new DbConfig(file);
        cfg.addPluginCoordinate("net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0");
        cfg.addPluginCoordinate(" group:artifact:2.0 ");
        cfg.addPluginCoordinate("net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0");
        DbConfig reload = new DbConfig(file);
        assertEquals(List.of("net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0", "group:artifact:2.0"),
                reload.pluginCoordinates());
        List<String> merged = DbClientKernel.resolveCoordinates(reload, List.of("extra:plugin:3.0"));
        assertTrue(merged.contains("net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0"));
        assertTrue(merged.contains("group:artifact:2.0"));
        assertTrue(merged.contains("extra:plugin:3.0"));
    }

    @Test
    void themeAndIconsWorkHeadlessly() {
        DbTheme.apply("dark", 0f, null);
        assertTrue(DbTheme.isDark());
        assertNotNull(DbTheme.accent());
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            for (DbIcons.Kind kind : DbIcons.Kind.values()) {
                DbIcons.of(kind, 16, Color.WHITE).paintIcon(null, g, 0, 0);
            }
            DbIcons.byKey("database", 16).paintIcon(null, g, 0, 0);
            DbIcons.byKey("unknown-key", 16).paintIcon(null, g, 0, 0);
        } finally {
            g.dispose();
        }
        DbTheme.apply("contrast", 0f, null);
        assertTrue(DbTheme.isDark());
        assertEquals("contrast", DbTheme.preference());
        DbTheme.apply("light", 0f, null);
        assertFalse(DbTheme.isDark());
    }

    @Test
    void advancedFilterConditionsMatchValuesAndCombine() {
        var op = net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.class;
        var matches = net.thevpc.dbclient.desktop.ui.ResultFilter.class;
        assertTrue(net.thevpc.dbclient.desktop.ui.ResultFilter.matches(null,
                net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.IS_NULL, ""));
        assertFalse(net.thevpc.dbclient.desktop.ui.ResultFilter.matches("x",
                net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.IS_NULL, ""));
        assertTrue(net.thevpc.dbclient.desktop.ui.ResultFilter.matches(42,
                net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.GREATER, "10"));
        assertTrue(net.thevpc.dbclient.desktop.ui.ResultFilter.matches("Hello World",
                net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.STARTS_WITH, "hello"));
        assertTrue(net.thevpc.dbclient.desktop.ui.ResultFilter.matches("abc-123",
                net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.REGEX, "\\d+"));
        assertTrue(net.thevpc.dbclient.desktop.ui.ResultFilter.matches(10.0,
                net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.EQUALS, "10"));
        List<Object[]> rows = List.of(
                new Object[]{"Ada", 36, null},
                new Object[]{"Linus", 55, "linux"},
                new Object[]{"Grace", 85, "navy"});
        var all = new net.thevpc.dbclient.desktop.ui.ResultFilter.Spec(true, List.of(
                new net.thevpc.dbclient.desktop.ui.ResultFilter.Condition(1,
                        "age", net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.GREATER_EQUALS, "50"),
                new net.thevpc.dbclient.desktop.ui.ResultFilter.Condition(2,
                        "note", net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.IS_NOT_NULL, "")));
        assertEquals(2, countIncluded(all, rows));
        var any = new net.thevpc.dbclient.desktop.ui.ResultFilter.Spec(false, List.of(
                new net.thevpc.dbclient.desktop.ui.ResultFilter.Condition(0,
                        "name", net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.EQUALS, "Ada"),
                new net.thevpc.dbclient.desktop.ui.ResultFilter.Condition(1,
                        "age", net.thevpc.dbclient.desktop.ui.ResultFilter.Operator.GREATER_EQUALS, "80")));
        assertEquals(2, countIncluded(any, rows));
        assertTrue(net.thevpc.dbclient.desktop.ui.ResultFilter.describe(all).contains("AND"));
    }

    private static int countIncluded(net.thevpc.dbclient.desktop.ui.ResultFilter.Spec spec, List<Object[]> rows) {
        int count = 0;
        for (int r = 0; r < rows.size(); r++) {
            int row = r;
            if (net.thevpc.dbclient.desktop.ui.ResultFilter.include(spec, r,
                    (ri, ci) -> rows.get(row)[ci], 3)) {
                count++;
            }
        }
        return count;
    }

    @Test
    void scheduledTaskExecutesAndPersists() throws Exception {
        Path file = Files.createTempDirectory("dbclient-sched-").resolve("dbclient.properties");
        DbConfig config = new DbConfig(file);
        String url = "jdbc:h2:mem:dbclient_sched_test;DB_CLOSE_DELAY=-1";
        config.saveConnection(new net.thevpc.dbclient.core.model.DbConnectionInfo(
                "c1", "Sched H2", "h2", url, "sa", "", true, false, "blue"));
        DbClientKernel kernel = new DbClientKernel(config, List.of());
        try {
            var task = new DbConfig.ScheduledTask("t1", "create+insert", "c1",
                    "create table if not exists sched_t(id int); delete from sched_t; insert into sched_t values (42);",
                    120, true);
            config.saveScheduledTask(task);
            assertEquals(1, new DbConfig(file).scheduledTasks().size());
            assertEquals("create+insert", new DbConfig(file).scheduledTasks().get(0).name());
            var run = kernel.scheduler().executeNow(task);
            assertTrue(run.success(), run::message);
            assertEquals("t1", run.taskId());
            try (net.thevpc.dbclient.core.session.JdbcSession s = net.thevpc.dbclient.core.session.JdbcSession.open(
                    config.connection("c1"), kernel.driverManager())) {
                var q = s.executeScript("select id from sched_t", 10, 10);
                assertTrue(q.success(), q::error);
                assertEquals(42, ((Number) q.lastResult().value(0, 0)).intValue());
            }
            kernel.scheduler().reload();
            config.removeScheduledTask("t1");
            assertTrue(new DbConfig(file).scheduledTasks().isEmpty());
        } finally {
            kernel.close();
        }
    }

    @Test
    void desktopLauncherIntegratesAcrossPlatforms() throws Exception {
        for (String os : List.of("Linux", "Mac OS X", "Windows 11")) {
            Path home = Files.createTempDirectory("dbclient-launcher-");
            Path installed = net.thevpc.dbclient.desktop.DbDesktopLauncher.install(home, "my-dbclient", os);
            assertTrue(Files.isRegularFile(installed), os + " -> " + installed);
            String content = Files.readString(installed);
            String launchScript = os.startsWith("Linux")
                    ? Files.readString(net.thevpc.dbclient.desktop.DbDesktopLauncher.commandFile(home))
                    : content;
            assertTrue(launchScript.contains("my-dbclient"), launchScript);
            assertTrue(net.thevpc.dbclient.desktop.DbDesktopLauncher.uninstall(home));
            for (Path p : net.thevpc.dbclient.desktop.DbDesktopLauncher.launcherFiles(home)) {
                assertFalse(Files.exists(p), "leftover " + p);
            }
        }
        Path home = Files.createTempDirectory("dbclient-launcher-linux-");
        var desktop = net.thevpc.dbclient.desktop.DbDesktopLauncher.install(home, "/opt/dbclient/bin/dbclient", "Linux");
        assertEquals(net.thevpc.dbclient.desktop.DbDesktopLauncher.desktopFile(home), desktop);
        assertTrue(Files.readString(desktop).contains("[Desktop Entry]"));
        assertTrue(Files.readString(net.thevpc.dbclient.desktop.DbDesktopLauncher.commandFile(home)).startsWith("#!/bin/sh"));
    }

    @Test
    void resultGridColumnVisibilityCanBeToggled() {
        var cols = List.of(
                new net.thevpc.dbclient.core.session.ResultColumn("A", "A", "VARCHAR", java.sql.Types.VARCHAR, 10, 0, true, null),
                new net.thevpc.dbclient.core.session.ResultColumn("B", "B", "INTEGER", java.sql.Types.INTEGER, 10, 0, true, null),
                new net.thevpc.dbclient.core.session.ResultColumn("C", "C", "VARCHAR", java.sql.Types.VARCHAR, 10, 0, true, null));
        List<Object[]> rows = new java.util.ArrayList<>();
        rows.add(new Object[]{"x", 1, "y"});
        var result = net.thevpc.dbclient.core.session.QueryResultSet.rows("select * from t", cols, rows, false, 1);
        net.thevpc.dbclient.desktop.api.DbShell shell = new net.thevpc.dbclient.desktop.api.DbShell() {
            public DbConfig config() { return new DbConfig(null); }
            public net.thevpc.dbclient.core.plugin.DbClientRegistry registry() { return null; }
            public java.awt.Component window() { return null; }
            public void status(String message) {}
            public void openSqlEditor(String title, String sql, net.thevpc.dbclient.core.session.JdbcSession session) {}
            public void openSqlEditor(String title, String sql, net.thevpc.dbclient.core.model.DbConnectionInfo connection) {}
            public void showError(String title, String message, Throwable t) {}
            public void showInfo(String title, String message) {}
            public boolean confirm(String title, String message) { return true; }
            public void refreshConnections() {}
            public void refreshResources() {}
            public void exportResult(net.thevpc.dbclient.core.session.QueryResultSet result) {}
            public void runTablePreview(net.thevpc.dbclient.core.session.JdbcSession session, net.thevpc.dbclient.core.session.TableInfo table) {}
            public void openResult(String title, net.thevpc.dbclient.core.session.JdbcSession session, net.thevpc.dbclient.core.session.QueryResultSet result) {}
            public net.thevpc.dbclient.core.session.JdbcSession ensureConnected(String connectionId) { return null; }
            public net.thevpc.dbclient.core.session.JdbcSession connectedSession(String connectionId) { return null; }
        };
        var panel = new net.thevpc.dbclient.desktop.ui.ResultTablePanel(shell, null, result);
        assertEquals(3, panel.visibleColumnCount());
        assertEquals(1, panel.rowHeaderCount());
        assertEquals(1, panel.rowHeaderValue(0));
        panel.setColumnVisibility(new boolean[]{true, false, true});
        assertEquals(2, panel.visibleColumnCount());
        panel.setColumnVisibility(new boolean[]{false, false, true});
        assertEquals(1, panel.visibleColumnCount());
        panel.setColumnVisibility(null);
        assertEquals(3, panel.visibleColumnCount());
    }
}
