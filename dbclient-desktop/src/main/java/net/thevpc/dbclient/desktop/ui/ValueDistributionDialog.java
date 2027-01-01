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

/** Shows the most frequent values for a result column with counts and percentages. */
public final class ValueDistributionDialog extends JDialog {
    private final List<ResultStatistics.ValueFrequency> frequencies;
    private final long totalRows;
    private final JTable table;

    public ValueDistributionDialog(Window owner, String columnLabel,
                                   List<ResultStatistics.ValueFrequency> frequencies, long totalRows) {
        super(owner, DbI18n.tr("Value Distribution") + (columnLabel == null ? "" : " - " + columnLabel),
                ModalityType.MODELESS);
        this.frequencies = frequencies == null ? List.of() : List.copyOf(frequencies);
        this.totalRows = Math.max(0, totalRows);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel heading = new JLabel(DbI18n.tr("Value Distribution")
                + (columnLabel == null ? "" : " - " + columnLabel)
                + "  (" + totalRows + " " + DbI18n.tr("rows") + ")");
        heading.setFont(DbFonts.ui(Font.BOLD, 17f));
        heading.setForeground(DbTheme.text());
        content.add(heading, BorderLayout.NORTH);

        table = new JTable(new DistributionModel(this.frequencies, this.totalRows));
        table.setRowHeight(25);
        table.setShowVerticalLines(false);
        table.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        table.getColumnModel().getColumn(0).setPreferredWidth(420);
        table.getColumnModel().getColumn(1).setPreferredWidth(100);
        table.getColumnModel().getColumn(2).setPreferredWidth(100);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        scroll.setPreferredSize(new Dimension(660, 320));
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        footer.setOpaque(false);
        footer.add(DbUi.button("Copy", DbIcons.Kind.COPY, "Copy distribution as tab-separated text", this::copy));
        footer.add(DbUi.button("Close", null, null, this::dispose));
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(720, 440);
        setMinimumSize(new Dimension(480, 280));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void copy() {
        StringBuilder sb = new StringBuilder();
        sb.append("Value\tCount\tPercent\n");
        for (int r = 0; r < frequencies.size(); r++) {
            ResultStatistics.ValueFrequency f = frequencies.get(r);
            sb.append(f.value() == null ? "NULL" : f.value().replace("\t", " ").replace("\n", " "))
                    .append('\t').append(f.count()).append('\t')
                    .append(String.format(java.util.Locale.ROOT, "%.2f%%", percent(f))).append('\n');
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(sb.toString()), null);
    }

    private double percent(ResultStatistics.ValueFrequency f) {
        return totalRows <= 0 ? 0 : (f.count() * 100.0 / totalRows);
    }

    private final class DistributionModel extends AbstractTableModel {
        private static final String[] NAMES = {DbI18n.tr("Value"), DbI18n.tr("Count"), DbI18n.tr("Percent")};
        private final List<ResultStatistics.ValueFrequency> list;

        DistributionModel(List<ResultStatistics.ValueFrequency> list, long totalRows) {
            this.list = list;
        }

        @Override
        public int getRowCount() {
            return list.size();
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
            ResultStatistics.ValueFrequency f = list.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> f.value() == null ? "NULL" : f.value();
                case 1 -> f.count();
                default -> String.format(java.util.Locale.ROOT, "%.2f%%", percent(f));
            };
        }
    }
}
