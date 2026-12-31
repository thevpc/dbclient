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
        } finally {
            kernel.close();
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
        DbTheme.apply("light", 0f, null);
        assertFalse(DbTheme.isDark());
    }
}
