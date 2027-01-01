package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;

/** Small wizard for CREATE TABLE with column definitions. */
public final class CreateTableDialog extends JDialog {
    private final DbShell shell;
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JTextField tableField = new JTextField(24);
    private final ColumnModel model = new ColumnModel();
    private final JTable grid = new JTable(model);
    private final JLabel status = DbUi.mutedLabel(" ");

    public CreateTableDialog(Window owner, DbShell shell, String connectionId) {
        super(owner, DbI18n.tr("New Table"), ModalityType.APPLICATION_MODAL);
        this.shell = shell;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Create Table"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel top = new JPanel(new GridBagLayout());
        top.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 0, 4, 8);
        gc.anchor = GridBagConstraints.WEST;
        for (DbConnectionInfo c : shell.config().connections()) {
            connectionCombo.addItem(c);
            if (connectionId != null && c.id().equals(connectionId)) {
                connectionCombo.setSelectedItem(c);
            }
        }
        gc.gridx = 0;
        gc.gridy = 0;
        top.add(DbUi.mutedLabel("Connection"), gc);
        gc.gridx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        top.add(connectionCombo, gc);
        gc.gridx = 0;
        gc.gridy = 1;
        gc.fill = GridBagConstraints.NONE;
        gc.weightx = 0;
        top.add(DbUi.mutedLabel("Table name"), gc);
        gc.gridx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        top.add(tableField, gc);
        content.add(top, BorderLayout.NORTH);

        grid.setRowHeight(25);
        grid.setShowVerticalLines(false);
        grid.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        grid.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        grid.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        grid.getColumnModel().getColumn(0).setPreferredWidth(150);
        grid.getColumnModel().getColumn(1).setPreferredWidth(150);
        grid.getColumnModel().getColumn(2).setPreferredWidth(50);
        grid.getColumnModel().getColumn(3).setPreferredWidth(70);
        grid.getColumnModel().getColumn(4).setPreferredWidth(150);
        JScrollPane scroll = new JScrollPane(grid);
        scroll.setBorder(javax.swing.BorderFactory.createLineBorder(DbTheme.border()));
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Add Column", DbIcons.Kind.PLUS, null, () -> model.addColumn()));
        buttons.add(DbUi.button("Remove Column", DbIcons.Kind.DELETE, null, this::removeColumn));
        buttons.add(DbUi.button("Cancel", null, null, this::dispose));
        buttons.add(DbUi.accent(DbUi.button("Create", DbIcons.Kind.CHECK, "Create table", this::createTable)));
        footer.add(status, BorderLayout.WEST);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(760, 430);
        setMinimumSize(new Dimension(620, 320));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void removeColumn() {
        int row = grid.getSelectedRow();
        if (row < 0 && grid.isEditing()) {
            grid.getCellEditor().stopCellEditing();
            row = grid.getSelectedRow();
        }
        if (row >= 0) {
            model.removeRow(row);
        }
    }

    private void createTable() {
        if (grid.isEditing()) {
            grid.getCellEditor().stopCellEditing();
        }
        DbConnectionInfo info = (DbConnectionInfo) connectionCombo.getSelectedItem();
        String table = tableField.getText().trim();
        if (info == null) {
            status.setForeground(DbTheme.danger());
            status.setText("Select a connection");
            return;
        }
        if (table.isEmpty()) {
            status.setForeground(DbTheme.danger());
            status.setText("Enter a table name");
            return;
        }
        List<ColumnDef> cols = new ArrayList<>(model.columns);
        if (cols.isEmpty() || cols.stream().allMatch(c -> c.name == null || c.name.isBlank())) {
            status.setForeground(DbTheme.danger());
            status.setText("Add at least one column");
            return;
        }
        status.setForeground(DbTheme.textMuted());
        status.setText("Creating table…");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                JdbcSession session = shell.ensureConnected(info.id());
                StringBuilder sb = new StringBuilder("CREATE TABLE ").append(session.quoteIdentifier(table)).append(" (\\n");
                List<String> pk = new ArrayList<>();
                int added = 0;
                for (ColumnDef c : cols) {
                    if (c.name == null || c.name.isBlank()) {
                        continue;
                    }
                    if (added++ > 0) {
                        sb.append(",\\n");
                    }
                    sb.append("  ").append(session.quoteIdentifier(c.name.trim())).append(' ').append(c.type == null || c.type.isBlank() ? "VARCHAR(255)" : c.type.trim());
                    if (c.notNull && !c.pk) {
                        sb.append(" NOT NULL");
                    }
                    if (c.def != null && !c.def.isBlank()) {
                        sb.append(" DEFAULT ").append(c.def.trim());
                    }
                    if (c.pk) {
                        pk.add(session.quoteIdentifier(c.name.trim()));
                    }
                }
                if (!pk.isEmpty()) {
                    sb.append(",\\n  PRIMARY KEY (").append(String.join(", ", pk)).append(")");
                }
                sb.append("\\n);");
                var batch = session.executeScript(sb.toString(), 10, shell.config().queryTimeoutSeconds());
                if (!batch.success()) {
                    throw new IllegalStateException(batch.error());
                }
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    status.setForeground(DbTheme.success());
                    status.setText("Created " + table);
                    shell.status("Created table " + table + " on " + info.name());
                    shell.refreshConnections();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText("Failed: " + (cause.getMessage() == null ? cause.toString() : cause.getMessage()));
                }
            }
        }.execute();
    }

    private static final class ColumnDef {
        String name = "";
        String type = "VARCHAR(255)";
        boolean pk;
        boolean notNull;
        String def = "";
    }

    private final class ColumnModel extends AbstractTableModel {
        private final List<ColumnDef> columns = new ArrayList<>();
        private final String[] names = {"Name", "Type", "PK", "Not Null", "Default"};

        ColumnModel() {
            columns.add(new ColumnDef());
        }

        void addColumn() {
            columns.add(new ColumnDef());
            fireTableRowsInserted(columns.size() - 1, columns.size() - 1);
        }

        void removeRow(int row) {
            columns.remove(row);
            fireTableRowsDeleted(row, row);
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
        public Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 2 || columnIndex == 3 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            return true;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            ColumnDef c = columns.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> c.name;
                case 1 -> c.type;
                case 2 -> c.pk;
                case 3 -> c.notNull;
                default -> c.def;
            };
        }

        @Override
        public void setValueAt(Object aValue, int rowIndex, int columnIndex) {
            ColumnDef c = columns.get(rowIndex);
            switch (columnIndex) {
                case 0 -> c.name = aValue == null ? "" : String.valueOf(aValue);
                case 1 -> c.type = aValue == null ? "" : String.valueOf(aValue);
                case 2 -> c.pk = Boolean.TRUE.equals(aValue);
                case 3 -> c.notNull = Boolean.TRUE.equals(aValue);
                default -> c.def = aValue == null ? "" : String.valueOf(aValue);
            }
            fireTableCellUpdated(rowIndex, columnIndex);
        }
    }
}
