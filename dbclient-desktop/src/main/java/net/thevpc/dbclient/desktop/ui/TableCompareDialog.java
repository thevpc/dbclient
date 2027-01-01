package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableCompareService;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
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
import java.util.List;

/** Compares a source table with another table on any saved connection and opens a diff result. */
public final class TableCompareDialog extends JDialog {
    private final DbShell shell;
    private final JdbcSession sourceSession;
    private final TableInfo sourceTable;
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JComboBox<TableInfo> tableCombo = new JComboBox<>();
    private final JLabel status;
    private final JButton compareButton;

    public TableCompareDialog(Window owner, DbShell shell, JdbcSession sourceSession, TableInfo sourceTable) {
        super(owner, DbI18n.tr("Compare Table") + " - " + sourceTable.qualifiedName(), ModalityType.MODELESS);
        this.shell = shell;
        this.sourceSession = sourceSession;
        this.sourceTable = sourceTable;
        this.status = DbUi.mutedLabel("Select the target table to compare with " + sourceTable.qualifiedName());
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Compare Table") + " - " + sourceTable.qualifiedName());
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
        if (sourceSession != null && sourceSession.info() != null) {
            for (int i = 0; i < connectionCombo.getItemCount(); i++) {
                if (connectionCombo.getItemAt(i).id().equals(sourceSession.info().id())) {
                    connectionCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
        connectionCombo.addActionListener(e -> loadTables());
        addRow(form, gc, row++, "Source", DbUi.mutedLabel(sourceTable.qualifiedName()
                + (sourceSession == null ? "" : "  (" + sourceSession.info().name() + ")")));
        addRow(form, gc, row++, "Target connection", connectionCombo);
        tableCombo.setPreferredSize(new Dimension(360, 26));
        addRow(form, gc, row++, "Target table", tableCombo);
        addRow(form, gc, row++, "Key matching", DbUi.mutedLabel(DbI18n.tr("Primary key columns, or all common columns")));
        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        compareButton = DbUi.accent(DbUi.button("Compare", DbIcons.Kind.TABLE,
                "Compare rows and open a diff result", this::compare));
        buttons.add(compareButton);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(620, 310);
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        loadTables();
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

    private void loadTables() {
        DbConnectionInfo info = (DbConnectionInfo) connectionCombo.getSelectedItem();
        tableCombo.removeAllItems();
        if (info == null) {
            return;
        }
        status.setForeground(DbTheme.textMuted());
        status.setText("Loading tables…");
        new SwingWorker<List<TableInfo>, Void>() {
            @Override
            protected List<TableInfo> doInBackground() {
                JdbcSession session = shell.ensureConnected(info.id());
                return session.tables();
            }

            @Override
            protected void done() {
                try {
                    for (TableInfo t : get()) {
                        tableCombo.addItem(t);
                    }
                    status.setText(tableCombo.getItemCount() + " table(s) available");
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText("Cannot connect: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void compare() {
        DbConnectionInfo info = (DbConnectionInfo) connectionCombo.getSelectedItem();
        TableInfo target = (TableInfo) tableCombo.getSelectedItem();
        if (info == null || target == null) {
            status.setForeground(DbTheme.danger());
            status.setText("Select a target connection and table");
            return;
        }
        compareButton.setEnabled(false);
        status.setForeground(DbTheme.textMuted());
        status.setText("Comparing…");
        new SwingWorker<TableCompareService.CompareReport, Void>() {
            @Override
            protected TableCompareService.CompareReport doInBackground() {
                JdbcSession targetSession = shell.ensureConnected(info.id());
                return TableCompareService.compareTables(sourceSession, sourceTable, targetSession, target);
            }

            @Override
            protected void done() {
                compareButton.setEnabled(true);
                try {
                    TableCompareService.CompareReport report = get();
                    String summary = DbI18n.tr("Comparison") + ": " + report.added() + " " + DbI18n.tr("added")
                            + ", " + report.removed() + " " + DbI18n.tr("removed") + ", "
                            + report.changed() + " " + DbI18n.tr("changed")
                            + ", " + report.unchanged() + " " + DbI18n.tr("unchanged");
                    status.setForeground(report.totalDifferences() == 0 ? DbTheme.success() : DbTheme.warning());
                    status.setText(summary);
                    String title = "Compare " + sourceTable.name() + " ↔ " + target.name();
                    shell.openResult(title, sourceSession, TableCompareService.toResultSet(report));
                    shell.status(summary);
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText("Compare failed: " + (cause.getMessage() == null ? cause.toString() : cause.getMessage()));
                }
            }
        }.execute();
    }
}
