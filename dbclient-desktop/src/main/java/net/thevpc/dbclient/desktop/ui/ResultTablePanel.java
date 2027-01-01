package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.session.ForeignKeyInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.sql.SqlVariables;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import net.thevpc.dbclient.core.session.ResultStatistics;
import net.thevpc.dbclient.core.session.TableRowDeleteService;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;
import javax.swing.AbstractListModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JList;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Modern, sortable and filterable grid for one {@link QueryResultSet}. */
public final class ResultTablePanel extends JPanel {
    private final DbShell shell;
    private final JdbcSession session;
    private final QueryResultSet result;
    private final ResultTableModel model;
    private final JTable table;
    private final TableRowSorter<ResultTableModel> sorter;
    private final JList<Integer> rowHeaderList = new JList<>();
    private final RowNumberModel rowNumberModel = new RowNumberModel();
    private final JTextField filterField = new JTextField(18);
    private final JLabel infoLabel = DbUi.mutedLabel("");
    private final Runnable loadMore;
    private String presetMode;
    private boolean[] visibleColumns;
    private ResultFilter.Spec advancedFilter = new ResultFilter.Spec(true, List.of());
    private List<TableInfo> sessionTables;

    public ResultTablePanel(DbShell shell, JdbcSession session, QueryResultSet result) {
        this(shell, session, result, null);
    }

