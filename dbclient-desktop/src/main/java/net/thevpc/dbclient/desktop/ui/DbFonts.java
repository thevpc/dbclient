package net.thevpc.dbclient.desktop.ui;

import com.formdev.flatlaf.fonts.inter.FlatInterFont;
import com.formdev.flatlaf.fonts.jetbrains_mono.FlatJetBrainsMonoFont;
import com.formdev.flatlaf.util.FontUtils;

import java.awt.Font;

/** Bundled UI and monospaced typefaces (Inter + JetBrains Mono) with platform fallback. */
public final class DbFonts {
    public static final String UI = FlatInterFont.FAMILY;
    public static final String MONO = FlatJetBrainsMonoFont.FAMILY;
    private static volatile boolean installed;

    private DbFonts() {
    }

    public static void install() {
        if (installed) {
            return;
        }
        synchronized (DbFonts.class) {
            if (installed) {
                return;
            }
            try {
                FlatInterFont.installLazy();
                FlatJetBrainsMonoFont.installLazy();
                FontUtils.loadFontFamily(UI);
                FontUtils.loadFontFamily(MONO);
            } catch (Throwable ignored) {
            }
            installed = true;
        }
    }

    public static Font ui(int style, float size) {
        return composite(UI, style, size);
    }

    public static Font mono(int style, float size) {
        return composite(MONO, style, size);
    }

    private static Font composite(String family, int style, float size) {
        install();
        try {
            return FontUtils.getCompositeFont(family, style, 12).deriveFont(Math.max(1f, size));
        } catch (Throwable ignored) {
            return new Font(Font.MONOSPACED, style, Math.max(1, Math.round(size)));
        }
    }
}
