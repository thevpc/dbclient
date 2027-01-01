package net.thevpc.dbclient.desktop.ui;

import javax.swing.BorderFactory;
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

/** Read-only preview of a parameterized SQL statement after variable substitution. */
public final class SqlPreviewDialog extends JDialog {
    public SqlPreviewDialog(Window owner, String sql, Runnable onRun) {
        super(owner, DbI18n.tr("Parameterized SQL Preview"), ModalityType.APPLICATION_MODAL);
        String text = sql == null ? "" : sql;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 12, 16));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Parameterized SQL Preview"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        DbUi.styleArea(area, true);
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        scroll.setPreferredSize(new Dimension(680, 280));
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        footer.setOpaque(false);
        footer.add(DbUi.button("Copy", DbIcons.Kind.COPY, "Copy substituted SQL", () -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        }));
        footer.add(DbUi.button("Close", null, null, this::dispose));
        if (onRun != null) {
            footer.add(DbUi.accent(DbUi.button("Run", DbIcons.Kind.PLAY, "Execute the substituted SQL", () -> {
                dispose();
                onRun.run();
            })));
        }
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(740, 420);
        setMinimumSize(new Dimension(520, 300));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }
}
