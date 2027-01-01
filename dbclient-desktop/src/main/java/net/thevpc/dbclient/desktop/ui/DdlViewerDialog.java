package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;

/** Read-only DDL viewer with copy and open-in-editor actions. */
public final class DdlViewerDialog extends JDialog {
    public DdlViewerDialog(Window owner, DbShell shell, JdbcSession session, String title, String ddl) {
        super(owner, DbI18n.tr("DDL") + (title == null ? "" : " - " + title), ModalityType.MODELESS);
        String text = ddl == null ? "" : ddl;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel heading = new JLabel(DbI18n.tr("DDL") + (title == null ? "" : " - " + title));
        heading.setFont(DbFonts.ui(Font.BOLD, 16f));
        heading.setForeground(DbTheme.text());
        content.add(heading, BorderLayout.NORTH);

        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        DbUi.styleArea(area, true);
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        scroll.setPreferredSize(new Dimension(760, 360));
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        footer.setOpaque(false);
        footer.add(DbUi.button("Copy", DbIcons.Kind.COPY, "Copy DDL to clipboard", () -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            if (shell != null) {
                shell.status("Copied DDL" + (title == null ? "" : " for " + title));
            }
        }));
        if (shell != null) {
            JButton open = DbUi.button("Open in Editor", DbIcons.Kind.QUERY, "Open DDL in a new SQL editor", () -> {
                shell.openSqlEditor(title == null ? "DDL" : title, text, session);
                dispose();
            });
            footer.add(open);
        }
        footer.add(DbUi.button("Close", null, null, this::dispose));
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(820, 480);
        setMinimumSize(new Dimension(560, 320));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }
}
