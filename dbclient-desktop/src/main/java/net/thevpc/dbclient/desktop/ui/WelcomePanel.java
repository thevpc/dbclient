package net.thevpc.dbclient.desktop.ui;

import net.thevpc.dbclient.core.DbClientInfo;
import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.core.model.DbConnectionInfo;
import net.thevpc.dbclient.core.model.DbQueryHistoryEntry;
import net.thevpc.dbclient.desktop.DbClientKernel;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/** Landing view shown in the workspace: quick actions, recent connections and query history. */
public final class WelcomePanel extends JPanel {
    private final DbClientKernel kernel;
    private final Runnable newConnectionAction;
    private final Runnable newEditorAction;
    private final java.util.function.Consumer<DbConnectionInfo> connectAction;
    private final java.util.function.BiConsumer<DbQueryHistoryEntry, DbConnectionInfo> historyAction;
    private final JPanel recentConnections = new JPanel();
    private final JPanel recentQueries = new JPanel();

    public WelcomePanel(DbClientKernel kernel,
                        Runnable newConnectionAction,
                        Runnable newEditorAction,
                        java.util.function.Consumer<DbConnectionInfo> connectAction,
                        java.util.function.BiConsumer<DbQueryHistoryEntry, DbConnectionInfo> historyAction) {
        this.kernel = kernel;
        this.newConnectionAction = newConnectionAction;
        this.newEditorAction = newEditorAction;
        this.connectAction = connectAction;
        this.historyAction = historyAction;
        setLayout(new BorderLayout());
        setBackground(DbTheme.canvas());
        setBorder(new EmptyBorder(30, 40, 30, 40));

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setPreferredSize(new Dimension(860, 560));

        JPanel hero = new JPanel(new BorderLayout(18, 0));
        hero.setOpaque(false);
        hero.setAlignmentX(Component.LEFT_ALIGNMENT);
        hero.add(new LogoBadge(), BorderLayout.WEST);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(DbI18n.tr("dbclient"));
        title.setFont(DbFonts.ui(Font.BOLD, 30f));
        title.setForeground(DbTheme.text());
        JLabel subtitle = new JLabel(DbI18n.tr("Modern SQL workbench for any JDBC database"));
        subtitle.setFont(DbFonts.ui(Font.PLAIN, 14f));
        subtitle.setForeground(DbTheme.textMuted());
        JLabel meta = new JLabel("v" + DbClientInfo.VERSION + "  ·  Nuts NAF  ·  Java 25  ·  " + kernel.pluginCount() + " plugins");
        meta.setFont(DbFonts.ui(Font.PLAIN, 11.5f));
        meta.setForeground(DbTheme.textFaint());
        texts.add(title);
        texts.add(Box.createVerticalStrut(4));
        texts.add(subtitle);
        texts.add(Box.createVerticalStrut(8));
        texts.add(meta);
        hero.add(texts, BorderLayout.CENTER);
        column.add(hero);
        column.add(Box.createVerticalStrut(24));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        actions.setOpaque(false);
        actions.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton connect = DbUi.accent(DbUi.button("New Connection", DbIcons.Kind.PLUS, "Create a new JDBC connection", newConnectionAction));
        JButton editor = DbUi.button("New SQL Editor", DbIcons.Kind.QUERY, "Open a blank SQL editor tab", newEditorAction);
        actions.add(connect);
        actions.add(editor);
        column.add(actions);
        column.add(Box.createVerticalStrut(24));

        JPanel cards = new JPanel(new java.awt.GridLayout(1, 2, 18, 0));
        cards.setOpaque(false);
        cards.setAlignmentX(Component.LEFT_ALIGNMENT);
        cards.setMaximumSize(new Dimension(Integer.MAX_VALUE, 400));
        cards.add(buildCard("Recent connections", DbIcons.Kind.DATABASE, recentConnections));
        cards.add(buildCard("Query history", DbIcons.Kind.HISTORY, recentQueries));
        column.add(cards);
        column.add(Box.createVerticalGlue());

        center.add(column);
        add(center, BorderLayout.CENTER);
        refresh();
        DbTheme.addChangeListener(this::refresh);
    }

