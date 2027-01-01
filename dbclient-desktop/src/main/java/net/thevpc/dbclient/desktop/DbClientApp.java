package net.thevpc.dbclient.desktop;

import net.thevpc.dbclient.core.DbClientInfo;
import net.thevpc.dbclient.core.config.DbConfig;
import net.thevpc.dbclient.desktop.ui.DbI18n;
import net.thevpc.dbclient.desktop.ui.DbTheme;
import net.thevpc.dbclient.desktop.ui.DbUi;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.app.NApp;
import net.thevpc.nuts.app.NAppInstall;
import net.thevpc.nuts.app.NAppRun;
import net.thevpc.nuts.app.NAppUninstall;
import net.thevpc.nuts.app.NAppUpdate;
import net.thevpc.nuts.app.NApplication;
import net.thevpc.nuts.swing.NSwingUtils;

import javax.swing.SwingUtilities;

/**
 * dbclient - modern JDBC SQL Workbench. Nuts Application Framework entry point.
 */
@NApp
public final class DbClientApp {
    private static String[] startupArgs = new String[0];

    public static void main(String[] args) {
        startupArgs = args == null ? new String[0] : args.clone();
        NSwingUtils.prepareUI(startupArgs);
        NApplication.builder(startupArgs).run();
    }

    @NAppRun
    public void run() {
        DbStartupOptions opts = DbStartupOptions.parse(startupArgs);
        if (opts.help) {
            System.out.println("""
                    dbclient - modern JDBC SQL Workbench (Nuts NAF app)

                    usage: dbclient [options] [file.sql]

                      --connection, -c <id|name>   connect to a saved connection at startup
                      --open, -o <file.sql>        open a SQL file in a new editor tab
                      --theme=<system|light|dark|contrast>  UI theme
                      --locale=<en|fr|de|nl|ar>    UI language
                      --scale=<0.75..3.0>          UI zoom factor (0 = auto)
                      --plugins=<a,b,...>          additional plugin Maven coordinates
                      --help, -h                   show this help
                      --version, -v                print version

                    Environment:
                      -Ddbclient.home=<dir>        override ~/.dbclient
                      -Ddbclient.plugins=<coords>  additional Maven coordinates applied to every run
                    """);
            return;
        }
        if (opts.version) {
            System.out.println(DbClientInfo.NAME + " " + DbClientInfo.VERSION);
            return;
        }
        NSwingUtils.setSharedWorkspaceInstance();
        Nuts.require();
        DbConfig config = new DbConfig();
        if (opts.theme != null && !opts.theme.isBlank()) {
            config.theme(opts.theme);
        }
        if (opts.locale != null && !opts.locale.isBlank()) {
            config.locale(opts.locale);
        }
        if (opts.scale > 0) {
            config.uiScale(opts.scale);
        }
        DbI18n.setLocale(config.locale());
        DbClientKernel kernel = new DbClientKernel(config, opts.plugins);
        SwingUtilities.invokeLater(() -> {
            try {
                DbTheme.apply(config.theme(), config.uiScale(), null);
                DbMainFrame frame = new DbMainFrame(kernel, opts);
                frame.setVisible(true);
            } catch (Throwable t) {
                DbUi.showError(null, "dbclient failed to start", t);
            }
        });
    }

    @NAppInstall
    public void install() {
        try {
            DbDesktopLauncher.installCurrent();
        } catch (Exception e) {
            System.err.println("dbclient launcher install failed: " + e.getMessage());
        }
    }

    @NAppUpdate
    public void update() {
        install();
    }

    @NAppUninstall
    public void uninstall() {
        DbDesktopLauncher.uninstallCurrent();
    }
}
