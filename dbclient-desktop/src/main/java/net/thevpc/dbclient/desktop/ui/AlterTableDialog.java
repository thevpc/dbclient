package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.sql.SchemaDdlGenerator;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;

/** Metadata wizard: rename table, add/drop/rename column, drop table. */
public final class AlterTableDialog extends JDialog {
    private final DbShell shell;
    private final JdbcSession session;
    private final TableInfo table;
    private final JTextField renameTableField = new JTextField(12);
    private final JTextField newColName = new JTextField(12);
    private final JTextField newColType = new JTextField(14);
    private final JCheckBox newColNotNull = new JCheckBox(DbI18n.tr("Not Null"));
    private final JTextField newColDefault = new JTextField(8);
    private final JComboBox<String> dropColCombo = new JComboBox<>();
    private final JComboBox<String> renameColCombo = new JComboBox<>();
    private final JTextField renameColTo = new JTextField(12);
    private final JLabel status = DbUi.mutedLabel(" ");

    public AlterTableDialog(Window owner, DbShell shell, JdbcSession session, TableInfo table) {
        super(owner, DbI18n.tr("Alter Table"), ModalityType.MODELESS);
        this.shell = shell;
        this.session = session;
        this.table = table;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Alter Table") + " - " + table.qualifiedName());
        title.setFont(DbFonts.ui(Font.BOLD, 16f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(3, 0, 3, 6);
        gc.anchor = GridBagConstraints.WEST;
        int row = 0;
        // rename table
        renameTableField.setText(table.name());
        JButton renameBtn = DbUi.smallButton("Rename", DbIcons.Kind.EDIT, "Rename table", () -> {
            String newName = renameTableField.getText().trim();
            if (newName.isEmpty() || newName.equalsIgnoreCase(table.name())) {
                status("Enter a new table name", true);
                return;
            }
            execute(SchemaDdlGenerator.renameSql(session, table, newName), "Table renamed");
        });
        addRow(form, gc, row++, "Table name", renameTableField, renameBtn);
        // add column
        newColType.setText("VARCHAR(255)");
        JButton addColBtn = DbUi.smallButton("Add Column", DbIcons.Kind.PLUS, "Add column", () -> {
            String colName = newColName.getText().trim();
            if (colName.isEmpty()) {
                status("Enter a column name", true);
                return;
            }
            String sql = SchemaDdlGenerator.addColumnSql(session, table, colName, newColType.getText(),
                    newColNotNull.isSelected(), newColDefault.getText());
            execute(sql, "Column added");
        });
        JPanel addRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        addRow.setOpaque(false);
        addRow.add(DbUi.mutedLabel("Name"));
        addRow.add(newColName);
        addRow.add(DbUi.mutedLabel("Type"));
        addRow.add(newColType);
        newColNotNull.setOpaque(false);
        newColNotNull.setForeground(DbTheme.text());
        addRow.add(newColNotNull);
        addRow.add(DbUi.mutedLabel("Default"));
        addRow.add(newColDefault);
        addRow.add(addColBtn);
        addRow(form, gc, row++, "Add column", addRow);
        // drop column
        JButton dropColBtn = DbUi.smallButton("Drop Column", DbIcons.Kind.DELETE, "Drop selected column", () -> {
            String col = (String) dropColCombo.getSelectedItem();
            if (col == null) {
                status("Select a column", true);
                return;
            }
            if (!DbUi.confirm(this, "Drop column", "Drop column '" + col + "' from " + table.qualifiedName() + "?")) {
                return;
            }
            execute(SchemaDdlGenerator.dropColumnSql(session, table, col), "Column dropped");
        });
        dropColCombo.setPreferredSize(new Dimension(220, 26));
        addRow(form, gc, row++, "Drop column", dropColCombo, dropColBtn);
        // rename column
        JButton renameColBtn = DbUi.smallButton("Rename", DbIcons.Kind.EDIT, "Rename selected column", () -> {
            String old = (String) renameColCombo.getSelectedItem();
            String neu = renameColTo.getText().trim();
            if (old == null || neu.isEmpty() || neu.equalsIgnoreCase(old)) {
                status("Select a column and enter its new name", true);
                return;
            }
            execute(SchemaDdlGenerator.renameColumnSql(session, table, old, neu), "Column renamed");
        });
        JPanel renameColRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        renameColRow.setOpaque(false);
        renameColCombo.setPreferredSize(new Dimension(180, 26));
        renameColRow.add(renameColCombo);
        renameColRow.add(DbUi.mutedLabel("To"));
        renameColRow.add(renameColTo);
        renameColRow.add(renameColBtn);
        addRow(form, gc, row++, "Rename column", renameColRow);
        // drop table
        JButton dropTableBtn = DbUi.smallButton("Drop Table", DbIcons.Kind.DELETE, "Drop table", () -> {
            if (!DbUi.confirm(this, "Drop table", "Drop " + (table.view() ? "view " : "table ")
                    + table.qualifiedName() + "?\\nThis cannot be undone.")) {
                return;
            }
            execute(SchemaDdlGenerator.dropSql(session, table), "Table dropped");
        });
        addRow(form, gc, row++, "Danger zone", dropTableBtn);
        content.add(form, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        loadColumns();
        setSize(680, 360);
        setMinimumSize(new Dimension(560, 300));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void loadColumns() {
        dropColCombo.removeAllItems();
        renameColCombo.removeAllItems();
        for (TableColumn c : session.columns(table.catalog(), table.schema(), table.name())) {
            dropColCombo.addItem(c.name());
            renameColCombo.addItem(c.name());
        }
    }

    private static void addRow(JPanel form, GridBagConstraints gc, int row, String label, java.awt.Component... comps) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        form.add(DbUi.mutedLabel(label), gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        if (comps.length == 1) {
            form.add(comps[0], gc);
        } else {
            JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            p.setOpaque(false);
            for (java.awt.Component c : comps) {
                p.add(c);
            }
            form.add(p, gc);
        }
    }

    private void status(String text, boolean error) {
        status.setForeground(error ? DbTheme.danger() : DbTheme.textMuted());
        status.setText(text);
    }

    private void execute(String sql, String successMessage) {
        status.setForeground(DbTheme.textMuted());
        status.setText("Executing…");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                var batch = session.executeScript(sql, 10, shell.config().queryTimeoutSeconds());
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
                    status.setText(successMessage);
                    shell.status(successMessage + " on " + table.qualifiedName());
                    loadColumns();
                    shell.refreshConnections();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status(cause.getMessage() == null ? cause.toString() : cause.getMessage(), true);
                }
            }
        }.execute();
    }
}
