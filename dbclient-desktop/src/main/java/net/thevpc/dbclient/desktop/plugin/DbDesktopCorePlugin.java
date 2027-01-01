package net.thevpc.dbclient.desktop.plugin;

import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.session.TableInfo;
import net.thevpc.dbclient.core.sql.SchemaDdlGenerator;
import net.thevpc.dbclient.desktop.DbDesktopContext;
import net.thevpc.dbclient.desktop.api.DbActionContext;
import net.thevpc.dbclient.desktop.api.DbDesktopPlugin;
import net.thevpc.dbclient.desktop.api.DbExplorerAction;
import net.thevpc.dbclient.desktop.api.DbResultViewProvider;
import net.thevpc.dbclient.desktop.api.DbWorkspaceAction;

import java.util.List;
import java.util.stream.Collectors;

/** Built-in desktop plugin: core UI actions and SQL generators for explorer tables. */
public final class DbDesktopCorePlugin implements DbDesktopPlugin {
    @Override
    public String id() {
        return "dbclient.desktop.core";
    }

    @Override
    public String name() {
        return "dbclient Desktop Core";
    }

    @Override
    public String version() {
        return "1.2.0.0";
    }

    @Override
    public String description() {
        return "Core desktop shell, SQL editor, schema explorer, result grid and metadata SQL generators";
    }

    @Override
    public void initDesktop(DbDesktopContext context) {
        var r = context.registry();
        r.register(DbWorkspaceAction.class, new DbWorkspaceAction() {
            @Override
            public String id() {
                return "dbclient.new-editor";
            }

            @Override
            public String label() {
                return "New SQL Editor";
            }

            @Override
            public String iconKey() {
                return "query";
            }

            @Override
            public String description() {
                return "Open a blank SQL editor tab";
            }

            @Override
            public int order() {
                return 10;
            }

            @Override
            public void run(DbActionContext ctx) {
                ctx.shell().openSqlEditor("Query", "", ctx.session());
            }
        });
        r.register(DbResultViewProvider.class, new PlanViewProvider());
        r.register(DbExplorerAction.class, new GenerateSelectAction());
        r.register(DbExplorerAction.class, new GenerateInsertAction());
        r.register(DbExplorerAction.class, new GenerateCreateAction());
        r.register(DbExplorerAction.class, new GenerateDropAction());
        r.register(DbExplorerAction.class, new GenerateRenameAction());
        r.register(DbExplorerAction.class, new GenerateCloneAction());
    }

    private static String qualified(JdbcSession session, TableInfo table) {
        return (table.schema() == null || table.schema().isBlank() ? ""
                : session.quoteIdentifier(table.schema()) + ".")
                + session.quoteIdentifier(table.name());
    }

    private static final class GenerateSelectAction implements DbExplorerAction {
        @Override
        public String id() {
            return "dbclient.generate-select";
        }

        @Override
        public String label() {
            return "Open SELECT Statement";
        }

        @Override
        public String iconKey() {
            return "query";
        }

        @Override
        public int order() {
            return 20;
        }

        @Override
        public void run(DbActionContext ctx) {
            if (ctx.session() == null || ctx.table() == null) {
                return;
            }
            String sql = ctx.session().provider() != null
                    ? ctx.session().provider().previewSql(ctx.table().schema(), ctx.table().name(), 100)
                    : "SELECT * FROM " + qualified(ctx.session(), ctx.table()) + " LIMIT 100";
            ctx.shell().openSqlEditor(null, sql, ctx.session());
        }
    }

    private static final class GenerateInsertAction implements DbExplorerAction {
        @Override
        public String id() {
            return "dbclient.generate-insert";
        }

        @Override
        public String label() {
            return "Generate INSERT Template";
        }

        @Override
        public String iconKey() {
            return "edit";
        }

        @Override
        public int order() {
            return 30;
        }

        @Override
        public void run(DbActionContext ctx) {
            if (ctx.session() == null || ctx.table() == null) {
                return;
            }
            JdbcSession s = ctx.session();
            TableInfo t = ctx.table();
            List<TableColumn> cols = s.columns(t.catalog(), t.schema(), t.name());
            if (cols.isEmpty()) {
                return;
            }
            String colNames = cols.stream().map(c -> s.quoteIdentifier(c.name()))
                    .collect(Collectors.joining(", "));
            String marks = cols.stream().map(c -> "?").collect(Collectors.joining(", "));
            String sql = "INSERT INTO " + qualified(s, t) + " (" + colNames + ")\nVALUES (" + marks + ");\n";
            ctx.shell().openSqlEditor(null, sql, s);
        }
    }

    private static final class GenerateCreateAction implements DbExplorerAction {
        @Override
        public String id() {
            return "dbclient.generate-create";
        }

        @Override
        public String label() {
            return "Generate CREATE TABLE DDL";
        }

        @Override
        public String iconKey() {
            return "table";
        }

        @Override
        public int order() {
            return 40;
        }

        @Override
        public void run(DbActionContext ctx) {
            if (ctx.session() == null || ctx.table() == null) {
                return;
            }
            JdbcSession s = ctx.session();
            TableInfo t = ctx.table();
            String ddl = SchemaDdlGenerator.generateTableDdl(s, t);
            ctx.shell().openSqlEditor(null, ddl, s);
        }
    }

    private static final class GenerateDropAction implements DbExplorerAction {
        @Override
        public String id() {
            return "dbclient.generate-drop";
        }

        @Override
        public String label() {
            return "Generate DROP Script";
        }

        @Override
        public String iconKey() {
            return "delete";
        }

        @Override
        public int order() {
            return 50;
        }

        @Override
        public void run(DbActionContext ctx) {
            if (ctx.session() == null || ctx.table() == null) {
                return;
            }
            String sql = SchemaDdlGenerator.dropSql(ctx.session(), ctx.table());
            ctx.shell().openSqlEditor(null, sql, ctx.session());
        }
    }

    private static final class GenerateRenameAction implements DbExplorerAction {
        @Override
        public String id() {
            return "dbclient.generate-rename";
        }

        @Override
        public String label() {
            return "Generate RENAME Script";
        }

        @Override
        public String iconKey() {
            return "edit";
        }

        @Override
        public int order() {
            return 60;
        }

        @Override
        public void run(DbActionContext ctx) {
            if (ctx.session() == null || ctx.table() == null) {
                return;
            }
            String sql = SchemaDdlGenerator.renameSql(ctx.session(), ctx.table(), ctx.table().name() + "_copy");
            ctx.shell().openSqlEditor(null, sql, ctx.session());
        }
    }

    private static final class GenerateCloneAction implements DbExplorerAction {
        @Override
        public String id() {
            return "dbclient.generate-clone";
        }

        @Override
        public String label() {
            return "Generate CLONE Script";
        }

        @Override
        public String iconKey() {
            return "copy";
        }

        @Override
        public int order() {
            return 70;
        }

        @Override
        public void run(DbActionContext ctx) {
            if (ctx.session() == null || ctx.table() == null) {
                return;
            }
            String sql = SchemaDdlGenerator.cloneSql(ctx.session(), ctx.table(), ctx.table().name() + "_copy");
            ctx.shell().openSqlEditor(null, sql, ctx.session());
        }
    }
}
