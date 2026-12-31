package net.thevpc.dbclient.desktop.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/** Drawn 16-unit vector icons; no external image assets are required. */
public final class DbIcons {
    public enum Kind {
        DATABASE, PLUG, PLAY, STOP, PLUS, TABLE, VIEW, COLUMN, KEY, FOLDER, FOLDER_OPEN, REFRESH,
        SETTINGS, SEARCH, EXPORT, HISTORY, CLOSE, SUN, MOON, FORMAT, COMMIT, ROLLBACK, COPY, FILTER,
        WARNING, CHECK, INFO, CONNECTION, CONNECT, DISCONNECT, EDIT, DELETE, FILE, SAVE, HOME, CHEVRON_RIGHT,
        CHEVRON_DOWN, CODE, THEME, PLUGIN, WINDOW, ROWS, OPEN, QUERY
    }

    private DbIcons() {
    }

    public static Icon of(Kind kind) {
        return of(kind, 16, null);
    }

    public static Icon of(Kind kind, int size) {
        return of(kind, size, null);
    }

    public static Icon of(Kind kind, int size, Color color) {
        return new Glyph(kind, size, color);
    }

    public static Icon byKey(String key, int size) {
        return of(parseKey(key), size, null);
    }

    public static Icon byKey(String key) {
        return byKey(key, 16);
    }

    public static Kind parseKey(String key) {
        if (key == null) {
            return Kind.FILE;
        }
        try {
            return Kind.valueOf(key.trim().toUpperCase(java.util.Locale.ROOT).replace('-', '_'));
        } catch (RuntimeException e) {
            return switch (key.toLowerCase(java.util.Locale.ROOT)) {
                case "db", "database", "connection" -> Kind.DATABASE;
                case "connect" -> Kind.CONNECTION;
                case "disconnect" -> Kind.DISCONNECT;
                case "plugin", "plugins" -> Kind.PLUGIN;
                case "table" -> Kind.TABLE;
                case "view" -> Kind.VIEW;
                case "column", "columns" -> Kind.COLUMN;
                case "key", "primary-key" -> Kind.KEY;
                case "folder" -> Kind.FOLDER;
                case "folder-open" -> Kind.FOLDER_OPEN;
                case "refresh" -> Kind.REFRESH;
                case "settings", "preferences" -> Kind.SETTINGS;
                case "search" -> Kind.SEARCH;
                case "export" -> Kind.EXPORT;
                case "history" -> Kind.HISTORY;
                case "close" -> Kind.CLOSE;
                case "play", "run" -> Kind.PLAY;
                case "stop", "cancel" -> Kind.STOP;
                case "plus", "add", "new" -> Kind.PLUS;
                case "sun", "light" -> Kind.SUN;
                case "moon", "dark" -> Kind.MOON;
                case "format" -> Kind.FORMAT;
                case "commit" -> Kind.COMMIT;
                case "rollback" -> Kind.ROLLBACK;
                case "copy" -> Kind.COPY;
                case "filter" -> Kind.FILTER;
                case "warning" -> Kind.WARNING;
                case "check", "ok" -> Kind.CHECK;
                case "info" -> Kind.INFO;
                case "edit" -> Kind.EDIT;
                case "delete", "trash" -> Kind.DELETE;
                case "file", "sql" -> Kind.FILE;
                case "save" -> Kind.SAVE;
                case "home", "welcome" -> Kind.HOME;
                case "chevron-right" -> Kind.CHEVRON_RIGHT;
                case "chevron-down" -> Kind.CHEVRON_DOWN;
                case "code", "query" -> Kind.QUERY;
                case "theme" -> Kind.THEME;
                default -> Kind.FILE;
            };
        }
    }

