package net.thevpc.dbclient.core.spi;

import java.util.ArrayList;
import java.util.List;

/** Small preview of an import source: column names and the first rows. */
public record ImportPreview(List<String> sourceColumns, List<List<String>> rows) {
    public ImportPreview {
        sourceColumns = sourceColumns == null ? List.of() : List.copyOf(sourceColumns);
        if (rows == null) {
            rows = List.of();
        } else {
            List<List<String>> copy = new ArrayList<>(rows.size());
            for (List<String> row : rows) {
                copy.add(row == null ? List.of() : List.copyOf(row));
            }
            rows = List.copyOf(copy);
        }
    }
}
