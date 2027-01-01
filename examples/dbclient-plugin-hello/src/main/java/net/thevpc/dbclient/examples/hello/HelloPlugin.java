package net.thevpc.dbclient.examples.hello;

import net.thevpc.dbclient.core.plugin.DbClientContext;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import net.thevpc.dbclient.core.spi.DbResultExporter;
import net.thevpc.dbclient.desktop.DbDesktopContext;
import net.thevpc.dbclient.desktop.api.DbActionContext;
import net.thevpc.dbclient.desktop.api.DbDesktopPlugin;
import net.thevpc.dbclient.desktop.api.DbExplorerAction;
import net.thevpc.dbclient.desktop.api.DbResultViewProvider;
import net.thevpc.dbclient.desktop.api.DbSqlActionContext;
import net.thevpc.dbclient.desktop.api.DbSqlEditorAction;
import net.thevpc.dbclient.desktop.api.DbWorkspaceAction;

import javax.swing.JComponent;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Example external dbclient plugin. It is loaded from the Maven coordinate
 * {@code net.thevpc.dbclient.examples:dbclient-plugin-hello:1.0.0} through Nuts
 * {@code NClassLoader} + {@code NServiceLoader}.
 *
 * <p>It contributes three capabilities with no changes to dbclient itself:</p>
 * <ul>
 *     <li>a result exporter ({@code DbResultExporter}) writing Markdown tables;</li>
 *     <li>an explorer context action copying a table's qualified name;</li>
 *     <li>a workspace action available from the Tools menu.</li>
 * </ul>
 */
public final class HelloPlugin implements DbDesktopPlugin {
    @Override
    public String id() {
        return "dbclient.example.hello";
    }

    @Override
    public String name() {
        return "Hello Plugin";
    }

    @Override
    public String version() {
        return "1.0.0";
    }

    @Override
    public String description() {
        return "Example plugin: Markdown exporter, demo driver provider, custom result view, explorer/editor/workspace actions";
    }

    @Override
    public void init(DbClientContext context) {
        context.registry().register(DbResultExporter.class, new MarkdownExporter());
        context.registry().register(net.thevpc.dbclient.core.spi.DbDriverProvider.class, new DemoDriverProvider());
    }

    @Override
    public void initDesktop(DbDesktopContext context) {
        context.registry().register(DbExplorerAction.class, new CopyQualifiedNameAction());
        context.registry().register(DbWorkspaceAction.class, new HelloWorkspaceAction());
        context.registry().register(DbSqlEditorAction.class, new OpenSelectionAction());
        context.registry().register(DbResultViewProvider.class, new SummaryViewProvider());
    }


    /**
     * Demonstrates contributing a JDBC driver provider from an external plugin. It wraps the
     * bundled H2 driver under a distinct provider id and connection URL so it appears in the
     * driver list and Driver Manager without modifying dbclient itself.
     */
    public static final class DemoDriverProvider implements net.thevpc.dbclient.core.spi.DbDriverProvider {
        @Override
        public String id() {
            return "h2-demo";
        }

        @Override
        public String name() {
            return "H2 (Example Plugin)";
        }

        @Override
        public String driverClassName() {
            return "org.h2.Driver";
        }

        @Override
        public String category() {
            return "Embedded";
        }

        @Override
        public String sampleUrl() {
            return "jdbc:h2:mem:demo_plugin;DB_CLOSE_DELAY=-1";
        }

        @Override
        public String urlTemplate() {
            return "jdbc:h2:mem:{database};DB_CLOSE_DELAY=-1";
        }

        @Override
        public int order() {
            return 900;
        }
    }

    /** Exports a result grid as a GitHub-flavored Markdown table. */
    public static final class MarkdownExporter implements DbResultExporter {
        @Override
        public String id() {
            return "markdown";
        }

        @Override
        public String label() {
            return "Markdown table";
        }

        @Override
        public String fileExtension() {
            return "md";
        }

        @Override
        public int order() {
            return 50;
        }