    public ResultTablePanel(DbShell shell, JdbcSession session, QueryResultSet result, Runnable loadMore) {
        this.shell = shell;
        this.session = session;
        this.result = result;
        this.loadMore = loadMore;
        this.model = new ResultTableModel(result);
        this.visibleColumns = new boolean[result.columnCount()];
        Arrays.fill(this.visibleColumns, true);
        this.table = new JTable(model);
        this.sorter = new TableRowSorter<>(model);
        setLayout(new BorderLayout());
        setBackground(DbTheme.surface());
        setOpaque(true);

        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setBackground(DbTheme.surface());
        toolbar.setBorder(new EmptyBorder(6, 8, 6, 8));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        DbUi.styleField(filterField, "Filter rows…");
        filterField.setPreferredSize(new Dimension(210, 28));
        filterField.addActionListener(e -> {
            String q = filterField.getText().trim();
            if (!q.isEmpty()) {
                shell.config().addRecentFilter(q);
            }
        });
        filterField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyFilter();
            }
        });
        left.add(new JLabel(DbIcons.of(DbIcons.Kind.SEARCH, 14, DbTheme.textMuted())));
        left.add(filterField);
        JButton historyBtn = DbUi.smallIconButton(DbIcons.Kind.HISTORY, "Recent filters", () -> {});
        historyBtn.addActionListener(e -> showFilterHistory(historyBtn));
        JButton presetBtn = DbUi.smallIconButton(DbIcons.Kind.FILTER, "Quick filter presets", () -> showFilterPresets());
        JButton builderBtn = DbUi.smallIconButton(DbIcons.Kind.EDIT, "Advanced filter builder", this::openFilterBuilder);
        left.add(historyBtn);
        left.add(presetBtn);
        left.add(builderBtn);
        left.add(infoLabel);
        toolbar.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);
        if (result.truncated() && loadMore != null) {
            right.add(DbUi.smallButton("Load more", DbIcons.Kind.PLUS, "Fetch more rows", loadMore));
        }
        right.add(DbUi.smallButton("Columns", DbIcons.Kind.COLUMN, "Show or hide result columns", this::openColumnVisibility));
        right.add(DbUi.smallButton("Group", DbIcons.Kind.ROWS, "Group / pivot result in memory", this::openPivotDialog));
        right.add(DbUi.smallButton("Stats", DbIcons.Kind.INFO, "Column statistics for this result", this::openColumnStatistics));
        right.add(DbUi.smallButton("Chart", DbIcons.Kind.VIEW, "Bar chart visualization", this::openChart));
        right.add(DbUi.smallButton("Copy", DbIcons.Kind.COPY, "Copy selected rows (or all rows)", this::copySelection));
        if (session != null && result.columns().stream().anyMatch(c -> c.tableName() != null && !c.tableName().isBlank())) {
            right.add(DbUi.smallButton("Edit Grid", DbIcons.Kind.EDIT, "Batch edit rows in a spreadsheet-like dialog", this::openBatchEdit));
        }
        right.add(DbUi.smallButton("Export", DbIcons.Kind.EXPORT, "Export selected rows (or all rows)", this::exportSelected));
        toolbar.add(right, BorderLayout.EAST);
        add(toolbar, BorderLayout.NORTH);

        table.setRowSorter(sorter);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setRowHeight(Math.max(24, Math.round(24 * DbTheme.fontScale())));
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(DbTheme.border());
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFont(DbFonts.mono(Font.PLAIN, 12.5f));
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(Object.class, new CellRenderer());
        table.getTableHeader().setDefaultRenderer(new HeaderRenderer());
        rebuildColumns();
        rowHeaderList.setModel(rowNumberModel);
        rowHeaderList.setFixedCellWidth(54);
        rowHeaderList.setFixedCellHeight(table.getRowHeight());
        rowHeaderList.setFont(DbFonts.mono(Font.PLAIN, 11.5f));
        rowHeaderList.setForeground(DbTheme.textFaint());
        rowHeaderList.setBackground(DbTheme.surfaceRaised());
        rowHeaderList.setFocusable(false);
        rowHeaderList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, false, false);
                l.setHorizontalAlignment(SwingConstants.CENTER);
                l.setBorder(new EmptyBorder(0, 4, 0, 4));
                l.setBackground(DbTheme.surfaceRaised());
                l.setForeground(DbTheme.textFaint());
                l.setFont(DbFonts.mono(Font.PLAIN, 11.5f));
                return l;
            }
        });
        sorter.addRowSorterListener(e -> rowNumberModel.refresh());
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && e.getButton() == MouseEvent.BUTTON1) {
                    int row = table.getSelectedRow();
                    int col = table.getSelectedColumn();
                    if (row >= 0 && col >= 0) {
                        showCell(row, col);
                    }
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                maybePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybePopup(e);
            }
        });
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setRowHeaderView(rowHeaderList);
        JLabel corner = new JLabel("");
        corner.setOpaque(true);
        corner.setBackground(DbTheme.surfaceRaised());
        corner.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 1, DbTheme.border()));
        scroll.setCorner(JScrollPane.UPPER_LEFT_CORNER, corner);
        add(scroll, BorderLayout.CENTER);
        updateInfo();
    }

    private void rebuildColumns() {
        table.setAutoCreateColumnsFromModel(false);
        while (table.getColumnCount() > 0) {
            table.removeColumn(table.getColumnModel().getColumn(0));
        }
        int visible = 0;
        for (int i = 0; i < result.columnCount(); i++) {
            if (visibleColumns != null && i < visibleColumns.length && !visibleColumns[i]) {
                continue;
            }
            TableColumn col = new TableColumn(i);
            ResultColumn rc = result.columns().get(i);
            col.setHeaderValue(rc.label());
            col.setPreferredWidth(computeWidth(rc, i));
            col.setCellRenderer(new CellRenderer());
            table.addColumn(col);
            visible++;
        }
        if (visible > 0 && visible <= 6) {
            table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        } else {
            table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        }
    }

    /** Applies a visibility mask (true = visible) and rebuilds the visible columns. */
    public void setColumnVisibility(boolean[] visible) {
        this.visibleColumns = new boolean[result.columnCount()];
        for (int i = 0; i < this.visibleColumns.length; i++) {
            this.visibleColumns[i] = visible == null || i >= visible.length || visible[i];
        }
        rebuildColumns();
        updateInfo();
    }

    /** Number of currently visible grid columns. */
    public int visibleColumnCount() {
        return table.getColumnCount();
    }

    /** Number of currently visible (filtered/sorted) grid rows. */
    public int rowHeaderCount() {
        return rowNumberModel.getSize();
    }

    /** 1-based row number displayed in the row header for the given view row. */
    public Object rowHeaderValue(int viewRow) {
        return rowNumberModel.getElementAt(viewRow);
    }

    private final class RowNumberModel extends AbstractListModel<Integer> {
        @Override
        public int getSize() {
            return table.getRowCount();
        }

        @Override
        public Integer getElementAt(int index) {
            return index + 1;
        }

        void refresh() {
            int size = getSize();
            fireContentsChanged(this, 0, Math.max(0, size - 1));
        }
    }

    private void openColumnVisibility() {
        Window owner = javax.swing.SwingUtilities.getWindowAncestor(this);
        ColumnVisibilityDialog dialog = new ColumnVisibilityDialog(owner, result.columns(), visibleColumns);
        boolean[] selected = dialog.open();
        if (selected != null) {
            setColumnVisibility(selected);
            int count = 0;
            for (boolean b : selected) {
                if (b) {
                    count++;
                }
            }
            shell.status("Showing " + count + " of " + result.columnCount() + " column(s)");
        }
    }

    private int computeWidth(ResultColumn rc, int index) {
        int w = Math.max(90, rc.label().length() * 8 + 28);
        int samples = Math.min(result.rowCount(), 40);
        for (int r = 0; r < samples; r++) {
            Object v = result.value(r, index);
            if (v != null) {
                w = Math.max(w, Math.min(360, valueText(v).length() * 7 + 22));
            }
        }
        return Math.min(420, w);
    }

    private void applyFilter() {
        String q = filterField.getText().trim();
        List<RowFilter<ResultTableModel, Integer>> filters = new java.util.ArrayList<>();
        if (!q.isEmpty()) {
            presetMode = null;
            String lower = q.toLowerCase(java.util.Locale.ROOT);
            filters.add(new RowFilter<>() {
                @Override
                public boolean include(Entry<? extends ResultTableModel, ? extends Integer> entry) {
                    int row = entry.getIdentifier();
                    for (int c = 0; c < model.getColumnCount(); c++) {
                        Object v = model.getValueAt(row, c);
                        if (valueText(v).toLowerCase(java.util.Locale.ROOT).contains(lower)) {
                            return true;
                        }
                    }
                    return false;
                }
            });
        } else if (presetMode != null) {
            filters.add(presetRowFilter(presetMode));
        }
        if (advancedFilter != null && !advancedFilter.isEmpty()) {
            filters.add(new RowFilter<>() {
                @Override
                public boolean include(Entry<? extends ResultTableModel, ? extends Integer> entry) {
                    return ResultFilter.include(advancedFilter, entry.getIdentifier(),
                            (r, c) -> model.getValueAt(r, c), model.getColumnCount());
                }
            });
        }
        RowFilter<ResultTableModel, Integer> combined = null;
        if (filters.size() == 1) {
            combined = filters.get(0);
        } else if (filters.size() > 1) {
            combined = RowFilter.andFilter(filters);
        }
        sorter.setRowFilter(combined);
        updateInfo();
    }

    private RowFilter<ResultTableModel, Integer> presetRowFilter(String mode) {
        return new RowFilter<>() {
            @Override
            public boolean include(Entry<? extends ResultTableModel, ? extends Integer> entry) {
                int row = entry.getIdentifier();
                for (int c = 0; c < model.getColumnCount(); c++) {
                    Object v = model.getValueAt(row, c);
                    boolean matches = switch (mode) {
                        case "has-null" -> v == null;
                        case "has-empty" -> v != null && valueText(v).isEmpty();
                        case "no-null" -> v != null;
                        default -> true;
                    };
                    if (mode.equals("no-null") && v == null) {
                        return false;
                    }
                    if (!mode.equals("no-null") && matches) {
                        return true;
                    }
                }
                return mode.equals("no-null");
            }
        };
    }

    private void applyPresetFilter(String mode) {
        sorter.setRowFilter(presetRowFilter(mode));
    }

    private void openFilterBuilder() {
        Window owner = javax.swing.SwingUtilities.getWindowAncestor(this);
        FilterBuilderDialog dialog = new FilterBuilderDialog(owner, result.columns(), advancedFilter);
        ResultFilter.Spec spec = dialog.open();
        if (spec == null) {
            return;
        }
        advancedFilter = spec;
        applyFilter();
        String desc = ResultFilter.describe(spec);
        shell.status(desc.isEmpty() ? "Cleared advanced filter" : "Filter: " + desc);
    }

    private void openPivotDialog() {
        Window owner = javax.swing.SwingUtilities.getWindowAncestor(this);
        new PivotDialog(owner, shell, session, result).setVisible(true);
    }

    private void filterBySelectedCell(boolean exclude) {
        int viewRow = table.getSelectedRow();
        int viewCol = table.getSelectedColumn();
        if (viewRow < 0 || viewCol < 0) {
            return;
        }
        int modelCol = table.convertColumnIndexToModel(viewCol);
        Object value = table.getValueAt(viewRow, viewCol);
        ResultFilter.Operator op;
        String text;
        if (value == null) {
            op = exclude ? ResultFilter.Operator.IS_NOT_NULL : ResultFilter.Operator.IS_NULL;
            text = "";
        } else {
            op = exclude ? ResultFilter.Operator.NOT_EQUALS : ResultFilter.Operator.EQUALS;
            text = valueText(value);
        }
        ResultFilter.Condition condition = new ResultFilter.Condition(
                modelCol, result.columns().get(modelCol).label(), op, text);
        advancedFilter = new ResultFilter.Spec(true, List.of(condition));
        applyFilter();
        shell.status("Filter: " + ResultFilter.describe(advancedFilter));
    }

    private void openColumnStatistics() {
        Window owner = javax.swing.SwingUtilities.getWindowAncestor(this);
        List<ResultStatistics.ColumnStats> stats = ResultStatistics.compute(result);
        new ColumnStatisticsDialog(owner, null, stats, result.rowCount()).setVisible(true);
    }

    private void saveResultAsTable() {
        Window owner = javax.swing.SwingUtilities.getWindowAncestor(this);
        new SaveResultAsTableDialog(owner, shell, result, session == null ? null : session.info().id()).setVisible(true);
    }

    private void openChart() {
        Window owner = javax.swing.SwingUtilities.getWindowAncestor(this);
        new ChartDialog(owner, result).setVisible(true);
    }

    private void openValueDistribution(int viewCol) {
        int modelCol = table.convertColumnIndexToModel(viewCol);
        if (modelCol < 0 || modelCol >= result.columnCount()) {
            return;
        }
        Window owner = javax.swing.SwingUtilities.getWindowAncestor(this);
        List<ResultStatistics.ValueFrequency> freqs = ResultStatistics.valueDistribution(result, modelCol, 100);
        String column = result.columns().get(modelCol).label();
        new ValueDistributionDialog(owner, column, freqs, result.rowCount()).setVisible(true);
    }

    private void setPreset(String mode, String label) {
        presetMode = mode;
        filterField.setText("");
        applyPresetFilter(mode);
        updateInfo();
        shell.status(label);
    }

    private void showFilterHistory(java.awt.Component anchor) {
        JPopupMenu menu = new JPopupMenu();
        List<String> recent = shell.config().recentFilters();
        if (recent.isEmpty()) {
            JMenuItem none = new JMenuItem(DbI18n.tr("No recent filters"));
            none.setEnabled(false);
            menu.add(none);
        } else {
            for (String f : recent) {
                JMenuItem item = new JMenuItem(f);
                item.addActionListener(e -> {
                    presetMode = null;
                    filterField.setText(f);
                });
                menu.add(item);
            }
            menu.addSeparator();
            JMenuItem clear = new JMenuItem(DbI18n.tr("Clear Recent Filters"));
            clear.addActionListener(e -> shell.config().clearRecentFilters());
            menu.add(clear);
        }
        menu.addSeparator();
        JMenuItem savedHeader = new JMenuItem(DbI18n.tr("Saved filter presets"));
        savedHeader.setEnabled(false);
        menu.add(savedHeader);
        List<DbConfig.FilterPreset> presets = shell.config().filterPresets();
        if (presets.isEmpty()) {
            JMenuItem none = new JMenuItem(DbI18n.tr("No saved filter presets"));
            none.setEnabled(false);
            menu.add(none);
        } else {
            for (DbConfig.FilterPreset preset : presets) {
                JMenuItem item = new JMenuItem(preset.name());
                item.setToolTipText(preset.filter());
                item.addActionListener(e -> {
                    presetMode = null;
                    filterField.setText(preset.filter());
                    shell.status("Filter preset: " + preset.name());
                });
                menu.add(item);
            }
        }
        menu.addSeparator();
        JMenuItem savePreset = new JMenuItem(DbI18n.tr("Save current filter as preset…"));
        savePreset.setEnabled(filterField.getText() != null && !filterField.getText().trim().isEmpty());
        savePreset.addActionListener(e -> saveFilterPreset());
        menu.add(savePreset);
        JMenuItem manage = new JMenuItem(DbI18n.tr("Manage presets…"));
        manage.addActionListener(e -> new FilterPresetsDialog(
                javax.swing.SwingUtilities.getWindowAncestor(this), shell.config()).setVisible(true));
        menu.add(manage);
        menu.show(anchor, 0, anchor.getHeight());
    }

    private void saveFilterPreset() {
        String q = filterField.getText() == null ? "" : filterField.getText().trim();
        if (q.isEmpty()) {
            return;
        }
        String name = (String) javax.swing.JOptionPane.showInputDialog(this,
                DbI18n.tr("Preset name:"), DbI18n.tr("Save Filter Preset"),
                javax.swing.JOptionPane.QUESTION_MESSAGE, null, null, "");
        if (name == null || name.isBlank()) {
            return;
        }
        shell.config().addFilterPreset(name.trim(), q);
        shell.status("Filter preset saved: " + name.trim());
    }

    private void showFilterPresets() {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem hasNull = new JMenuItem(DbI18n.tr("Rows containing NULL"));
        hasNull.addActionListener(e -> setPreset("has-null", "Filtering rows containing NULL"));
        JMenuItem hasEmpty = new JMenuItem(DbI18n.tr("Rows containing empty text"));
        hasEmpty.addActionListener(e -> setPreset("has-empty", "Filtering rows containing empty values"));
        JMenuItem noNull = new JMenuItem(DbI18n.tr("Rows with no NULL values"));
        noNull.addActionListener(e -> setPreset("no-null", "Filtering rows without NULL values"));
        JMenuItem clear = new JMenuItem(DbI18n.tr("Clear preset filter"));
        clear.addActionListener(e -> {
            presetMode = null;
            advancedFilter = new ResultFilter.Spec(true, List.of());
            filterField.setText("");
            sorter.setRowFilter(null);
            updateInfo();
        });
        menu.add(hasNull);
        menu.add(hasEmpty);
        menu.add(noNull);
        menu.addSeparator();
        menu.add(clear);
        menu.show(this, 120, 32);
    }

    private record FkJump(String tableName, String sql) {
    }

    private FkJump foreignKeyJump(int viewRow, int viewCol) {
        if (session == null) {
            return null;
        }
        int modelCol = table.convertColumnIndexToModel(viewCol);
        int modelRow = table.convertRowIndexToModel(viewRow);
        ResultColumn rc = result.columns().get(modelCol);
        if (rc.tableName() == null || rc.tableName().isBlank()) {
            return null;
        }
        if (sessionTables == null) {
            try {
                sessionTables = session.tables();
            } catch (RuntimeException ex) {
                sessionTables = List.of();
            }
        }
        TableInfo sourceTable = sessionTables.stream()
                .filter(t -> t.name().equalsIgnoreCase(rc.tableName()))
                .findFirst().orElse(null);
        if (sourceTable == null) {
            return null;
        }
        for (ForeignKeyInfo fk : session.foreignKeys(sourceTable)) {
            int idx = -1;
            for (int i = 0; i < fk.columns().size(); i++) {
                if (fk.columns().get(i).equalsIgnoreCase(rc.name())) {
                    idx = i;
                    break;
                }
            }
            if (idx < 0 || idx >= fk.refColumns().size()) {
                continue;
            }
            String refCol = fk.refColumns().get(idx);
            Object value = result.value(modelRow, modelCol);
            String qualifiedRef = (fk.refSchema() == null || fk.refSchema().isBlank() ? ""
                    : session.quoteIdentifier(fk.refSchema()) + ".") + session.quoteIdentifier(fk.refTable());
            String cond = value == null
                    ? session.quoteIdentifier(refCol) + " IS NULL"
                    : session.quoteIdentifier(refCol) + " = " + SqlVariables.literal(String.valueOf(value));
            return new FkJump(fk.refTable(), "SELECT * FROM " + qualifiedRef + " WHERE " + cond + ";");
        }
        return null;
    }

    private void updateInfo() {
        int shown = table.getRowCount();
        int total = result.rowCount();
        String rows = shown == total ? total + " rows" : shown + " of " + total + " rows";
        String text = rows + "  ·  " + result.columnCount() + " columns  ·  " + DbUi.formatDuration(result.durationMs());
        if (result.truncated()) {
            text += "  ·  truncated";
        }
        infoLabel.setText(text);
        infoLabel.setForeground(result.truncated() ? DbTheme.warning() : DbTheme.textMuted());
        rowNumberModel.refresh();
    }

    private void maybePopup(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        int row = table.rowAtPoint(e.getPoint());
        if (row >= 0 && !table.isRowSelected(row)) {
            table.setRowSelectionInterval(row, row);
        }
        JPopupMenu menu = new JPopupMenu();
        JMenuItem copy = new JMenuItem(DbI18n.tr("Copy"));
        copy.addActionListener(ev -> copySelection());
        JMenuItem copyCell = new JMenuItem(DbI18n.tr("Copy cell"));
        copyCell.addActionListener(ev -> copyCell());
        JMenuItem copyHeaders = new JMenuItem(DbI18n.tr("Copy with headers"));
        copyHeaders.addActionListener(ev -> copyWithHeaders());
        JMenuItem copyCsv = new JMenuItem(DbI18n.tr("Copy as CSV"));
        copyCsv.addActionListener(ev -> copyAsCsv());
        JMenuItem export = new JMenuItem(DbI18n.tr("Export selected rows…"));
        export.addActionListener(ev -> exportSelected());
        JMenuItem filterBy = new JMenuItem(DbI18n.tr("Filter by this value"));
        filterBy.addActionListener(ev -> filterBySelectedCell(false));
        JMenuItem filterExclude = new JMenuItem(DbI18n.tr("Filter excluding this value"));
        filterExclude.addActionListener(ev -> filterBySelectedCell(true));
        JMenuItem columns = new JMenuItem(DbI18n.tr("Show/Hide columns…"));
        columns.addActionListener(ev -> openColumnVisibility());
        JMenuItem stats = new JMenuItem(DbI18n.tr("Column statistics…"));
        stats.addActionListener(ev -> openColumnStatistics());
        JMenuItem chart = new JMenuItem(DbI18n.tr("Chart…"));
        chart.addActionListener(ev -> openChart());
        JMenuItem valueDistribution = new JMenuItem(DbI18n.tr("Value distribution…"));
        valueDistribution.addActionListener(ev -> {
            int c = table.getSelectedColumn();
            if (c >= 0) {
                openValueDistribution(c);
            }
        });
        JMenuItem exportAll = new JMenuItem(DbI18n.tr("Export all rows…"));
        exportAll.addActionListener(ev -> shell.exportResult(result));
        JMenuItem saveAsTable = new JMenuItem(DbI18n.tr("Save result as table…"));
        saveAsTable.addActionListener(ev -> saveResultAsTable());
        JMenuItem details = new JMenuItem(DbI18n.tr("View cell…"));
        details.addActionListener(ev -> {
            int r = table.getSelectedRow();
            int c = table.getSelectedColumn();
            if (r >= 0 && c >= 0) {
                showCell(r, c);
            }
        });
        JMenuItem editRow = new JMenuItem(DbI18n.tr("Edit row…"));
        editRow.addActionListener(ev -> editSelectedRow());
        JMenuItem duplicateRow = new JMenuItem(DbI18n.tr("Duplicate row…"));
        duplicateRow.addActionListener(ev -> duplicateSelectedRow());
        JMenuItem deleteRows = new JMenuItem(DbI18n.tr("Delete selected rows…"));
        deleteRows.addActionListener(ev -> deleteSelectedRows());
        menu.add(copyCell);
        menu.add(copy);
        menu.add(copyHeaders);
        menu.add(copyCsv);
        menu.addSeparator();
        menu.add(details);
        menu.add(editRow);
        menu.add(duplicateRow);
        menu.add(deleteRows);
        menu.addSeparator();
        menu.add(filterBy);
        menu.add(filterExclude);
        menu.addSeparator();
        menu.add(columns);
        menu.add(stats);
        menu.add(valueDistribution);
        menu.add(chart);
        menu.addSeparator();
        menu.add(export);
        menu.add(exportAll);
        menu.addSeparator();
        menu.add(saveAsTable);
        menu.show(table, e.getX(), e.getY());
    }

    private int[] selectedModelRows() {
        int[] viewRows = table.getSelectedRows();
        int[] modelRows = new int[viewRows.length];
        for (int i = 0; i < viewRows.length; i++) {
            modelRows[i] = table.convertRowIndexToModel(viewRows[i]);
        }
        return modelRows;
    }

    private void exportSelected() {
        int[] modelRows = selectedModelRows();
        if (modelRows.length == 0) {
            shell.exportResult(result);
        } else {
            shell.exportResult(result.subset(modelRows));
        }
    }

    private void openBatchEdit() {
        if (session == null) {
            shell.showInfo(DbI18n.tr("Batch edit"), DbI18n.tr("No live session is attached to this result."));
            return;
        }
        try {
            new BatchEditDialog(javax.swing.SwingUtilities.getWindowAncestor(this), shell, session, result).setVisible(true);
        } catch (RuntimeException ex) {
            shell.showInfo(DbI18n.tr("Batch edit"), ex.getMessage());
        }
    }

    private void duplicateSelectedRow() {
        if (session == null) {
            shell.showInfo(DbI18n.tr("Duplicate Row"), DbI18n.tr("No live session is attached to this result."));
            return;
        }
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            shell.showInfo(DbI18n.tr("Duplicate Row"), DbI18n.tr("Select one or more rows first."));
            return;
        }
        String tableName = result.columns().stream()
                .map(ResultColumn::tableName)
                .filter(n -> n != null && !n.isBlank())
                .findFirst().orElse(null);
        if (tableName == null) {
            shell.showInfo(DbI18n.tr("Duplicate Row"), DbI18n.tr("Result is not from a single table."));
            return;
        }
        if (sessionTables == null) {
            try {
                sessionTables = session.tables();
            } catch (RuntimeException ex) {
                sessionTables = List.of();
            }
        }
        TableInfo target = sessionTables.stream()
                .filter(t -> t.name().equalsIgnoreCase(tableName))
                .findFirst().orElse(null);
        if (target == null) {
            shell.showInfo(DbI18n.tr("Duplicate Row"), DbI18n.tr("Cannot locate the source table for this result."));
            return;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        Map<String, Object> values = new java.util.LinkedHashMap<>();
        for (int c = 0; c < result.columnCount(); c++) {
            ResultColumn rc = result.columns().get(c);
            String name = rc.name() == null || rc.name().isBlank() ? rc.label() : rc.name();
            if (name != null && !name.isBlank()) {
                values.put(name, result.value(modelRow, c));
            }
        }
        new InsertRowDialog(javax.swing.SwingUtilities.getWindowAncestor(this),
                shell, session, target, values).setVisible(true);
    }

    private void deleteSelectedRows() {
        if (session == null) {
            shell.showInfo(DbI18n.tr("Delete rows"), DbI18n.tr("No live session is attached to this result."));
            return;
        }
        int[] viewRows = table.getSelectedRows();
        if (viewRows.length == 0) {
            shell.showInfo(DbI18n.tr("Delete rows"), DbI18n.tr("Select one or more rows first."));
            return;
        }
        String tableName = result.columns().stream()
                .map(ResultColumn::tableName)
                .filter(n -> n != null && !n.isBlank())
                .findFirst().orElse(null);
        if (tableName == null) {
            shell.showInfo(DbI18n.tr("Delete rows"), DbI18n.tr("Result is not from a single table."));
            return;
        }
        if (sessionTables == null) {
            try {
                sessionTables = session.tables();
            } catch (RuntimeException ex) {
                sessionTables = List.of();
            }
        }
        TableInfo target = sessionTables.stream()
                .filter(t -> t.name().equalsIgnoreCase(tableName))
                .findFirst().orElse(null);
        if (target == null) {
            shell.showInfo(DbI18n.tr("Delete rows"), DbI18n.tr("Cannot locate the source table for this result."));
            return;
        }
        List<net.thevpc.dbclient.core.session.TableColumn> meta = session.columns(target.catalog(), target.schema(), target.name());
        List<String> pk = meta.stream().filter(net.thevpc.dbclient.core.session.TableColumn::primaryKey).map(net.thevpc.dbclient.core.session.TableColumn::name).toList();
        if (pk.isEmpty()) {
            shell.showInfo(DbI18n.tr("Delete rows"), DbI18n.tr("Table has no primary key; use the row editor instead."));
            return;
        }
        int[] pkIdx = new int[pk.size()];
        for (int i = 0; i < pk.size(); i++) {
            int found = -1;
            for (int c = 0; c < result.columnCount(); c++) {
                ResultColumn rc = result.columns().get(c);
                if (pk.get(i).equalsIgnoreCase(rc.name()) || pk.get(i).equalsIgnoreCase(rc.label())) {
                    found = c;
                    break;
                }
            }
            if (found < 0) {
                shell.showInfo(DbI18n.tr("Delete rows"), DbI18n.tr("No primary key columns found in this result."));
                return;
            }
            pkIdx[i] = found;
        }
        List<List<Object>> keys = new ArrayList<>();
        for (int viewRow : viewRows) {
            int modelRow = table.convertRowIndexToModel(viewRow);
            List<Object> key = new ArrayList<>(pkIdx.length);
            boolean nullable = false;
            for (int idx : pkIdx) {
                Object v = result.value(modelRow, idx);
                if (v == null) {
                    nullable = true;
                }
                key.add(v);
            }
            if (nullable) {
                shell.showInfo(DbI18n.tr("Delete rows"), DbI18n.tr("Primary key values cannot be NULL."));
                return;
            }
            keys.add(key);
        }
        if (!shell.confirm(DbI18n.tr("Delete rows"),
                DbI18n.tr("Delete %d selected row(s) from %s?", viewRows.length, target.qualifiedName()))) {
            return;
        }
        new javax.swing.SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() throws Exception {
                return TableRowDeleteService.deleteByPrimaryKeys(session, target, pk, keys);
            }

            @Override
            protected void done() {
                try {
                    int deleted = get();
                    shell.status(DbI18n.tr("Deleted %d row(s) from %s", deleted, target.qualifiedName())
                            + " (re-run the query to refresh)");
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    shell.showError(DbI18n.tr("Delete rows failed"),
                            cause.getMessage() == null ? cause.toString() : cause.getMessage(), cause);
                }
            }
        }.execute();
    }

    private void editSelectedRow() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            return;
        }
        if (session == null) {
            shell.showInfo(DbI18n.tr("Edit row"), DbI18n.tr("No live session is attached to this result."));
            return;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        try {
            new RowEditorDialog(javax.swing.SwingUtilities.getWindowAncestor(this),
                    shell, session, result, modelRow).setVisible(true);
        } catch (RuntimeException ex) {
            shell.showInfo(DbI18n.tr("Edit row"), ex.getMessage());
        }
    }

    private void copyCell() {
        int r = table.getSelectedRow();
        int c = table.getSelectedColumn();
        if (r < 0 || c < 0) {
            return;
        }
        Object v = table.getValueAt(r, c);
        copyText(valueText(v));
        shell.status("Copied cell value");
    }

    private String selectedTsv(boolean headers) {
        int[] viewRows = table.getSelectedRows();
        int[] viewCols = table.getSelectedColumns();
        if (viewRows.length == 0) {
            viewRows = new int[table.getRowCount()];
            for (int i = 0; i < viewRows.length; i++) {
                viewRows[i] = i;
            }
        }
        if (viewCols.length == 0) {
            viewCols = new int[table.getColumnCount()];
            for (int i = 0; i < viewCols.length; i++) {
                viewCols[i] = i;
            }
        }
        StringBuilder sb = new StringBuilder();
        if (headers) {
            for (int i = 0; i < viewCols.length; i++) {
                if (i > 0) {
                    sb.append('\t');
                }
                sb.append(table.getColumnName(viewCols[i]));
            }
            sb.append('\n');
        }
        for (int r : viewRows) {
            for (int i = 0; i < viewCols.length; i++) {
                if (i > 0) {
                    sb.append('\t');
                }
                sb.append(valueText(table.getValueAt(r, viewCols[i])));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    public QueryResultSet result() {
        return result;
    }

    private void copySelection() {
        String text = selectedTsv(false);
        copyText(text);
        shell.status("Copied " + text.lines().count() + " row(s)");
    }

    private void copyWithHeaders() {
        copyText(selectedTsv(true));
        shell.status("Copied rows with headers");
    }

    private void copyAsCsv() {
        int[] viewRows = table.getSelectedRows();
        int[] viewCols = table.getSelectedColumns();
        if (viewRows.length == 0) {
            viewRows = new int[table.getRowCount()];
            for (int i = 0; i < viewRows.length; i++) {
                viewRows[i] = i;
            }
        }
        if (viewCols.length == 0) {
            viewCols = new int[table.getColumnCount()];
            for (int i = 0; i < viewCols.length; i++) {
                viewCols[i] = i;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < viewCols.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(csvCell(table.getColumnName(viewCols[i])));
        }
        sb.append('\n');
        for (int r : viewRows) {
            for (int i = 0; i < viewCols.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(csvCell(valueText(table.getValueAt(r, viewCols[i]))));
            }
            sb.append('\n');
        }
        copyText(sb.toString());
        shell.status("Copied " + viewRows.length + " row(s) as CSV");
    }

    private static String csvCell(String text) {
        String s = text == null ? "" : text;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static void copyText(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text == null ? "" : text), null);
    }

    private void showCell(int viewRow, int viewCol) {
        Object value = table.getValueAt(viewRow, viewCol);
        String column = table.getColumnName(viewCol);
        new ValueViewerDialog(javax.swing.SwingUtilities.getWindowAncestor(this), column, value).setVisible(true);
    }

    public static String valueText(Object v) {
        if (v == null) {
            return "";
        }
        if (v instanceof byte[] bytes) {
            return "0x" + java.util.HexFormat.of().formatHex(bytes);
        }
        if (v instanceof Timestamp ts) {
            return ts.toLocalDateTime().toString().replace('T', ' ');
        }
        if (v instanceof TemporalAccessor) {
            return v.toString();
        }
        return String.valueOf(v);
    }

    private static String displayValue(Object v) {
        if (v == null) {
            return "NULL";
        }
        if (v instanceof byte[] bytes) {
            String hex = java.util.HexFormat.of().formatHex(bytes);
            String utf8 = new String(bytes, StandardCharsets.UTF_8);
            return hex + "\n\nUTF-8 preview:\n" + (utf8.length() > 4000 ? utf8.substring(0, 4000) + "…" : utf8);
        }
        return String.valueOf(v);
    }

    private static final class ResultTableModel extends AbstractTableModel {
        private final QueryResultSet result;

        private ResultTableModel(QueryResultSet result) {
            this.result = result;
        }

        @Override
        public int getRowCount() {
            return result.rowCount();
        }

        @Override
        public int getColumnCount() {
            return result.columnCount();
        }

        @Override
        public String getColumnName(int column) {
            return result.columns().get(column).label();
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            return result.value(rowIndex, columnIndex);
        }

        @Override
        public Class<?> getColumnClass(int columnIndex) {
            for (int r = 0; r < Math.min(result.rowCount(), 50); r++) {
                Object v = result.value(r, columnIndex);
                if (v != null) {
                    if (v instanceof Number) {
                        return Number.class;
                    }
                    if (v instanceof Boolean) {
                        return Boolean.class;
                    }
                    break;
                }
            }
            return Object.class;
        }
    }

    private static final class CellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setBorder(new EmptyBorder(0, 8, 0, 8));
            if (value == null) {
                setText("NULL");
                setFont(DbFonts.mono(Font.ITALIC, 12f));
                if (!isSelected) {
                    setForeground(DbTheme.textFaint());
                }
                setHorizontalAlignment(SwingConstants.LEFT);
            } else {
                setFont(DbFonts.mono(Font.PLAIN, 12.5f));
                if (!isSelected) {
                    setForeground(DbTheme.text());
                }
                if (value instanceof Number) {
                    setHorizontalAlignment(SwingConstants.RIGHT);
                    setText(String.valueOf(value));
                } else if (value instanceof byte[] bytes) {
                    setHorizontalAlignment(SwingConstants.LEFT);
                    setText("<" + bytes.length + " bytes>");
                } else {
                    setHorizontalAlignment(SwingConstants.LEFT);
                    String s = valueText(value);
                    setText(s.length() > 500 ? s.substring(0, 497) + "…" : s);
                }
            }
            setToolTipText(value == null ? "NULL" : null);
            return c;
        }
    }

    private static final class HeaderRenderer extends DefaultTableCellRenderer {
        private HeaderRenderer() {
            setHorizontalAlignment(SwingConstants.LEFT);
            setBorder(new EmptyBorder(4, 8, 4, 8));
            setOpaque(true);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setBackground(DbTheme.surfaceRaised());
            setForeground(DbTheme.textMuted());
            setFont(DbFonts.ui(Font.BOLD, 11.5f));
            int modelCol = table.convertColumnIndexToModel(column);
            if (table.getModel() instanceof ResultTableModel m) {
                ResultColumn rc = m.result.columns().get(modelCol);
                setText(rc.label() + (rc.displayType().isBlank() ? "" : "  " + rc.displayType()));
                setToolTipText(rc.name() + " : " + rc.displayType()
                        + (rc.tableName() == null || rc.tableName().isBlank() ? "" : " (" + rc.tableName() + ")"));
            }
            return this;
        }
    }
}