    private JPanel buildCard(String title, DbIcons.Kind icon, JPanel content) {
        DbUi.RoundedPanel card = DbUi.card();
        card.setBorder(new EmptyBorder(14, 16, 14, 16));
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        head.setOpaque(false);
        JLabel iconLabel = new JLabel(DbIcons.of(icon, 15, DbTheme.accent()));
        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(DbFonts.ui(Font.BOLD, 13f));
        titleLabel.setForeground(DbTheme.text());
        head.add(iconLabel);
        head.add(titleLabel);
        card.add(head, BorderLayout.NORTH);

        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    public void refresh() {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(this::refresh);
            return;
        }
        recentConnections.removeAll();
        recentQueries.removeAll();
        List<DbConnectionInfo> connections = kernel.config().connections();
        if (connections.isEmpty()) {
            recentConnections.add(emptyLabel("No saved connections yet"));
        } else {
            int shown = 0;
            for (DbConnectionInfo c : connections) {
                if (shown++ >= 8) {
                    break;
                }
                recentConnections.add(linkRow(DbIcons.Kind.DATABASE, c.displayLabel(),
                        c.driverId() + " · " + c.routeLabel() + " · " + c.url(), () -> connectAction.accept(c)));
                recentConnections.add(Box.createVerticalStrut(4));
            }
        }
        List<DbQueryHistoryEntry> history = kernel.config().history();
        if (history.isEmpty()) {
            recentQueries.add(emptyLabel("Executed queries will appear here"));
        } else {
            int shown = 0;
            for (DbQueryHistoryEntry h : history) {
                if (shown++ >= 8) {
                    break;
                }
                DbConnectionInfo c = findConnection(connections, h.connectionName());
                String subtitle = (h.success() ? "OK" : "Failed") + " · " + DbUi.formatDuration(h.durationMs());
                recentQueries.add(linkRow(DbIcons.Kind.QUERY, h.summary(), subtitle, () -> historyAction.accept(h, c)));
                recentQueries.add(Box.createVerticalStrut(4));
            }
        }
        recentConnections.add(Box.createVerticalGlue());
        recentQueries.add(Box.createVerticalGlue());
        recentConnections.revalidate();
        recentConnections.repaint();
        recentQueries.revalidate();
        recentQueries.repaint();
    }

    private static DbConnectionInfo findConnection(List<DbConnectionInfo> list, String name) {
        if (name == null) {
            return null;
        }
        for (DbConnectionInfo c : list) {
            if (c.name().equals(name) || c.id().equals(name)) {
                return c;
            }
        }
        return null;
    }

    private JLabel emptyLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(DbFonts.ui(Font.PLAIN, 12f));
        l.setForeground(DbTheme.textFaint());
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        l.setBorder(new EmptyBorder(8, 2, 8, 2));
        return l;
    }

    private JPanel linkRow(DbIcons.Kind icon, String title, String subtitle, Runnable action) {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(6, 4, 6, 4));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel ico = new JLabel(DbIcons.of(icon, 16, DbTheme.accent()));
        row.add(ico, BorderLayout.WEST);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        JLabel t = new JLabel(title);
        t.setFont(DbFonts.ui(Font.PLAIN, 12.5f));
        t.setForeground(DbTheme.text());
        JLabel s = new JLabel(subtitle);
        s.setFont(DbFonts.ui(Font.PLAIN, 11f));
        s.setForeground(DbTheme.textMuted());
        texts.add(t);
        texts.add(s);
        row.add(texts, BorderLayout.CENTER);
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                action.run();
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                row.setOpaque(true);
                row.setBackground(DbTheme.surfaceRaised());
                row.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                row.setOpaque(false);
                row.repaint();
            }
        });
        return row;
    }

    private static final class LogoBadge extends JPanel {
        LogoBadge() {
            setOpaque(false);
            setPreferredSize(new Dimension(74, 74));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DbTheme.accentSoft());
                g2.fillRoundRect(0, 0, 70, 70, 20, 20);
                DbIcons.paint(g2, DbIcons.Kind.DATABASE, 17, 17, 36, DbTheme.accent());
            } finally {
                g2.dispose();
            }
        }
    }
}
