package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.spi.DbTableImporter;
import net.thevpc.dbclient.core.spi.ImportPreview;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Shows a preview of an import file and lets the user map source columns to table columns. */
public final class ImportPreviewDialog extends JDialog {
    private static final String SKIP = "(skip)";

    private final DbTableImporter importer;
    private final Path file;
    private final boolean hasHeader;
    private final Map<String, Object> options;
    private final List<TableColumn> targetColumns;
    private final JPanel mappingPanel = new JPanel(new GridBagLayout());
    private final JLabel statusLabel = DbUi.mutedLabel(" ");
    private final JButton applyButton;
    private final List<JComboBox<String>> combos = new ArrayList<>();
    private ImportPreview preview;
    private Map<Integer, String> result;

    public ImportPreviewDialog(Window owner, DbTableImporter importer, Path file, boolean hasHeader,
                               Map<String, Object> options, List<TableColumn> targetColumns) {
        super(owner, DbI18n.tr("Import preview & column mapping"), ModalityType.APPLICATION_MODAL);
        this.importer = importer;
        this.file = file;
        this.hasHeader = hasHeader;
        this.options = options == null ? Map.of() : new HashMap<>(options);
        this.targetColumns = targetColumns == null ? List.of() : List.copyOf(targetColumns);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Import preview & column mapping"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 0;
        gc.weightx = 1;
        gc.weighty = 1;
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = new Insets(0, 0, 8, 0);
        JScrollPane previewScroll = new JScrollPane();
        previewScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(DbTheme.border()), DbI18n.tr("File preview")));
        previewScroll.setPreferredSize(new Dimension(760, 210));
        previewScroll.setViewportView(DbUi.mutedLabel("Loading preview…"));
        center.add(previewScroll, gc);

        gc.gridy = 1;
        gc.weighty = 0.6;
        JScrollPane mapScroll = new JScrollPane(mappingPanel);
        mapScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(DbTheme.border()), DbI18n.tr("Column mapping")));
        mapScroll.setPreferredSize(new Dimension(760, 200));
        center.add(mapScroll, gc);
        content.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(statusLabel, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Cancel", null, null, () -> {
            result = null;
            dispose();
        }));
        applyButton = DbUi.accent(DbUi.button("Apply Mapping", DbIcons.Kind.CHECK, "Use this column mapping for import", this::apply));
        applyButton.setEnabled(false);
        buttons.add(applyButton);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        setSize(860, 560);
        setMinimumSize(new Dimension(680, 440));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        loadPreview(previewScroll);
    }

    private void loadPreview(JScrollPane previewScroll) {
        new SwingWorker<ImportPreview, Void>() {
            @Override
            protected ImportPreview doInBackground() throws Exception {
                return importer.preview(file, hasHeader, options, 20);
            }

            @Override
            protected void done() {
                try {
                    preview = get();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    preview = null;
                    statusLabel.setForeground(DbTheme.danger());
                    statusLabel.setText("Preview failed: " + (cause.getMessage() == null ? cause.toString() : cause.getMessage()));
                }
                if (preview == null) {
                    previewScroll.setViewportView(DbUi.mutedLabel("Preview is not supported for this format"));
                    if (statusLabel.getText() == null || statusLabel.getText().isBlank()) {
                        statusLabel.setForeground(DbTheme.warning());
                        statusLabel.setText("Preview is not supported for this format");
                    }
                    return;
                }
                JTable table = new JTable(new PreviewModel(preview));
                table.setRowHeight(24);
                table.setShowVerticalLines(false);
                table.setFont(DbFonts.mono(Font.PLAIN, 12f));
                table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
                table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
                for (int i = 0; i < table.getColumnCount(); i++) {
                    table.getColumnModel().getColumn(i).setPreferredWidth(140);
                }
                previewScroll.setViewportView(table);
                buildMapping();
                applyButton.setEnabled(true);
            }
        }.execute();
    }

    private void buildMapping() {
        mappingPanel.removeAll();
        combos.clear();
        if (preview == null) {
            return;
        }
        Map<String, String> targetNames = new HashMap<>();
        for (TableColumn c : targetColumns) {
            targetNames.put(c.name().toLowerCase(Locale.ROOT), c.name());
        }
        List<String> sourceColumns = preview.sourceColumns();
        for (int i = 0; i < sourceColumns.size(); i++) {
            String source = sourceColumns.get(i);
            String sample = "";
            if (!preview.rows().isEmpty()) {
                List<String> row = preview.rows().get(0);
                if (i < row.size()) {
                    sample = row.get(i);
                }
            }
            JComboBox<String> combo = new JComboBox<>();
            combo.addItem(SKIP);
            for (TableColumn c : targetColumns) {
                combo.addItem(c.name());
            }
            String matched = targetNames.get(source.toLowerCase(Locale.ROOT));
            if (matched != null) {
                combo.setSelectedItem(matched);
            } else if (!hasHeader && i < targetColumns.size()) {
                combo.setSelectedItem(targetColumns.get(i).name());
            }
            combo.setPreferredSize(new Dimension(190, 26));
            combos.add(combo);

            GridBagConstraints gc = new GridBagConstraints();
            gc.insets = new Insets(3, 6, 3, 6);
            gc.anchor = GridBagConstraints.WEST;
            gc.gridx = 0;
            gc.gridy = i;
            gc.weightx = 0;
            mappingPanel.add(DbUi.mutedLabel(source), gc);
            gc.gridx = 1;
            gc.weightx = 0.4;
            String sampleText = sample.length() > 32 ? sample.substring(0, 32) + "…" : sample;
            mappingPanel.add(DbUi.mutedLabel("e.g. " + sampleText), gc);
            gc.gridx = 2;
            gc.weightx = 0.5;
            mappingPanel.add(combo, gc);
        }
        mappingPanel.revalidate();
        mappingPanel.repaint();
    }

    private void apply() {
        Map<Integer, String> mapping = new LinkedHashMap<>();
        Map<String, Integer> used = new HashMap<>();
        for (int i = 0; i < combos.size(); i++) {
            Object selected = combos.get(i).getSelectedItem();
            String target = selected == null ? SKIP : selected.toString();
            if (SKIP.equals(target)) {
                continue;
            }
            String key = target.toLowerCase(Locale.ROOT);
            Integer previous = used.putIfAbsent(key, i);
            if (previous != null) {
                statusLabel.setForeground(DbTheme.danger());
                statusLabel.setText(DbI18n.tr("Target column mapped more than once: ") + target);
                return;
            }
            mapping.put(i, target);
        }
        result = mapping;
        dispose();
    }

    public Map<Integer, String> open() {
        setVisible(true);
        return result;
    }

    private static final class PreviewModel extends AbstractTableModel {
        private final ImportPreview preview;

        PreviewModel(ImportPreview preview) {
            this.preview = preview;
        }

        @Override
        public int getRowCount() {
            return preview.rows().size();
        }

        @Override
        public int getColumnCount() {
            return preview.sourceColumns().size();
        }

        @Override
        public String getColumnName(int column) {
            return preview.sourceColumns().get(column);
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            List<String> row = preview.rows().get(rowIndex);
            return columnIndex < row.size() ? row.get(columnIndex) : "";
        }
    }
}
