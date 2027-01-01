package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.spi.DbDriverProvider;
import net.thevpc.dbclient.desktop.DbClientKernel;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.util.List;

/** Inspects available JDBC driver providers and verifies that their driver class can be loaded. */
public final class DriverManagerDialog extends JDialog {
    private final DbClientKernel kernel;
    private final List<DbDriverProvider> providers;
    private final JTable table;
    private final JTextArea detailArea = new JTextArea(7, 60);
    private final JLabel status = DbUi.mutedLabel(" ");

    public DriverManagerDialog(Window owner, DbClientKernel kernel) {
        super(owner, DbI18n.tr("Driver Manager"), ModalityType.MODELESS);
        this.kernel = kernel;
        this.providers = kernel.driverManager().providers();
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Driver Manager"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        table = new JTable(new ProviderModel(providers));
        table.setRowHeight(26);
        table.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        table.setShowVerticalLines(false);
        table.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        int[] widths = {110, 160, 110, 320, 240};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
                setBorder(new EmptyBorder(0, 8, 0, 8));
                if (!isSelected && column == 0) {
                    setFont(DbFonts.mono(Font.PLAIN, 12f));
                    setForeground(DbTheme.accent());
                } else if (!isSelected) {
                    setForeground(DbTheme.text());
                }
                return c;
            }
        });
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateDetail();
            }
        });
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        scroll.setPreferredSize(new Dimension(940, 280));

        detailArea.setEditable(false);
        detailArea.setFont(DbFonts.mono(Font.PLAIN, 12f));
        DbUi.styleArea(detailArea, true);
        JScrollPane detailScroll = new JScrollPane(detailArea);
        detailScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(DbTheme.border()), DbI18n.tr("Driver details")));

        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setOpaque(false);
        center.add(scroll, BorderLayout.CENTER);
        center.add(detailScroll, BorderLayout.SOUTH);
        content.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.smallButton("Test Load", DbIcons.Kind.PLAY, "Try loading the selected driver class", this::testLoad));
        buttons.add(DbUi.smallButton("Copy Coordinates", DbIcons.Kind.COPY, "Copy Maven coordinates", this::copyCoordinates));
        buttons.add(DbUi.smallButton("Copy Driver Class", DbIcons.Kind.COPY, "Copy driver class name", this::copyDriverClass));
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        if (!providers.isEmpty()) {
            table.setRowSelectionInterval(0, 0);
        }
        setSize(1000, 600);
        setMinimumSize(new Dimension(720, 420));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private DbDriverProvider selectedProvider() {
        int row = table.getSelectedRow();
        if (row < 0) {
            return null;
        }
        int modelRow = table.convertRowIndexToModel(row);
        return modelRow >= 0 && modelRow < providers.size() ? providers.get(modelRow) : null;
    }

    private void updateDetail() {
        DbDriverProvider p = selectedProvider();
        if (p == null) {
            detailArea.setText("");
            return;
        }
        detailArea.setText("id:              " + p.id() + "\n"
                + "name:            " + p.name() + "\n"
                + "category:        " + p.category() + "\n"
                + "driver class:    " + p.driverClassName() + "\n"
                + "coordinates:     " + (p.mavenCoordinates().isEmpty() ? "(bundled on classpath)" : String.join(", ", p.mavenCoordinates())) + "\n"
                + "default port:    " + p.defaultPort() + "\n"
                + "sample URL:      " + p.sampleUrl() + "\n"
                + "URL template:    " + p.urlTemplate() + "\n"
                + "dialect:         " + p.dialect().id());
    }

    private void testLoad() {
        DbDriverProvider p = selectedProvider();
        if (p == null) {
            return;
        }
        status.setForeground(DbTheme.textMuted());
        status.setText("Loading " + p.driverClassName() + "…");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                return kernel.driverManager().driver(p).getClass().getName();
            }

            @Override
            protected void done() {
                try {
                    String cls = get();
                    status.setForeground(DbTheme.success());
                    status.setText("Loaded " + cls);
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText("Failed: " + (cause.getMessage() == null ? cause.toString() : cause.getMessage()));
                }
            }
        }.execute();
    }

    private void copyCoordinates() {
        DbDriverProvider p = selectedProvider();
        if (p == null) {
            return;
        }
        String text = p.mavenCoordinates().isEmpty() ? "" : String.join("\n", p.mavenCoordinates());
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        status.setForeground(DbTheme.success());
        status.setText(text.isEmpty() ? "Driver is bundled (no coordinates)" : "Copied coordinates");
    }

    private void copyDriverClass() {
        DbDriverProvider p = selectedProvider();
        if (p == null) {
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(p.driverClassName()), null);
        status.setForeground(DbTheme.success());
        status.setText("Copied driver class");
    }

    private static final class ProviderModel extends AbstractTableModel {
        private static final String[] NAMES = {"Id", "Name", "Category", "Driver class", "Maven coordinates"};
        private final List<DbDriverProvider> providers;

        ProviderModel(List<DbDriverProvider> providers) {
            this.providers = providers;
        }

        @Override
        public int getRowCount() {
            return providers.size();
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
            DbDriverProvider p = providers.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> p.id();
                case 1 -> p.name();
                case 2 -> p.category();
                case 3 -> p.driverClassName();
                default -> p.mavenCoordinates().isEmpty() ? "(bundled)" : String.join(", ", p.mavenCoordinates());
            };
        }
    }
}
