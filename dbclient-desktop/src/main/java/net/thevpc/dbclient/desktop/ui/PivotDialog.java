package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultAggregator;
import net.thevpc.dbclient.core.session.ResultColumn;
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
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;

/** Grouping and pivot panel for an in-memory result set. */
public final class PivotDialog extends JDialog {
    private static final String NONE = "(none)";

    private final DbShell shell;
    private final JdbcSession session;
    private final QueryResultSet source;
    private final DefaultListModel<String> groupModel = new DefaultListModel<>();
    private final JList<String> groupList = new JList<>(groupModel);
    private final JComboBox<String> pivotCombo = new JComboBox<>();
    private final JComboBox<String> valueCombo = new JComboBox<>();
    private final JComboBox<ResultAggregator.Function> functionCombo = new JComboBox<>(ResultAggregator.Function.values());
    private final JTextField aliasField = new JTextField(16);
    private final JLabel status = DbUi.mutedLabel(" ");

    public PivotDialog(Window owner, DbShell shell, JdbcSession session, QueryResultSet source) {
        super(owner, DbI18n.tr("Group / Pivot"), ModalityType.MODELESS);
        this.shell = shell;
        this.session = session;
        this.source = source;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Group / Pivot"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        groupList.setSelectionMode(javax.swing.ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        groupList.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        JScrollPane groupScroll = new JScrollPane(groupList);
        groupScroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        groupScroll.setPreferredSize(new Dimension(220, 190));
        JPanel groupPanel = new JPanel(new BorderLayout(0, 4));
        groupPanel.setOpaque(false);
        groupPanel.add(DbUi.mutedLabel("Group by (select one or more)"), BorderLayout.NORTH);
        groupPanel.add(groupScroll, BorderLayout.CENTER);

        pivotCombo.addItem(NONE);
        valueCombo.addItem(NONE);
        for (ResultColumn c : source.columns()) {
            String label = c.label() == null || c.label().isBlank() ? c.name() : c.label();
            groupModel.addElement(label);
            pivotCombo.addItem(label);
            valueCombo.addItem(label);
        }
        if (groupModel.size() > 0) {
            groupList.setSelectedIndex(0);
        }
        if (valueCombo.getItemCount() > 1) {
            valueCombo.setSelectedIndex(1);
        }
        DbUi.styleField(aliasField, "optional column alias");
        pivotCombo.setPreferredSize(new Dimension(180, 26));
        valueCombo.setPreferredSize(new Dimension(180, 26));
        functionCombo.setPreferredSize(new Dimension(160, 26));

        JPanel options = new JPanel(new GridBagLayout());
        options.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 0, 4, 8);
        gc.anchor = GridBagConstraints.WEST;
        gc.gridx = 0;
        gc.gridy = 0;
        options.add(DbUi.mutedLabel("Pivot column"), gc);
        gc.gridx = 1;
        options.add(pivotCombo, gc);
        gc.gridx = 0;
        gc.gridy = 1;
        options.add(DbUi.mutedLabel("Value column"), gc);
        gc.gridx = 1;
        options.add(valueCombo, gc);
        gc.gridx = 0;
        gc.gridy = 2;
        options.add(DbUi.mutedLabel("Aggregate"), gc);
        gc.gridx = 1;
        options.add(functionCombo, gc);
        gc.gridx = 0;
        gc.gridy = 3;
        options.add(DbUi.mutedLabel("Alias"), gc);
        gc.gridx = 1;
        options.add(aliasField, gc);

        JPanel center = new JPanel(new BorderLayout(14, 0));
        center.setOpaque(false);
        center.add(groupPanel, BorderLayout.WEST);
        center.add(options, BorderLayout.CENTER);
        content.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Cancel", null, null, this::dispose));
        buttons.add(DbUi.accent(DbUi.button("Compute", DbIcons.Kind.TABLE, "Compute grouped result", this::compute)));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        setSize(650, 360);
        setMinimumSize(new Dimension(560, 300));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void compute() {
        int[] selected = groupList.getSelectedIndices();
        if (selected.length == 0) {
            status.setForeground(DbTheme.danger());
            status.setText("Select at least one group column");
            return;
        }
        boolean pivot = pivotCombo.getSelectedIndex() > 0;
        int pivotCol = pivot ? pivotCombo.getSelectedIndex() - 1 : -1;
        int valueCol = valueCombo.getSelectedIndex() - 1;
        ResultAggregator.Function fn = (ResultAggregator.Function) functionCombo.getSelectedItem();
        QueryResultSet out = pivot
                ? ResultAggregator.pivot(source, selected, pivotCol, valueCol, fn)
                : ResultAggregator.group(source, selected, valueCol, fn,
                aliasField.getText() == null ? "" : aliasField.getText().trim());
        String title = (pivot ? "Pivot" : "Grouped") + " (" + out.rowCount() + " rows)";
        if (shell != null) {
            shell.openResult(title, session, out);
            shell.status(title + " computed");
        }
        dispose();
    }
}
