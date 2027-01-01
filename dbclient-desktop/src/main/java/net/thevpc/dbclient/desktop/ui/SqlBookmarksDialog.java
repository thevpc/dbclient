package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.config.DbConfig;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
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

/** Manager for stored SQL bookmarks (snippets/templates). */
public final class SqlBookmarksDialog extends JDialog {
    private final DbConfig config;
    private final DefaultListModel<String> namesModel = new DefaultListModel<>();
    private final JList<String> namesList = new JList<>(namesModel);
    private final JTextField nameField = new JTextField(18);
    private final JTextArea sqlArea = new JTextArea(8, 42);
    private final JLabel status = DbUi.mutedLabel(" ");

    public SqlBookmarksDialog(Window owner, DbConfig config) {
        super(owner, DbI18n.tr("SQL Bookmarks"), ModalityType.MODELESS);
        this.config = config;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("SQL Bookmarks"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(10, 0));
        center.setOpaque(false);
        namesList.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        JScrollPane listScroll = new JScrollPane(namesList);
        listScroll.setPreferredSize(new Dimension(180, 240));
        center.add(listScroll, BorderLayout.WEST);

        JPanel editor = new JPanel(new BorderLayout(0, 6));
        editor.setOpaque(false);
        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(2, 0, 2, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.gridx = 0;
        gc.gridy = 0;
        fields.add(DbUi.mutedLabel("Name"), gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        fields.add(nameField, gc);
        editor.add(fields, BorderLayout.NORTH);
        DbUi.styleArea(sqlArea, true);
        JScrollPane sqlScroll = new JScrollPane(sqlArea);
        sqlScroll.setBorder(javax.swing.BorderFactory.createLineBorder(DbTheme.border()));
        editor.add(sqlScroll, BorderLayout.CENTER);
        center.add(editor, BorderLayout.CENTER);
        content.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("New", DbIcons.Kind.PLUS, "Clear editor for a new bookmark", () -> {
            namesList.clearSelection();
            nameField.setText("");
            sqlArea.setText("");
            nameField.requestFocusInWindow();
        }));
        buttons.add(DbUi.button("Save Bookmark", DbIcons.Kind.SAVE, "Save/update bookmark", this::saveBookmark));
        buttons.add(DbUi.button("Remove", DbIcons.Kind.DELETE, "Remove selected bookmark", this::removeBookmark));
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(760, 460);
        setMinimumSize(new Dimension(580, 340));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        namesList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                String name = namesList.getSelectedValue();
                if (name != null) {
                    for (DbConfig.SqlBookmark b : config.sqlBookmarks()) {
                        if (b.name().equals(name)) {
                            nameField.setText(b.name());
                            sqlArea.setText(b.sql());
                            break;
                        }
                    }
                }
            }
        });
        refresh();
    }

    private void refresh() {
        namesModel.clear();
        for (DbConfig.SqlBookmark b : config.sqlBookmarks()) {
            namesModel.addElement(b.name());
        }
    }

    private void saveBookmark() {
        String name = nameField.getText().trim();
        String sql = sqlArea.getText();
        if (name.isEmpty() || sql == null || sql.isBlank()) {
            status.setForeground(DbTheme.danger());
            status.setText("Name and SQL are required");
            return;
        }
        config.addSqlBookmark(name, sql);
        refresh();
        namesList.setSelectedValue(name, true);
        status.setForeground(DbTheme.success());
        status.setText("Saved '" + name + "'");
    }

    private void removeBookmark() {
        String name = namesList.getSelectedValue();
        if (name == null) {
            status.setForeground(DbTheme.warning());
            status.setText("Select a bookmark to remove");
            return;
        }
        config.removeSqlBookmark(name);
        refresh();
        nameField.setText("");
        sqlArea.setText("");
        status.setForeground(DbTheme.success());
        status.setText("Removed '" + name + "'");
    }
}
