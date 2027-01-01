package net.thevpc.dbclient.core.plugin;

import net.thevpc.dbclient.core.spi.BasicDriverProvider;
import net.thevpc.dbclient.core.spi.CsvTableImporter;
import net.thevpc.dbclient.core.spi.DbDriverProvider;
import net.thevpc.dbclient.core.spi.DbResultExporter;
import net.thevpc.dbclient.core.spi.DbTableImporter;
import net.thevpc.dbclient.core.spi.JsonTableImporter;
import net.thevpc.dbclient.core.spi.TsonTableImporter;
import net.thevpc.dbclient.core.spi.ResultExporters;
import net.thevpc.dbclient.core.spi.XmlTableImporter;

import java.util.List;

/** Built-in core plugin: JDBC driver providers and result exporters. */
public final class CoreDbPlugin implements DbClientPlugin {
    @Override
    public String id() {
        return "dbclient.core";
    }

    @Override
    public String name() {
        return "dbclient Core";
    }

    @Override
    public String version() {
        return "1.2.0.0";
    }

    @Override
    public String description() {
        return "Built-in JDBC driver providers (H2, PostgreSQL, MySQL, MariaDB, SQLite, SQL Server, Oracle, Derby, HSQLDB) and result exporters";
    }

    @Override
    public void init(DbClientContext context) {
        DbClientRegistry r = context.registry();
        for (DbDriverProvider p : builtinDrivers()) {
            r.register(DbDriverProvider.class, p);
        }
        for (DbResultExporter e : ResultExporters.builtins()) {
            r.register(DbResultExporter.class, e);
        }
        r.register(DbTableImporter.class, new CsvTableImporter());
        r.register(DbTableImporter.class, new JsonTableImporter());
        r.register(DbTableImporter.class, new TsonTableImporter());
        r.register(DbTableImporter.class, new XmlTableImporter());
    }

    public static List<DbDriverProvider> builtinDrivers() {
        return List.of(
                new BasicDriverProvider("h2", "H2 Database", "org.h2.Driver", List.of(),
                        "Embedded", 0, "jdbc:h2:~/dbclient", "jdbc:h2:{database}", "limit"),
                new BasicDriverProvider("postgresql", "PostgreSQL", "org.postgresql.Driver",
                        List.of("org.postgresql:postgresql:42.7.7"), "Server", 5432,
                        "jdbc:postgresql://localhost:5432/dbname",
                        "jdbc:postgresql://{host}:{port}/{database}", "limit"),
                new BasicDriverProvider("mysql", "MySQL", "com.mysql.cj.jdbc.Driver",
                        List.of("com.mysql:mysql-connector-j:9.1.0"), "Server", 3306,
                        "jdbc:mysql://localhost:3306/dbname",
                        "jdbc:mysql://{host}:{port}/{database}", "mysql"),
                new BasicDriverProvider("mariadb", "MariaDB", "org.mariadb.jdbc.Driver",
                        List.of("org.mariadb.jdbc:mariadb-java-client:3.5.1"), "Server", 3306,
                        "jdbc:mariadb://localhost:3306/dbname",
                        "jdbc:mariadb://{host}:{port}/{database}", "mysql"),
                new BasicDriverProvider("sqlite", "SQLite", "org.sqlite.JDBC",
                        List.of("org.xerial:sqlite-jdbc:3.50.3.0"), "Embedded", 0,
                        "jdbc:sqlite:dbclient.db", "jdbc:sqlite:{database}", "limit"),
                new BasicDriverProvider("sqlserver", "Microsoft SQL Server", "com.microsoft.sqlserver.jdbc.SQLServerDriver",
                        List.of("com.microsoft.sqlserver:mssql-jdbc:12.8.1.jre11"), "Server", 1433,
                        "jdbc:sqlserver://localhost:1433;databaseName=dbname",
                        "jdbc:sqlserver://{host}:{port};databaseName={database}", "mssql"),
                new BasicDriverProvider("oracle", "Oracle Database", "oracle.jdbc.OracleDriver",
                        List.of("com.oracle.database.jdbc:ojdbc11:23.2.0.0"), "Server", 1521,
                        "jdbc:oracle:thin:@localhost:1521:ORCL",
                        "jdbc:oracle:thin:@{host}:{port}:{database}", "oracle"),
                new BasicDriverProvider("derby", "Apache Derby", "org.apache.derby.jdbc.EmbeddedDriver",
                        List.of("org.apache.derby:derby:10.13.1.1"), "Embedded", 1527,
                        "jdbc:derby:dbclient;create=true", "jdbc:derby:{database};create=true", "fetch"),
                new BasicDriverProvider("hsqldb", "HSQLDB", "org.hsqldb.jdbc.JDBCDriver",
                        List.of("org.hsqldb:hsqldb:2.7.4"), "Embedded", 9001,
                        "jdbc:hsqldb:mem:dbclient", "jdbc:hsqldb:mem:{database}", "limit")
        );
    }
}