    public static void paint(Graphics g, Kind kind, int x, int y, int size, Color color) {
        if (g == null || kind == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            float scale = size / 16f;
            g2.translate(x, y);
            g2.scale(scale, scale);
            g2.setColor(color == null ? DbTheme.textMuted() : color);
            g2.setStroke(new BasicStroke(Math.max(0.8f, 1.45f / Math.max(0.6f, scale)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            draw(g2, kind);
        } finally {
            g2.dispose();
        }
    }

    private static void draw(Graphics2D g, Kind k) {
        switch (k) {
            case DATABASE -> {
                g.draw(new Ellipse2D.Float(2.5f, 2.5f, 11f, 3.6f));
                g.draw(new Line2D.Float(2.5f, 4.3f, 2.5f, 11.7f));
                g.draw(new Line2D.Float(13.5f, 4.3f, 13.5f, 11.7f));
                g.draw(new Arc2D.Float(2.5f, 5.9f, 11f, 3.6f, 180, 180, Arc2D.OPEN));
                g.draw(new Arc2D.Float(2.5f, 9.9f, 11f, 3.6f, 180, 180, Arc2D.OPEN));
            }
            case CONNECTION, CONNECT -> {
                g.draw(new OvalNode(2f, 2f));
                g.draw(new OvalNode(10.5f, 10.5f));
                g.draw(new Line2D.Float(5.4f, 5.4f, 10.2f, 10.2f));
                g.fill(new Ellipse2D.Float(6.9f, 6.9f, 2.2f, 2.2f));
            }
            case DISCONNECT -> {
                g.draw(new Arc2D.Float(3f, 2f, 10f, 10f, 45, 270, Arc2D.OPEN));
                g.draw(new Line2D.Float(8f, 1.5f, 8f, 7f));
            }
            case PLUG, PLUGIN -> {
                g.draw(new RoundRectangle2D.Float(4f, 4f, 8f, 8f, 2f, 2f));
                g.draw(new Line2D.Float(6f, 4f, 6f, 1.8f));
                g.draw(new Line2D.Float(10f, 4f, 10f, 1.8f));
                g.draw(new Line2D.Float(6f, 12f, 6f, 14.2f));
                g.draw(new Line2D.Float(10f, 12f, 10f, 14.2f));
                g.draw(new Line2D.Float(4f, 7f, 1.8f, 7f));
                g.draw(new Line2D.Float(12f, 9f, 14.2f, 9f));
            }
            case PLAY -> {
                Path2D p = new Path2D.Float();
                p.moveTo(4.5f, 2.5f);
                p.lineTo(13f, 8f);
                p.lineTo(4.5f, 13.5f);
                p.closePath();
                g.fill(p);
            }
            case STOP -> g.fill(new RoundRectangle2D.Float(3.5f, 3.5f, 9f, 9f, 2f, 2f));
            case PLUS -> {
                g.draw(new Line2D.Float(8f, 3f, 8f, 13f));
                g.draw(new Line2D.Float(3f, 8f, 13f, 8f));
            }
            case TABLE -> {
                g.draw(new RoundRectangle2D.Float(2f, 3f, 12f, 10f, 2f, 2f));
                g.draw(new Line2D.Float(2f, 6.5f, 14f, 6.5f));
                g.draw(new Line2D.Float(6f, 6.5f, 6f, 13f));
            }
            case VIEW -> {
                g.draw(new RoundRectangle2D.Float(2f, 4f, 12f, 8f, 2f, 2f));
                g.draw(new Line2D.Float(5f, 8f, 11f, 8f));
                g.draw(new Line2D.Float(8f, 5.5f, 8f, 10.5f));
            }
            case COLUMN -> {
                g.draw(new RoundRectangle2D.Float(4f, 2.5f, 8f, 11f, 2f, 2f));
                g.draw(new Line2D.Float(6.5f, 6f, 9.5f, 6f));
                g.draw(new Line2D.Float(6.5f, 8.5f, 9.5f, 8.5f));
                g.draw(new Line2D.Float(6.5f, 11f, 8.5f, 11f));
            }
            case KEY -> {
                g.draw(new Ellipse2D.Float(2.5f, 4f, 6f, 6f));
                g.draw(new Line2D.Float(8f, 8f, 14f, 8f));
                g.draw(new Line2D.Float(11.5f, 8f, 11.5f, 11f));
                g.draw(new Line2D.Float(13.5f, 8f, 13.5f, 10.5f));
            }
            case FOLDER, FOLDER_OPEN -> {
                Path2D p = new Path2D.Float();
                p.moveTo(2f, 4f);
                p.lineTo(6.5f, 4f);
                p.lineTo(8f, 5.6f);
                p.lineTo(13.5f, 5.6f);
                if (k == Kind.FOLDER) {
                    p.lineTo(13.5f, 13f);
                    p.lineTo(2f, 13f);
                } else {
                    p.lineTo(12.5f, 13f);
                    p.lineTo(14f, 7f);
                    p.lineTo(4f, 7f);
                    p.lineTo(2f, 13f);
                }
                p.closePath();
                g.draw(p);
            }
            case REFRESH -> {
                g.draw(new Arc2D.Float(2.5f, 2.5f, 11f, 11f, 35, 285, Arc2D.OPEN));
                Path2D p = new Path2D.Float();
                p.moveTo(11.8f, 2f);
                p.lineTo(13.5f, 5.2f);
                p.lineTo(10f, 5.5f);
                g.draw(p);
            }
            case SETTINGS, THEME -> {
                g.draw(new Ellipse2D.Float(5f, 5f, 6f, 6f));
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    float x1 = 8 + (float) Math.cos(a) * 4.3f;
                    float y1 = 8 + (float) Math.sin(a) * 4.3f;
                    float x2 = 8 + (float) Math.cos(a) * 6.2f;
                    float y2 = 8 + (float) Math.sin(a) * 6.2f;
                    g.draw(new Line2D.Float(x1, y1, x2, y2));
                }
            }
            case SEARCH -> {
                g.draw(new Ellipse2D.Float(2.5f, 2.5f, 8f, 8f));
                g.draw(new Line2D.Float(9.2f, 9.2f, 13.8f, 13.8f));
            }
            case EXPORT -> {
                g.draw(new Line2D.Float(8f, 2.5f, 8f, 10f));
                g.draw(new Line2D.Float(5f, 7.5f, 8f, 10.5f));
                g.draw(new Line2D.Float(11f, 7.5f, 8f, 10.5f));
                g.draw(new Path2D.Float() {{
                    moveTo(2.5f, 11f); lineTo(2.5f, 13.5f); lineTo(13.5f, 13.5f); lineTo(13.5f, 11f);
                }});
            }
            case HISTORY -> {
                g.draw(new Arc2D.Float(2.5f, 2.5f, 11f, 11f, 45, 300, Arc2D.OPEN));
                g.draw(new Line2D.Float(8f, 4.8f, 8f, 8.4f));
                g.draw(new Line2D.Float(8f, 8.4f, 10.6f, 9.8f));
            }
            case CLOSE -> {
                g.draw(new Line2D.Float(4f, 4f, 12f, 12f));
                g.draw(new Line2D.Float(12f, 4f, 4f, 12f));
            }
            case SUN -> {
                g.draw(new Ellipse2D.Float(5f, 5f, 6f, 6f));
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    g.draw(new Line2D.Float(8 + (float) Math.cos(a) * 4.4f, 8 + (float) Math.sin(a) * 4.4f,
                            8 + (float) Math.cos(a) * 6.4f, 8 + (float) Math.sin(a) * 6.4f));
                }
            }
            case MOON -> {
                Path2D p = new Path2D.Float();
                p.moveTo(10.5f, 2.5f);
                p.curveTo(5f, 3.5f, 4f, 11f, 11.5f, 13.5f);
                p.curveTo(6f, 13f, 2.5f, 9.5f, 4.2f, 5.6f);
                p.curveTo(5.2f, 3.7f, 7.6f, 2.8f, 10.5f, 2.5f);
                p.closePath();
                g.draw(p);
            }
            case FORMAT -> {
                g.draw(new Line2D.Float(3f, 4f, 13f, 4f));
                g.draw(new Line2D.Float(5f, 8f, 11f, 8f));
                g.draw(new Line2D.Float(3f, 12f, 13f, 12f));
            }
            case COMMIT -> {
                g.draw(new Ellipse2D.Float(2.5f, 2.5f, 11f, 11f));
                g.draw(new Path2D.Float() {{
                    moveTo(5f, 8.2f); lineTo(7.2f, 10.4f); lineTo(11.2f, 5.8f);
                }});
            }
            case ROLLBACK -> {
                g.draw(new Ellipse2D.Float(2.5f, 2.5f, 11f, 11f));
                g.draw(new Line2D.Float(5.5f, 5.5f, 10.5f, 10.5f));
                g.draw(new Line2D.Float(10.5f, 5.5f, 5.5f, 10.5f));
            }
            case COPY -> {
                g.draw(new RoundRectangle2D.Float(5f, 5f, 8.5f, 8.5f, 1.5f, 1.5f));
                g.draw(new Path2D.Float() {{
                    moveTo(3f, 10.5f); lineTo(2.5f, 10.5f); lineTo(2.5f, 2.5f);
                    lineTo(10.5f, 2.5f); lineTo(10.5f, 3f);
                }});
            }
            case FILTER -> {
                Path2D p = new Path2D.Float();
                p.moveTo(2.5f, 3.5f); p.lineTo(13.5f, 3.5f); p.lineTo(9.2f, 8.5f);
                p.lineTo(9.2f, 13f); p.lineTo(6.8f, 11.8f); p.lineTo(6.8f, 8.5f); p.closePath();
                g.draw(p);
            }
            case WARNING -> {
                Path2D p = new Path2D.Float();
                p.moveTo(8f, 2.3f); p.lineTo(14f, 13.2f); p.lineTo(2f, 13.2f); p.closePath();
                g.draw(p);
                g.draw(new Line2D.Float(8f, 6f, 8f, 9.5f));
                g.fill(new Ellipse2D.Float(7.3f, 10.7f, 1.4f, 1.4f));
            }
            case CHECK -> {
                g.draw(new Path2D.Float() {{
                    moveTo(3f, 8.4f); lineTo(6.5f, 11.8f); lineTo(13f, 4.5f);
                }});
            }
            case INFO -> {
                g.draw(new Ellipse2D.Float(2.5f, 2.5f, 11f, 11f));
                g.draw(new Line2D.Float(8f, 7f, 8f, 11f));
                g.fill(new Ellipse2D.Float(7.3f, 4.4f, 1.4f, 1.4f));
            }
            case EDIT -> {
                Path2D p = new Path2D.Float();
                p.moveTo(2.5f, 13.5f); p.lineTo(3.2f, 10.3f); p.lineTo(11f, 2.5f);
                p.lineTo(13.5f, 5f); p.lineTo(5.7f, 12.8f); p.closePath();
                g.draw(p);
                g.draw(new Line2D.Float(9.5f, 4f, 12f, 6.5f));
            }
            case DELETE -> {
                g.draw(new Line2D.Float(3f, 4.5f, 13f, 4.5f));
                g.draw(new Path2D.Float() {{
                    moveTo(6f, 4.5f); lineTo(6.5f, 2.5f); lineTo(9.5f, 2.5f);
                    lineTo(10f, 4.5f);
                }});
                g.draw(new Path2D.Float() {{
                    moveTo(4.5f, 4.5f); lineTo(5.2f, 13.5f); lineTo(10.8f, 13.5f);
                    lineTo(11.5f, 4.5f);
                }});
            }
            case FILE -> {
                Path2D p = new Path2D.Float();
                p.moveTo(3.5f, 2f); p.lineTo(9.5f, 2f); p.lineTo(13f, 5.5f); p.lineTo(13f, 14f);
                p.lineTo(3.5f, 14f); p.closePath();
                g.draw(p);
                g.draw(new Line2D.Float(9.5f, 2f, 9.5f, 5.5f));
                g.draw(new Line2D.Float(9.5f, 5.5f, 13f, 5.5f));
                g.draw(new Line2D.Float(5.5f, 8.5f, 10.5f, 8.5f));
                g.draw(new Line2D.Float(5.5f, 11f, 9f, 11f));
            }
            case SAVE -> {
                g.draw(new Path2D.Float() {{
                    moveTo(2.5f, 2.5f); lineTo(11.5f, 2.5f); lineTo(13.5f, 4.5f);
                    lineTo(13.5f, 13.5f); lineTo(2.5f, 13.5f); closePath();
                }});
                g.draw(new RoundRectangle2D.Float(5f, 2.5f, 6f, 4f, 1f, 1f));
                g.draw(new RoundRectangle2D.Float(4.5f, 8.5f, 7f, 5f, 1f, 1f));
            }
            case HOME -> {
                g.draw(new Path2D.Float() {{
                    moveTo(2f, 8f); lineTo(8f, 2.5f); lineTo(14f, 8f);
                }});
                g.draw(new Path2D.Float() {{
                    moveTo(4f, 7f); lineTo(4f, 13.5f); lineTo(12f, 13.5f);
                    lineTo(12f, 7f);
                }});
                g.draw(new RoundRectangle2D.Float(6.8f, 9.5f, 2.6f, 4f, 0.5f, 0.5f));
            }
            case CHEVRON_RIGHT -> g.draw(new Path2D.Float() {{
                moveTo(6f, 3.5f); lineTo(10.5f, 8f); lineTo(6f, 12.5f);
            }});
            case CHEVRON_DOWN -> g.draw(new Path2D.Float() {{
                moveTo(3.5f, 6f); lineTo(8f, 10.5f); lineTo(12.5f, 6f);
            }});
            case CODE, QUERY -> {
                g.draw(new Path2D.Float() {{
                    moveTo(5.5f, 4.5f); lineTo(2f, 8f); lineTo(5.5f, 11.5f);
                }});
                g.draw(new Path2D.Float() {{
                    moveTo(10.5f, 4.5f); lineTo(14f, 8f); lineTo(10.5f, 11.5f);
                }});
                g.draw(new Line2D.Float(9f, 3f, 7f, 13f));
            }
            case ROWS, OPEN, WINDOW -> {
                g.draw(new RoundRectangle2D.Float(2f, 2.5f, 12f, 11f, 2f, 2f));
                g.draw(new Line2D.Float(2f, 5.5f, 14f, 5.5f));
                g.draw(new Line2D.Float(5.5f, 8f, 10.5f, 8f));
                g.draw(new Line2D.Float(5.5f, 10.5f, 9f, 10.5f));
            }
        }
    }

    private static final class OvalNode extends java.awt.geom.Ellipse2D.Float {
        OvalNode(float x, float y) {
            super(x, y, 3.5f, 3.5f);
        }
    }

    private static final class Glyph implements Icon {
        private final Kind kind;
        private final int size;
        private final Color color;

        private Glyph(Kind kind, int size, Color color) {
            this.kind = kind;
            this.size = Math.max(8, size);
            this.color = color;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            paint(g, kind, x, y, size, color);
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }
}
