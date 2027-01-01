package net.thevpc.dbclient.desktop;

import java.util.ArrayList;
import java.util.List;

/** Parsed command-line options for the desktop app (testable headlessly). */
public final class DbStartupOptions {
    public String theme;
    public float scale = 0f;
    public String connection;
    public String file;
    public String locale;
    public String positional;
    public boolean help;
    public boolean version;
    public List<String> plugins;

    public static DbStartupOptions parse(String[] args) {
        DbStartupOptions o = new DbStartupOptions();
        if (args == null) {
            return o;
        }
        List<String> pluginList = null;
        for (int i = 0; i < args.length; i++) {
            String a = args[i] == null ? "" : args[i];
            if (a.equals("--help") || a.equals("-h")) {
                o.help = true;
            } else if (a.equals("--version") || a.equals("-v")) {
                o.version = true;
            } else if (a.equals("--theme") && i + 1 < args.length) {
                o.theme = args[++i];
            } else if (a.startsWith("--theme=")) {
                o.theme = a.substring("--theme=".length());
            } else if (a.equals("--scale") && i + 1 < args.length) {
                try {
                    o.scale = Float.parseFloat(args[++i]);
                } catch (RuntimeException ignored) {
                }
            } else if (a.startsWith("--scale=")) {
                try {
                    o.scale = Float.parseFloat(a.substring("--scale=".length()));
                } catch (RuntimeException ignored) {
                }
            } else if (a.equals("--locale") && i + 1 < args.length) {
                o.locale = args[++i];
            } else if (a.startsWith("--locale=")) {
                o.locale = a.substring("--locale=".length());
            } else if ((a.equals("--connection") || a.equals("-c")) && i + 1 < args.length) {
                o.connection = args[++i];
            } else if (a.startsWith("--connection=")) {
                o.connection = a.substring("--connection=".length());
            } else if ((a.equals("--open") || a.equals("-o") || a.equals("--file")) && i + 1 < args.length) {
                o.file = args[++i];
            } else if (a.startsWith("--open=")) {
                o.file = a.substring("--open=".length());
            } else if (a.startsWith("--file=")) {
                o.file = a.substring("--file=".length());
            } else if (a.equals("--plugins") && i + 1 < args.length) {
                pluginList = new ArrayList<>(splitPlugins(args[++i]));
            } else if (a.startsWith("--plugins=")) {
                pluginList = new ArrayList<>(splitPlugins(a.substring("--plugins=".length())));
            } else if (!a.startsWith("-") && o.positional == null) {
                o.positional = a;
            }
        }
        o.plugins = pluginList;
        return o;
    }

    private static List<String> splitPlugins(String value) {
        List<String> out = new ArrayList<>();
        if (value != null) {
            for (String s : value.split("[,;]")) {
                if (!s.isBlank()) {
                    out.add(s.trim());
                }
            }
        }
        return out;
    }
}
