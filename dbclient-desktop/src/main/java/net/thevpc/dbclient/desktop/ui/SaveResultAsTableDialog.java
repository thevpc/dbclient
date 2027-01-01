package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultTableService;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JComboBox;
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

/** Dialog that saves an in-memory query result into a new database table. */
public final class SaveResultAsTableDialog extends JDialog {
    private final DbShell shell;
    private final QueryResultSet result;
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JTextField tableField = new JTextField(26);
    private final JCheckBox dropCheck = new JCheckBox(DbI18n.tr("Drop existing table if present"), true);
    private final JLabel status = DbUi.mutedLabel(" ");
    private final JButton saveButton;

    public SaveResultAsTableDialog(Window owner, DbShell shell, QueryResultSet result, String selectedConnectionId) {
        super(owner, DbI18n.tr("Save Result as Table"), ModalityType.APPLICATION_MODAL);
        this.shell = shell;
        this.result = result;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Save Result as Table"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(5, 0, 5, 8);
        gc.anchor = GridBagConstraints.WEST;
        int row = 0;
        for (DbConnectionInfo c : shell.config().connections()) {
            connectionCombo.addItem(c);
        }
        if (selectedConnectionId != null) {
            for (int i = 0; i < connectionCombo.getItemCount(); i++) {
                if (connectionCombo.getItemAt(i).id().equals(selectedConnectionId)) {
                    connectionCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
        connectionCombo.setPreferredSize(new Dimension(280, 26));
        addRow(form, gc, row++, "Target connection", connectionCombo);
        DbUi.styleField(tableField, "new table name");
        tableField.setText("result_" + System.currentTimeMillis());
        addRow(form, gc, row++, "Table name", tableField);
        dropCheck.setOpaque(false);
        dropCheck.setForeground(DbTheme.text());
        addRow(form, gc, row++, "Options", dropCheck);
        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Cancel", null, null, this::dispose));
        saveButton = DbUi.accent(DbUi.button("Save", DbIcons.Kind.SAVE, "Create the table and insert rows", this::save));
        buttons.add(saveButton);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(saveButton);
        setSize(560, 260);
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private static void addRow(JPanel form, GridBagConstraints gc, int row, String label, java.awt.Component field) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        form.add(DbUi.mutedLabel(label), gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, gc);
    }

    private void save() {
        DbConnectionInfo info = (DbConnectionInfo) connectionCombo.getSelectedItem();
        String tableName = tableField.getText() == null ? "" : tableField.getText().trim();
        if (info == null) {
            status.setForeground(DbTheme.danger());
            status.setText(DbI18n.tr("Select a target connection"));
            return;
        }
        if (tableName.isEmpty()) {
            status.setForeground(DbTheme.danger());
            status.setText(DbI18n.tr("Enter a table name"));
            return;
        }
        saveButton.setEnabled(false);
        status.setForeground(DbTheme.textMuted());
        status.setText(DbI18n.tr("Saving…"));
        boolean drop = dropCheck.isSelected();
        new SwingWorker<ResultTableService.SaveReport, Void>() {
            @Override
            protected ResultTableService.SaveReport doInBackground() throws Exception {
                JdbcSession session = shell.ensureConnected(info.id());
                return ResultTableService.saveResultAsTable(session, tableName, result, drop);
            }

            @Override
            protected void done() {
                saveButton.setEnabled(true);
                try {
                    ResultTableService.SaveReport report = get();
                    status.setForeground(DbTheme.success());
                    status.setText(DbI18n.tr("Table saved: ") + report.tableName() + " (" + report.rows() + " row(s))");
                    shell.status(DbI18n.tr("Table saved: ") + report.tableName() + " (" + report.rows() + " row(s))");
                    shell.refreshConnections();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText(DbI18n.tr("Save failed: ")
                            + (cause.getMessage() == null ? cause.toString() : cause.getMessage()));
                }
            }
        }.execute();
    }
}
