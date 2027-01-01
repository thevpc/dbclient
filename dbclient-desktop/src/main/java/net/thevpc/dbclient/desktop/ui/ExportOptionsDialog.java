package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import net.thevpc.dbclient.core.spi.DbResultExporter;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Export options: format, selected columns, header, delimiter and NULL text. */
public final class ExportOptionsDialog extends JDialog {
    public record Spec(DbResultExporter exporter, int[] columns, Map<String, Object> options) {
    }

    private final JComboBox<DbResultExporter> formatCombo = new JComboBox<>();
    private final DefaultListModel<String> columnsModel = new DefaultListModel<>();
    private final JList<String> columnsList = new JList<>(columnsModel);
    private final JCheckBox headerCheck = new JCheckBox(DbI18n.tr("Include column headers"), true);
    private final JTextField nullTextField = new JTextField(10);
    private final JComboBox<String> delimiterCombo = new JComboBox<>(new String[]{"Comma (,)", "Semicolon (;)", "Tab", "Pipe (|)"});
    private final JLabel delimiterLabel = DbUi.mutedLabel("Delimiter");
    private final JComboBox<String> encodingCombo = new JComboBox<>(new String[]{
            "UTF-8", "ISO-8859-1", "windows-1252", "UTF-16", "UTF-16LE", "UTF-16BE"});
    private final JLabel encodingLabel = DbUi.mutedLabel("Encoding");
    private Spec spec;

    public ExportOptionsDialog(Window owner, QueryResultSet result, List<DbResultExporter> exporters) {
        super(owner, DbI18n.tr("Export Result"), ModalityType.APPLICATION_MODAL);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Export Result"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(5, 0, 5, 8);
        gc.anchor = GridBagConstraints.NORTHWEST;
        for (DbResultExporter e : exporters) {
            formatCombo.addItem(e);
        }
        formatCombo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                                                                   int index, boolean sel, boolean focus) {
                Object text = value instanceof DbResultExporter e
                        ? e.label() + " (*." + e.fileExtension() + ")" : value;
                return super.getListCellRendererComponent(list, text, index, sel, focus);
            }
        });
        formatCombo.addActionListener(e -> updateOptions());
        gc.gridx = 0;
        gc.gridy = 0;
        form.add(DbUi.mutedLabel("Format"), gc);
        gc.gridx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        form.add(formatCombo, gc);

        gc.gridx = 0;
        gc.gridy = 1;
        gc.fill = GridBagConstraints.NONE;
        gc.weightx = 0;
        form.add(DbUi.mutedLabel("Columns"), gc);
        for (int c = 0; c < result.columnCount(); c++) {
            columnsModel.addElement(result.columns().get(c).label() + "  (" + result.columns().get(c).displayType() + ")");
        }
        columnsList.setSelectionMode(javax.swing.ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        columnsList.setVisibleRowCount(Math.min(8, Math.max(3, result.columnCount())));
        if (result.columnCount() > 0) {
            columnsList.setSelectionInterval(0, result.columnCount() - 1);
        }
        JScrollPane colsScroll = new JScrollPane(columnsList);
        colsScroll.setPreferredSize(new Dimension(360, 140));
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        form.add(colsScroll, gc);

        JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        options.setOpaque(false);
        headerCheck.setOpaque(false);
        headerCheck.setForeground(DbTheme.text());
        options.add(headerCheck);
        options.add(delimiterLabel);
        options.add(delimiterCombo);
        options.add(DbUi.mutedLabel("NULL text"));
        nullTextField.setText("");
        nullTextField.setPreferredSize(new Dimension(100, 26));
        options.add(nullTextField);
        options.add(encodingLabel);
        encodingCombo.setPreferredSize(new Dimension(120, 26));
        options.add(encodingCombo);
        gc.gridx = 0;
        gc.gridy = 2;
        gc.gridwidth = 2;
        gc.fill = GridBagConstraints.HORIZONTAL;
        form.add(options, gc);
        content.add(form, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Cancel", null, null, this::dispose));
        buttons.add(DbUi.accent(DbUi.button("Export", DbIcons.Kind.EXPORT, "Choose destination file", this::accept)));
        content.add(buttons, BorderLayout.SOUTH);
        setContentPane(content);
        pack();
        setMinimumSize(new Dimension(560, 320));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        updateOptions();
    }

    private void updateOptions() {
        DbResultExporter exp = (DbResultExporter) formatCombo.getSelectedItem();
        boolean csv = exp != null && ("csv".equals(exp.id()) || "tsv".equals(exp.id()));
        delimiterLabel.setVisible(csv);
        delimiterCombo.setVisible(csv);
        boolean textFormat = exp == null || List.of("csv", "tsv", "json", "xml", "tson", "sql").contains(exp.id());
        encodingLabel.setVisible(textFormat);
        encodingCombo.setVisible(textFormat);
        headerCheck.setEnabled(exp == null || !"sql".equals(exp.id()));
    }

    private void accept() {
        DbResultExporter exp = (DbResultExporter) formatCombo.getSelectedItem();
        if (exp == null) {
            return;
        }
        int[] selected = columnsList.getSelectedIndices();
        if (selected.length == 0) {
            selected = new int[columnsModel.size()];
            for (int i = 0; i < selected.length; i++) {
                selected[i] = i;
            }
        }
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("includeHeader", headerCheck.isSelected());
        options.put("nullText", nullTextField.getText());
        String delimiter = switch (delimiterCombo.getSelectedIndex()) {
            case 1 -> ";";
            case 2 -> "\t";
            case 3 -> "|";
            default -> ",";
        };
        options.put("delimiter", delimiter);
        Object enc = encodingCombo.getSelectedItem();
        options.put("encoding", enc == null ? "UTF-8" : enc.toString());
        spec = new Spec(exp, selected, options);
        dispose();
    }

    public Spec open() {
        setVisible(true);
        return spec;
    }
}
