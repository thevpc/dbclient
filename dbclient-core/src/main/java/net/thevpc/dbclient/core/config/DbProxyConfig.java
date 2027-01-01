package net.thevpc.dbclient.core.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Network proxy settings stored as {@code proxy.type}, {@code proxy.host} and {@code proxy.port}
 * inside a connection's extra properties. SOCKS5 is used for direct JDBC connections and for
 * SSH transports; HTTP CONNECT is used for SSH transports.
 */
public record DbProxyConfig(String type, String host, int port) {
    public static final DbProxyConfig NONE = new DbProxyConfig("", "", 0);

    public DbProxyConfig {
        type = type == null ? "" : type.trim().toLowerCase(Locale.ROOT);
        host = host == null ? "" : host.trim();
    }

    public boolean enabled() {
        return (type.equals("socks") || type.equals("socks5") || type.equals("http")) && !host.isBlank() && port > 0;
    }

    public boolean isSocks() {
        return type.equals("socks") || type.equals("socks5");
    }

    public boolean isHttp() {
        return type.equals("http");
    }

    public static DbProxyConfig parse(String extraProperties) {
        if (extraProperties == null || extraProperties.isBlank()) {
            return NONE;
        }
        String type = "";
        String host = "";
        int port = 0;
        for (String entry : extraProperties.split("[;\\n]+")) {
            String e = entry.trim();
            int eq = e.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = e.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String val = e.substring(eq + 1).trim();
            switch (key) {
                case "proxy.type" -> type = val;
                case "proxy.host" -> host = val;
                case "proxy.port" -> {
                    try {
                        port = Integer.parseInt(val);
                    } catch (NumberFormatException ignored) {
                        port = 0;
                    }
                }
                default -> {
                }
            }
        }
        return new DbProxyConfig(type, host, port);
    }

    /** Replaces proxy.* entries in an extra-properties string, preserving all other entries. */
    public static String merge(String extraProperties, String type, String host, int port) {
        List<String> kept = new ArrayList<>();
        if (extraProperties != null && !extraProperties.isBlank()) {
            for (String entry : extraProperties.split("[;\\n]+")) {
                String e = entry.trim();
                if (e.isEmpty()) {
                    continue;
                }
                int eq = e.indexOf('=');
                String key = eq > 0 ? e.substring(0, eq).trim().toLowerCase(Locale.ROOT) : "";
                if (key.equals("proxy.type") || key.equals("proxy.host") || key.equals("proxy.port")) {
                    continue;
                }
                kept.add(e);
            }
        }
        String t = type == null ? "" : type.trim().toLowerCase(Locale.ROOT);
        if ((t.equals("socks") || t.equals("socks5") || t.equals("http"))
                && host != null && !host.isBlank() && port > 0) {
            kept.add("proxy.type=" + (t.equals("socks") ? "socks5" : t));
            kept.add("proxy.host=" + host.trim());
            kept.add("proxy.port=" + port);
        }
        return String.join(";", kept);
    }

    /** Returns the ProxyCommand fragment for OpenSSH nc, or null if not applicable. */
    public String openSshProxyCommand() {
        if (!enabled()) {
            return null;
        }
        if (isSocks()) {
            return "nc -X 5 -x " + host + ":" + port + " %h %p";
        }
        return "nc -X connect -x " + host + ":" + port + " %h %p";
    }
}
