package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.ResultColumn;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;

/** Dialog to show or hide result grid columns without re-running the query. */
public final class ColumnVisibilityDialog extends JDialog {
    private final List<JCheckBox> boxes = new ArrayList<>();
    private boolean[] result;

    public ColumnVisibilityDialog(Window owner, List<ResultColumn> columns, boolean[] visible) {
        super(owner, DbI18n.tr("Show/Hide Columns"), ModalityType.APPLICATION_MODAL);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Show/Hide Columns"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel list = new JPanel();
        list.setLayout(new javax.swing.BoxLayout(list, javax.swing.BoxLayout.Y_AXIS));
        list.setBackground(DbTheme.surface());
        int n = columns == null ? 0 : columns.size();
        for (int i = 0; i < n; i++) {
            ResultColumn c = columns.get(i);
            String label = c.label() + (c.displayType() == null || c.displayType().isBlank()
                    ? "" : "   (" + c.displayType() + ")");
            JCheckBox box = new JCheckBox(label, visible == null || i >= visible.length || visible[i]);
            box.setOpaque(false);
            box.setForeground(DbTheme.text());
            boxes.add(box);
            list.add(box);
        }
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        scroll.setPreferredSize(new Dimension(360, 280));
        content.add(scroll, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        left.add(DbUi.smallButton("Show all", DbIcons.Kind.CHECK, "Show all columns", () -> setAll(true)));
        left.add(DbUi.smallButton("Hide all", DbIcons.Kind.CLOSE, "Hide all columns", () -> setAll(false)));
        buttons.add(left, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        right.add(DbUi.button("Cancel", null, null, () -> {
            result = null;
            dispose();
        }));
        right.add(DbUi.accent(DbUi.button("Apply", DbIcons.Kind.CHECK, "Apply column visibility", this::apply)));
        buttons.add(right, BorderLayout.EAST);
        content.add(buttons, BorderLayout.SOUTH);

        setContentPane(content);
        setSize(460, 400);
        setMinimumSize(new Dimension(360, 260));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void setAll(boolean value) {
        for (JCheckBox box : boxes) {
            box.setSelected(value);
        }
    }

    private void apply() {
        result = new boolean[boxes.size()];
        for (int i = 0; i < boxes.size(); i++) {
            result[i] = boxes.get(i).isSelected();
        }
        dispose();
    }

    public boolean[] open() {
        setVisible(true);
        return result;
    }
}
