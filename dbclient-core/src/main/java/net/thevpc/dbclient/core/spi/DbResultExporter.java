package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.plugin.DbIdentified;
import net.thevpc.dbclient.core.plugin.DbOrdered;
import net.thevpc.dbclient.core.session.QueryResultSet;

import java.io.IOException;
import java.nio.file.Path;

/** Extension point exporting a query result grid to a file format. */
public interface DbResultExporter extends DbIdentified, DbOrdered {
    @Override
    String id();

    String label();

    String fileExtension();

    void export(QueryResultSet result, Path target) throws IOException;

    /** Export with optional format-specific options (delimiter, includeHeader, nullText, ...). */
    default void export(QueryResultSet result, Path target, java.util.Map<String, Object> options) throws IOException {
        export(result, target);
    }
}
