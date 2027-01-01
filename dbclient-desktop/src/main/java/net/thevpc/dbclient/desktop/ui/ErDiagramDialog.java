package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.ForeignKeyInfo;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.desktop.api.DbShell;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JToolBar;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Renders a schema ER-style diagram (tables, columns, foreign-key relationships) to the screen or PNG. */
public final class ErDiagramDialog extends JDialog {
    private final DbShell shell;
    private final JdbcSession session;
    private final DiagramPanel diagram = new DiagramPanel();
    private final JLabel status = DbUi.mutedLabel("Loading diagram…");
    private final JScrollPane scroll = new JScrollPane(diagram);
    private double zoom = 1.0;

    private record TableBox(TableInfo table, List<TableColumn> columns, Rectangle bounds) {
    }

    private record Edge(ForeignKeyInfo fk, TableBox source, TableBox target) {
    }

    private record FkRef(TableInfo owner, ForeignKeyInfo fk) {
    }

    public ErDiagramDialog(Window owner, DbShell shell, JdbcSession session) {
        super(owner, DbI18n.tr("ER Diagram") + (session == null ? "" : " - " + session.info().name()),
                ModalityType.MODELESS);
        this.shell = shell;
        this.session = session;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setBorder(new EmptyBorder(10, 12, 10, 12));
        content.setBackground(DbTheme.surface());

        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setOpaque(false);
        JLabel title = new JLabel(DbI18n.tr("ER Diagram")
                + (session == null ? "" : " - " + session.info().name()));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        header.add(title, BorderLayout.NORTH);
        header.add(DbUi.mutedLabel("Tables and relationships"), BorderLayout.CENTER);
        content.add(header, BorderLayout.NORTH);

        JToolBar toolbar = new JToolBar();
        toolbar.setFloatable(false);
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        toolbar.add(DbUi.smallButton("Zoom In", DbIcons.Kind.PLUS, "Zoom in", () -> setZoom(zoom * 1.15)));
        toolbar.add(DbUi.smallButton("Zoom Out", DbIcons.Kind.REFRESH,
                "Zoom out", () -> setZoom(zoom / 1.15)));
        toolbar.add(DbUi.smallButton("Reset", DbIcons.Kind.REFRESH, "Reset zoom", () -> setZoom(1.0)));
        toolbar.add(DbUi.smallButton("Export PNG…", DbIcons.Kind.EXPORT, "Export diagram as PNG", this::exportPng));
        content.add(toolbar, BorderLayout.WEST);

        scroll.setBorder(BorderFactory.createLineBorder(DbTheme.border()));
        scroll.getViewport().setBackground(DbTheme.surface());
        content.add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(1100, 720);
        setMinimumSize(new Dimension(680, 440));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        loadDiagram();
    }

    private void setZoom(double value) {
        zoom = Math.max(0.3, Math.min(3.0, value));
        diagram.setScale(zoom);
        scroll.revalidate();
        scroll.repaint();
        status.setText(Math.round(zoom * 100) + "%  ·  " + diagram.tableCount() + " " + DbI18n.tr("tables")
                + "  ·  " + diagram.edgeCount() + " " + DbI18n.tr("relationships"));
    }

    private void loadDiagram() {
        if (session == null) {
            status.setForeground(DbTheme.danger());
            status.setText(DbI18n.tr("No active connection"));
            return;
        }
        new SwingWorker<Object[], Void>() {
            @Override
            protected Object[] doInBackground() {
                List<TableInfo> tables = session.tables();
                Map<TableInfo, List<TableColumn>> columns = new LinkedHashMap<>();
                List<FkRef> fks = new ArrayList<>();
                for (TableInfo t : tables) {
                    columns.put(t, session.columns(t.catalog(), t.schema(), t.name()));
                    for (ForeignKeyInfo fk : session.foreignKeys(t)) {
                        fks.add(new FkRef(t, fk));
                    }
                }
                return new Object[]{tables, columns, fks};
            }

            @Override
            @SuppressWarnings("unchecked")
            protected void done() {
                try {
                    Object[] data = get();
                    List<TableInfo> tables = (List<TableInfo>) data[0];
                    Map<TableInfo, List<TableColumn>> cols = (Map<TableInfo, List<TableColumn>>) data[1];
                    List<FkRef> fks = (List<FkRef>) data[2];
                    diagram.setModel(tables, cols, fks);
                    setZoom(1.0);
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    status.setForeground(DbTheme.danger());
                    status.setText(DbI18n.tr("ER diagram failed: ")
                            + (cause.getMessage() == null ? cause.toString() : cause.getMessage()));
                }
            }
        }.execute();
    }

