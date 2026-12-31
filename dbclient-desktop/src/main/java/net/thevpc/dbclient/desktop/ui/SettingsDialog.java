package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.config.DbConfig;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;

/** Preferences dialog for theme, editor and query defaults. */
public final class SettingsDialog extends JDialog {
    private final DbConfig config;
    private final Runnable onApply;
    private final JComboBox<String> themeCombo = new JComboBox<>(new String[]{"system", "light", "dark"});
    private final JSpinner fontSize = new JSpinner(new SpinnerNumberModel(13, 9, 36, 1));
    private final JSpinner tabSize = new JSpinner(new SpinnerNumberModel(4, 1, 16, 1));
    private final JCheckBox lineWrap = new JCheckBox("Wrap long lines");
    private final JSpinner maxRows = new JSpinner(new SpinnerNumberModel(1000, 10, 1_000_000, 100));
    private final JSpinner timeout = new JSpinner(new SpinnerNumberModel(60, 0, 3600, 5));

    public SettingsDialog(Window owner, DbConfig config, Runnable onApply) {
        super(owner, "Settings", ModalityType.APPLICATION_MODAL);
        this.config = config;
        this.onApply = onApply;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBorder(new EmptyBorder(16, 18, 16, 18));
        content.setBackground(DbTheme.surface());

        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setOpaque(false);
        JLabel title = new JLabel("Settings");
        title.setFont(DbFonts.ui(Font.BOLD, 18f));
        title.setForeground(DbTheme.text());
        header.add(title, BorderLayout.NORTH);
        header.add(DbUi.mutedLabel("Appearance, editor and query execution defaults."), BorderLayout.CENTER);
        content.add(header, BorderLayout.NORTH);

        themeCombo.setSelectedItem(config.theme());
        fontSize.setValue(config.editorFontSize());
        tabSize.setValue(config.editorTabSize());
        lineWrap.setSelected(config.editorLineWrap());
        lineWrap.setOpaque(false);
        lineWrap.setForeground(DbTheme.text());
        maxRows.setValue(config.maxRows());
        timeout.setValue(config.queryTimeoutSeconds());

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 0;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(7, 0, 7, 14);
        add(form, gc, 0, "Theme", themeCombo);
        add(form, gc, 1, "Editor font size", fontSize);
        add(form, gc, 2, "Tab size", tabSize);
        add(form, gc, 3, "Editor", lineWrap);
        add(form, gc, 4, "Maximum result rows", maxRows);
        add(form, gc, 5, "Query timeout (seconds)", timeout);
        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        JButton cancel = DbUi.button("Cancel", null, null, this::dispose);
        JButton save = DbUi.accent(DbUi.button("Apply", DbIcons.Kind.SAVE, "Save settings", this::save));
        footer.add(cancel);
        footer.add(save);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        getRootPane().setDefaultButton(save);
        pack();
        setLocationRelativeTo(owner);
    }

    private static void add(JPanel form, GridBagConstraints gc, int row, String label, java.awt.Component field) {
        gc.gridx = 0;
        gc.gridy = row;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        form.add(DbUi.mutedLabel(label), gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, gc);
    }

    private void save() {
        config.theme((String) themeCombo.getSelectedItem());
        config.editorFontSize((Integer) fontSize.getValue());
        config.editorTabSize((Integer) tabSize.getValue());
        config.editorLineWrap(lineWrap.isSelected());
        config.maxRows((Integer) maxRows.getValue());
        config.queryTimeoutSeconds((Integer) timeout.getValue());
        if (onApply != null) {
            onApply.run();
        }
        dispose();
    }
}
