package net.thevpc.dbclient.desktop.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.Window;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Single visual vocabulary of dbclient: Graphite (dark) and Paper (light) palettes resolved once
 * for the installed look-and-feel. Components ask for semantic roles, never literal hues.
 */
public final class DbTheme {
    public static final String SYSTEM = "system";
    public static final String LIGHT = "light";
    public static final String DARK = "dark";
    public static final String CONTRAST = "contrast";

    public record Palette(
            Color canvas, Color surface, Color surfaceRaised, Color surfaceSunken,
            Color border, Color borderStrong, Color text, Color textMuted, Color textFaint,
            Color accent, Color accentHover, Color accentPressed, Color accentSoft, Color onAccent,
            Color success, Color warning, Color danger, Color info, Color selection, Color rowAlt) {
    }

    private static final Palette GRAPHITE = new Palette(
            c(0x0B, 0x10, 0x20), c(0x11, 0x18, 0x27), c(0x16, 0x20, 0x33), c(0x08, 0x0D, 0x18),
            c(0x24, 0x30, 0x44), c(0x33, 0x41, 0x55), c(0xE6, 0xED, 0xF7), c(0x94, 0xA3, 0xB8), c(0x64, 0x74, 0x8B),
            c(0x38, 0xBD, 0xF8), c(0x7D, 0xD3, 0xFC), c(0x0E, 0xA5, 0xE9), c(0x38, 0xBD, 0xF8, 31), c(0x04, 0x12, 0x1C),
            c(0x34, 0xD3, 0x99), c(0xFB, 0xBF, 0x24), c(0xF8, 0x71, 0x71), c(0x60, 0xA5, 0xFA),
            c(0x1A, 0x2A, 0x42), c(0x14, 0x1C, 0x2C));

    private static final Palette PAPER = new Palette(
            c(0xF6, 0xF8, 0xFB), c(0xFF, 0xFF, 0xFF), c(0xF1, 0xF5, 0xF9), c(0xEB, 0xF0, 0xF6),
            c(0xDC, 0xE4, 0xEE), c(0xC4, 0xCF, 0xDD), c(0x0F, 0x17, 0x2A), c(0x5B, 0x6B, 0x81), c(0x8A, 0x99, 0xAD),
            c(0x02, 0x84, 0xC7), c(0x03, 0x69, 0xA1), c(0x07, 0x59, 0x8F), c(0x02, 0x84, 0xC7, 18), c(0xFF, 0xFF, 0xFF),
            c(0x05, 0x96, 0x69), c(0xD9, 0x77, 0x06), c(0xDC, 0x26, 0x26), c(0x25, 0x63, 0xEB),
            c(0xD9, 0xEC, 0xFB), c(0xF6, 0xF9, 0xFC));

    private static final Palette HIGH_CONTRAST = new Palette(
            c(0x00, 0x00, 0x00), c(0x08, 0x08, 0x08), c(0x16, 0x16, 0x16), c(0x00, 0x00, 0x00),
            c(0x80, 0x80, 0x80), c(0xFF, 0xFF, 0x00), c(0xFF, 0xFF, 0xFF), c(0xE6, 0xE6, 0xE6), c(0xBD, 0xBD, 0xBD),
            c(0xFF, 0xFF, 0x00), c(0xFF, 0xFF, 0x66), c(0xCC, 0xCC, 0x00), c(0x33, 0x33, 0x00), c(0x00, 0x00, 0x00),
            c(0x00, 0xFF, 0x7F), c(0xFF, 0xD7, 0x00), c(0xFF, 0x44, 0x44), c(0x00, 0xFF, 0xFF),
            c(0x00, 0x5A, 0x9E), c(0x10, 0x10, 0x10));

    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile String currentPreference = SYSTEM;
    private static volatile Palette active = PAPER;
    private static volatile boolean dark = false;
    private static volatile float fontScale = 1f;

    private DbTheme() {
    }

    private static Color c(int r, int g, int b) {
        return new Color(r, g, b);
    }

    private static Color c(int r, int g, int b, int a) {
        return new Color(r, g, b, a);
    }

    public static void apply(String preference) {
        apply(preference, 0f, null);
    }

    public static void apply(String preference, Window window) {
        apply(preference, 0f, window);
    }

