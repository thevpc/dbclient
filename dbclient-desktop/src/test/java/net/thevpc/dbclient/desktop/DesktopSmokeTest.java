package net.thevpc.dbclient.desktop;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.desktop.ui.DbTheme;
import org.junit.jupiter.api.Test;

import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * GUI smoke test: creates the real main window (menus, toolbar, sidebar, tabs) on a display.
 * Skipped automatically in headless environments; run under Xvfb with:
 * {@code xvfb-run -a mvn -pl dbclient-desktop test -Dtest=DesktopSmokeTest}.
 */
class DesktopSmokeTest {
    @Test
    void opensMainWindowWithMenusAndWelcomeTab() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "requires a display (run under Xvfb)");
        Path file = Files.createTempDirectory("dbclient-smoke-").resolve("dbclient.properties");
        DbConfig config = new DbConfig(file);
        DbClientKernel kernel = new DbClientKernel(config, java.util.List.of());
        AtomicReference<DbMainFrame> frameRef = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                DbTheme.apply("light", 0f, null);
                DbMainFrame frame = new DbMainFrame(kernel, new DbStartupOptions(), false);
                frame.setSize(1280, 800);
                frame.setVisible(true);
                frame.validate();
                frameRef.set(frame);
            });
            Thread.sleep(400);
            SwingUtilities.invokeAndWait(() -> {
                DbMainFrame frame = frameRef.get();
                assertNotNull(frame);
                assertTrue(frame.isVisible());
                assertTrue(frame.getContentPane().getComponentCount() > 0);
                JMenuBar bar = frame.getJMenuBar();
                assertNotNull(bar);
                assertTrue(bar.getMenuCount() >= 6);
                boolean hasTools = false;
                for (int i = 0; i < bar.getMenuCount(); i++) {
                    JMenu menu = bar.getMenu(i);
                    if ("Tools".equals(menu.getText()) || "Outils".equals(menu.getText())) {
                        hasTools = menu.getItemCount() >= 8;
                    }
                }
                assertTrue(hasTools, "Tools menu should contain the main commands");
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                DbMainFrame frame = frameRef.get();
                if (frame != null) {
                    frame.dispose();
                }
            });
            kernel.close();
        }
    }
}
