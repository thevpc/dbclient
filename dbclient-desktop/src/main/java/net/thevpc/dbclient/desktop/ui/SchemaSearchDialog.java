package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.SchemaSearchService;
import net.thevpc.dbclient.core.sql.SchemaDdlGenerator;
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

/** Searches tables, views, columns, routines, sequences and triggers in a connection. */
public final class SchemaSearchDialog extends JDialog {
    private final DbClientKernel kernel;
    private final DbShell shell;
    private final JComboBox<DbConnectionInfo> connectionCombo = new JComboBox<>();
    private final JTextField queryField = new JTextField(26);
    private final JSpinner maxHits = new JSpinner(new SpinnerNumberModel(500, 50, 5000, 50));
    private final HitModel model = new HitModel();
    private final JTable table = new JTable(model);
    private final JLabel status = DbUi.mutedLabel("Enter an object or column name");
    private final JButton searchButton = DbUi.accent(DbUi.button("Search", DbIcons.Kind.SEARCH,
            "Search schema objects", this::startSearch));
    private volatile JdbcSession lastSession;

    public SchemaSearchDialog(Window owner, DbShell shell, DbClientKernel kernel, String selectedConnectionId) {
        super(owner, DbI18n.tr("Find Database Object"), ModalityType.APPLICATION_MODAL);
        this.shell = shell;
        this.kernel = kernel;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 14, 16));
        content.setBackground(DbTheme.surface());
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        JLabel title = new JLabel(DbI18n.tr("Find Database Object"));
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
        DbUi.styleField(queryField, "table, view, column, routine…");
        queryField.setPreferredSize(new Dimension(220, 28));
        controls.add(DbUi.mutedLabel("Connection"));
        controls.add(connectionCombo);
        controls.add(DbUi.mutedLabel("Name"));
        controls.add(queryField);
        controls.add(DbUi.mutedLabel("Max hits"));
        controls.add(maxHits);
        controls.add(searchButton);
        top.add(controls, BorderLayout.CENTER);
        content.add(top, BorderLayout.NORTH);

        table.setRowHeight(25);
        table.setShowVerticalLines(false);
        table.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        table.getColumnModel().getColumn(0).setPreferredWidth(90);
        table.getColumnModel().getColumn(1).setPreferredWidth(100);
        table.getColumnModel().getColumn(2).setPreferredWidth(180);
        table.getColumnModel().getColumn(3).setPreferredWidth(160);
        table.getColumnModel().getColumn(4).setPreferredWidth(360);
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
        buttons.add(DbUi.button("Open", DbIcons.Kind.QUERY, "Open selected object", this::openSelected));
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(searchButton);
        queryField.addActionListener(e -> startSearch());
        setSize(980, 560);
        setMinimumSize(new Dimension(720, 400));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void startSearch() {
        DbConnectionInfo info = (DbConnectionInfo) connectionCombo.getSelectedItem();
        String query = queryField.getText() == null ? "" : queryField.getText().trim();
        if (info == null) {
            status.setText(DbI18n.tr("Select a connection"));
            return;
        }
        if (query.isEmpty()) {
            status.setText(DbI18n.tr("Enter a search name"));
            return;
        }
        int max = (Integer) maxHits.getValue();
        searchButton.setEnabled(false);
        status.setForeground(DbTheme.textMuted());
        status.setText(DbI18n.tr("Searching…"));
        new SwingWorker<List<SchemaSearchService.Hit>, Void>() {
            @Override
            protected List<SchemaSearchService.Hit> doInBackground() {
                JdbcSession session = shell.ensureConnected(info.id());
                lastSession = session;
                return SchemaSearchService.search(session, query, max);
            }

            @Override
            protected void done() {
                searchButton.setEnabled(true);
                try {
                    List<SchemaSearchService.Hit> hits = get();
                    model.setHits(hits);
                    status.setForeground(DbTheme.textMuted());
                    status.setText(hits.size() + " " + DbI18n.tr("hit(s)") + (hits.size() >= max ? " (limit reached)" : ""));
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText(DbI18n.tr("Search failed: ") + (cause.getMessage() == null ? cause.toString() : cause.getMessage()));
                }
            }
        }.execute();
    }

    private void openSelected() {
        int row = table.getSelectedRow();
        if (row < 0 || lastSession == null) {
            status.setForeground(DbTheme.warning());
            status.setText(DbI18n.tr("Select a result first"));
            return;
        }
        SchemaSearchService.Hit hit = model.hits.get(table.convertRowIndexToModel(row));
        switch (hit.kind()) {
            case TABLE, VIEW, COLUMN -> {
                if (hit.tableInfo() != null) {
                    dispose();
                    shell.runTablePreview(lastSession, hit.tableInfo());
                }
            }
            case ROUTINE -> {
                if (hit.routine() != null) {
                    new DdlViewerDialog(this, shell, lastSession, hit.name(),
                            SchemaDdlGenerator.generateRoutineDdl(lastSession, hit.routine())).setVisible(true);
                }
            }
            case SEQUENCE -> {
                if (hit.sequence() != null) {
                    new DdlViewerDialog(this, shell, lastSession, hit.name(),
                            SchemaDdlGenerator.generateSequenceDdl(lastSession, hit.sequence())).setVisible(true);
                }
            }
            case TRIGGER -> {
                if (hit.trigger() != null) {
                    new DdlViewerDialog(this, shell, lastSession, hit.name(),
                            SchemaDdlGenerator.generateTriggerDdl(lastSession, hit.trigger())).setVisible(true);
                }
            }
        }
    }

    private static final class HitModel extends AbstractTableModel {
        private final List<SchemaSearchService.Hit> hits = new ArrayList<>();
        private final String[] cols = {
                DbI18n.tr("Type"), DbI18n.tr("Schema"), DbI18n.tr("Object"), DbI18n.tr("Table"), DbI18n.tr("Detail")};

        void setHits(List<SchemaSearchService.Hit> list) {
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
            SchemaSearchService.Hit h = hits.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> h.kind().name();
                case 1 -> h.schema() == null ? "" : h.schema();
                case 2 -> h.name();
                case 3 -> h.table() == null ? "" : h.table();
                default -> h.detail() == null ? "" : h.detail();
            };
        }
    }
}