    public static void apply(String preference, float requestedScale, Window window) {
        String pref = preference == null || preference.isBlank() ? SYSTEM : preference.trim().toLowerCase(Locale.ROOT);
        fontScale = requestedScale <= 0 ? detectSystemScale() : Math.max(0.75f, Math.min(3f, requestedScale));
        boolean contrast = pref.equals(CONTRAST);
        String resolved = pref;
        if (pref.equals(SYSTEM)) {
            resolved = systemPrefersDark() ? DARK : LIGHT;
        } else if (!pref.equals(LIGHT) && !pref.equals(DARK) && !contrast) {
            resolved = pref.contains("dark") || pref.contains("darcula") ? DARK : LIGHT;
        }
        boolean wantDark = contrast || resolved.equals(DARK);
        DbFonts.install();
        FlatLaf.setPreferredFontFamily(DbFonts.UI);
        FlatLaf.setPreferredMonospacedFontFamily(DbFonts.MONO);
        if (contrast) {
            FlatDarkLaf.setup();
            active = HIGH_CONTRAST;
        } else if (wantDark) {
            FlatDarkLaf.setup();
            active = GRAPHITE;
        } else {
            FlatLightLaf.setup();
            active = PAPER;
        }
        dark = wantDark;
        installTokens(active);
        currentPreference = pref;
        if (window != null) {
            FlatLaf.updateUI();
        }
        for (Window w : Window.getWindows()) {
            if (window != null) {
                SwingUtilities.updateComponentTreeUI(w);
            }
            refreshFonts(w);
            w.repaint();
        }
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
    }

