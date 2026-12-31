package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;

import javax.swing.BorderFactory;
import javax.swing.JButton;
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
import java.awt.Window;
import java.util.List;

/** Read-only table/view structure viewer. */
public final class TableStructureDialog extends JDialog {
    public TableStructureDialog(Window owner, JdbcSession session, TableInfo table) {
        super(owner, "Structure - " + table.qualifiedName(), ModalityType.MODELESS);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel("Structure of " + table.qualifiedName());
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        List<TableColumn> columns = session.columns(table.catalog(), table.schema(), table.name());
        StructureModel model = new StructureModel(columns);
        JTable grid = new JTable(model);
        grid.setRowHeight(25);
        grid.setShowVerticalLines(false);
        grid.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        grid.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        grid.getColumnModel().getColumn(0).setPreferredWidth(160);
        grid.getColumnModel().getColumn(1).setPreferredWidth(120);
        grid.getColumnModel().getColumn(2).setPreferredWidth(60);
        grid.getColumnModel().getColumn(3).setPreferredWidth(70);
        grid.getColumnModel().getColumn(4).setPreferredWidth(55);
        grid.getColumnModel().getColumn(5).setPreferredWidth(55);
        grid.getColumnModel().getColumn(6).setPreferredWidth(140);
        grid.getColumnModel().getColumn(7).setPreferredWidth(240);
        JScrollPane scroll = new JScrollPane(grid);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        footer.setOpaque(false);
        footer.add(DbUi.button("Close", null, null, this::dispose));
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(940, 480);
        setMinimumSize(new Dimension(640, 320));
        setLocationRelativeTo(owner);
    }

    private static final class StructureModel extends AbstractTableModel {
        private final List<TableColumn> columns;
        private final String[] names = {"Name", "Type", "Size", "Nullable", "PK", "Auto", "Default", "Remarks"};

        StructureModel(List<TableColumn> columns) {
            this.columns = columns;
        }

        @Override
        public int getRowCount() {
            return columns.size();
        }

        @Override
        public int getColumnCount() {
            return names.length;
        }

        @Override
        public String getColumnName(int column) {
            return names[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            TableColumn c = columns.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> c.name();
                case 1 -> c.typeName();
                case 2 -> c.size() > 0 ? c.size() : "";
                case 3 -> c.nullable() ? "YES" : "NO";
                case 4 -> c.primaryKey() ? "YES" : "";
                case 5 -> c.autoIncrement() ? "YES" : "";
                case 6 -> c.defaultValue() == null ? "" : c.defaultValue();
                default -> c.remarks() == null ? "" : c.remarks();
            };
        }
    }
}
