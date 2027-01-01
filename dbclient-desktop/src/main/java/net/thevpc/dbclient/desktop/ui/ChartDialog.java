package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.session.QueryResultSet;
import net.thevpc.dbclient.core.session.ResultChartService;
import net.thevpc.dbclient.core.session.ResultColumn;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Simple bar chart visualization for result columns with PNG export. */
public final class ChartDialog extends JDialog {
    private final QueryResultSet result;
    private final JComboBox<String> labelCombo = new JComboBox<>();
    private final JComboBox<String> valueCombo = new JComboBox<>();
    private final JCheckBox sumCheck = new JCheckBox(DbI18n.tr("Sum duplicate labels"), true);
    private final JSpinner maxBars = new JSpinner(new SpinnerNumberModel(50, 1, 500, 10));
    private final ChartPanel chartPanel = new ChartPanel();
    private final JLabel status = DbUi.mutedLabel(" ");

    public ChartDialog(Window owner, QueryResultSet result) {
        super(owner, DbI18n.tr("Chart Visualization"), ModalityType.MODELESS);
        this.result = result;
        setLayout(new BorderLayout());
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setBorder(new EmptyBorder(12, 14, 10, 14));
        content.setBackground(DbTheme.surface());
        JLabel title = new JLabel(DbI18n.tr("Chart Visualization"));
        title.setFont(DbFonts.ui(Font.BOLD, 17f));
        title.setForeground(DbTheme.text());
        content.add(title, BorderLayout.NORTH);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.setOpaque(false);
        for (ResultColumn c : result.columns()) {
            String label = c.label();
            labelCombo.addItem(label);
            valueCombo.addItem(label);
        }
        if (result.columnCount() > 0) {
            labelCombo.setSelectedIndex(0);
            int numeric = 0;
            for (int i = 0; i < result.columnCount(); i++) {
                if (ResultChartService.looksNumeric(result, i)) {
                    numeric = i;
                    break;
                }
            }
            valueCombo.setSelectedIndex(numeric);
        }
        labelCombo.setPreferredSize(new Dimension(150, 26));
        valueCombo.setPreferredSize(new Dimension(150, 26));
        maxBars.setPreferredSize(new Dimension(70, 26));
        sumCheck.setOpaque(false);
        sumCheck.setForeground(DbTheme.text());
        controls.add(DbUi.mutedLabel("Label column"));
        controls.add(labelCombo);
        controls.add(DbUi.mutedLabel("Value column"));
        controls.add(valueCombo);
        controls.add(sumCheck);
        controls.add(DbUi.mutedLabel("Max bars"));
        controls.add(maxBars);
        content.add(controls, BorderLayout.NORTH);

        chartPanel.setPreferredSize(new Dimension(920, 480));
        content.add(chartPanel, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.add(status, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(DbUi.button("Export PNG…", DbIcons.Kind.EXPORT, "Export chart as PNG", this::exportPng));
        buttons.add(DbUi.button("Close", null, null, this::dispose));
        footer.add(buttons, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(980, 620);
        setMinimumSize(new Dimension(640, 420));
        setLocationRelativeTo(owner);
        DbUi.enableEscapeClose(this);
        labelCombo.addActionListener(e -> refreshChart());
        valueCombo.addActionListener(e -> refreshChart());
        sumCheck.addActionListener(e -> refreshChart());
        maxBars.addChangeListener(e -> refreshChart());
        refreshChart();
    }

    private void refreshChart() {
        int labelCol = labelCombo.getSelectedIndex();
        int valueCol = valueCombo.getSelectedIndex();
        if (labelCol < 0 || valueCol < 0) {
            return;
        }
        int max = (Integer) maxBars.getValue();
        List<ResultChartService.ChartPoint> series = ResultChartService.buildSeries(
                result, labelCol, valueCol, sumCheck.isSelected(), max);
        chartPanel.setSeries(series, labelCombo.getSelectedItem() + " / " + valueCombo.getSelectedItem());
        if (series.isEmpty()) {
            status.setForeground(DbTheme.warning());
            status.setText(DbI18n.tr("No numeric data to chart"));
        } else {
            status.setForeground(DbTheme.textMuted());
            status.setText(series.size() + " " + DbI18n.tr("bars"));
        }
    }

    private void exportPng() {
        javax.swing.JFileChooser chooser = new javax.swing.JFileChooser();
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("PNG image (*.png)", "png"));
        chooser.setSelectedFile(new File("result-chart.png"));
        if (chooser.showSaveDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path target = chooser.getSelectedFile().toPath();
        if (!target.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
            target = target.resolveSibling(target.getFileName() + ".png");
        }
        try {
            BufferedImage img = chartPanel.renderImage(1000, 560);
            ImageIO.write(img, "png", target.toFile());
            status.setForeground(DbTheme.success());
            status.setText(DbI18n.tr("Chart saved to ") + target);
        } catch (Exception e) {
            status.setForeground(DbTheme.danger());
            status.setText(DbI18n.tr("Export chart failed: ") + e.getMessage());
        }
    }

    private final class ChartPanel extends JPanel {
        private List<ResultChartService.ChartPoint> series = List.of();
        private String titleText = "";

        ChartPanel() {
            setBackground(DbTheme.surface());
            setBorder(javax.swing.BorderFactory.createLineBorder(DbTheme.border()));
        }

        void setSeries(List<ResultChartService.ChartPoint> series, String title) {
            this.series = series == null ? List.of() : List.copyOf(series);
            this.titleText = title == null ? "" : title;
            repaint();
        }

        BufferedImage renderImage(int width, int height) {
            BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setColor(DbTheme.surface());
            g.fillRect(0, 0, width, height);
            paintChart(g, width, height);
            g.dispose();
            return img;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            paintChart((Graphics2D) g, getWidth(), getHeight());
        }

        private void paintChart(Graphics2D g, int width, int height) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(DbFonts.ui(Font.BOLD, 13f));
            g.setColor(DbTheme.text());
            g.drawString(titleText, 16, 22);
            if (series.isEmpty()) {
                g.setFont(DbFonts.ui(Font.PLAIN, 13f));
                g.setColor(DbTheme.textMuted());
                g.drawString(DbI18n.tr("No numeric data to chart"), 16, 50);
                return;
            }
            int left = 64;
            int right = 20;
            int top = 40;
            int bottom = 76;
            int plotW = Math.max(40, width - left - right);
            int plotH = Math.max(40, height - top - bottom);
            java.math.BigDecimal max = java.math.BigDecimal.ZERO;
            java.math.BigDecimal min = java.math.BigDecimal.ZERO;
            for (ResultChartService.ChartPoint p : series) {
                if (p.value().compareTo(max) > 0) max = p.value();
                if (p.value().compareTo(min) < 0) min = p.value();
            }
            if (max.compareTo(min) == 0) {
                max = min.add(java.math.BigDecimal.ONE);
            }
            double range = max.subtract(min).doubleValue();
            int zeroY = top + (int) Math.round(plotH * (max.doubleValue() / range));
            zeroY = Math.max(top + 5, Math.min(top + plotH, zeroY));
            g.setColor(DbTheme.border());
            g.setStroke(new BasicStroke(1f));
            g.drawLine(left, top, left, top + plotH);
            g.drawLine(left, top + plotH, left + plotW, top + plotH);
            g.setFont(DbFonts.mono(Font.PLAIN, 10.5f));
            for (int i = 0; i <= 4; i++) {
                int y = top + plotH * i / 4;
                g.setColor(DbTheme.border());
                g.drawLine(left, y, left + plotW, y);
                java.math.BigDecimal v = max.subtract(max.subtract(min)
                        .multiply(java.math.BigDecimal.valueOf(i)).divide(java.math.BigDecimal.valueOf(4), java.math.MathContext.DECIMAL32));
                g.setColor(DbTheme.textFaint());
                String text = v.stripTrailingZeros().toPlainString();
                int tw = g.getFontMetrics().stringWidth(text);
                g.drawString(text, left - tw - 6, y + 4);
            }
            int n = series.size();
            double gap = n > 1 ? Math.min(10, plotW * 0.15 / n) : 10;
            double barW = Math.max(2, (plotW - gap * (n + 1)) / n);
            g.setColor(DbTheme.accent());
            for (int i = 0; i < n; i++) {
                ResultChartService.ChartPoint p = series.get(i);
                int x = left + (int) Math.round(gap + i * (barW + gap));
                double val = p.value().doubleValue();
                int yVal = top + (int) Math.round(plotH * ((max.doubleValue() - val) / range));
                int y0 = zeroY;
                int y1 = Math.max(top, Math.min(top + plotH, yVal));
                int barTop = Math.min(y0, y1);
                int barH = Math.max(2, Math.abs(y0 - y1));
                g.setColor(DbTheme.accent());
                g.fillRoundRect(x, barTop, Math.max(2, (int) Math.round(barW)), barH, 4, 4);
                g.setColor(DbTheme.text());
                g.setFont(DbFonts.ui(Font.PLAIN, 10f));
                java.awt.geom.AffineTransform old = g.getTransform();
                g.translate(x + barW / 2, top + plotH + 14);
                g.rotate(-Math.PI / 4);
                String lbl = p.label();
                if (lbl.length() > 24) {
                    lbl = lbl.substring(0, 23) + "…";
                }
                g.drawString(lbl, 0, 0);
                g.setTransform(old);
            }
        }
    }
}
