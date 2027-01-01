package net.thevpc.dbclient.desktop.ui;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Prompts values for named SQL variables (:name / ${name}) before execution. */
public final class SqlParametersDialog extends JDialog {
    private final Map<String, JTextField> fields = new LinkedHashMap<>();
    private Map<String, String> result;

    public SqlParametersDialog(Window owner, List<String> names, Map<String, String> previous) {
        super(owner, DbI18n.tr("SQL Parameters"), ModalityType.APPLICATION_MODAL);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("SQL Parameters"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(5, 0, 5, 8);
        gc.anchor = GridBagConstraints.WEST;
        int row = 0;
        for (String name : names) {
            JTextField f = new JTextField(26);
            if (previous != null && previous.get(name) != null) {
                f.setText(previous.get(name));
            }
            fields.put(name, f);
            gc.gridx = 0;
            gc.gridy = row;
            gc.weightx = 0;
            gc.fill = GridBagConstraints.NONE;
            form.add(DbUi.mutedLabel(":" + name), gc);
            gc.gridx = 1;
            gc.weighty = 0;
            gc.weightx = 1;
            gc.fill = GridBagConstraints.HORIZONTAL;
            form.add(f, gc);
            row++;
        }
        content.add(form, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton cancel = DbUi.button("Cancel", null, null, this::dispose);
        JButton run = DbUi.accent(DbUi.button("Run", DbIcons.Kind.PLAY, "Run with these values", this::accept));
        buttons.add(cancel);
        buttons.add(run);
        content.add(buttons, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(run);
        setMinimumSize(new Dimension(420, 180));
        pack();
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private void accept() {
        result = new LinkedHashMap<>();
        for (Map.Entry<String, JTextField> e : fields.entrySet()) {
            result.put(e.getKey(), e.getValue().getText());
        }
        dispose();
    }

    public Map<String, String> open() {
        setVisible(true);
        return result;
    }
}
