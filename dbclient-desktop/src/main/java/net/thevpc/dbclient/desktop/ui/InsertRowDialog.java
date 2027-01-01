package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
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
import java.util.List;
import java.util.Map;

/** Insert a new row into a table using all of its metadata columns. */
public final class InsertRowDialog extends JDialog {
    private record FieldRow(TableColumn meta, JTextField field, JCheckBox nullCheck, JCheckBox useDefaultCheck,
                            JCheckBox omitCheck) {
    }

    private final DbShell shell;
    private final JdbcSession session;
    private final TableInfo table;
    private final String qualifiedSql;
    private final Map<String, Object> initialValues;
    private final List<FieldRow> fields = new ArrayList<>();
    private final JLabel statusLabel = DbUi.mutedLabel(" ");

    public InsertRowDialog(Window owner, DbShell shell, JdbcSession session, TableInfo table) {
        this(owner, shell, session, table, Map.of());
    }

    public InsertRowDialog(Window owner, DbShell shell, JdbcSession session, TableInfo table,
                           Map<String, Object> initialValues) {
        super(owner, DbI18n.tr("Insert Row"), ModalityType.APPLICATION_MODAL);
        this.shell = shell;
        this.session = session;
        this.table = table;
        this.initialValues = initialValues == null ? Map.of() : new java.util.LinkedHashMap<>(initialValues);
        this.qualifiedSql = (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
        setLayout(new BorderLayout());
        buildUi();
        pack();
        setMinimumSize(new Dimension(660, 420));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void buildUi() {
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(16, 18, 12, 18));
        content.setBackground(DbTheme.surface());
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = new JLabel("Insert row into " + table.qualifiedName());
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        header.add(title, BorderLayout.NORTH);
        header.add(DbUi.mutedLabel("Leave auto-generated / default columns marked as default."), BorderLayout.SOUTH);
        content.add(header, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 0, 4, 8);
        gc.anchor = GridBagConstraints.WEST;
        int row = 0;
        for (TableColumn c : session.columns(table.catalog(), table.schema(), table.name())) {
            JTextField field = new JTextField(22);
            JCheckBox nullCheck = new JCheckBox(DbI18n.tr("NULL"));
            nullCheck.setOpaque(false);
            nullCheck.setForeground(DbTheme.textMuted());
            JCheckBox useDefault = new JCheckBox(DbI18n.tr("Default"));
            useDefault.setOpaque(false);
            useDefault.setForeground(DbTheme.textMuted());
            boolean auto = c.autoIncrement();
            boolean hasDefault = c.defaultValue() != null && !c.defaultValue().isBlank();
            useDefault.setSelected(auto || hasDefault);
            JCheckBox omit = new JCheckBox(DbI18n.tr("Omit column"));
            omit.setOpaque(false);
            omit.setForeground(DbTheme.textMuted());
            Object initialValue = lookupInitial(c.name());
            if (!auto && hasInitial(c.name())) {
                if (initialValue == null) {
                    if (c.nullable()) {
                        useDefault.setSelected(false);
                        nullCheck.setSelected(true);
                    }
                } else {
                    useDefault.setSelected(false);
                    nullCheck.setSelected(false);
                    field.setText(ResultTablePanel.valueText(initialValue));
                }
            }
            field.setEnabled(!useDefault.isSelected() && !nullCheck.isSelected());
            nullCheck.setEnabled(!useDefault.isSelected());
            if (useDefault.isSelected()) {
                field.setEnabled(false);
                nullCheck.setEnabled(false);
            }
            useDefault.addActionListener(e -> {
                boolean def = useDefault.isSelected();
                field.setEnabled(!def && !nullCheck.isSelected() && !omit.isSelected());
                nullCheck.setEnabled(!def && !omit.isSelected());
                omit.setEnabled(!def);
            });
            nullCheck.addActionListener(e -> field.setEnabled(!nullCheck.isSelected() && !useDefault.isSelected() && !omit.isSelected()));
            omit.addActionListener(e -> {
                boolean om = omit.isSelected();
                field.setEnabled(!om && !useDefault.isSelected() && !nullCheck.isSelected());
                nullCheck.setEnabled(!om && !useDefault.isSelected());
                useDefault.setEnabled(!om);
            });
            FieldRow fr = new FieldRow(c, field, nullCheck, useDefault, omit);
            fields.add(fr);

            gc.gridx = 0;
            gc.gridy = row;
            gc.weightx = 0;
            gc.fill = GridBagConstraints.NONE;
            form.add(DbUi.mutedLabel(c.name() + (c.primaryKey() ? " (PK)" : "")
                    + "  " + (c.typeName() == null ? "" : c.typeName())), gc);
            gc.gridx = 1;
            gc.weightx = 1;
            gc.fill = GridBagConstraints.HORIZONTAL;
            form.add(field, gc);
            gc.gridx = 2;
            gc.weightx = 0;
            gc.fill = GridBagConstraints.NONE;
            form.add(nullCheck, gc);
            gc.gridx = 3;
            form.add(useDefault, gc);
            gc.gridx = 4;
            form.add(omit, gc);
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
        JButton cancel = DbUi.button("Cancel", null, null, this::dispose);
        JButton insert = DbUi.accent(DbUi.button("Insert", DbIcons.Kind.PLUS, "Insert the new row", this::insertRow));
        buttons.add(cancel);
        buttons.add(insert);
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(insert);
    }

    private boolean hasInitial(String columnName) {
        for (String key : initialValues.keySet()) {
            if (key != null && key.equalsIgnoreCase(columnName)) {
                return true;
            }
        }
        return false;
    }

    private Object lookupInitial(String columnName) {
        for (Map.Entry<String, Object> e : initialValues.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(columnName)) {
                return e.getValue();
            }
        }
        return null;
    }

    private void insertRow() {
        List<FieldRow> included = new ArrayList<>();
        for (FieldRow fr : fields) {
            if (!fr.useDefaultCheck().isSelected() && !fr.omitCheck().isSelected()) {
                included.add(fr);
            }
        }
        String sql;
        if (included.isEmpty()) {
            sql = "INSERT INTO " + qualifiedSql + " DEFAULT VALUES";
        } else {
            StringBuilder sb = new StringBuilder("INSERT INTO ").append(qualifiedSql).append(" (");
            for (int i = 0; i < included.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(session.quoteIdentifier(included.get(i).meta().name()));
            }
            sb.append(") VALUES (");
            for (int i = 0; i < included.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append('?');
            }
            sb.append(')');
            sql = sb.toString();
        }
        try (PreparedStatement ps = session.connection().prepareStatement(sql)) {
            int p = 1;
            for (FieldRow fr : included) {
                if (fr.nullCheck().isSelected()) {
                    ps.setNull(p++, fr.meta().jdbcType());
                } else {
                    String text = fr.field().getText();
                    Object value = parseValue(text, fr.meta());
                    if (value == null) {
                        ps.setString(p++, text);
                    } else {
                        ps.setObject(p++, value);
                    }
                }
            }
            int count = ps.executeUpdate();
            shell.status("Inserted row into " + table.qualifiedName() + " (" + count + " affected)");
            dispose();
        } catch (SQLException e) {
            statusLabel.setForeground(DbTheme.danger());
            statusLabel.setText("Insert failed: " + e.getMessage());
        }
    }

    private static Object parseValue(String raw, TableColumn meta) {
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
}
