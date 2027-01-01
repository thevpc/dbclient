package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.ResultColumn;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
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
import java.util.ArrayList;
import java.util.List;

/** Visual column filter builder supporting multiple conditions combined with AND/OR. */
public final class FilterBuilderDialog extends JDialog {
    private final List<ResultColumn> columns;
    private final JPanel rowsPanel = new JPanel(new GridBagLayout());
    private final JComboBox<String> modeCombo = new JComboBox<>(new String[]{
            "Match ALL conditions (AND)", "Match ANY condition (OR)"});
    private final List<RowEditor> editors = new ArrayList<>();
    private ResultFilter.Spec result;

    public FilterBuilderDialog(Window owner, List<ResultColumn> columns, ResultFilter.Spec initial) {
        super(owner, DbI18n.tr("Advanced Filter"), ModalityType.APPLICATION_MODAL);
        this.columns = columns == null ? List.of() : List.copyOf(columns);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());

        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setOpaque(false);
        JLabel title = new JLabel(DbI18n.tr("Advanced Filter"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        header.add(title, BorderLayout.NORTH);
        header.add(DbUi.mutedLabel("Combine column conditions to narrow the visible rows."), BorderLayout.CENTER);
        content.add(header, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setOpaque(false);
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.setOpaque(false);
        top.add(DbUi.mutedLabel("Combine"));
        modeCombo.setSelectedIndex(initial != null && !initial.matchAll() ? 1 : 0);
        top.add(modeCombo);
        top.add(DbUi.smallButton("Add Condition", DbIcons.Kind.PLUS, "Add another condition", () -> addRow(null)));
        top.add(DbUi.smallButton("Clear All", DbIcons.Kind.DELETE, "Remove all conditions", this::clearRows));
        center.add(top, BorderLayout.NORTH);

        rowsPanel.setOpaque(false);
        JScrollPane scroll = new JScrollPane(rowsPanel);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        scroll.setPreferredSize(new Dimension(720, 220));
        center.add(scroll, BorderLayout.CENTER);
        content.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        footer.add(DbUi.button("Cancel", null, null, () -> {
            result = null;
            dispose();
        }));
        footer.add(DbUi.accent(DbUi.button("Apply Filter", DbIcons.Kind.FILTER, "Apply filter conditions to the grid", this::apply)));
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);

        if (initial != null && !initial.conditions().isEmpty()) {
            for (ResultFilter.Condition c : initial.conditions()) {
                addRow(c);
            }
        } else {
            addRow(null);
        }
        setSize(780, 420);
        setMinimumSize(new Dimension(620, 320));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    public ResultFilter.Spec open() {
        setVisible(true);
        return result;
    }

    private void clearRows() {
        editors.clear();
        rowsPanel.removeAll();
        rowsPanel.revalidate();
        rowsPanel.repaint();
    }

    private void addRow(ResultFilter.Condition initial) {
        RowEditor row = new RowEditor(initial);
        editors.add(row);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = editors.size() - 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(3, 5, 3, 5);
        rowsPanel.add(row.panel, gc);
        rowsPanel.revalidate();
        rowsPanel.repaint();
    }

    private void removeRow(RowEditor row) {
        editors.remove(row);
        rowsPanel.removeAll();
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(3, 5, 3, 5);
        int y = 0;
        for (RowEditor e : editors) {
            gc.gridy = y++;
            rowsPanel.add(e.panel, gc);
        }
        rowsPanel.revalidate();
        rowsPanel.repaint();
    }

    private void apply() {
        List<ResultFilter.Condition> conditions = new ArrayList<>();
        for (RowEditor e : editors) {
            ResultFilter.Condition c = e.toCondition();
            if (c != null) {
                conditions.add(c);
            }
        }
        result = new ResultFilter.Spec(modeCombo.getSelectedIndex() == 0, conditions);
        dispose();
    }

    private final class RowEditor {
        final JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        final JComboBox<String> columnCombo = new JComboBox<>();
        final JComboBox<ResultFilter.Operator> opCombo = new JComboBox<>(ResultFilter.Operator.values());
        final JTextField valueField = new JTextField(16);
        final JButton removeButton;

        RowEditor(ResultFilter.Condition initial) {
            panel.setOpaque(false);
            DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
            for (int i = 0; i < columns.size(); i++) {
                ResultColumn col = columns.get(i);
                model.addElement(col.label() == null || col.label().isBlank() ? "Column " + (i + 1) : col.label());
            }
            columnCombo.setModel(model);
            columnCombo.setPreferredSize(new Dimension(170, 26));
            opCombo.setPreferredSize(new Dimension(150, 26));
            opCombo.addActionListener(e -> updateValueEnabled());
            DbUi.styleField(valueField, "value");
            valueField.setPreferredSize(new Dimension(180, 26));
            removeButton = DbUi.smallIconButton(DbIcons.Kind.CLOSE, "Remove condition", () -> removeRow(this));
            panel.add(DbUi.mutedLabel("Column"));
            panel.add(columnCombo);
            panel.add(DbUi.mutedLabel("Operator"));
            panel.add(opCombo);
            panel.add(DbUi.mutedLabel("Value"));
            panel.add(valueField);
            panel.add(removeButton);
            if (initial != null) {
                if (initial.column() >= 0 && initial.column() < columnCombo.getItemCount()) {
                    columnCombo.setSelectedIndex(initial.column());
                }
                opCombo.setSelectedItem(initial.operator());
                valueField.setText(initial.value() == null ? "" : initial.value());
            } else if (columns.size() > 0) {
                columnCombo.setSelectedIndex(0);
            }
            if (opCombo.getSelectedItem() == null) {
                opCombo.setSelectedItem(ResultFilter.Operator.CONTAINS);
            }
            updateValueEnabled();
        }

        private void updateValueEnabled() {
            ResultFilter.Operator op = (ResultFilter.Operator) opCombo.getSelectedItem();
            boolean enabled = op == null || !op.unary();
            valueField.setEnabled(enabled);
            if (!enabled) {
                valueField.setText("");
            }
        }

        ResultFilter.Condition toCondition() {
            int col = columnCombo.getSelectedIndex();
            if (col < 0 || col >= columns.size()) {
                return null;
            }
            ResultFilter.Operator op = (ResultFilter.Operator) opCombo.getSelectedItem();
            if (op == null) {
                return null;
            }
            String value = valueField.getText();
            return new ResultFilter.Condition(col, columns.get(col).label(), op, op.unary() ? "" : value);
        }
    }
}
