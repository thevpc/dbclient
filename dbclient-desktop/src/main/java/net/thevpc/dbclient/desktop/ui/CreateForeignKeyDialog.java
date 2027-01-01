package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.sql.SchemaDdlGenerator;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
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

/** Dialog for adding a foreign key from the current table to another table. */
public final class CreateForeignKeyDialog extends JDialog {
    private final DbShell shell;
    private final JdbcSession session;
    private final TableInfo table;
    private final JTextField nameField = new JTextField(20);
    private final JComboBox<TableInfo> refTableCombo = new JComboBox<>();
    private final DefaultListModel<String> sourceModel = new DefaultListModel<>();
    private final DefaultListModel<String> refModel = new DefaultListModel<>();
    private final JList<String> sourceList = new JList<>(sourceModel);
    private final JList<String> refList = new JList<>(refModel);
    private final JComboBox<String> onDeleteCombo = new JComboBox<>(new String[]{
            "NO ACTION", "CASCADE", "SET NULL", "SET DEFAULT", "RESTRICT"});
    private final JComboBox<String> onUpdateCombo = new JComboBox<>(new String[]{
            "NO ACTION", "CASCADE", "SET NULL", "SET DEFAULT", "RESTRICT"});
    private final JLabel status = DbUi.mutedLabel(" ");
    private final JButton createButton;

    public CreateForeignKeyDialog(Window owner, DbShell shell, JdbcSession session, TableInfo table) {
        super(owner, DbI18n.tr("Create Foreign Key") + " - " + table.qualifiedName(), ModalityType.MODELESS);
        this.shell = shell;
        this.session = session;
        this.table = table;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Create Foreign Key") + " - " + table.qualifiedName());
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 0, 4, 8);
        gc.anchor = GridBagConstraints.WEST;
        int row = 0;
        gc.gridx = 0;
        gc.gridy = row;
        form.add(DbUi.mutedLabel("Constraint name"), gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        DbUi.styleField(nameField, "leave empty for auto-generated name");
        form.add(nameField, gc);
        row++;
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        form.add(DbUi.mutedLabel("Referenced table"), gc);
        gc.gridx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        for (TableInfo t : session.tables()) {
            if (!t.view()) {
                refTableCombo.addItem(t);
            }
        }
        refTableCombo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                  boolean sel, boolean focus) {
                Object text = value instanceof TableInfo t ? t.qualifiedName() : value;
                return super.getListCellRendererComponent(list, text, index, sel, focus);
            }
        });
        for (int i = 0; i < refTableCombo.getItemCount(); i++) {
            if (refTableCombo.getItemAt(i).qualifiedName().equalsIgnoreCase(table.qualifiedName())) {
                refTableCombo.setSelectedIndex(i);
                break;
            }
        }
        refTableCombo.addActionListener(e -> loadRefColumns());
        TableInfo defaultRef = session.tables().stream().filter(t -> !t.view()).findFirst().orElse(null);
        if (defaultRef != null && refTableCombo.getSelectedItem() == null) {
            refTableCombo.setSelectedItem(defaultRef);
        }
        form.add(refTableCombo, gc);
        row++;
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        form.add(DbUi.mutedLabel("On delete"), gc);
        gc.gridx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        form.add(onDeleteCombo, gc);
        row++;
        gc.gridx = 0;
        gc.gridy = row;
        form.add(DbUi.mutedLabel("On update"), gc);
        gc.gridx = 1;
        form.add(onUpdateCombo, gc);
        row++;
        for (TableColumn c : session.columns(table.catalog(), table.schema(), table.name())) {
            sourceModel.addElement(c.name());
        }
        sourceList.setSelectionMode(javax.swing.ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        sourceList.setFont(DbFonts.mono(Font.PLAIN, 12f));
        refList.setSelectionMode(javax.swing.ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        refList.setFont(DbFonts.mono(Font.PLAIN, 12f));
        gc.gridx = 0;
        gc.gridy = row;
        gc.gridwidth = 2;
        gc.weightx = 1.2;
        gc.weighty = 1;
        gc.fill = GridBagConstraints.BOTH;
        JPanel cols = new JPanel(new java.awt.GridLayout(1, 2, 8, 0));
        cols.setOpaque(false);
        JScrollPane srcScroll = new JScrollPane(sourceList);
        srcScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(DbTheme.border()), DbI18n.tr("Source columns")));
        srcScroll.setPreferredSize(new Dimension(220, 180));
        JScrollPane refScroll = new JScrollPane(refList);
        refScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(DbTheme.border()), DbI18n.tr("Referenced columns")));
        refScroll.setPreferredSize(new Dimension(220, 180));
        cols.add(srcScroll);
        cols.add(refScroll);
        form.add(cols, gc);
        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Cancel", null, null, this::dispose));
        createButton = DbUi.accent(DbUi.button("Create", DbIcons.Kind.CHECK, "Create the foreign key", this::create));
        buttons.add(createButton);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(createButton);
        setSize(600, 500);
        setMinimumSize(new Dimension(500, 380));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        loadRefColumns();
    }

    private void loadRefColumns() {
        refModel.clear();
        TableInfo ref = (TableInfo) refTableCombo.getSelectedItem();
        if (ref == null) {
            return;
        }
        for (TableColumn c : session.columns(ref.catalog(), ref.schema(), ref.name())) {
            refModel.addElement(c.name());
        }
    }

    private void create() {
        TableInfo ref = (TableInfo) refTableCombo.getSelectedItem();
        if (ref == null) {
            status.setForeground(DbTheme.danger());
            status.setText(DbI18n.tr("Select a referenced table"));
            return;
        }
        List<String> srcCols = sourceList.getSelectedValuesList();
        List<String> refCols = refList.getSelectedValuesList();
        if (srcCols.isEmpty() || srcCols.size() != refCols.size()) {
            status.setForeground(DbTheme.danger());
            status.setText(DbI18n.tr("Select the same number of source and referenced columns"));
            return;
        }
        String sql;
        try {
            sql = SchemaDdlGenerator.createForeignKeySql(session, table, nameField.getText(),
                    srcCols, ref, refCols,
                    (String) onDeleteCombo.getSelectedItem(), (String) onUpdateCombo.getSelectedItem());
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
                    status.setText(DbI18n.tr("Foreign key created"));
                    shell.status(DbI18n.tr("Foreign key created") + " on " + table.qualifiedName());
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