    private void exportPng() {
        if (diagram.tableCount() == 0) {
            status.setForeground(DbTheme.warning());
            status.setText(DbI18n.tr("Nothing to export"));
            return;
        }
        JFileChooser chooser = new JFileChooser(shell == null ? null : shell.config().lastDirectory());
        chooser.setFileFilter(new FileNameExtensionFilter("PNG image (*.png)", "png"));
        chooser.setSelectedFile(new java.io.File("schema-er-diagram.png"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path target = chooser.getSelectedFile().toPath();
        if (!target.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
            target = target.resolveSibling(target.getFileName() + ".png");
        }
        try {
            BufferedImage img = diagram.renderImage(1.0);
            ImageIO.write(img, "png", target.toFile());
            status.setForeground(DbTheme.success());
            status.setText(DbI18n.tr("Diagram saved to ") + target);
            if (shell != null) {
                shell.status("Exported ER diagram to " + target);
            }
        } catch (Exception e) {
            status.setForeground(DbTheme.danger());
            status.setText(DbI18n.tr("Export ER diagram failed: ") + e.getMessage());
        }
    }

    private final class DiagramPanel extends JPanel {
        private List<TableBox> boxes = List.of();
        private List<Edge> edges = List.of();
        private int baseWidth = 400;
        private int baseHeight = 300;
        private double scale = 1.0;

        DiagramPanel() {
            setBackground(DbTheme.surface());
        }

        void setModel(List<TableInfo> tables, Map<TableInfo, List<TableColumn>> columns, List<FkRef> fks) {
            boxes = layout(tables, columns);
            edges = buildEdges(fks, boxes);
            int w = 400;
            int h = 300;
            for (TableBox b : boxes) {
                w = Math.max(w, b.bounds().x + b.bounds().width + 40);
                h = Math.max(h, b.bounds().y + b.bounds().height + 40);
            }
            baseWidth = w;
            baseHeight = h;
            setPreferredSize(new Dimension((int) (baseWidth * scale), (int) (baseHeight * scale)));
            revalidate();
            repaint();
            status.setForeground(DbTheme.textMuted());
            status.setText(boxes.size() + " " + DbI18n.tr("tables") + "  ·  " + edges.size() + " " + DbI18n.tr("relationships"));
        }

        int tableCount() {
            return boxes.size();
        }

        int edgeCount() {
            return edges.size();
        }

        void setScale(double scale) {
            this.scale = scale;
            setPreferredSize(new Dimension((int) (baseWidth * scale), (int) (baseHeight * scale)));
            revalidate();
            repaint();
        }

        BufferedImage renderImage(double scale) {
            BufferedImage img = new BufferedImage((int) Math.ceil(baseWidth * scale),
                    (int) Math.ceil(baseHeight * scale), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setColor(DbTheme.surface());
            g.fillRect(0, 0, img.getWidth(), img.getHeight());
            g.scale(scale, scale);
            paintDiagram(g);
            g.dispose();
            return img;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.scale(scale, scale);
            paintDiagram(g2);
            g2.dispose();
        }

        private void paintDiagram(Graphics2D g) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(DbFonts.ui(Font.PLAIN, 12f));
            Color lineColor = DbTheme.info();
            g.setColor(lineColor);
            g.setStroke(new BasicStroke(1.3f));
            for (Edge e : edges) {
                if (e.source() == null || e.target() == null) {
                    continue;
                }
                Rectangle s = e.source().bounds();
                Rectangle t = e.target().bounds();
                Point sc = new Point(s.x + s.width / 2, s.y + s.height / 2);
                Point tc = new Point(t.x + t.width / 2, t.y + t.height / 2);
                Point p1 = edgePoint(s, tc);
                Point p2 = edgePoint(t, sc);
                g.drawLine(p1.x, p1.y, p2.x, p2.y);
                drawArrow(g, p1, p2);
            }
            for (TableBox box : boxes) {
                drawBox(g, box);
            }
        }

        private Point edgePoint(Rectangle r, Point toward) {
            double dx = toward.x - (r.x + r.width / 2.0);
            double dy = toward.y - (r.y + r.height / 2.0);
            if (dx == 0 && dy == 0) {
                return new Point(r.x + r.width / 2, r.y + r.height / 2);
            }
            double sx = dx == 0 ? Double.MAX_VALUE : (r.width / 2.0) / Math.abs(dx);
            double sy = dy == 0 ? Double.MAX_VALUE : (r.height / 2.0) / Math.abs(dy);
            double s = Math.min(sx, sy);
            int x = (int) Math.round(r.x + r.width / 2.0 + dx * s);
            int y = (int) Math.round(r.y + r.height / 2.0 + dy * s);
            return new Point(x, y);
        }

        private void drawArrow(Graphics2D g, Point from, Point to) {
            double angle = Math.atan2(to.y - from.y, to.x - from.x);
            int len = 9;
            int spread = 4;
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(to.x, to.y);
            arrow.lineTo(to.x - len * Math.cos(angle - 0.4), to.y - len * Math.sin(angle - 0.4));
            arrow.lineTo(to.x - len * Math.cos(angle + 0.4), to.y - len * Math.sin(angle + 0.4));
            arrow.closePath();
            g.fill(arrow);
        }

        private void drawBox(Graphics2D g, TableBox box) {
            Rectangle r = box.bounds();
            g.setColor(DbTheme.surfaceRaised());
            g.fillRoundRect(r.x, r.y, r.width, r.height, 10, 10);
            g.setColor(box.table().view() ? DbTheme.info() : DbTheme.accent());
            g.fillRoundRect(r.x, r.y, r.width, 28, 10, 10);
            g.setColor(DbTheme.onAccent());
            g.setFont(DbFonts.ui(Font.BOLD, 12.5f));
            String title = box.table().name();
            if (title.length() > 28) {
                title = title.substring(0, 27) + "…";
            }
            g.drawString(title, r.x + 10, r.y + 19);
            g.setColor(DbTheme.border());
            g.drawRoundRect(r.x, r.y, r.width, r.height, 10, 10);
            g.drawLine(r.x, r.y + 28, r.x + r.width, r.y + 28);
            int y = r.y + 46;
            g.setFont(DbFonts.mono(Font.PLAIN, 11.5f));
            for (TableColumn c : box.columns()) {
                g.setColor(c.primaryKey() ? DbTheme.warning() : DbTheme.text());
                String prefix = c.primaryKey() ? "PK  " : "    ";
                String col = prefix + c.name();
                if (col.length() > 36) {
                    col = col.substring(0, 35) + "…";
                }
                String type = c.typeName() == null ? "" : c.typeName().toLowerCase(Locale.ROOT);
                g.drawString(col, r.x + 10, y);
                if (!type.isBlank()) {
                    g.setColor(DbTheme.textFaint());
                    int tw = g.getFontMetrics().stringWidth(col);
                    g.drawString(type, r.x + 18 + tw, y);
                }
                y += 18;
            }
        }

        private List<TableBox> layout(List<TableInfo> tables, Map<TableInfo, List<TableColumn>> columns) {
            Font boxFont = DbFonts.mono(Font.PLAIN, 11.5f);
            FontMetrics fm = getFontMetrics(boxFont);
            int maxCols = 3;
            List<List<TableInfo>> rows = new ArrayList<>();
            for (int i = 0; i < tables.size(); i += maxCols) {
                rows.add(tables.subList(i, Math.min(tables.size(), i + maxCols)));
            }
            // compute per-row box heights and per-column widths
            int rowCount = rows.size();
            int[][] widths = new int[rowCount][maxCols];
            int[] rowHeights = new int[rowCount];
            for (int r = 0; r < rowCount; r++) {
                for (int c = 0; c < rows.get(r).size(); c++) {
                    TableInfo t = rows.get(r).get(c);
                    List<TableColumn> cols = columns.getOrDefault(t, List.of());
                    int w = Math.max(200, t.name().length() * 9 + 28);
                    for (TableColumn col : cols) {
                        String type = col.typeName() == null ? "" : col.typeName().toLowerCase(Locale.ROOT);
                        w = Math.max(w, 24 + fm.stringWidth((col.primaryKey() ? "PK  " : "    ")
                                + col.name() + "  " + type));
                    }
                    widths[r][c] = Math.min(360, w);
                    rowHeights[r] = Math.max(rowHeights[r], 34 + cols.size() * 18 + 12);
                }
            }
            List<TableBox> out = new ArrayList<>();
            int y = 30;
            int marginX = 30;
            int gapX = 70;
            int gapY = 70;
            int[] colX = new int[maxCols];
            for (int r = 0; r < rowCount; r++) {
                int x = marginX;
                for (int c = 0; c < rows.get(r).size(); c++) {
                    TableInfo t = rows.get(r).get(c);
                    List<TableColumn> cols = columns.getOrDefault(t, List.of());
                    int w = widths[r][c];
                    int h = rowHeights[r];
                    out.add(new TableBox(t, cols, new Rectangle(x, y, w, h)));
                    x += w + gapX;
                }
                y += rowHeights[r] + gapY;
            }
            return out;
        }

        private List<Edge> buildEdges(List<FkRef> fks, List<TableBox> boxes) {
            Map<String, TableBox> byName = new LinkedHashMap<>();
            for (TableBox b : boxes) {
                byName.put(b.table().name().toLowerCase(Locale.ROOT), b);
            }
            List<Edge> out = new ArrayList<>();
            for (FkRef ref : fks) {
                ForeignKeyInfo fk = ref.fk();
                TableBox source = byName.get(ref.owner() == null ? "" : ref.owner().name().toLowerCase(Locale.ROOT));
                TableBox target = byName.get(fk.refTable() == null ? "" : fk.refTable().toLowerCase(Locale.ROOT));
                if (source == null || target == null) {
                    continue;
                }
                out.add(new Edge(fk, source, target));
            }
            return out;
        }
    }
}
