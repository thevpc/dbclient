package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.session.TableTransferService;
import net.thevpc.dbclient.desktop.api.DbShell;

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

/** Copy a table's rows to another table/connection with column-name mapping. */
public final class TableCopyDialog extends JDialog {
    private final DbShell shell;
    private final JdbcSession sourceSession;
    private final TableInfo sourceTable;
    private final JComboBox<DbConnectionInfo> targetCombo = new JComboBox<>();
    private final JTextField targetTableField = new JTextField(24);
    private final JTextField whereField = new JTextField(34);
    private final JCheckBox createCheck = new JCheckBox(DbI18n.tr("Create target table if missing"), true);
    private final JLabel status = DbUi.mutedLabel(" ");
    private final JButton copyButton = DbUi.accent(DbUi.button("Copy", DbIcons.Kind.COPY, "Copy table rows", null));

    public TableCopyDialog(Window owner, DbShell shell, JdbcSession sourceSession, TableInfo sourceTable) {
        super(owner, DbI18n.tr("Copy Table To…"), ModalityType.MODELESS);
        this.shell = shell;
        this.sourceSession = sourceSession;
        this.sourceTable = sourceTable;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel("Copy " + sourceTable.qualifiedName() + " to…");
        title.setFont(DbFonts.ui(Font.BOLD, 16f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(6, 0, 6, 8);
        gc.anchor = GridBagConstraints.WEST;
        gc.gridx = 0;
        gc.gridy = 0;
        form.add(DbUi.mutedLabel("Target connection"), gc);
        gc.gridx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        for (DbConnectionInfo c : shell.config().connections()) {
            targetCombo.addItem(c);
        }
        form.add(targetCombo, gc);
        gc.gridx = 0;
        gc.gridy = 1;
        gc.fill = GridBagConstraints.NONE;
        form.add(DbUi.mutedLabel("Target table"), gc);
        gc.gridx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        targetTableField.setText(sourceTable.name() + "_copy");
        form.add(targetTableField, gc);
        gc.gridx = 0;
        gc.gridy = 2;
        gc.fill = GridBagConstraints.NONE;
        form.add(DbUi.mutedLabel("Row filter (WHERE)"), gc);
        gc.gridx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        DbUi.styleField(whereField, "optional SQL WHERE condition");
        form.add(whereField, gc);
        gc.gridx = 1;
        gc.gridy = 3;
        createCheck.setOpaque(false);
        createCheck.setForeground(DbTheme.text());
        form.add(createCheck, gc);
        content.add(form, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton close = DbUi.button("Close", null, null, this::dispose);
        copyButton.addActionListener(e -> startCopy());
        buttons.add(close);
        buttons.add(copyButton);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        pack();
        setMinimumSize(new Dimension(560, 260));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void startCopy() {
        DbConnectionInfo targetInfo = (DbConnectionInfo) targetCombo.getSelectedItem();
        String targetTable = targetTableField.getText().trim();
        if (targetInfo == null) {
            status.setText("Select a target connection");
            return;
        }
        if (targetTable.isEmpty()) {
            status.setText("Enter a target table name");
            return;
        }
        boolean create = createCheck.isSelected();
        String where = whereField.getText() == null ? "" : whereField.getText().trim();
        copyButton.setEnabled(false);
        status.setForeground(DbTheme.textMuted());
        status.setText("Copying…");
        new SwingWorker<TableTransferService.CopyReport, Void>() {
            @Override
            protected TableTransferService.CopyReport doInBackground() throws Exception {
                JdbcSession target = shell.ensureConnected(targetInfo.id());
                return TableTransferService.copyTable(sourceSession, sourceTable, target, targetTable, create, where);
            }

            @Override
            protected void done() {
                copyButton.setEnabled(true);
                try {
                    TableTransferService.CopyReport report = get();
                    status.setForeground(DbTheme.success());
                    status.setText("Copied " + report.rows() + " row(s)"
                            + (report.createdTarget() ? " (table created)" : ""));
                    shell.status("Copied " + report.rows() + " row(s) from " + sourceTable.qualifiedName()
                            + " to " + targetTable);
                    shell.refreshConnections();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText("Copy failed: " + (cause.getMessage() == null ? cause.toString() : cause.getMessage()));
                }
            }
        }.execute();
    }
}
