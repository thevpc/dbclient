package net.thevpc.dbclient.desktop.ui;

import java.awt.ComponentOrientation;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Small translation layer keyed by the English UI text itself. Language bundles live in
 * {@code net/thevpc/dbclient/desktop/i18n/messages_<lang>.tsv} and map English -> translation.
 * Missing entries fall back to English, so new UI text is always usable unchanged.
 */
public final class DbI18n {
    public static final List<String> LANGUAGES = List.of("en", "fr", "de", "nl", "ar");
    private static volatile String locale = "en";
    private static final Map<String, Map<String, String>> BUNDLES = new LinkedHashMap<>();

    static {
        for (String lang : LANGUAGES) {
            if (!lang.equals("en")) {
                BUNDLES.put(lang, load(lang));
            }
        }
    }

    private DbI18n() {
    }

    public static void setLocale(String lang) {
        String l = normalize(lang);
        locale = l;
    }

    public static String locale() {
        return locale;
    }

    public static String normalize(String lang) {
        String v = lang == null ? "" : lang.trim().toLowerCase(Locale.ROOT);
        if (v.startsWith("fr")) {
            return "fr";
        }
        if (v.startsWith("de")) {
            return "de";
        }
        if (v.startsWith("nl")) {
            return "nl";
        }
        if (v.startsWith("ar")) {
            return "ar";
        }
        return "en";
    }

    public static boolean isRtl() {
        return "ar".equals(locale);
    }

    public static ComponentOrientation orientation() {
        return isRtl() ? ComponentOrientation.RIGHT_TO_LEFT : ComponentOrientation.LEFT_TO_RIGHT;
    }

    public static void applyOrientation(java.awt.Component component) {
        if (component != null) {
            component.applyComponentOrientation(orientation());
        }
    }

    public static String tr(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String l = locale;
        if ("en".equals(l)) {
            return text;
        }
        Map<String, String> map = BUNDLES.get(l);
        if (map == null) {
            return text;
        }
        String v = map.get(text);
        return v == null || v.isEmpty() ? text : v;
    }

    public static String tr(String text, Object... args) {
        String pattern = tr(text);
        try {
            return pattern.contains("%") ? String.format(pattern, args) : pattern;
        } catch (RuntimeException e) {
            return pattern;
        }
    }

    public static Map<String, Map<String, String>> bundles() {
        return BUNDLES;
    }

    private static Map<String, String> load(String lang) {
        Map<String, String> map = new HashMap<>();
        String path = "/net/thevpc/dbclient/desktop/i18n/messages_" + lang + ".tsv";
        try (InputStream in = DbI18n.class.getResourceAsStream(path)) {
            if (in == null) {
                return map;
            }
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    int tab = line.indexOf('\t');
                    if (tab <= 0) {
                        continue;
                    }
                    String key = line.substring(0, tab).replace("\\n", "\n").replace("\\t", "\t");
                    String val = line.substring(tab + 1).replace("\\n", "\n").replace("\\t", "\t");
                    map.put(key, val);
                }
            }
        } catch (Exception ignored) {
        }
        return map;
    }
}
