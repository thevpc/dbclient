package net.thevpc.dbclient.desktop.plugin;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.desktop.api.DbResultViewProvider;
import net.thevpc.dbclient.desktop.api.DbShell;
import net.thevpc.dbclient.desktop.ui.DbTheme;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;

/** Tree-style visualization for EXPLAIN / query plan result sets. */
public final class PlanViewProvider implements DbResultViewProvider {
    @Override
    public String id() {
        return "dbclient.plan-view";
    }

    @Override
    public String label() {
        return "Plan (Tree)";
    }

    @Override
    public int order() {
        return 90;
    }

    @Override
    public boolean supports(QueryResultSet result) {
        if (result == null || !result.hasResultSet() || result.rowCount() == 0) {
            return false;
        }
        String stmt = result.statement() == null ? "" : result.statement().trim().toLowerCase(java.util.Locale.ROOT);
        if (stmt.startsWith("explain") || stmt.contains("execution plan")) {
            return true;
        }
        for (var c : result.columns()) {
            String l = (c.label() + " " + c.name()).toLowerCase(java.util.Locale.ROOT);
            if (l.contains("plan") || l.contains("explain")) {
                return true;
            }
        }
        return false;
    }

    @Override
    public JComponent createView(DbShell shell, JdbcSession session, QueryResultSet result) {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Execution Plan");
        if (result.columns().isEmpty()) {
            return new JPanel(new BorderLayout());
        }
        for (int r = 0; r < result.rowCount(); r++) {
            StringBuilder line = new StringBuilder();
            for (int c = 0; c < result.columnCount(); c++) {
                Object v = result.value(r, c);
                if (v != null) {
                    if (line.length() > 0) {
                        line.append("  |  ");
                    }
                    line.append(v);
                }
            }
            root.add(new DefaultMutableTreeNode(line.toString()));
        }
        JTree tree = new JTree(root);
        tree.setShowsRootHandles(true);
        tree.setRowHeight(24);
        tree.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        tree.setBackground(DbTheme.surface());
        tree.setForeground(DbTheme.text());
        tree.setCellRenderer(new DefaultTreeCellRenderer() {
            @Override
            public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                                                          boolean leaf, int row, boolean focus) {
                Component c = super.getTreeCellRendererComponent(t, value, sel, expanded, leaf, row, focus);
                setBackgroundNonSelectionColor(DbTheme.surface());
                setBackgroundSelectionColor(DbTheme.selection());
                setTextNonSelectionColor(DbTheme.text());
                setTextSelectionColor(DbTheme.text());
                setBorderSelectionColor(DbTheme.accent());
                setIcon(null);
                setLeafIcon(null);
                setOpenIcon(null);
                setClosedIcon(null);
                return c;
            }
        });
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(DbTheme.surface());
        JScrollPane scroll = new JScrollPane(tree);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }
}
