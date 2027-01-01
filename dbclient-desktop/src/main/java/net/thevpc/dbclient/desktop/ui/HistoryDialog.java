package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.model.DbQueryHistoryEntry;
import net.thevpc.dbclient.desktop.DbClientKernel;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.nio.file.Path;

/** Full query history browser. */
public final class HistoryDialog extends JDialog {
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final DbClientKernel kernel;
    private final BiConsumer<DbQueryHistoryEntry, DbConnectionInfo> openAction;
    private final HistoryModel model = new HistoryModel();
    private final JTable table = new JTable(model);
    private final JTextField filter = new JTextField(24);
    private final JLabel info = DbUi.mutedLabel("");

    public HistoryDialog(Window owner, DbClientKernel kernel,
                         BiConsumer<DbQueryHistoryEntry, DbConnectionInfo> openAction) {
        super(owner, DbI18n.tr("Query History"), ModalityType.APPLICATION_MODAL);
        this.kernel = kernel;
        this.openAction = openAction;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 14, 16));
        content.setBackground(DbTheme.surface());

        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setOpaque(false);
        JLabel title = new JLabel(DbI18n.tr("Query History"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        header.add(title, BorderLayout.WEST);
        JPanel filterPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        filterPanel.setOpaque(false);
        DbUi.styleField(filter, "Filter SQL / connection…");
        filter.setPreferredSize(new Dimension(240, 28));
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                reload();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                reload();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                reload();
            }
        });
        filterPanel.add(filter);
        header.add(filterPanel, BorderLayout.EAST);
        content.add(header, BorderLayout.NORTH);

        table.setRowHeight(26);
        table.setShowVerticalLines(false);
        table.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        table.getColumnModel().getColumn(0).setPreferredWidth(140);
        table.getColumnModel().getColumn(1).setPreferredWidth(130);
        table.getColumnModel().getColumn(2).setPreferredWidth(80);
        table.getColumnModel().getColumn(3).setPreferredWidth(70);
        table.getColumnModel().getColumn(4).setPreferredWidth(520);
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    openSelected();
                }
            }
        });
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(info, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton clear = DbUi.button("Clear History", DbIcons.Kind.DELETE, "Delete all history entries", () -> {
            if (DbUi.confirm(this, "Clear history", "Delete all recorded queries?")) {
                kernel.config().clearHistory();
                reload();
            }
        });
        JButton export = DbUi.button("Export History…", DbIcons.Kind.EXPORT, "Export filtered history entries", this::exportHistory);
        JButton copy = DbUi.button("Copy SQL", DbIcons.Kind.COPY, "Copy selected SQL to clipboard", this::copySelected);
        JButton delete = DbUi.button("Delete Entry", DbIcons.Kind.DELETE, "Delete selected history entry", this::deleteSelected);
        JButton open = DbUi.accent(DbUi.button("Open in Editor", DbIcons.Kind.QUERY, "Open selected query", this::openSelected));
        JButton close = DbUi.button("Close", null, null, this::dispose);
        buttons.add(clear);
        buttons.add(delete);
        buttons.add(export);
        buttons.add(copy);
        buttons.add(open);
        buttons.add(close);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        reload();
        setSize(960, 540);
        setMinimumSize(new Dimension(680, 380));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void reload() {
        String q = filter.getText().trim().toLowerCase(Locale.ROOT);
        List<DbQueryHistoryEntry> list = new ArrayList<>();
        for (DbQueryHistoryEntry e : kernel.config().history()) {
            if (q.isEmpty() || e.sql().toLowerCase(Locale.ROOT).contains(q)
                    || (e.connectionName() != null && e.connectionName().toLowerCase(Locale.ROOT).contains(q))) {
                list.add(e);
            }
        }
        model.setEntries(list);
        info.setText(list.size() + " entr" + (list.size() == 1 ? "y" : "ies"));
    }

    private DbQueryHistoryEntry selectedEntry() {
        int row = table.getSelectedRow();
        if (row < 0) {
            return null;
        }
        return model.entries.get(table.convertRowIndexToModel(row));
    }

    private void exportHistory() {
        List<DbQueryHistoryEntry> entries = new ArrayList<>(model.entries);
        if (entries.isEmpty()) {
            info.setText(DbI18n.tr("No entries to export"));
            return;
        }
        var result = net.thevpc.dbclient.core.model.QueryHistoryExportService.toResultSet(entries);
        List<net.thevpc.dbclient.core.spi.DbResultExporter> exporters = kernel.registry().extensions(
                net.thevpc.dbclient.core.spi.DbResultExporter.class);
        if (exporters.isEmpty()) {
            exporters = net.thevpc.dbclient.core.spi.ResultExporters.builtins();
        }
        ExportOptionsDialog optionsDialog = new ExportOptionsDialog(this, result, exporters);
        ExportOptionsDialog.Spec spec = optionsDialog.open();
        if (spec == null) {
            return;
        }
        var exporter = spec.exporter();
        javax.swing.JFileChooser chooser = new javax.swing.JFileChooser(kernel.config().lastDirectory());
        chooser.setFileFilter(new FileNameExtensionFilter(exporter.label(), exporter.fileExtension()));
        chooser.setSelectedFile(new java.io.File("query-history." + exporter.fileExtension()));
        if (chooser.showSaveDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path target = chooser.getSelectedFile().toPath();
        if (!target.getFileName().toString().toLowerCase(Locale.ROOT).endsWith("." + exporter.fileExtension().toLowerCase(Locale.ROOT))) {
            target = target.resolveSibling(target.getFileName() + "." + exporter.fileExtension());
        }
        try {
            var exportResult = net.thevpc.dbclient.core.model.QueryHistoryExportService.toResultSet(entries)
                    .withColumns(spec.columns());
            exporter.export(exportResult, target, spec.options());
            kernel.config().lastDirectory(target.toAbsolutePath().getParent().toString());
            info.setText(DbI18n.tr("History exported to ") + target);
        } catch (Exception ex) {
            DbUi.showError(this, DbI18n.tr("Export history failed"), ex);
        }
    }

    private void copySelected() {
        DbQueryHistoryEntry entry = selectedEntry();
        if (entry == null) {
            info.setText(DbI18n.tr("Select a history entry first"));
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(entry.sql()), null);
        info.setText(DbI18n.tr("Copied SQL"));
    }

    private void deleteSelected() {
        DbQueryHistoryEntry entry = selectedEntry();
        if (entry == null) {
            info.setText(DbI18n.tr("Select a history entry first"));
            return;
        }
        kernel.config().removeHistoryEntry(entry);
        reload();
        info.setText(DbI18n.tr("Deleted history entry"));
    }

    private void openSelected() {
        int row = table.getSelectedRow();
        if (row < 0) {
            return;
        }
        DbQueryHistoryEntry entry = model.entries.get(table.convertRowIndexToModel(row));
        DbConnectionInfo connection = null;
        for (DbConnectionInfo c : kernel.config().connections()) {
            if (c.name().equals(entry.connectionName()) || c.id().equals(entry.connectionName())) {
                connection = c;
                break;
            }
        }
        dispose();
        openAction.accept(entry, connection);
    }

    private static final class HistoryModel extends AbstractTableModel {
        private final List<DbQueryHistoryEntry> entries = new ArrayList<>();
        private final String[] cols = {"Time", "Connection", "Duration", "Status", "SQL"};

        void setEntries(List<DbQueryHistoryEntry> list) {
            entries.clear();
            entries.addAll(list);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return entries.size();
        }

        @Override
        public int getColumnCount() {
            return cols.length;
        }

        @Override
        public String getColumnName(int column) {
            return cols[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            DbQueryHistoryEntry e = entries.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> TS.format(e.timestamp().atZone(ZoneId.systemDefault()));
                case 1 -> e.connectionName();
                case 2 -> DbUi.formatDuration(e.durationMs());
                case 3 -> e.success() ? "OK" : "Failed";
                default -> e.summary();
            };
        }
    }
}
