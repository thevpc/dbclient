package net.thevpc.dbclient.desktop.ui;

import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementFormatter;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.elem.NElementWriter;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** Enhanced cell viewer: Text, Hex, JSON pretty and Image tabs. */
public final class ValueViewerDialog extends JDialog {
    private final JTabbedPane tabs = new JTabbedPane();
    private final String plainText;
    private final String hexText;

    public ValueViewerDialog(Window owner, String columnName, Object value) {
        super(owner, columnName == null ? "Cell" : columnName, ModalityType.MODELESS);
        String text;
        byte[] bytes = null;
        if (value == null) {
            text = "NULL";
        } else if (value instanceof byte[] b) {
            bytes = b;
            text = new String(b, StandardCharsets.UTF_8);
        } else {
            text = String.valueOf(value);
        }
        this.plainText = text;
        this.hexText = bytes == null ? hexOf(text.getBytes(StandardCharsets.UTF_8)) : hexOf(bytes);
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setBorder(new EmptyBorder(10, 10, 10, 10));
        content.setBackground(DbTheme.surface());

        JTextArea textArea = area(text);
        tabs.addTab("Text", new JScrollPane(textArea));
        if (bytes != null) {
            tabs.addTab("Hex", new JScrollPane(area(hexText)));
            BufferedImage img = null;
            try {
                img = ImageIO.read(new ByteArrayInputStream(bytes));
            } catch (Exception ignored) {
            }
            if (img != null) {
                int maxW = 520;
                int maxH = 420;
                double scale = Math.min(1.0, Math.min((double) maxW / img.getWidth(), (double) maxH / img.getHeight()));
                int w = Math.max(1, (int) Math.round(img.getWidth() * scale));
                int h = Math.max(1, (int) Math.round(img.getHeight() * scale));
                Image scaled = img.getScaledInstance(w, h, Image.SCALE_SMOOTH);
                JLabel imageLabel = new JLabel(new ImageIcon(scaled));
                imageLabel.setHorizontalAlignment(JLabel.CENTER);
                JPanel imgPanel = new JPanel(new BorderLayout());
                imgPanel.setBackground(DbTheme.surfaceSunken());
                imgPanel.add(imageLabel, BorderLayout.CENTER);
                tabs.addTab("Image", new JScrollPane(imgPanel));
            }
        }
        String trimmed = text.stripLeading();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            try {
                NElement el = NElementReader.ofJson().read(text);
                String pretty = NElementWriter.ofJson()
                        .formatter(NElementFormatter.ofPretty())
                        .formatPlain(el);
                tabs.addTab("JSON", new JScrollPane(area(pretty)));
            } catch (Throwable ignored) {
            }
        }
        content.add(tabs, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Copy", DbIcons.Kind.COPY, "Copy value", this::copyCurrent));
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        content.add(buttons, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(new Dimension(780, 520));
        setMinimumSize(new Dimension(520, 320));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
    }

    private JTextArea area(String text) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(DbFonts.mono(Font.PLAIN, 12.5f));
        area.setForeground(DbTheme.text());
        area.setBackground(DbTheme.surfaceSunken());
        area.setBorder(new EmptyBorder(6, 8, 6, 8));
        return area;
    }

    private void copyCurrent() {
        int idx = tabs.getSelectedIndex();
        String text = plainText;
        if (idx >= 0) {
            String title = tabs.getTitleAt(idx);
            if ("Hex".equals(title)) {
                text = hexText;
            } else {
                java.awt.Component c = tabs.getComponentAt(idx);
                if (c instanceof JScrollPane sp && sp.getViewport().getView() instanceof JTextArea ta) {
                    text = ta.getText();
                }
            }
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text == null ? "" : text), null);
    }

    private static String hexOf(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (int off = 0; off < bytes.length; off += 16) {
            sb.append(String.format("%08X  ", off));
            StringBuilder ascii = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                if (off + i < bytes.length) {
                    int b = bytes[off + i] & 0xFF;
                    sb.append(String.format("%02X ", b));
                    ascii.append(b >= 32 && b < 127 ? (char) b : '.');
                } else {
                    sb.append("   ");
                }
                if (i == 7) {
                    sb.append(' ');
                }
            }
            sb.append(" |").append(ascii).append("|\n");
        }
        return sb.toString();
    }
}
