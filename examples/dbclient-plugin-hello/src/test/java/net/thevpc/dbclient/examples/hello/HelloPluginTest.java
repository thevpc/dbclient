package net.thevpc.dbclient.examples.hello;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.plugin.CoreDbPlugin;
import net.thevpc.dbclient.core.plugin.DbClientContext;
import net.thevpc.dbclient.core.plugin.DbClientRegistry;
import net.thevpc.dbclient.core.spi.DbDriverProvider;
import net.thevpc.dbclient.core.spi.DbResultExporter;
import net.thevpc.dbclient.desktop.DbDesktopContext;
import net.thevpc.dbclient.desktop.api.DbExplorerAction;
import net.thevpc.dbclient.desktop.api.DbResultViewProvider;
import net.thevpc.dbclient.desktop.api.DbSqlEditorAction;
import net.thevpc.dbclient.desktop.api.DbWorkspaceAction;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HelloPluginTest {
    @Test
    void registersCoreAndDesktopExtensions() throws Exception {
        DbClientRegistry registry = new DbClientRegistry();
        DbConfig config = new DbConfig(null);
        new CoreDbPlugin().init(new DbClientContext(registry, config));
        HelloPlugin plugin = new HelloPlugin();
        plugin.init(new DbClientContext(registry, config));
        plugin.initDesktop(new DbDesktopContext(new DbClientContext(registry, config)));

        assertNotNull(registry.find(DbResultExporter.class, "markdown"));
        DbDriverProvider demo = registry.find(DbDriverProvider.class, "h2-demo");
        assertNotNull(demo);
        assertEquals("org.h2.Driver", demo.driverClassName());
        assertEquals("jdbc:h2:mem:app;DB_CLOSE_DELAY=-1", demo.buildUrl("localhost", 0, "app"));
        assertNotNull(registry.find(DbWorkspaceAction.class, "dbclient.example.hello-action"));
        assertNotNull(registry.find(DbExplorerAction.class, "dbclient.example.copy-qualified-name"));
        assertNotNull(registry.find(DbSqlEditorAction.class, "dbclient.example.open-selection"));
        assertNotNull(registry.find(DbResultViewProvider.class, "dbclient.example.summary-view"));

        // Markdown exporter still works
        var cols = List.of(
                new net.thevpc.dbclient.core.session.ResultColumn("ID", "ID", "INTEGER", java.sql.Types.INTEGER, 10, 0, false, null),
                new net.thevpc.dbclient.core.session.ResultColumn("NAME", "NAME", "VARCHAR", java.sql.Types.VARCHAR, 20, 0, true, null));
        List<Object[]> rows = new java.util.ArrayList<>();
        rows.add(new Object[]{1, "A|B"});
        var result = net.thevpc.dbclient.core.session.QueryResultSet.rows("select 1", cols, rows, false, 1);
        Path out = Files.createTempFile("dbclient-hello-", ".md");
        new HelloPlugin.MarkdownExporter().export(result, out);
        String md = Files.readString(out);
        assertTrue(md.contains("| ID | NAME |"));
        assertTrue(md.contains("A\\|B"));
    }
}