    public static float detectSystemScale() {
        float s = 1f;
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getDefaultScreenDevice().getDefaultConfiguration();
                s = Math.max(s, (float) gc.getDefaultTransform().getScaleX());
                s = Math.max(s, Toolkit.getDefaultToolkit().getScreenResolution() / 96f);
            }
        } catch (Throwable ignored) {
        }
        return Math.max(1f, Math.min(2.5f, s));
    }

    public static float fontScale() {
        return fontScale;
    }

    public static boolean isDark() {
        return dark;
    }

    public static String preference() {
        return currentPreference;
    }

    public static Palette palette() {
        return active;
    }

    public static void addChangeListener(Runnable listener) {
        if (listener != null) {
            LISTENERS.add(listener);
        }
    }

    public static void removeChangeListener(Runnable listener) {
        LISTENERS.remove(listener);
    }

    public static Color canvas() {
        return active.canvas();
    }

    public static Color surface() {
        return active.surface();
    }

    public static Color surfaceRaised() {
        return active.surfaceRaised();
    }

    public static Color surfaceSunken() {
        return active.surfaceSunken();
    }

    public static Color border() {
        return active.border();
    }

    public static Color borderStrong() {
        return active.borderStrong();
    }

    public static Color text() {
        return active.text();
    }

    public static Color textMuted() {
        return active.textMuted();
    }

    public static Color textFaint() {
        return active.textFaint();
    }

    public static Color accent() {
        return active.accent();
    }

    public static Color accentHover() {
        return active.accentHover();
    }

    public static Color accentPressed() {
        return active.accentPressed();
    }

    public static Color accentSoft() {
        return active.accentSoft();
    }

    public static Color onAccent() {
        return active.onAccent();
    }

    public static Color success() {
        return active.success();
    }

    public static Color warning() {
        return active.warning();
    }

    public static Color danger() {
        return active.danger();
    }

    public static Color info() {
        return active.info();
    }

    public static Color selection() {
        return active.selection();
    }

    public static Color rowAlt() {
        return active.rowAlt();
    }

    public static int scaleInt(float value) {
        return Math.max(1, Math.round(value * fontScale));
    }

    private static void installTokens(Palette p) {
        UIManager.put("defaultFont", DbFonts.ui(0, 13f * fontScale));
        put("Panel.background", p.surface());
        put("Panel.foreground", p.text());
        put("Viewport.background", p.surface());
        put("ScrollPane.background", p.surface());
        put("ScrollPane.borderColor", p.border());
        put("Table.background", p.surface());
        put("Table.foreground", p.text());
        put("Table.alternateRowColor", p.rowAlt());
        put("Table.selectionBackground", p.selection());
        put("Table.selectionForeground", p.text());
        put("Table.gridColor", p.border());
        put("TableHeader.background", p.surfaceRaised());
        put("TableHeader.foreground", p.textMuted());
        put("TableHeader.separatorColor", p.border());
        put("List.background", p.surface());
        put("List.foreground", p.text());
        put("List.selectionBackground", p.selection());
        put("List.selectionForeground", p.text());
        put("Tree.background", p.surface());
        put("Tree.foreground", p.text());
        put("Tree.selectionBackground", p.selection());
        put("Tree.selectionForeground", p.text());
        put("Tree.lineColor", p.border());
        put("Tree.paintLines", false);
        put("TextField.background", p.surface());
        put("TextField.foreground", p.text());
        put("TextField.borderColor", p.border());
        put("TextField.focusedBorderColor", p.accent());
        put("PasswordField.background", p.surface());
        put("PasswordField.foreground", p.text());
        put("TextArea.background", p.surface());
        put("TextArea.foreground", p.text());
        put("EditorPane.background", p.surface());
        put("EditorPane.foreground", p.text());
        put("Label.foreground", p.text());
        put("Label.disabledForeground", p.textFaint());
        put("TabbedPane.background", p.canvas());
        put("TabbedPane.foreground", p.text());
        put("TabbedPane.selectedBackground", p.surface());
        put("TabbedPane.selectedForeground", p.text());
        put("TabbedPane.underlineColor", p.accent());
        put("TabbedPane.inactiveUnderlineColor", p.border());
        put("TabbedPane.focusColor", p.accent());
        put("TabbedPane.hoverColor", p.surfaceRaised());
        put("TabbedPane.tabHeight", 34);
        put("TabbedPane.showTabSeparators", true);
        put("TabbedPane.tabSeparatorsFullHeight", true);
        put("Component.borderColor", p.border());
        put("Component.disabledBorderColor", p.border());
        put("Component.focusColor", p.accent());
        put("Button.background", p.surfaceRaised());
        put("Button.foreground", p.text());
        put("Button.hoverBackground", p.surfaceSunken());
        put("Button.hoverForeground", p.text());
        put("Button.pressedBackground", p.border());
        put("Button.pressedForeground", p.text());
        put("Button.disabledBackground", p.surface());
        put("Button.disabledText", p.textFaint());
        put("Button.default.background", p.accent());
        put("Button.default.foreground", p.onAccent());
        put("Button.default.hoverBackground", p.accentHover());
        put("Button.default.hoverForeground", p.onAccent());
        put("Button.default.pressedBackground", p.accentPressed());
        put("Button.default.pressedForeground", p.onAccent());
        put("ToggleButton.hoverBackground", p.surfaceSunken());
        put("ToggleButton.hoverForeground", p.text());
        put("ToggleButton.selectedForeground", p.text());
        put("ToggleButton.selectedBackground", p.surfaceRaised());
        put("Button.arc", 8);
        put("Component.arc", 8);
        put("TextComponent.arc", 8);
        put("ProgressBar.arc", 8);
        put("ProgressBar.background", p.surfaceSunken());
        put("ProgressBar.foreground", p.accent());
        put("PopupMenu.background", p.surfaceRaised());
        put("PopupMenu.foreground", p.text());
        put("MenuItem.background", p.surfaceRaised());
        put("MenuItem.foreground", p.text());
        put("MenuItem.selectionBackground", p.selection());
        put("MenuItem.selectionForeground", p.text());
        put("MenuBar.background", p.canvas());
        put("MenuBar.foreground", p.text());
        put("Menu.background", p.canvas());
        put("Menu.foreground", p.text());
        put("Menu.selectionBackground", p.selection());
        put("ToolTip.background", p.surfaceRaised());
        put("ToolTip.foreground", p.text());
        put("ToolTip.borderColor", p.border());
        put("ScrollBar.track", p.surface());
        put("ScrollBar.thumb", p.borderStrong());
        put("ScrollBar.hoverThumb", p.textFaint());
        put("ScrollBar.showButtons", false);
        put("ScrollBar.width", 10);
        put("ScrollBar.thumbArc", 999);
        put("SplitPane.background", p.canvas());
        put("SplitPane.dividerSize", 6);
        put("OptionPane.background", p.surface());
        put("OptionPane.messageForeground", p.text());
        put("Spinner.background", p.surface());
        put("ComboBox.background", p.surface());
        put("ComboBox.foreground", p.text());
        put("CheckBox.background", p.surface());
        put("CheckBox.foreground", p.text());
        put("RadioButton.background", p.surface());
        put("RadioButton.foreground", p.text());
        put("ToolBar.background", p.surface());
        put("Separator.foreground", p.border());
    }

    private static void put(String key, Object value) {
        if (value instanceof Color color) {
            UIManager.put(key, new javax.swing.plaf.ColorUIResource(color));
        } else {
            UIManager.put(key, value);
        }
    }

    private static void refreshFonts(Component c) {
        if (c == null) {
            return;
        }
        if (c instanceof javax.swing.JTextArea || c instanceof javax.swing.JTextPane) {
            // editor components manage their own monospaced font
        } else if (c instanceof javax.swing.JComponent jc) {
            if (!(jc instanceof org.fife.ui.rsyntaxtextarea.RSyntaxTextArea)) {
                java.awt.Font f = jc.getFont();
                if (f != null && !f.getFamily().equals(DbFonts.UI)) {
                    jc.setFont(DbFonts.ui(f.getStyle(), 13f * fontScale));
                }
            }
        }
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                refreshFonts(child);
            }
        }
    }

    private static boolean systemPrefersDark() {
        try {
            String gtkTheme = System.getenv("GTK_THEME");
            if (gtkTheme != null && gtkTheme.toLowerCase(Locale.ROOT).contains("dark")) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
