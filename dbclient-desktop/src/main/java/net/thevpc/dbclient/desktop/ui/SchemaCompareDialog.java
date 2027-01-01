package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.SchemaCompareService;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.JButton;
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

/** Compares schema objects between two connections and opens a diff result grid. */
public final class SchemaCompareDialog extends JDialog {
    private final DbShell shell;
    private final JdbcSession sourceSession;
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JTextField schemaField = new JTextField(18);
    private final JLabel status = DbUi.mutedLabel("Select the target connection to compare schemas");
    private final JButton compareButton;

    public SchemaCompareDialog(Window owner, DbShell shell, JdbcSession sourceSession) {
        super(owner, DbI18n.tr("Compare Schema") + (sourceSession == null ? "" : " - " + sourceSession.info().name()),
                ModalityType.MODELESS);
        this.shell = shell;
        this.sourceSession = sourceSession;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Compare Schema")
                + (sourceSession == null ? "" : " - " + sourceSession.info().name()));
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
        if (sourceSession != null) {
            for (int i = 0; i < connectionCombo.getItemCount(); i++) {
                if (connectionCombo.getItemAt(i).id().equals(sourceSession.info().id())) {
                    connectionCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
        connectionCombo.setPreferredSize(new Dimension(320, 26));
        addRow(form, gc, row++, "Source", DbUi.mutedLabel(sourceSession == null ? "" : sourceSession.info().name()));
        addRow(form, gc, row++, "Target connection", connectionCombo);
        DbUi.styleField(schemaField, "optional schema name (all schemas when empty)");
        addRow(form, gc, row++, "Schema filter", schemaField);
        addRow(form, gc, row++, "Objects", DbUi.mutedLabel(DbI18n.tr("Tables, views and columns")));
        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        compareButton = DbUi.accent(DbUi.button("Compare", DbIcons.Kind.TABLE,
                "Compare schemas and open a diff result", this::compare));
        buttons.add(compareButton);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(620, 300);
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

    private void compare() {
        DbConnectionInfo target = (DbConnectionInfo) connectionCombo.getSelectedItem();
        if (target == null) {
            status.setForeground(DbTheme.danger());
            status.setText("Select a target connection");
            return;
        }
        compareButton.setEnabled(false);
        status.setForeground(DbTheme.textMuted());
        status.setText("Comparing schemas…");
        String filter = schemaField.getText() == null ? "" : schemaField.getText().trim();
        new SwingWorker<SchemaCompareService.SchemaCompareReport, Void>() {
            @Override
            protected SchemaCompareService.SchemaCompareReport doInBackground() {
                JdbcSession targetSession = shell.ensureConnected(target.id());
                return SchemaCompareService.compareSchemas(sourceSession, targetSession, filter);
            }

            @Override
            protected void done() {
                compareButton.setEnabled(true);
                try {
                    SchemaCompareService.SchemaCompareReport report = get();
                    String summary = DbI18n.tr("Schema comparison") + ": " + report.comparedObjects()
                            + " " + DbI18n.tr("objects compared") + ", " + report.changedObjects()
                            + " " + DbI18n.tr("changed") + ", " + report.missingObjects()
                            + " " + DbI18n.tr("missing") + ", " + report.extraObjects()
                            + " " + DbI18n.tr("extra") + ", " + report.unchangedObjects()
                            + " " + DbI18n.tr("unchanged");
                    status.setForeground(report.totalDifferences() == 0 ? DbTheme.success() : DbTheme.warning());
                    status.setText(summary);
                    String title = "Schema Compare " + sourceSession.info().name() + " ↔ " + target.name();
                    shell.openResult(title, sourceSession, SchemaCompareService.toResultSet(report));
                    shell.status(summary);
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText("Schema compare failed: " + (cause.getMessage() == null ? cause.toString() : cause.getMessage()));
                }
            }
        }.execute();
    }
}
