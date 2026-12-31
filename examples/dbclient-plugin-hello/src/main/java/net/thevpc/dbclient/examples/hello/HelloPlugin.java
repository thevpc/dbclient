package net.thevpc.dbclient.examples.hello;

import net.thevpc.dbclient.core.plugin.DbClientContext;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import net.thevpc.dbclient.core.spi.DbResultExporter;
import net.thevpc.dbclient.desktop.DbDesktopContext;
import net.thevpc.dbclient.desktop.api.DbActionContext;
import net.thevpc.dbclient.desktop.api.DbDesktopPlugin;
import net.thevpc.dbclient.desktop.api.DbExplorerAction;
import net.thevpc.dbclient.desktop.api.DbWorkspaceAction;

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
        return "Example plugin: Markdown result exporter, explorer copy action and a Tools menu action";
    }

    @Override
    public void init(DbClientContext context) {
        context.registry().register(DbResultExporter.class, new MarkdownExporter());
    }

    @Override
    public void initDesktop(DbDesktopContext context) {
        context.registry().register(DbExplorerAction.class, new CopyQualifiedNameAction());
        context.registry().register(DbWorkspaceAction.class, new HelloWorkspaceAction());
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
