package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.ResultStatistics;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.util.List;

/** Shows per-column statistics (counts, distinct, min/max, sum/avg) for a result set. */
public final class ColumnStatisticsDialog extends JDialog {
    private final List<ResultStatistics.ColumnStats> stats;
    private final JTable table;

    public ColumnStatisticsDialog(Window owner, String title, List<ResultStatistics.ColumnStats> stats, int rows) {
        super(owner, DbI18n.tr("Column Statistics") + (title == null || title.isBlank() ? "" : " - " + title),
                ModalityType.MODELESS);
        this.stats = stats == null ? List.of() : List.copyOf(stats);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel heading = new JLabel(DbI18n.tr("Column Statistics") + "  (" + rows + " " + DbI18n.tr("rows") + ")");
        heading.setFont(DbFonts.ui(Font.BOLD, 17f));
        heading.setForeground(DbTheme.text());
        content.add(heading, BorderLayout.NORTH);

        table = new JTable(new StatsModel(this.stats));
        table.setRowHeight(25);
        table.setShowVerticalLines(false);
        table.setFont(DbFonts.mono(Font.PLAIN, 12f));
        table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        int[] widths = {160, 110, 70, 80, 70, 80, 120, 120, 120, 120};
        for (int i = 0; i < widths.length && i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        scroll.setPreferredSize(new Dimension(1040, 320));
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        footer.setOpaque(false);
        footer.add(DbUi.button("Copy", DbIcons.Kind.COPY, "Copy statistics as tab-separated text", this::copyStats));
        footer.add(DbUi.button("Close", null, null, this::dispose));
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(1100, 440);
        setMinimumSize(new Dimension(720, 300));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void copyStats() {
        if (!table.getSelectionModel().isSelectionEmpty()) {
            int[] rows = table.getSelectedRows();
            StringBuilder sb = new StringBuilder();
            appendRow(sb, -1);
            for (int r : rows) {
                appendRow(sb, table.convertRowIndexToModel(r));
            }
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(sb.toString()), null);
            return;
        }
        StringBuilder sb = new StringBuilder();
        appendRow(sb, -1);
        for (int r = 0; r < stats.size(); r++) {
            appendRow(sb, r);
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(sb.toString()), null);
    }

    private void appendRow(StringBuilder sb, int row) {
        String[] names = {"Column", "Type", "Rows", "Non-null", "Nulls", "Distinct", "Min", "Max", "Sum", "Avg"};
        if (row < 0) {
            sb.append(String.join("\t", names)).append('\n');
            return;
        }
        ResultStatistics.ColumnStats s = stats.get(row);
        String[] values = {
                s.label(), s.type(), Long.toString(s.rows()), Long.toString(s.nonNullCount()),
                Long.toString(s.nullCount()), Long.toString(s.distinctCount()), text(s.min()),
                text(s.max()), s.sum() == null ? "" : s.sum().toPlainString(),
                s.avg() == null ? "" : s.avg().toPlainString()
        };
        sb.append(String.join("\t", values)).append('\n');
    }

    private static String text(String s) {
        return s == null ? "" : s.replace("\t", " ").replace("\n", " ");
    }

    private static final class StatsModel extends AbstractTableModel {
        private static final String[] NAMES = {
                "Column", "Type", "Rows", "Non-null", "Nulls", "Distinct", "Min", "Max", "Sum", "Avg"};
        private final List<ResultStatistics.ColumnStats> stats;

        StatsModel(List<ResultStatistics.ColumnStats> stats) {
            this.stats = stats;
        }

        @Override
        public int getRowCount() {
            return stats.size();
        }

        @Override
        public int getColumnCount() {
            return NAMES.length;
        }

        @Override
        public String getColumnName(int column) {
            return NAMES[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            ResultStatistics.ColumnStats s = stats.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> s.label();
                case 1 -> s.type();
                case 2 -> s.rows();
                case 3 -> s.nonNullCount();
                case 4 -> s.nullCount();
                case 5 -> s.distinctCount();
                case 6 -> s.min() == null ? "" : s.min();
                case 7 -> s.max() == null ? "" : s.max();
                case 8 -> s.sum() == null ? "" : s.sum().toPlainString();
                default -> s.avg() == null ? "" : s.avg().toPlainString();
            };
        }
    }
}
