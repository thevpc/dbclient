package net.thevpc.dbclient.desktop.ui;

import com.formdev.flatlaf.FlatClientProperties;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.io.PrintWriter;
import java.io.StringWriter;

/** Shared small UI builders and dialogs. */
public final class DbUi {
    private DbUi() {
    }

    public static JButton button(String text, DbIcons.Kind icon, String tooltip, Runnable action) {
        JButton b = new JButton(DbI18n.tr(text));
        if (text != null && !text.isBlank()) {
            b.getAccessibleContext().setAccessibleName(DbI18n.tr(text));
        }
        if (icon != null) {
            b.setIcon(DbIcons.of(icon, 16));
            b.setIconTextGap(6);
        }
        if (tooltip != null) {
            b.setToolTipText(tooltip);
        }
        if (action != null) {
            b.addActionListener(e -> action.run());
        }
        b.setMargin(new Insets(5, 11, 5, 11));
        return b;
    }

    public static JButton smallButton(String text, DbIcons.Kind icon, String tooltip, Runnable action) {
        JButton b = button(text, icon, tooltip, action);
        if (icon != null) {
            b.setIcon(DbIcons.of(icon, 14));
            b.setIconTextGap(4);
        }
        b.setMargin(new Insets(3, 7, 3, 7));
        b.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        return b;
    }

    public static JButton iconButton(DbIcons.Kind icon, String tooltip, Runnable action) {
        JButton b = new JButton();
        b.setIcon(DbIcons.of(icon, 16));
        b.setToolTipText(tooltip);
        b.getAccessibleContext().setAccessibleName(tooltip);
        if (action != null) {
            b.addActionListener(e -> action.run());
        }
        b.setMargin(new Insets(5, 7, 5, 7));
        return b;
    }

    public static JButton smallIconButton(DbIcons.Kind icon, String tooltip, Runnable action) {
        JButton b = new JButton();
        b.setIcon(DbIcons.of(icon, 14));
        b.setToolTipText(tooltip);
        b.getAccessibleContext().setAccessibleName(tooltip);
        if (action != null) {
            b.addActionListener(e -> action.run());
        }
        b.setMargin(new Insets(3, 5, 3, 5));
        return b;
    }

    public static JButton accent(JButton button) {
        applyAccent(button);
        return button;
    }

    private static void applyAccent(AbstractButton b) {
        Color accent = DbTheme.accent();
        Color hover = DbTheme.accentHover();
        Color on = DbTheme.onAccent();
        b.setBackground(accent);
        b.setForeground(on);
        b.setOpaque(true);
        b.setBorderPainted(true);
        b.putClientProperty(FlatClientProperties.STYLE,
                "background: " + hex(accent)
                        + "; foreground: " + hex(on)
                        + "; hoverBackground: " + hex(hover)
                        + "; hoverForeground: " + hex(on)
                        + "; pressedBackground: " + hex(DbTheme.accentPressed())
                        + "; pressedForeground: " + hex(on)
                        + "; focusedBackground: " + hex(hover)
                        + "; focusedForeground: " + hex(on));
    }

    public static JLabel label(String text) {
        JLabel l = new JLabel(DbI18n.tr(text == null ? "" : text));
        l.setForeground(DbTheme.text());
        return l;
    }

    public static JLabel mutedLabel(String text) {
        JLabel l = new JLabel(DbI18n.tr(text == null ? "" : text));
        l.setForeground(DbTheme.textMuted());
        return l;
    }

    public static JLabel sectionLabel(String text) {
        JLabel l = new JLabel(DbI18n.tr(text == null ? "" : text).toUpperCase(java.util.Locale.ROOT));
        l.setForeground(DbTheme.textMuted());
        l.setFont(DbFonts.ui(Font.BOLD, 10.5f));
        return l;
    }

    public static void styleField(JComponent component, String placeholder) {
        if (placeholder != null) {
            component.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, DbI18n.tr(placeholder));
        }
    }

    public static void styleArea(JTextArea area, boolean mono) {
        area.setFont(mono ? DbFonts.mono(Font.PLAIN, 13f) : DbFonts.ui(Font.PLAIN, 13f));
        area.setForeground(DbTheme.text());
        area.setBackground(DbTheme.surface());
        area.setCaretColor(DbTheme.accent());
        area.setSelectionColor(DbTheme.selection());
        area.setSelectedTextColor(DbTheme.text());
        area.setBorder(new EmptyBorder(6, 8, 6, 8));
    }

    public static Color connectionColor(String tag) {
        if (tag == null) {
            return DbTheme.accent();
        }
        return switch (tag.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "green" -> DbTheme.success();
            case "amber", "orange", "yellow" -> DbTheme.warning();
            case "red" -> DbTheme.danger();
            case "purple", "violet" -> new Color(0x8B5CF6);
            default -> DbTheme.info();
        };
    }

    public static RoundedPanel card() {
        return new RoundedPanel(DbTheme.surface(), DbTheme.border(), 12);
    }

    public static RoundedPanel roundedPanel(Color bg, Color border, int arc) {
        return new RoundedPanel(bg, border, arc);
    }

    public static void enableEscapeClose(javax.swing.JDialog dialog) {
        if (dialog == null) {
            return;
        }
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    public static void showError(Component parent, String title, Throwable t) {
        String message = t == null ? "" : (t.getMessage() == null ? t.toString() : t.getMessage());
        StringBuilder details = new StringBuilder(message);
        if (t != null) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            details.append("\n\n").append(sw);
        }
        showDetails(parent, title, details.toString(), true);
    }

    public static void showError(Component parent, String title, String message) {
        showDetails(parent, title, message, true);
    }

    public static void showInfo(Component parent, String title, String message) {
        showDetails(parent, title, message, false);
    }

    private static void showDetails(Component parent, String title, String message, boolean error) {
        JTextArea area = new JTextArea(message == null ? "" : message);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        styleArea(area, true);
        JScrollPane scroll = new JScrollPane(area);
        scroll.setPreferredSize(new Dimension(620, Math.min(360, 150 + (message == null ? 0 : message.length() / 2))));
        JOptionPane.showMessageDialog(parent, scroll, DbI18n.tr(title),
                error ? JOptionPane.ERROR_MESSAGE : JOptionPane.INFORMATION_MESSAGE);
    }

    public static boolean confirm(Component parent, String title, String message) {
        return JOptionPane.showConfirmDialog(parent, DbI18n.tr(message), DbI18n.tr(title),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION;
    }

    public static String formatDuration(long ms) {
        if (ms < 1000) {
            return ms + " ms";
        }
        return String.format(java.util.Locale.ROOT, "%.2f s", ms / 1000.0);
    }

    public static String hex(Color c) {
        return String.format("#%06x", c.getRGB() & 0xFFFFFF);
    }

    public static Component glue() {
        return Box.createHorizontalGlue();
    }

    public static final class RoundedPanel extends JPanel {
        private final Color bg;
        private final Color border;
        private final int arc;

        public RoundedPanel(Color bg, Color border, int arc) {
            this.bg = bg;
            this.border = border;
            this.arc = arc;
            setOpaque(false);
            setLayout(new BorderLayout());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                if (border != null) {
                    g2.setColor(border);
                    g2.setStroke(new BasicStroke(1f));
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                }
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
}