        @Override
        public void export(QueryResultSet result, Path target) throws IOException {
            List<ResultColumn> cols = result.columns();
            StringBuilder sb = new StringBuilder();
            sb.append("| ");
            for (int c = 0; c < cols.size(); c++) {
                if (c > 0) {
                    sb.append(" | ");
                }
                sb.append(escape(cols.get(c).label()));
            }
            sb.append(" |\n| ");
            for (int c = 0; c < cols.size(); c++) {
                if (c > 0) {
                    sb.append(" | ");
                }
                sb.append("---");
            }
            sb.append(" |\n");
            for (Object[] row : result.rows()) {
                sb.append("| ");
                for (int c = 0; c < cols.size(); c++) {
                    if (c > 0) {
                        sb.append(" | ");
                    }
                    Object v = c < row.length ? row[c] : null;
                    String text = v == null ? "NULL" : v instanceof byte[] bytes
                            ? "<" + bytes.length + " bytes>" : String.valueOf(v);
                    sb.append(escape(text));
                }
                sb.append(" |\n");
            }
            Files.writeString(target, sb.toString(), StandardCharsets.UTF_8);
        }

        private static String escape(String s) {
            if (s == null) {
                return "";
            }
            return s.replace("|", "\\|").replace("\n", " ").replace("\r", " ");
        }
    }

    /** Adds "Copy Qualified Name (plugin)" to the explorer table context menu. */
    public static final class CopyQualifiedNameAction implements DbExplorerAction {
        @Override
        public String id() {
            return "dbclient.example.copy-qualified-name";
        }

        @Override
        public String label() {
            return "Copy Qualified Name (plugin)";
        }

        @Override
        public String iconKey() {
            return "copy";
        }

        @Override
        public int order() {
            return 50;
        }

        @Override
        public void run(DbActionContext context) {
            if (context.table() == null) {
                return;
            }
            String name = context.table().qualifiedName();
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(name), null);
            context.shell().status("Copied " + name + " to clipboard");
        }
    }

    /** SQL editor action: opens the current selection in a new editor tab. */
    public static final class OpenSelectionAction implements DbSqlEditorAction {
        @Override
        public String id() {
            return "dbclient.example.open-selection";
        }

        @Override
        public String label() {
            return "Open Selection in New Tab";
        }

        @Override
        public String iconKey() {
            return "open";
        }

        @Override
        public int order() {
            return 50;
        }

        @Override
        public boolean isEnabled(DbSqlActionContext context) {
            return context != null && context.selectedSql() != null && !context.selectedSql().isBlank();
        }

        @Override
        public void run(DbSqlActionContext context) {
            context.shell().openSqlEditor(null, context.selectedSql(), context.session());
        }
    }

    /** Custom result view tab: shows a compact summary of the result shape and columns. */
    public static final class SummaryViewProvider implements DbResultViewProvider {
        @Override
        public String id() {
            return "dbclient.example.summary-view";
        }

        @Override
        public String label() {
            return "Summary (plugin)";
        }

        @Override
        public int order() {
            return 80;
        }

        @Override
        public JComponent createView(net.thevpc.dbclient.desktop.api.DbShell shell,
                                     net.thevpc.dbclient.core.session.JdbcSession session,
                                     QueryResultSet result) {
            StringBuilder sb = new StringBuilder();
            sb.append("Rows: ").append(result.rowCount()).append("\n");
            sb.append("Columns: ").append(result.columnCount()).append("\n");
            sb.append("Duration: ").append(result.durationMs()).append(" ms\n");
            sb.append("Truncated: ").append(result.truncated()).append("\n\n");
            for (ResultColumn c : result.columns()) {
                sb.append("- ").append(c.label()).append(" : ").append(c.displayType()).append("\n");
            }
            JTextArea area = new JTextArea(sb.toString());
            area.setEditable(false);
            area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            javax.swing.JPanel p = new javax.swing.JPanel(new BorderLayout());
            p.add(new javax.swing.JScrollPane(area), BorderLayout.CENTER);
            return p;
        }
    }

    /** Adds "Hello Plugin…" to the Tools menu. */
    public static final class HelloWorkspaceAction implements DbWorkspaceAction {
        @Override
        public String id() {
            return "dbclient.example.hello-action";
        }

        @Override
        public String label() {
            return "Hello Plugin…";
        }

        @Override
        public String iconKey() {
            return "plug";
        }

        @Override
        public String description() {
            return "Demonstrates an external plugin workspace action";
        }

        @Override
        public int order() {
            return 100;
        }

        @Override
        public void run(DbActionContext context) {
            context.shell().showInfo("Hello Plugin",
                    "Hello from an external dbclient plugin!\n\n"
                            + "This plugin was loaded by Nuts from its Maven coordinate via NClassLoader + NServiceLoader.\n"
                            + "It contributes a Markdown result exporter and explorer/workspace actions.");
            context.shell().status("Hello Plugin action executed");
        }
    }
}
