package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.ForeignKeyInfo;
import net.thevpc.dbclient.core.session.IndexInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.session.TriggerInfo;
import net.thevpc.dbclient.core.sql.SchemaDdlGenerator;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Table structure viewer with Columns / Indexes / Foreign Keys / Triggers / DDL tabs. */
public final class TableStructureDialog extends JDialog {
    private final TableInfo table;
    private final JdbcSession session;
    private final DbShell shell;
    private final String ddl;

    public TableStructureDialog(Window owner, JdbcSession session, TableInfo table) {
        this(owner, null, session, table);
    }

    public TableStructureDialog(Window owner, DbShell shell, JdbcSession session, TableInfo table) {
        super(owner, DbI18n.tr("Structure - ") + table.qualifiedName(), ModalityType.MODELESS);
        this.table = table;
        this.session = session;
        this.shell = shell;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Structure of ") + table.qualifiedName());
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        List<TableColumn> columns = session.columns(table.catalog(), table.schema(), table.name());
        List<IndexInfo> indexes = session.indexes(table);
        List<ForeignKeyInfo> foreignKeys = session.foreignKeys(table);
        List<TriggerInfo> triggers = new ArrayList<>();
        for (TriggerInfo t : session.triggers()) {
            if (t.table() != null && t.table().equalsIgnoreCase(table.name())) {
                triggers.add(t);
            }
        }
        ddl = SchemaDdlGenerator.generateTableDdl(session, table);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab(DbI18n.tr("Columns"), structureTable(
                new StructureModel(columns),
                new String[]{"Name", "Type", "Size", "Nullable", "PK", "Auto", "Default", "Remarks"},
                new int[]{150, 120, 60, 70, 55, 55, 140, 220}));
        JTable indexesTable = structureTable(
                new IndexTableModel(indexes),
                new String[]{"Name", "Unique", "Type", "Columns"},
                new int[]{200, 60, 90, 420});
        tabs.addTab(DbI18n.tr("Indexes"), indexesTable);
        JTable foreignKeysTable = structureTable(
                new ForeignKeyTableModel(foreignKeys),
                new String[]{"Name", "Columns", "References", "Update", "Delete"},
                new int[]{180, 180, 220, 100, 100});
        tabs.addTab(DbI18n.tr("Foreign Keys"), foreignKeysTable);
        tabs.addTab(DbI18n.tr("Triggers"), structureTable(
                new TriggerTableModel(triggers),
                new String[]{"Name", "Schema", "Table", "Event"},
                new int[]{200, 120, 180, 140}));

        JTextArea ddlArea = new JTextArea(ddl);
        ddlArea.setEditable(false);
        ddlArea.setFont(DbFonts.mono(Font.PLAIN, 12.5f));
        ddlArea.setForeground(DbTheme.text());
        ddlArea.setBackground(DbTheme.surfaceSunken());
        ddlArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        JScrollPane ddlScroll = new JScrollPane(ddlArea);
        ddlScroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        tabs.addTab("DDL", ddlScroll);
        content.add(tabs, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        left.add(DbUi.button("Copy DDL", DbIcons.Kind.COPY, "Copy CREATE TABLE DDL", () -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(ddl), null);
            if (shell != null) {
                shell.status("Copied DDL for " + table.qualifiedName());
            }
        }));
        if (shell != null) {
            left.add(DbUi.button("Open DDL in Editor", DbIcons.Kind.QUERY, "Open DDL in SQL editor", () ->
                    shell.openSqlEditor(null, ddl, session)));
            left.add(DbUi.smallButton("New Index…", DbIcons.Kind.PLUS, "Create an index on this table", () ->
                    new CreateIndexDialog(shell instanceof java.awt.Window w ? w : javax.swing.SwingUtilities.getWindowAncestor(this),
                            shell, session, table).setVisible(true)));
            left.add(DbUi.smallButton("Drop Index…", DbIcons.Kind.DELETE, "Drop the selected index", () -> {
                int row = indexesTable.getSelectedRow();
                if (row < 0) {
                    return;
                }
                IndexInfo idx = indexes.get(indexesTable.convertRowIndexToModel(row));
                if (!DbUi.confirm(this, DbI18n.tr("Drop Index…"),
                        DbI18n.tr("Drop index") + " '" + idx.name() + "'?")) {
                    return;
                }
                String sql = SchemaDdlGenerator.dropIndexSql(session, table, idx.name());
                try {
                    var batch = session.executeScript(sql, 10, shell.config().queryTimeoutSeconds());
                    if (!batch.success()) {
                        throw new IllegalStateException(batch.error());
                    }
                    shell.status(DbI18n.tr("Index dropped") + ": " + idx.name());
                    shell.refreshConnections();
                    dispose();
                    new TableStructureDialog(owner, shell, session, table).setVisible(true);
                } catch (RuntimeException ex) {
                    shell.showError(DbI18n.tr("Drop index failed"), ex.getMessage(), ex);
                }
            }));
            left.add(DbUi.smallButton("New Foreign Key…", DbIcons.Kind.PLUS, "Create a foreign key", () ->
                    new CreateForeignKeyDialog(shell instanceof java.awt.Window w ? w : javax.swing.SwingUtilities.getWindowAncestor(this),
                            shell, session, table).setVisible(true)));
            left.add(DbUi.smallButton("Drop Foreign Key…", DbIcons.Kind.DELETE, "Drop selected foreign key", () -> {
                int row = foreignKeysTable.getSelectedRow();
                if (row < 0) {
                    return;
                }
                ForeignKeyInfo fk = foreignKeys.get(foreignKeysTable.convertRowIndexToModel(row));
                if (!DbUi.confirm(this, DbI18n.tr("Drop Foreign Key…"),
                        DbI18n.tr("Drop foreign key") + " '" + fk.name() + "'?")) {
                    return;
                }
                String sql = SchemaDdlGenerator.dropForeignKeySql(session, table, fk.name());
                try {
                    var batch = session.executeScript(sql, 10, shell.config().queryTimeoutSeconds());
                    if (!batch.success()) {
                        throw new IllegalStateException(batch.error());
                    }
                    shell.status(DbI18n.tr("Foreign key dropped") + ": " + fk.name());
                    shell.refreshConnections();
                    dispose();
                    new TableStructureDialog(owner, shell, session, table).setVisible(true);
                } catch (RuntimeException ex) {
                    shell.showError(DbI18n.tr("Drop foreign key failed"), ex.getMessage(), ex);
                }
            }));
        }
        footer.add(left, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        right.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(right, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(980, 540);
        setMinimumSize(new Dimension(680, 360));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private JTable structureTable(AbstractTableModel model, String[] names, int[] widths) {
        JTable grid = new JTable(model);
        grid.setRowHeight(25);
        grid.setShowVerticalLines(false);
        grid.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        grid.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        for (int i = 0; i < names.length && i < grid.getColumnCount(); i++) {
            grid.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        return grid;
    }

    private static final class StructureModel extends AbstractTableModel {
        private final List<TableColumn> columns;
        private final String[] names = {"Name", "Type", "Size", "Nullable", "PK", "Auto", "Default", "Remarks"};

        StructureModel(List<TableColumn> columns) {
            this.columns = columns;
        }

        @Override
        public int getRowCount() {
            return columns.size();
        }

        @Override
        public int getColumnCount() {
            return names.length;
        }

        @Override
        public String getColumnName(int column) {
            return names[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            TableColumn c = columns.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> c.name();
                case 1 -> c.typeName();
                case 2 -> c.size() > 0 ? c.size() : "";
                case 3 -> c.nullable() ? "YES" : "NO";
                case 4 -> c.primaryKey() ? "YES" : "";
                case 5 -> c.autoIncrement() ? "YES" : "";
                case 6 -> c.defaultValue() == null ? "" : c.defaultValue();
                default -> c.remarks() == null ? "" : c.remarks();
            };
        }
    }

    private static final class IndexTableModel extends AbstractTableModel {
        private final List<IndexInfo> rows;
        private final String[] names = {"Name", "Unique", "Type", "Columns"};

        IndexTableModel(List<IndexInfo> rows) {
            this.rows = rows;
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return names.length;
        }

        @Override
        public String getColumnName(int column) {
            return names[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            IndexInfo i = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> i.name();
                case 1 -> i.unique() ? "YES" : "NO";
                case 2 -> i.type();
                default -> String.join(", ", i.columns());
            };
        }
    }

    private static final class ForeignKeyTableModel extends AbstractTableModel {
        private final List<ForeignKeyInfo> rows;
        private final String[] names = {"Name", "Columns", "References", "Update", "Delete"};

        ForeignKeyTableModel(List<ForeignKeyInfo> rows) {
            this.rows = rows;
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return names.length;
        }

        @Override
        public String getColumnName(int column) {
            return names[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            ForeignKeyInfo f = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> f.name();
                case 1 -> String.join(", ", f.columns());
                case 2 -> (f.refSchema() == null || f.refSchema().isBlank() ? "" : f.refSchema() + ".")
                        + f.refTable() + " (" + String.join(", ", f.refColumns()) + ")";
                case 3 -> f.updateRule();
                default -> f.deleteRule();
            };
        }
    }

    private static final class TriggerTableModel extends AbstractTableModel {
        private final List<TriggerInfo> rows;
        private final String[] names = {"Name", "Schema", "Table", "Event"};

        TriggerTableModel(List<TriggerInfo> rows) {
            this.rows = rows;
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return names.length;
        }

        @Override
        public String getColumnName(int column) {
            return names[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            TriggerInfo t = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> t.name();
                case 1 -> t.schema();
                case 2 -> t.table();
                default -> t.event();
            };
        }
    }
}
