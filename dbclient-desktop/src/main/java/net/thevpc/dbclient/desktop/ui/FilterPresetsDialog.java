package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.config.DbConfig;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.util.List;

/** Manages saved named result-grid filter presets. */
public final class FilterPresetsDialog extends JDialog {
    private final DbConfig config;
    private final DefaultListModel<String> namesModel = new DefaultListModel<>();
    private final JList<String> namesList = new JList<>(namesModel);
    private final JTextArea detailArea = new JTextArea(4, 40);
    private final JLabel status = DbUi.mutedLabel(" ");

    public FilterPresetsDialog(Window owner, DbConfig config) {
        super(owner, DbI18n.tr("Filter Presets"), ModalityType.MODELESS);
        this.config = config;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Filter Presets"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(10, 0));
        center.setOpaque(false);
        namesList.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        JScrollPane listScroll = new JScrollPane(namesList);
        listScroll.setPreferredSize(new Dimension(220, 220));
        listScroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        center.add(listScroll, BorderLayout.WEST);
        detailArea.setEditable(false);
        DbUi.styleArea(detailArea, false);
        JScrollPane detailScroll = new JScrollPane(detailArea);
        detailScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(DbTheme.border()), DbI18n.tr("Filter")));
        center.add(detailScroll, BorderLayout.CENTER);
        content.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.smallButton("Remove", DbIcons.Kind.DELETE, "Delete selected preset", this::removeSelected));
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        setSize(640, 360);
        setMinimumSize(new Dimension(520, 280));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        namesList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        refresh();
    }

    private void refresh() {
        namesModel.clear();
        for (DbConfig.FilterPreset p : config.filterPresets()) {
            namesModel.addElement(p.name());
        }
        detailArea.setText("");
        if (namesModel.isEmpty()) {
            status.setForeground(DbTheme.textMuted());
            status.setText(DbI18n.tr("No saved filter presets"));
        } else {
            namesList.setSelectedIndex(0);
        }
    }

    private void showSelected() {
        String name = namesList.getSelectedValue();
        if (name == null) {
            detailArea.setText("");
            return;
        }
        for (DbConfig.FilterPreset p : config.filterPresets()) {
            if (p.name().equals(name)) {
                detailArea.setText(p.filter());
                status.setForeground(DbTheme.textMuted());
                status.setText(DbI18n.tr("Select a preset"));
                return;
            }
        }
    }

    private void removeSelected() {
        String name = namesList.getSelectedValue();
        if (name == null) {
            status.setForeground(DbTheme.warning());
            status.setText(DbI18n.tr("Select a preset"));
            return;
        }
        config.removeFilterPreset(name);
        refresh();
        status.setForeground(DbTheme.success());
        status.setText("Removed preset: " + name);
    }
}
