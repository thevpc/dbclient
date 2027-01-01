package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.sql.SqlLinter;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.IntConsumer;

/** Shows static SQL lint issues and lets the user jump to the offending line. */
public final class SqlLintDialog extends JDialog {
    private final List<SqlLinter.Issue> issues;
    private final String sql;
    private final IntConsumer jump;

    public SqlLintDialog(Window owner, String sql, List<SqlLinter.Issue> issues, IntConsumer jump) {
        super(owner, DbI18n.tr("SQL Lint"), ModalityType.MODELESS);
        this.sql = sql == null ? "" : sql;
        this.issues = issues == null ? List.of() : List.copyOf(issues);
        this.jump = jump;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("SQL Lint") + "  (" + this.issues.size() + ")");
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JTable table = new JTable(new LintModel(this.issues));
        table.setRowHeight(25);
        table.setShowVerticalLines(false);
        table.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        table.getColumnModel().getColumn(0).setPreferredWidth(80);
        table.getColumnModel().getColumn(1).setPreferredWidth(60);
        table.getColumnModel().getColumn(2).setPreferredWidth(140);
        table.getColumnModel().getColumn(3).setPreferredWidth(440);
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
                if (!isSelected && column == 0) {
                    SqlLinter.Issue issue = issues.get(row);
                    setForeground(switch (issue.severity()) {
                        case ERROR -> DbTheme.danger();
                        case WARNING -> DbTheme.warning();
                        case INFO -> DbTheme.info();
                    });
                }
                return c;
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int row = table.getSelectedRow();
                    if (row >= 0 && jump != null) {
                        SqlLinter.Issue issue = issues.get(row);
                        jump.accept(offsetOf(sql, issue.line(), issue.column()));
                        dispose();
                    }
                }
            }
        });
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        scroll.setPreferredSize(new Dimension(760, 280));
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        footer.add(DbUi.mutedLabel("Double-click an issue to jump to it."));
        footer.add(DbUi.button("Close", null, null, this::dispose));
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(820, 420);
        setMinimumSize(new Dimension(600, 280));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private static int offsetOf(String sql, int line, int column) {
        int l = 1;
        int i = 0;
        while (i < sql.length() && l < line) {
            if (sql.charAt(i) == '\n') {
                l++;
            }
            i++;
        }
        return Math.min(sql.length(), Math.max(0, i + Math.max(0, column - 1)));
    }

    private static final class LintModel extends AbstractTableModel {
        private static final String[] NAMES = {"Severity", "Line", "Code", "Message"};
        private final List<SqlLinter.Issue> issues;

        LintModel(List<SqlLinter.Issue> issues) {
            this.issues = issues;
        }

        @Override
        public int getRowCount() {
            return issues.size();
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
            SqlLinter.Issue i = issues.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> i.severity().name();
                case 1 -> i.line();
                case 2 -> i.code();
                default -> i.message();
            };
        }
    }
}
