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
import java.awt.GridLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;

/** Preferences dialog for theme, editor and query defaults. */
public final class SettingsDialog extends JDialog {
    private final DbConfig config;
    private final Runnable onApply;
    private final JComboBox<String> themeCombo = new JComboBox<>(new String[]{"system", "light", "dark", "contrast"});
    private final JComboBox<String> localeCombo = new JComboBox<>(new String[]{"en", "fr", "de", "nl", "ar"});
    private final JComboBox<String> resultLayoutCombo = new JComboBox<>(new String[]{"bottom", "right", "tabs"});
    private final JSpinner fontSize = new JSpinner(new SpinnerNumberModel(13, 9, 36, 1));
    private final JSpinner tabSize = new JSpinner(new SpinnerNumberModel(4, 1, 16, 1));
    private final JCheckBox lineWrap = new JCheckBox(DbI18n.tr("Wrap long lines"));
    private final JCheckBox restoreTabs = new JCheckBox(DbI18n.tr("Restore open SQL tabs on startup"));
    private final JCheckBox restoreConnections = new JCheckBox(DbI18n.tr("Reconnect open connections on startup"));
    private final JCheckBox confirmDestructive = new JCheckBox(DbI18n.tr("Confirm destructive SQL statements"));
    private final JCheckBox connectionPooling = new JCheckBox(DbI18n.tr("Reuse pooled JDBC connections"));
    private final JSpinner poolSize = new JSpinner(new SpinnerNumberModel(4, 1, 32, 1));
    private final JSpinner maxRows = new JSpinner(new SpinnerNumberModel(1000, 10, 1_000_000, 100));
    private final JSpinner timeout = new JSpinner(new SpinnerNumberModel(60, 0, 3600, 5));

    public SettingsDialog(Window owner, DbConfig config, Runnable onApply) {
        super(owner, DbI18n.tr("Settings"), ModalityType.APPLICATION_MODAL);
        this.config = config;
        this.onApply = onApply;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBorder(new EmptyBorder(16, 18, 16, 18));
        content.setBackground(DbTheme.surface());

        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setOpaque(false);
        JLabel title = new JLabel(DbI18n.tr("Settings"));
        title.setFont(DbFonts.ui(Font.BOLD, 18f));
        title.setForeground(DbTheme.text());
        header.add(title, BorderLayout.NORTH);
        header.add(DbUi.mutedLabel("Appearance, editor and query execution defaults."), BorderLayout.CENTER);
        content.add(header, BorderLayout.NORTH);

        themeCombo.setSelectedItem(config.theme());
        localeCombo.setSelectedItem(config.locale());
        resultLayoutCombo.setSelectedItem(config.resultLayout());
        fontSize.setValue(config.editorFontSize());
        tabSize.setValue(config.editorTabSize());
        lineWrap.setSelected(config.editorLineWrap());
        lineWrap.setOpaque(false);
        lineWrap.setForeground(DbTheme.text());
        restoreTabs.setSelected(config.restoreTabs());
        restoreTabs.setOpaque(false);
        restoreTabs.setForeground(DbTheme.text());
        restoreConnections.setSelected(config.restoreConnections());
        restoreConnections.setOpaque(false);
        restoreConnections.setForeground(DbTheme.text());
        confirmDestructive.setSelected(config.confirmDestructive());
        confirmDestructive.setOpaque(false);
        confirmDestructive.setForeground(DbTheme.text());
        connectionPooling.setSelected(config.connectionPooling());
        connectionPooling.setOpaque(false);
        connectionPooling.setForeground(DbTheme.text());
        poolSize.setValue(config.connectionPoolSize());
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
        add(form, gc, 1, "Language", localeCombo);
        add(form, gc, 20, "Result layout", resultLayoutCombo);
        add(form, gc, 2, "Editor font size", fontSize);
        add(form, gc, 3, "Tab size", tabSize);
        add(form, gc, 4, "Editor", lineWrap);
        JPanel workspacePanel = new JPanel(new GridLayout(2, 1));
        workspacePanel.setOpaque(false);
        workspacePanel.add(restoreTabs);
        workspacePanel.add(restoreConnections);
        add(form, gc, 5, "Workspace", workspacePanel);
        add(form, gc, 6, "Security", confirmDestructive);
        JPanel poolPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        poolPanel.setOpaque(false);
        poolPanel.add(connectionPooling);
        poolPanel.add(DbUi.mutedLabel("max idle per connection"));
        poolPanel.add(poolSize);
        add(form, gc, 9, "Connection pool", poolPanel);
        add(form, gc, 7, "Maximum result rows", maxRows);
        add(form, gc, 8, "Query timeout (seconds)", timeout);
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
        DbUi.enableEscapeClose(this);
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
        String oldLocale = config.locale();
        config.theme((String) themeCombo.getSelectedItem());
        config.locale((String) localeCombo.getSelectedItem());
        config.resultLayout((String) resultLayoutCombo.getSelectedItem());
        config.editorFontSize((Integer) fontSize.getValue());
        config.editorTabSize((Integer) tabSize.getValue());
        config.editorLineWrap(lineWrap.isSelected());
        config.restoreTabs(restoreTabs.isSelected());
        config.restoreConnections(restoreConnections.isSelected());
        config.confirmDestructive(confirmDestructive.isSelected());
        config.connectionPooling(connectionPooling.isSelected());
        config.connectionPoolSize((Integer) poolSize.getValue());
        config.maxRows((Integer) maxRows.getValue());
        config.queryTimeoutSeconds((Integer) timeout.getValue());
        if (onApply != null) {
            onApply.run();
        }
        boolean localeChanged = !oldLocale.equals(config.locale());
        dispose();
        if (localeChanged) {
            javax.swing.JOptionPane.showMessageDialog(null,
                    DbI18n.tr("Language saved. Restart dbclient to apply the new language."),
                    DbI18n.tr("Language"), javax.swing.JOptionPane.INFORMATION_MESSAGE);
        }
    }
}
