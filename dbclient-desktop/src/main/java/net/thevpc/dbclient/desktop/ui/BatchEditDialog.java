package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.desktop.api.DbShell;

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
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Spreadsheet-like editing for single-table result rows with pending changes and Save/Revert. */
public final class BatchEditDialog extends JDialog {
    private final DbShell shell;
    private final JdbcSession session;
    private final TableInfo table;
    private final String qualifiedSql;
    private final List<String> pkColumns;
    private final int[] pkResultIndex;
    private final Map<Integer, TableColumn> metaByResultCol = new HashMap<>();
    private final EditModel model;
    private final JTable grid;
    private final JLabel status = DbUi.mutedLabel("Edit cells and click Save Changes");

    public BatchEditDialog(Window owner, DbShell shell, JdbcSession session, QueryResultSet result) {
        super(owner, "Batch Edit", ModalityType.MODELESS);
        this.shell = shell;
        this.session = session;
        String tableName = null;
        for (ResultColumn rc : result.columns()) {
            if (rc.tableName() != null && !rc.tableName().isBlank()) {
                tableName = rc.tableName();
                break;
            }
        }
        if (tableName == null) {
            throw new IllegalStateException("This result is not based on a single table");
        }
        String wanted = tableName;
        this.table = session.tables().stream()
                .filter(t -> t.name().equalsIgnoreCase(wanted))
                .findFirst().orElseThrow(() -> new IllegalStateException("Cannot resolve table " + wanted));
        this.qualifiedSql = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        Map<String, TableColumn> colMeta = new HashMap<>();
        for (TableColumn c : session.columns(table.catalog(), table.schema(), table.name())) {
            colMeta.put(c.name().toUpperCase(Locale.ROOT), c);
        }
        List<String> pks = new ArrayList<>();
        for (TableColumn c : colMeta.values()) {
            if (c.primaryKey()) {
                pks.add(c.name());
            }
        }
        if (pks.isEmpty()) {
            throw new IllegalStateException("Table '" + table.qualifiedName()
                    + "' has no primary key; batch editing is disabled");
        }
        this.pkColumns = pks;
        this.pkResultIndex = new int[pks.size()];
        for (int i = 0; i < pks.size(); i++) {
            int found = -1;
            for (int c = 0; c < result.columnCount(); c++) {
                ResultColumn rc = result.columns().get(c);
                if (rc.name().equalsIgnoreCase(pks.get(i)) || rc.label().equalsIgnoreCase(pks.get(i))) {
                    found = c;
                    break;
                }
            }
            if (found < 0) {
                throw new IllegalStateException("Primary key column '" + pks.get(i) + "' is not in the result");
            }
            pkResultIndex[i] = found;
        }
        for (int c = 0; c < result.columnCount(); c++) {
            ResultColumn rc = result.columns().get(c);
            TableColumn meta = colMeta.get(rc.name().toUpperCase(Locale.ROOT));
            if (meta != null) {
                metaByResultCol.put(c, meta);
            }
        }
        this.model = new EditModel(result);
        this.grid = new JTable(model);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setBorder(new EmptyBorder(12, 14, 12, 14));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel("Editing " + table.qualifiedName());
        title.setFont(DbFonts.ui(Font.BOLD, 16f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        grid.setRowHeight(25);
        grid.setShowVerticalLines(false);
        grid.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        grid.getTableHeader().setFont(DbFonts.ui(Font.BOLD, 11.5f));
        grid.setSurrendersFocusOnKeystroke(true);
        for (int i = 0; i < result.columns().size(); i++) {
            final int col = i;
            boolean pk = false;
            String name = result.columns().get(i).name();
            for (String k : pkColumns) {
                if (k.equalsIgnoreCase(name)) {
                    pk = true;
                    break;
                }
            }
            grid.getColumnModel().getColumn(i).setCellRenderer(new javax.swing.table.DefaultTableCellRenderer() {
                @Override
                public java.awt.Component getTableCellRendererComponent(JTable t, Object value, boolean sel,
                                                                       boolean focus, int row, int column) {
                    java.awt.Component c = super.getTableCellRendererComponent(t, value, sel, focus, row, column);
                    if (!sel && model.isDirtyCell(row, col)) {
                        c.setBackground(themeWarningSoft());
                    }
                    return c;
                }
            });
        }
        JScrollPane scroll = new JScrollPane(grid);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton revert = DbUi.button("Revert", DbIcons.Kind.ROLLBACK, "Discard pending edits", this::revert);
        JButton save = DbUi.accent(DbUi.button("Save Changes", DbIcons.Kind.SAVE, "Apply pending edits", this::save));
        JButton close = DbUi.button("Close", null, null, this::dispose);
        buttons.add(revert);
        buttons.add(save);
        buttons.add(close);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(920, 520);
        setMinimumSize(new Dimension(640, 320));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private static java.awt.Color themeWarningSoft() {
        java.awt.Color w = DbTheme.warning();
        return new java.awt.Color(w.getRed(), w.getGreen(), w.getBlue(), 60);
    }

    private void revert() {
        model.revert();
        status.setForeground(DbTheme.textMuted());
        status.setText("Changes reverted");
    }

    private void save() {
        int updated = 0;
        List<String> errors = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            List<Integer> changedCols = new ArrayList<>();
            for (int col = 0; col < model.getColumnCount(); col++) {
                if (model.isEditable(col) && model.isDirtyCell(row, col)) {
                    changedCols.add(col);
                }
            }
            if (changedCols.isEmpty()) {
                continue;
            }
            StringBuilder sql = new StringBuilder("UPDATE ").append(qualifiedSql).append(" SET ");
            for (int i = 0; i < changedCols.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append(session.quoteIdentifier(model.columnName(changedCols.get(i)))).append(" = ?");
            }
            sql.append(" WHERE ");
            for (int i = 0; i < pkColumns.size(); i++) {
                if (i > 0) {
                    sql.append(" AND ");
                }
                sql.append(session.quoteIdentifier(pkColumns.get(i))).append(" = ?");
            }
            try (PreparedStatement ps = session.connection().prepareStatement(sql.toString())) {
                int p = 1;
                for (int col : changedCols) {
                    TableColumn meta = metaByResultCol.get(col);
                    String raw = model.getValueAt(row, col) == null ? "" : String.valueOf(model.getValueAt(row, col));
                    Object v = parseValue(raw, meta);
                    if (v == null && (raw.isEmpty())) {
                        ps.setNull(p++, meta == null ? Types.VARCHAR : meta.jdbcType());
                    } else if (v == null) {
                        ps.setString(p++, raw);
                    } else {
                        ps.setObject(p++, v);
                    }
                }
                for (int pk : pkResultIndex) {
                    Object original = model.originalValue(row, pk);
                    TableColumn meta = metaByResultCol.get(pk);
                    if (original == null) {
                        ps.setNull(p++, meta == null ? Types.VARCHAR : meta.jdbcType());
                    } else if (original instanceof Number || original instanceof Boolean
                            || original instanceof java.sql.Date || original instanceof java.sql.Time
                            || original instanceof java.sql.Timestamp) {
                        ps.setObject(p++, original);
                    } else {
                        Object v = parseValue(String.valueOf(original), meta);
                        if (v == null) {
                            ps.setString(p++, String.valueOf(original));
                        } else {
                            ps.setObject(p++, v);
                        }
                    }
                }
                updated += ps.executeUpdate();
                model.markRowSaved(row);
            } catch (SQLException e) {
                errors.add("Row " + (row + 1) + ": " + e.getMessage());
            }
        }
        if (errors.isEmpty()) {
            status.setForeground(DbTheme.success());
            status.setText("Updated " + updated + " row(s)");
            shell.status("Batch edit updated " + updated + " row(s) in " + table.qualifiedName());
        } else {
            status.setForeground(DbTheme.danger());
            status.setText("Failed: " + errors.get(0));
            shell.showError("Batch edit failed", String.join("\n", errors), null);
        }
        model.fireTableDataChanged();
    }

    private static Object parseValue(String raw, TableColumn meta) {
        if (meta == null) {
            return null;
        }
        String v = raw.trim();
        try {
            return switch (meta.jdbcType()) {
                case Types.INTEGER, Types.SMALLINT, Types.TINYINT -> Integer.parseInt(v);
                case Types.BIGINT -> Long.parseLong(v);
                case Types.DECIMAL, Types.NUMERIC -> new BigDecimal(v);
                case Types.DOUBLE, Types.FLOAT, Types.REAL -> Double.parseDouble(v);
                case Types.BOOLEAN, Types.BIT -> v.equalsIgnoreCase("true") || v.equals("1") || v.equalsIgnoreCase("yes");
                case Types.DATE -> java.sql.Date.valueOf(LocalDate.parse(v));
                case Types.TIME, Types.TIME_WITH_TIMEZONE -> java.sql.Time.valueOf(LocalTime.parse(v));
                case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> java.sql.Timestamp.valueOf(LocalDateTime.parse(v.replace(' ', 'T')));
                default -> null;
            };
        } catch (RuntimeException e) {
            return null;
        }
    }

    private final class EditModel extends AbstractTableModel {
        private final List<ResultColumn> columns;
        private final Object[][] original;
        private final Object[][] current;
        private final boolean[][] dirty;
        private final boolean[] editable;

        EditModel(QueryResultSet result) {
            this.columns = result.columns();
            int rows = result.rowCount();
            int cols = result.columnCount();
            original = new Object[rows][cols];
            current = new Object[rows][cols];
            dirty = new boolean[rows][cols];
            editable = new boolean[cols];
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    original[r][c] = result.value(r, c);
                    current[r][c] = original[r][c];
                }
            }
            for (int c = 0; c < cols; c++) {
                boolean pk = false;
                for (String k : pkColumns) {
                    if (k.equalsIgnoreCase(columns.get(c).name())) {
                        pk = true;
                        break;
                    }
                }
                editable[c] = !pk;
            }
        }

        boolean isEditable(int col) {
            return col >= 0 && col < editable.length && editable[col];
        }

        boolean isDirtyCell(int row, int col) {
            return row >= 0 && row < dirty.length && col >= 0 && col < dirty[row].length && dirty[row][col];
        }

        void markRowSaved(int row) {
            for (int c = 0; c < columns.size(); c++) {
                original[row][c] = current[row][c];
                dirty[row][c] = false;
            }
        }

        void revert() {
            for (int r = 0; r < original.length; r++) {
                for (int c = 0; c < original[r].length; c++) {
                    current[r][c] = original[r][c];
                    dirty[r][c] = false;
                }
            }
            fireTableDataChanged();
        }

        Object originalValue(int row, int col) {
            return original[row][col];
        }

        String columnName(int col) {
            return columns.get(col).name();
        }

        @Override
        public int getRowCount() {
            return original.length;
        }

        @Override
        public int getColumnCount() {
            return columns.size();
        }

        @Override
        public String getColumnName(int column) {
            return columns.get(column).label();
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            return isEditable(columnIndex);
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            Object v = current[rowIndex][columnIndex];
            return v == null ? "" : ResultTablePanel.valueText(v);
        }

        @Override
        public void setValueAt(Object aValue, int rowIndex, int columnIndex) {
            String text = aValue == null ? "" : String.valueOf(aValue);
            Object oldOriginal = original[rowIndex][columnIndex];
            Object parsed = parseValue(text, metaByResultCol.get(columnIndex));
            Object newVal;
            if (text.isEmpty()) {
                newVal = null;
            } else if (parsed != null) {
                newVal = parsed;
            } else {
                newVal = text;
            }
            current[rowIndex][columnIndex] = newVal;
            dirty[rowIndex][columnIndex] = !Objects.equals(
                    oldOriginal == null ? null : ResultTablePanel.valueText(oldOriginal),
                    newVal == null ? null : ResultTablePanel.valueText(newVal));
            fireTableCellUpdated(rowIndex, columnIndex);
        }
    }
}
