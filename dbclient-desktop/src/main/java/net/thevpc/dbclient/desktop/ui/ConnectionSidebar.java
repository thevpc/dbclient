package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.desktop.DbMainFrame;
import net.thevpc.dbclient.desktop.api.DbActionContext;
import net.thevpc.dbclient.desktop.api.DbExplorerAction;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.ToolTipManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Left sidebar: saved connections with lazy schema exploration and context actions. */
public final class ConnectionSidebar extends JPanel {
    private final DbMainFrame frame;
    private final JTextField filterField = new JTextField();
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode("Connections");
    private final DefaultTreeModel model = new DefaultTreeModel(root);
    private final JTree tree = new JTree(model);
    private final Map<String, List<TableInfo>> tableCache = new HashMap<>();
    private final Map<String, List<TableColumn>> columnCache = new HashMap<>();
    private final Runnable themeListener = this::applyTheme;

    public ConnectionSidebar(DbMainFrame frame) {
        this.frame = frame;
        setLayout(new BorderLayout());
        setBackground(DbTheme.surface());
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, DbTheme.border()));

        JPanel header = new JPanel(new BorderLayout(6, 6));
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(10, 10, 8, 10));
        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        JLabel title = new JLabel("Connections");
        title.setFont(DbFonts.ui(Font.BOLD, 13f));
        title.setForeground(DbTheme.text());
        titleRow.add(title, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.smallIconButton(DbIcons.Kind.REFRESH, "Refresh connections", this::refresh));
        buttons.add(DbUi.smallIconButton(DbIcons.Kind.PLUS, "New connection", () -> frame.openConnectionDialog(null)));
        titleRow.add(buttons, BorderLayout.EAST);
        header.add(titleRow, BorderLayout.NORTH);

        DbUi.styleField(filterField, "Search connections and tables…");
        filterField.setPreferredSize(new Dimension(180, 28));
        filterField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                rebuildTree();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                rebuildTree();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                rebuildTree();
            }
        });
        header.add(filterField, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setRowHeight(Math.max(24, Math.round(26 * DbTheme.fontScale())));
        tree.setCellRenderer(new NodeRenderer());
        tree.setBorder(new EmptyBorder(4, 4, 8, 4));
        tree.setOpaque(false);
        tree.setBackground(DbTheme.surface());
        tree.setToggleClickCount(0);
        ToolTipManager.sharedInstance().registerComponent(tree);
        tree.addTreeWillExpandListener(new javax.swing.event.TreeWillExpandListener() {
            @Override
            public void treeWillExpand(javax.swing.event.TreeExpansionEvent event) throws javax.swing.tree.ExpandVetoException {
                Object last = event.getPath().getLastPathComponent();
                TreePath path = event.getPath();
                // Never mutate the tree model while the UI is processing an expand event;
                // JTree's VariableHeightLayoutCache corrupts its state (AIE on collapse).
                if (last instanceof FolderNode folder) {
                    if (folder.loading) {
                        return;
                    }
                    SwingUtilities.invokeLater(() -> {
                        if (isAttached(folder) && tree.isExpanded(path)) {
                            loadFolder(folder);
                        }
                    });
                } else if (last instanceof TableNode tableNode) {
                    if (tableNode.loading || tableNode.loaded) {
                        return;
                    }
                    SwingUtilities.invokeLater(() -> {
                        if (isAttached(tableNode) && tree.isExpanded(path)) {
                            loadColumns(tableNode);
                        }
                    });
                }
            }

            @Override
            public void treeWillCollapse(javax.swing.event.TreeExpansionEvent event) {
            }
        });
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1 && e.getClickCount() == 2) {
                    TreePath path = tree.getPathForLocation(e.getX(), e.getY());
                    if (path != null && path.getLastPathComponent() instanceof Node node) {
                        handleDoubleClick(node);
                    }
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                maybePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybePopup(e);
            }
        });
        tree.getSelectionModel().addTreeSelectionListener(e -> {
            Node n = selectedNode();
            if (n != null) {
                frame.sidebarSelectionChanged(n.connectionInfo());
            }
        });
        JScrollPane scroll = new JScrollPane(tree);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        add(scroll, BorderLayout.CENTER);

        add(buildFooter(), BorderLayout.SOUTH);
        refresh();
        DbTheme.addChangeListener(themeListener);
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DbTheme.border()),
                new EmptyBorder(7, 10, 7, 10)));
        JLabel hint = DbUi.mutedLabel("Double-click to connect · right-click for actions");
        hint.setFont(DbFonts.ui(Font.PLAIN, 10.5f));
        footer.add(hint, BorderLayout.CENTER);
        return footer;
    }

    public void refresh() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refresh);
            return;
        }
        tableCache.clear();
        columnCache.clear();
        rebuildTree();
    }

    public void dispose() {
        DbTheme.removeChangeListener(themeListener);
    }

    private void rebuildTree() {
        String query = filterField.getText() == null ? "" : filterField.getText().trim().toLowerCase(Locale.ROOT);
        root.removeAllChildren();
        List<DbConnectionInfo> connections = frame.config().connections();
        for (DbConnectionInfo info : connections) {
            boolean connected = frame.sessions().isOpen(info.id());
            Node connectionNode = new ConnectionNode(info, connected);
            List<TableInfo> cachedTables = tableCache.get(info.id() + "|all");
            boolean connectionMatches = query.isEmpty()
                    || info.name().toLowerCase(Locale.ROOT).contains(query)
                    || info.driverId().toLowerCase(Locale.ROOT).contains(query)
                    || info.url().toLowerCase(Locale.ROOT).contains(query);
            boolean anyTable = cachedTables != null && cachedTables.stream()
                    .anyMatch(t -> t.name().toLowerCase(Locale.ROOT).contains(query)
                            || (t.schema() != null && t.schema().toLowerCase(Locale.ROOT).contains(query)));
            if (!query.isEmpty() && !connectionMatches && !anyTable) {
                continue;
            }
            if (connected) {
                for (String kind : List.of("Tables", "Views")) {
                    FolderNode folder = new FolderNode(info, kind);
                    List<TableInfo> cached = tableCache.get(info.id() + "|" + kind);
                    if (cached != null) {
                        populateFolder(folder, cached, query, connectionMatches);
                    } else {
                        folder.add(new LoadingNode());
                    }
                    connectionNode.add(folder);
                }
            }
            root.add(connectionNode);
        }
        model.setRoot(root);
        model.reload();
        SwingUtilities.invokeLater(() -> {
            for (int i = 0; i < root.getChildCount(); i++) {
                tree.expandPath(new TreePath(new Object[]{root, root.getChildAt(i)}));
            }
        });
    }

    private boolean isAttached(DefaultMutableTreeNode node) {
        DefaultMutableTreeNode n = node;
        while (n != null) {
            if (n == root) {
                return true;
            }
            n = (DefaultMutableTreeNode) n.getParent();
        }
        return false;
    }

    private void populateFolder(FolderNode folder, List<TableInfo> tables, String query, boolean connectionMatches) {
        folder.removeAllChildren();
        boolean added = false;
        for (TableInfo t : tables) {
            if (!query.isEmpty() && !connectionMatches && !t.name().toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            folder.add(new TableNode(folder.connection, t));
            added = true;
        }
        if (!added) {
            folder.add(new EmptyNode(query.isEmpty() ? "No entries" : "No matches"));
        }
    }

    private void loadFolder(FolderNode folder) {
        if (folder.loading || !isAttached(folder)) {
            return;
        }
        String key = folder.connection.info.id() + "|" + folder.kind;
        List<TableInfo> cached = tableCache.get(key);
        if (cached != null) {
            if (folder.getChildCount() != 1 || !(folder.getChildAt(0) instanceof LoadingNode)
                    && !(folder.getChildAt(0) instanceof EmptyNode)) {
                return;
            }
            String query = filterField.getText() == null ? "" : filterField.getText().trim().toLowerCase(Locale.ROOT);
            populateFolder(folder, cached, query, false);
            model.nodeStructureChanged(folder);
            return;
        }
        JdbcSession session = frame.sessions().get(folder.connection.info.id());
        if (session == null) {
            return;
        }
        folder.loading = true;
        new SwingWorker<List<TableInfo>, Void>() {
            @Override
            protected List<TableInfo> doInBackground() {
                return session.tables();
            }

            @Override
            protected void done() {
                folder.loading = false;
                if (!isAttached(folder)) {
                    return;
                }
                try {
                    List<TableInfo> all = get();
                    List<TableInfo> filtered = new ArrayList<>();
                    for (TableInfo t : all) {
                        boolean isView = t.view();
                        if (folder.kind.equals("Views") == isView) {
                            filtered.add(t);
                        }
                    }
                    tableCache.put(key, filtered);
                    String otherKey = folder.connection.info.id() + "|" + (folder.kind.equals("Views") ? "Tables" : "Views");
                    List<TableInfo> allCached = new ArrayList<>(filtered);
                    allCached.addAll(tableCache.getOrDefault(otherKey, List.of()));
                    tableCache.put(folder.connection.info.id() + "|all", allCached);
                    String query = filterField.getText() == null ? "" : filterField.getText().trim().toLowerCase(Locale.ROOT);
                    populateFolder(folder, filtered, query, false);
                    model.nodeStructureChanged(folder);
                } catch (Exception e) {
                    folder.removeAllChildren();
                    folder.add(new EmptyNode("Error loading"));
                    model.nodeStructureChanged(folder);
                }
            }
        }.execute();
    }

    private void loadColumns(TableNode tableNode) {
        if (tableNode.loading || !isAttached(tableNode)) {
            return;
        }
        String key = tableNode.connection.info.id() + "|" + tableNode.table.schema() + "." + tableNode.table.name();
        if (tableNode.loaded || columnCache.containsKey(key)) {
            if (tableNode.loaded) {
                return;
            }
            populateColumns(tableNode, columnCache.getOrDefault(key, List.of()));
            return;
        }
        JdbcSession session = frame.sessions().get(tableNode.connection.info.id());
        if (session == null) {
            return;
        }
        tableNode.loading = true;
        TableInfo t = tableNode.table;
        new SwingWorker<List<TableColumn>, Void>() {
            @Override
            protected List<TableColumn> doInBackground() {
                return session.columns(t.catalog(), t.schema(), t.name());
            }

            @Override
            protected void done() {
                tableNode.loading = false;
                if (!isAttached(tableNode)) {
                    return;
                }
                try {
                    List<TableColumn> cols = get();
                    columnCache.put(key, cols);
                    tableNode.loaded = true;
                    populateColumns(tableNode, cols);
                } catch (Exception e) {
                    tableNode.removeAllChildren();
                    tableNode.add(new EmptyNode("Error loading columns"));
                    model.nodeStructureChanged(tableNode);
                }
            }
        }.execute();
    }

    private void populateColumns(TableNode tableNode, List<TableColumn> cols) {
        tableNode.removeAllChildren();
        if (cols.isEmpty()) {
            tableNode.add(new EmptyNode("No columns"));
        } else {
            for (TableColumn c : cols) {
                tableNode.add(new ColumnNode(c));
            }
        }
        tableNode.loaded = true;
        model.nodeStructureChanged(tableNode);
    }

    private Node selectedNode() {
        TreePath path = tree.getSelectionPath();
        if (path != null && path.getLastPathComponent() instanceof Node n) {
            return n;
        }
        return null;
    }

    public DbConnectionInfo selectedConnectionInfo() {
        Node n = selectedNode();
        return n == null ? null : n.connectionInfo();
    }

    private void handleDoubleClick(Node node) {
        if (node instanceof ConnectionNode c) {
            if (frame.sessions().isOpen(c.info.id())) {
                frame.openSqlEditorForConnection(c.info, "");
            } else {
                frame.connectAsync(c.info.id());
            }
        } else if (node instanceof TableNode t) {
            JdbcSession session = frame.sessions().get(t.connection.info.id());
            if (session != null) {
                frame.runTablePreview(session, t.table);
            } else {
                frame.connectAsync(t.connection.info.id());
            }
        } else if (node instanceof FolderNode f) {
            JdbcSession session = frame.sessions().get(f.connection.info.id());
            if (session != null) {
                refreshSchema(f);
            }
        }
    }

    private void refreshSchema(FolderNode f) {
        tableCache.remove(f.connection.info.id() + "|Tables");
        tableCache.remove(f.connection.info.id() + "|Views");
        tableCache.remove(f.connection.info.id() + "|all");
        f.removeAllChildren();
        f.add(new LoadingNode());
        model.nodeStructureChanged(f);
        loadFolder(f);
    }

    private void maybePopup(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        TreePath path = tree.getPathForLocation(e.getX(), e.getY());
        if (path == null) {
            return;
        }
        tree.setSelectionPath(path);
        Object last = path.getLastPathComponent();
        JPopupMenu menu = new JPopupMenu();
        if (last instanceof ConnectionNode node) {
            DbConnectionInfo info = node.info;
            boolean connected = frame.sessions().isOpen(info.id());
            if (!connected) {
                addMenuItem(menu, "Connect", DbIcons.Kind.CONNECTION, () -> frame.connectAsync(info.id()));
            } else {
                addMenuItem(menu, "Disconnect", DbIcons.Kind.DISCONNECT, () -> frame.disconnectConnection(info.id()));
                addMenuItem(menu, "New SQL Editor", DbIcons.Kind.QUERY, () -> frame.openSqlEditorForConnection(info, ""));
                addMenuItem(menu, "Refresh schema", DbIcons.Kind.REFRESH, this::refresh);
            }
            menu.addSeparator();
            addMenuItem(menu, "Edit connection…", DbIcons.Kind.EDIT, () -> frame.openConnectionDialog(info));
            addMenuItem(menu, "Delete connection", DbIcons.Kind.DELETE, () -> frame.deleteConnection(info));
        } else if (last instanceof TableNode tableNode) {
            JdbcSession session = frame.sessions().get(tableNode.connection.info.id());
            addMenuItem(menu, "Preview rows (100)", DbIcons.Kind.PLAY, () -> {
                if (session != null) {
                    frame.runTablePreview(session, tableNode.table);
                }
            });
            addMenuItem(menu, "Copy qualified name", DbIcons.Kind.COPY, () -> {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                        new StringSelection(tableNode.table.qualifiedName()), null);
                frame.status("Copied " + tableNode.table.qualifiedName());
            });
            addMenuItem(menu, "Insert row…", DbIcons.Kind.PLUS, () -> {
                if (session != null) {
                    new InsertRowDialog(frame, frame, session, tableNode.table).setVisible(true);
                }
            });
            addMenuItem(menu, "Show structure…", DbIcons.Kind.COLUMN, () -> {
                if (session != null) {
                    new TableStructureDialog(frame, session, tableNode.table).setVisible(true);
                }
            });
            menu.addSeparator();
            for (DbExplorerAction action : frame.kernel().registry().extensions(DbExplorerAction.class)) {
                DbActionContext ctx = new DbActionContext(frame, session, null, tableNode.table);
                if (action.isEnabled(ctx)) {
                    JMenuItem item = new JMenuItem(action.label());
                    item.setIcon(DbIcons.byKey(action.iconKey(), 14));
                    item.addActionListener(ev -> action.run(ctx));
                    menu.add(item);
                }
            }
        } else if (last instanceof FolderNode folder) {
            addMenuItem(menu, "Refresh", DbIcons.Kind.REFRESH, () -> refreshSchema(folder));
        } else if (last instanceof ColumnNode column) {
            JMenuItem copy = new JMenuItem("Copy column name");
            copy.addActionListener(ev -> Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(column.column.name()), null));
            menu.add(copy);
        }
        if (menu.getComponentCount() > 0) {
            menu.show(tree, e.getX(), e.getY());
        }
    }

    private static void addMenuItem(JPopupMenu menu, String label, DbIcons.Kind icon, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.setIcon(DbIcons.of(icon, 14));
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    private void applyTheme() {
        setBackground(DbTheme.surface());
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, DbTheme.border()));
        tree.setBackground(DbTheme.surface());
        tree.repaint();
    }

    // ── tree nodes ───────────────────────────────────────────────────────

    private abstract static class Node extends DefaultMutableTreeNode {
        abstract String label();

        abstract DbConnectionInfo connectionInfo();
    }

    private static final class ConnectionNode extends Node {
        final DbConnectionInfo info;
        final boolean connected;

        ConnectionNode(DbConnectionInfo info, boolean connected) {
            this.info = info;
            this.connected = connected;
        }

        @Override
        String label() {
            return info.name();
        }

        @Override
        DbConnectionInfo connectionInfo() {
            return info;
        }
    }

    private static final class FolderNode extends Node {
        final ConnectionNode connection;
        final String kind;
        boolean loading;

        FolderNode(DbConnectionInfo info, String kind) {
            this.connection = new ConnectionNode(info, true);
            this.kind = kind;
        }

        @Override
        String label() {
            return kind;
        }

        @Override
        DbConnectionInfo connectionInfo() {
            return connection.info;
        }
    }

    private static final class TableNode extends Node {
        final ConnectionNode connection;
        final TableInfo table;
        boolean loaded;
        boolean loading;

        TableNode(ConnectionNode connection, TableInfo table) {
            this.connection = connection;
            this.table = table;
            add(new LoadingNode());
        }

        @Override
        String label() {
            return (table.schema() == null || table.schema().isBlank() || table.schema().equalsIgnoreCase("PUBLIC")
                    ? "" : table.schema() + ".") + table.name();
        }

        @Override
        DbConnectionInfo connectionInfo() {
            return connection.info;
        }
    }

    private static final class ColumnNode extends Node {
        final TableColumn column;

        ColumnNode(TableColumn column) {
            this.column = column;
        }

        @Override
        String label() {
            String type = column.typeName() == null ? "" : column.typeName().toLowerCase(Locale.ROOT);
            return column.name() + (type.isBlank() ? "" : "  :  " + type);
        }

        @Override
        DbConnectionInfo connectionInfo() {
            return null;
        }
    }

    private static final class LoadingNode extends Node {
        @Override
        String label() {
            return "Loading…";
        }

        @Override
        DbConnectionInfo connectionInfo() {
            return null;
        }
    }

    private static final class EmptyNode extends Node {
        final String text;

        EmptyNode(String text) {
            this.text = text;
        }

        @Override
        String label() {
            return text;
        }

        @Override
        DbConnectionInfo connectionInfo() {
            return null;
        }
    }

    private static final class NodeRenderer extends DefaultTreeCellRenderer {
        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel, boolean expanded,
                                                      boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
            if (value instanceof Node node) {
                setText(node.label());
                setToolTipText(null);
                if (node instanceof ConnectionNode c) {
                    setIcon(DbIcons.of(DbIcons.Kind.DATABASE, 15, c.connected ? DbTheme.success() : DbTheme.textMuted()));
                    setFont(DbFonts.ui(c.connected ? Font.BOLD : Font.PLAIN, 12.5f));
                    setToolTipText(c.info.name() + " — " + c.info.url());
                } else if (node instanceof FolderNode f) {
                    setIcon(DbIcons.of(expanded ? DbIcons.Kind.FOLDER_OPEN : DbIcons.Kind.FOLDER, 15, DbTheme.accent()));
                    setFont(DbFonts.ui(Font.BOLD, 11.5f));
                } else if (node instanceof TableNode t) {
                    setIcon(DbIcons.of(t.table.view() ? DbIcons.Kind.VIEW : DbIcons.Kind.TABLE, 14,
                            t.table.view() ? DbTheme.info() : DbTheme.accent()));
                    setFont(DbFonts.ui(Font.PLAIN, 12.5f));
                    String remarks = t.table.remarks();
                    if (remarks != null && !remarks.isBlank()) {
                        setToolTipText(remarks);
                    }
                } else if (node instanceof ColumnNode col) {
                    setIcon(DbIcons.of(col.column.primaryKey() ? DbIcons.Kind.KEY : DbIcons.Kind.COLUMN, 13,
                            col.column.primaryKey() ? DbTheme.warning() : DbTheme.textFaint()));
                    setFont(DbFonts.mono(col.column.primaryKey() ? Font.BOLD : Font.PLAIN, 11.5f));
                    setToolTipText(col.column.name() + " " + col.column.typeName()
                            + (col.column.nullable() ? "" : " NOT NULL")
                            + (col.column.primaryKey() ? " PRIMARY KEY" : ""));
                } else if (node instanceof LoadingNode || node instanceof EmptyNode) {
                    setIcon(null);
                    setFont(DbFonts.ui(Font.ITALIC, 11.5f));
                }
            }
            if (!sel) {
                setForeground(value instanceof LoadingNode || value instanceof EmptyNode
                        ? DbTheme.textFaint() : DbTheme.text());
            }
            return this;
        }
    }
}
