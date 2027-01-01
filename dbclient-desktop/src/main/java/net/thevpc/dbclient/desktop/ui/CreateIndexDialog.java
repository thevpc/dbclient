package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.sql.SchemaDdlGenerator;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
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
import java.util.ArrayList;
import java.util.List;

/** Dialog for creating an index on table columns. */
public final class CreateIndexDialog extends JDialog {
    private final DbShell shell;
    private final JdbcSession session;
    private final TableInfo table;
    private final JTextField nameField = new JTextField(22);
    private final JCheckBox uniqueCheck = new JCheckBox(DbI18n.tr("Unique"));
    private final List<JCheckBox> columnChecks = new ArrayList<>();
    private final JLabel status = DbUi.mutedLabel(" ");
    private final JButton createButton;

    public CreateIndexDialog(Window owner, DbShell shell, JdbcSession session, TableInfo table) {
        super(owner, DbI18n.tr("Create Index") + " - " + table.qualifiedName(), ModalityType.MODELESS);
        this.shell = shell;
        this.session = session;
        this.table = table;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Create Index") + " - " + table.qualifiedName());
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 0, 4, 8);
        gc.anchor = GridBagConstraints.WEST;
        gc.gridx = 0;
        gc.gridy = 0;
        form.add(DbUi.mutedLabel("Index name"), gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        DbUi.styleField(nameField, "leave empty for auto-generated name");
        form.add(nameField, gc);
        gc.gridx = 0;
        gc.gridy = 1;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        uniqueCheck.setOpaque(false);
        uniqueCheck.setForeground(DbTheme.text());
        form.add(DbUi.mutedLabel("Options"), gc);
        gc.gridx = 1;
        form.add(uniqueCheck, gc);
        gc.gridx = 0;
        gc.gridy = 2;
        gc.gridwidth = 2;
        gc.weightx = 1;
        gc.weighty = 1;
        gc.fill = GridBagConstraints.BOTH;
        JPanel cols = new JPanel();
        cols.setLayout(new javax.swing.BoxLayout(cols, javax.swing.BoxLayout.Y_AXIS));
        cols.setBackground(DbTheme.surface());
        for (TableColumn c : session.columns(table.catalog(), table.schema(), table.name())) {
            JCheckBox box = new JCheckBox(c.name() + "  (" + c.typeName() + ")");
            box.setOpaque(false);
            box.setForeground(DbTheme.text());
            columnChecks.add(box);
            cols.add(box);
        }
        JScrollPane scroll = new JScrollPane(cols);
        scroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(DbTheme.border()), DbI18n.tr("Columns")));
        scroll.setPreferredSize(new Dimension(380, 220));
        form.add(scroll, gc);
        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Cancel", null, null, this::dispose));
        createButton = DbUi.accent(DbUi.button("Create", DbIcons.Kind.CHECK, "Create the index", this::create));
        buttons.add(createButton);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(createButton);
        setSize(560, 400);
        setMinimumSize(new Dimension(460, 300));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void create() {
        List<String> columns = new ArrayList<>();
        for (JCheckBox box : columnChecks) {
            if (box.isSelected()) {
                int sp = box.getText().indexOf("  (");
                columns.add(sp > 0 ? box.getText().substring(0, sp) : box.getText());
            }
        }
        if (columns.isEmpty()) {
            status.setForeground(DbTheme.danger());
            status.setText(DbI18n.tr("Select at least one column"));
            return;
        }
        String sql;
        try {
            sql = SchemaDdlGenerator.createIndexSql(session, table, nameField.getText(), columns, uniqueCheck.isSelected());
        } catch (RuntimeException e) {
            status.setForeground(DbTheme.danger());
            status.setText(e.getMessage());
            return;
        }
        createButton.setEnabled(false);
        status.setForeground(DbTheme.textMuted());
        status.setText(DbI18n.tr("Executing…"));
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
                createButton.setEnabled(true);
                try {
                    get();
                    status.setForeground(DbTheme.success());
                    status.setText(DbI18n.tr("Index created"));
                    shell.status(DbI18n.tr("Index created") + " on " + table.qualifiedName());
                    shell.refreshConnections();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText(cause.getMessage() == null ? cause.toString() : cause.getMessage());
                }
            }
        }.execute();
    }
}
