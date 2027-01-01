package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.DataSearchService;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.desktop.DbClientKernel;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/** Searches text values across all tables of a connection. */
public final class DataSearchDialog extends JDialog {
    private final DbClientKernel kernel;
    private final DbShell shell;
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JTextField searchField = new JTextField(22);
    private final JTextField tableFilter = new JTextField(14);
    private final JComboBox<String> modeCombo = new JComboBox<>(new String[]{
            DbI18n.tr("Contains"), DbI18n.tr("Exact"), DbI18n.tr("Starts with"), DbI18n.tr("Ends with")});
    private final JSpinner maxHits = new JSpinner(new SpinnerNumberModel(200, 10, 5000, 50));
    private final HitModel model = new HitModel();
    private final JTable table = new JTable(model);
    private final JLabel status = DbUi.mutedLabel("Enter text to search across all text columns");
    private final JButton searchButton = DbUi.accent(DbUi.button("Search", DbIcons.Kind.SEARCH, "Search all text columns", this::startSearch));
    private volatile JdbcSession lastSession;

    public DataSearchDialog(Window owner, DbShell shell, DbClientKernel kernel, String selectedConnectionId) {
        super(owner, DbI18n.tr("Search Data"), ModalityType.APPLICATION_MODAL);
        this.shell = shell;
        this.kernel = kernel;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 14, 16));
        content.setBackground(DbTheme.surface());

        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        JLabel title = new JLabel(DbI18n.tr("Search data across tables"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        top.add(title, BorderLayout.NORTH);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.setOpaque(false);
        for (DbConnectionInfo c : kernel.config().connections()) {
            connectionCombo.addItem(c);
        }
        if (selectedConnectionId != null) {
            for (int i = 0; i < connectionCombo.getItemCount(); i++) {
                if (connectionCombo.getItemAt(i).id().equals(selectedConnectionId)) {
                    connectionCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
        connectionCombo.setPreferredSize(new Dimension(170, 28));
        DbUi.styleField(searchField, "text to find…");
        DbUi.styleField(tableFilter, "table filter (optional)");
        searchField.setPreferredSize(new Dimension(200, 28));
        tableFilter.setPreferredSize(new Dimension(140, 28));
        controls.add(DbUi.mutedLabel("Connection"));
        controls.add(connectionCombo);
        controls.add(DbUi.mutedLabel("Text"));
        controls.add(searchField);
        controls.add(DbUi.mutedLabel("Match"));
        modeCombo.setPreferredSize(new Dimension(110, 28));
        controls.add(modeCombo);
        controls.add(DbUi.mutedLabel("Table"));
        controls.add(tableFilter);
        controls.add(DbUi.mutedLabel("Max hits"));
        controls.add(maxHits);
        controls.add(searchButton);
        top.add(controls, BorderLayout.CENTER);
        content.add(top, BorderLayout.NORTH);

        table.setRowHeight(25);
        table.setShowVerticalLines(false);
        table.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        table.getColumnModel().getColumn(0).setPreferredWidth(160);
        table.getColumnModel().getColumn(1).setPreferredWidth(160);
        table.getColumnModel().getColumn(2).setPreferredWidth(560);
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
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Open Hits as Result", DbIcons.Kind.TABLE,
                "Open all search hits in a result grid", this::openHitsAsResult));
        buttons.add(DbUi.button("Open Filtered Query", DbIcons.Kind.QUERY,
                "Open a query filtered to the selected value", this::openFilteredSelected));
        buttons.add(DbUi.button("Preview Table", DbIcons.Kind.TABLE, "Open table preview", this::openSelected));
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        getRootPane().setDefaultButton(searchButton);
        searchField.addActionListener(e -> startSearch());
        setSize(980, 560);
        setMinimumSize(new Dimension(720, 400));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void status(String msg) {
        status.setForeground(DbTheme.textMuted());
        status.setText(msg);
    }

    private void startSearch() {
        DbConnectionInfo info = (DbConnectionInfo) connectionCombo.getSelectedItem();
        String text = searchField.getText();
        if (info == null) {
            status("Select a connection");
            return;
        }
        if (text == null || text.isBlank()) {
            status("Enter text to search");
            return;
        }
        String tfilter = tableFilter.getText();
        int max = (Integer) maxHits.getValue();
        DataSearchService.MatchMode mode = switch (modeCombo.getSelectedIndex()) {
            case 1 -> DataSearchService.MatchMode.EXACT;
            case 2 -> DataSearchService.MatchMode.STARTS_WITH;
            case 3 -> DataSearchService.MatchMode.ENDS_WITH;
            default -> DataSearchService.MatchMode.CONTAINS;
        };
        searchButton.setEnabled(false);
        status("Searching…");
        new SwingWorker<List<DataSearchService.Hit>, Void>() {
            @Override
            protected List<DataSearchService.Hit> doInBackground() {
                JdbcSession session = shell.ensureConnected(info.id());
                lastSession = session;
                return DataSearchService.search(session, text, tfilter, max, mode);
            }

            @Override
            protected void done() {
                searchButton.setEnabled(true);
                try {
                    List<DataSearchService.Hit> hits = get();
                    model.setHits(hits);
                    status.setText(hits.size() + " hit(s)" + (hits.size() >= max ? " (limit reached)" : ""));
                    shell.refreshConnections();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setText("Search failed: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void openSelected() {
        int row = table.getSelectedRow();
        if (row < 0 || lastSession == null) {
            return;
        }
        DataSearchService.Hit hit = model.hits.get(table.convertRowIndexToModel(row));
        dispose();
        shell.runTablePreview(lastSession, hit.tableInfo());
    }

    private void openHitsAsResult() {
        if (lastSession == null || model.hits.isEmpty()) {
            status(DbI18n.tr("No hits to open"));
            return;
        }
        String query = searchField.getText() == null ? "" : searchField.getText().trim();
        shell.openResult("Search: " + query, lastSession,
                net.thevpc.dbclient.core.session.DataSearchService.toResultSet(new ArrayList<>(model.hits)));
        dispose();
    }

    private void openFilteredSelected() {
        int row = table.getSelectedRow();
        if (row < 0 || lastSession == null) {
            status("Select a hit first");
            return;
        }
        DataSearchService.Hit hit = model.hits.get(table.convertRowIndexToModel(row));
        JdbcSession session = lastSession;
        String qualified = (hit.schema() == null || hit.schema().isBlank()
                ? "" : session.quoteIdentifier(hit.schema()) + ".")
                + session.quoteIdentifier(hit.table());
        String sql = "SELECT * FROM " + qualified + " WHERE "
                + session.quoteIdentifier(hit.column()) + " = "
                + net.thevpc.dbclient.core.sql.SqlVariables.literal(hit.value()) + ";";
        shell.openSqlEditor("Search: " + hit.table() + "." + hit.column(), sql, session);
        dispose();
    }

    private static final class HitModel extends AbstractTableModel {
        private final List<DataSearchService.Hit> hits = new ArrayList<>();
        private final String[] cols = {"Table", "Column", "Value"};

        void setHits(List<DataSearchService.Hit> list) {
            hits.clear();
            hits.addAll(list);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return hits.size();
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
            DataSearchService.Hit h = hits.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> (h.schema() == null || h.schema().isBlank() ? "" : h.schema() + ".") + h.table();
                case 1 -> h.column();
                default -> h.value();
            };
        }
    }
}
