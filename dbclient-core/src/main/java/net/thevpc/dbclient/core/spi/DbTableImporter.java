package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.plugin.DbIdentified;
import net.thevpc.dbclient.core.plugin.DbOrdered;
import net.thevpc.dbclient.core.session.JdbcSession;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * Extension point importing a spreadsheet / delimited file into an existing table.
 * {@code options} carries format specific values (for CSV: {@code delimiter}, {@code emptyAsNull}).
 */
public interface DbTableImporter extends DbIdentified, DbOrdered {
    @Override
    String id();

    String label();

    String fileExtension();

    default List<String> fileExtensions() {
        return List.of(fileExtension());
    }

    int importFile(JdbcSession session, String table, Path file, boolean hasHeader,
                   Map<String, Object> options) throws IOException, SQLException;

    /**
     * Returns a small preview of the source file for preview/mapping UI, or {@code null} when
     * the importer does not support previews. {@code options} are the same format options used
     * for import (for CSV: delimiter, encoding).
     */
    default ImportPreview preview(Path file, boolean hasHeader, Map<String, Object> options, int maxRows) throws IOException {
        return null;
    }
}
