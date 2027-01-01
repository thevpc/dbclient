package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultColumn;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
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

/** Simple record editor for a single result row backed by the table primary key. */
public final class RowEditorDialog extends JDialog {
    private record FieldRow(ResultColumn resultColumn, TableColumn meta, JTextField field, JCheckBox nullCheck) {
    }

    private final DbShell shell;
    private final JdbcSession session;
    private final QueryResultSet result;
    private final int rowIndex;
    private final List<FieldRow> fields = new ArrayList<>();
    private final TableInfo table;
    private final String qualifiedSql;
    private final List<String> pkColumns = new ArrayList<>();
    private final Map<String, Integer> fieldIndexByColumn = new HashMap<>();
    private final JLabel statusLabel = DbUi.mutedLabel(" ");

    public RowEditorDialog(Window owner, DbShell shell, JdbcSession session,
                           QueryResultSet result, int rowIndex) {
        super(owner, DbI18n.tr("Edit Row"), ModalityType.APPLICATION_MODAL);
        this.shell = shell;
        this.session = session;
        this.result = result;
        this.rowIndex = rowIndex;
        this.table = findTable();
        if (table == null) {
            throw new IllegalStateException("Result columns do not reference a table");
        }
        this.qualifiedSql = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        Map<String, TableColumn> metaByName = new HashMap<>();
        for (TableColumn c : session.columns(table.catalog(), table.schema(), table.name())) {
            metaByName.put(c.name().toUpperCase(Locale.ROOT), c);
            if (c.primaryKey()) {
                pkColumns.add(c.name());
            }
        }
        if (pkColumns.isEmpty()) {
            throw new IllegalStateException("Table '" + table.qualifiedName()
                    + "' has no primary key; row editing is disabled for safety.");
        }
        setLayout(new BorderLayout());
        buildUi(metaByName);
        pack();
        setMinimumSize(new Dimension(520, 380));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private TableInfo findTable() {
        String tableName = null;
        for (ResultColumn c : result.columns()) {
            if (c.tableName() != null && !c.tableName().isBlank()) {
                tableName = c.tableName();
                break;
            }
        }
        if (tableName == null) {
            return null;
        }
        String wanted = tableName;
        return session.tables().stream()
                .filter(t -> t.name().equalsIgnoreCase(wanted))
                .findFirst().orElse(null);
    }

    private void buildUi(Map<String, TableColumn> metaByName) {
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(16, 18, 12, 18));
        content.setBackground(DbTheme.surface());
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = new JLabel("Edit row in " + table.qualifiedName());
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        JLabel sub = DbUi.mutedLabel("Primary key: " + String.join(", ", pkColumns));
        header.add(title, BorderLayout.NORTH);
        header.add(sub, BorderLayout.SOUTH);
        content.add(header, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 0, 4, 8);
        gc.anchor = GridBagConstraints.WEST;
        int row = 0;
        for (int i = 0; i < result.columnCount(); i++) {
            ResultColumn rc = result.columns().get(i);
            TableColumn meta = metaByName.get(rc.name().toUpperCase(Locale.ROOT));
            boolean pk = meta != null && meta.primaryKey();
            Object value = result.value(rowIndex, i);
            JTextField field = new JTextField(value == null ? "" : ResultTablePanel.valueText(value), 24);
            field.setEnabled(!pk && value != null);
            JCheckBox nullCheck = new JCheckBox(DbI18n.tr("NULL"));
            nullCheck.setOpaque(false);
            nullCheck.setForeground(DbTheme.textMuted());
            nullCheck.setEnabled(!pk);
            nullCheck.setSelected(value == null);
            if (value == null) {
                field.setText("");
            }
            nullCheck.addActionListener(e -> field.setEnabled(!pk && !nullCheck.isSelected()));
            FieldRow fr = new FieldRow(rc, meta, field, nullCheck);
            fields.add(fr);
            fieldIndexByColumn.put(rc.name().toUpperCase(Locale.ROOT), fields.size() - 1);

            gc.gridx = 0;
            gc.gridy = row;
            gc.weightx = 0;
            gc.fill = GridBagConstraints.NONE;
            JLabel label = DbUi.mutedLabel(rc.name() + (pk ? "  (PK)" : "") + "  " + rc.displayType());
            form.add(label, gc);

            gc.gridx = 1;
            gc.weightx = 1;
            gc.fill = GridBagConstraints.HORIZONTAL;
            form.add(field, gc);
            gc.gridx = 2;
            gc.weightx = 0;
            gc.fill = GridBagConstraints.NONE;
            form.add(nullCheck, gc);
            row++;
        }
        JScrollPane scroll = new JScrollPane(form);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(DbTheme.surface());
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(statusLabel, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton delete = DbUi.button("Delete Row", DbIcons.Kind.DELETE, "Delete this row", this::deleteRow);
        JButton cancel = DbUi.button("Cancel", null, null, this::dispose);
        JButton save = DbUi.accent(DbUi.button("Save", DbIcons.Kind.SAVE, "Update this row", this::saveRow));
        buttons.add(delete);
        buttons.add(cancel);
        buttons.add(save);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(save);
    }

    private void saveRow() {
        List<FieldRow> updateFields = new ArrayList<>();
        for (FieldRow fr : fields) {
            boolean pk = fr.meta() != null && fr.meta().primaryKey();
            if (!pk) {
                updateFields.add(fr);
            }
        }
        if (updateFields.isEmpty()) {
            status("No editable columns in this result");
            return;
        }
        StringBuilder sql = new StringBuilder("UPDATE ").append(qualifiedSql).append(" SET ");
        int idx = 0;
        for (FieldRow fr : updateFields) {
            if (idx++ > 0) {
                sql.append(", ");
            }
            sql.append(session.quoteIdentifier(fr.resultColumn().name())).append(" = ?");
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
            for (FieldRow fr : updateFields) {
                setParameter(ps, p++, fr);
            }
            for (String pk : pkColumns) {
                Integer fi = fieldIndexByColumn.get(pk.toUpperCase(Locale.ROOT));
                if (fi == null) {
                    status("Primary key column '" + pk + "' is not in the result");
                    return;
                }
                FieldRow fr = fields.get(fi);
                setParameter(ps, p++, fr);
            }
            int count = ps.executeUpdate();
            shell.status("Updated " + count + " row(s) in " + table.qualifiedName());
            dispose();
        } catch (SQLException e) {
            status("Update failed: " + e.getMessage());
        }
    }

    private void deleteRow() {
        if (!DbUi.confirm(this, "Delete row", "Delete the selected row from " + table.qualifiedName() + "?")) {
            return;
        }
        StringBuilder sql = new StringBuilder("DELETE FROM ").append(qualifiedSql).append(" WHERE ");
        for (int i = 0; i < pkColumns.size(); i++) {
            if (i > 0) {
                sql.append(" AND ");
            }
            sql.append(session.quoteIdentifier(pkColumns.get(i))).append(" = ?");
        }
        try (PreparedStatement ps = session.connection().prepareStatement(sql.toString())) {
            int p = 1;
            for (String pk : pkColumns) {
                Integer fi = fieldIndexByColumn.get(pk.toUpperCase(Locale.ROOT));
                if (fi == null) {
                    status("Primary key column '" + pk + "' is not in the result");
                    return;
                }
                setParameter(ps, p++, fields.get(fi));
            }
            int count = ps.executeUpdate();
            shell.status("Deleted " + count + " row(s) from " + table.qualifiedName());
            dispose();
        } catch (SQLException e) {
            status("Delete failed: " + e.getMessage());
        }
    }

    private static void setParameter(PreparedStatement ps, int index, FieldRow fr) throws SQLException {
        if (fr.nullCheck().isSelected()) {
            ps.setNull(index, fr.meta() == null ? Types.VARCHAR : fr.meta().jdbcType());
            return;
        }
        Object value = parseValue(fr.field().getText(), fr.meta());
        if (value == null) {
            ps.setString(index, fr.field().getText());
        } else {
            ps.setObject(index, value);
        }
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

    private void status(String text) {
        statusLabel.setForeground(DbTheme.danger());
        statusLabel.setText(text);
    }
}
