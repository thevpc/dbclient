package net.thevpc.dbclient.core.session;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.sql.SchemaDdlGenerator;

import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Compares table/view structure between two connections (optionally restricted to a schema):
 * missing or extra objects, kind changes, and column differences (name, type, nullability,
 * primary key, defaults).
 */
public final class SchemaCompareService {
    public enum Change {
        MISSING_IN_TARGET, MISSING_IN_SOURCE, CHANGED
    }

    public record SchemaDiff(Change change, String objectName, String kind, String detail,
                             String left, String right) {
    }

    public record SchemaCompareReport(List<SchemaDiff> diffs, int comparedObjects, int unchangedObjects,
                                      int missingObjects, int extraObjects, int changedObjects) {
        public int totalDifferences() {
            return diffs.size();
        }
    }

    private SchemaCompareService() {
    }

    public static SchemaCompareReport compareSchemas(JdbcSession leftSession, JdbcSession rightSession) {
        return compareSchemas(leftSession, rightSession, null);
    }

    public static SchemaCompareReport compareSchemas(JdbcSession leftSession, JdbcSession rightSession, String schemaFilter) {
        if (leftSession == null || rightSession == null) {
            throw new DbClientException("Both source and target connections are required");
        }
        String filter = schemaFilter == null || schemaFilter.isBlank() ? null : schemaFilter.trim();
        Map<String, TableInfo> leftTables = tableMap(leftSession.tables(), filter);
        Map<String, TableInfo> rightTables = tableMap(rightSession.tables(), filter);
        List<SchemaDiff> diffs = new ArrayList<>();
        int compared = 0;
        int unchanged = 0;
        int missing = 0;
        int extra = 0;
        int changed = 0;
        for (Map.Entry<String, TableInfo> e : leftTables.entrySet()) {
            String key = e.getKey();
            TableInfo lt = e.getValue();
            TableInfo rt = rightTables.get(key);
            compared++;
            if (rt == null) {
                missing++;
                diffs.add(new SchemaDiff(Change.MISSING_IN_TARGET, lt.name(), kind(lt),
                        "Object is missing in target", SchemaDdlGenerator.generateTableDdl(leftSession, lt), ""));
                continue;
            }
            boolean objectChanged = false;
            if (lt.view() != rt.view()) {
                objectChanged = true;
                diffs.add(new SchemaDiff(Change.CHANGED, lt.name(), "KIND", "Object kind differs",
                        kind(lt), kind(rt)));
            }
            if (lt.view() || rt.view()) {
                if (objectChanged) {
                    changed++;
                } else {
                    unchanged++;
                }
                continue;
            }
            List<TableColumn> lcols = leftSession.columns(lt.catalog(), lt.schema(), lt.name());
            List<TableColumn> rcols = rightSession.columns(rt.catalog(), rt.schema(), rt.name());
            Map<String, TableColumn> lmap = new LinkedHashMap<>();
            Map<String, TableColumn> rmap = new LinkedHashMap<>();
            for (TableColumn c : lcols) {
                lmap.put(c.name().toLowerCase(Locale.ROOT), c);
            }
            for (TableColumn c : rcols) {
                rmap.put(c.name().toLowerCase(Locale.ROOT), c);
            }
            List<SchemaDiff> objDiffs = new ArrayList<>();
            for (Map.Entry<String, TableColumn> ce : lmap.entrySet()) {
                TableColumn lc = ce.getValue();
                TableColumn rc = rmap.get(ce.getKey());
                if (rc == null) {
                    objDiffs.add(new SchemaDiff(Change.MISSING_IN_TARGET, lt.name(), "COLUMN",
                            "Column missing in target: " + lc.name(), describe(lc), ""));
                    continue;
                }
                if (!Objects.equals(typeText(lc), typeText(rc))) {
                    objDiffs.add(new SchemaDiff(Change.CHANGED, lt.name(), "TYPE",
                            "Column type differs: " + lc.name(), typeText(lc), typeText(rc)));
                }
                if (lc.nullable() != rc.nullable()) {
                    objDiffs.add(new SchemaDiff(Change.CHANGED, lt.name(), "NULLABLE",
                            "Column nullability differs: " + lc.name(),
                            lc.nullable() ? "NULL" : "NOT NULL", rc.nullable() ? "NULL" : "NOT NULL"));
                }
                if (lc.primaryKey() != rc.primaryKey()) {
                    objDiffs.add(new SchemaDiff(Change.CHANGED, lt.name(), "PRIMARY_KEY",
                            "Primary key flag differs: " + lc.name(),
                            lc.primaryKey() ? "PK" : "not PK", rc.primaryKey() ? "PK" : "not PK"));
                }
                if (!Objects.equals(safe(lc.defaultValue()), safe(rc.defaultValue()))) {
                    objDiffs.add(new SchemaDiff(Change.CHANGED, lt.name(), "DEFAULT",
                            "Column default differs: " + lc.name(), safe(lc.defaultValue()), safe(rc.defaultValue())));
                }
            }
            for (Map.Entry<String, TableColumn> ce : rmap.entrySet()) {
                if (!lmap.containsKey(ce.getKey())) {
                    TableColumn rc = ce.getValue();
                    objDiffs.add(new SchemaDiff(Change.MISSING_IN_SOURCE, lt.name(), "COLUMN",
                            "Column only exists in target: " + rc.name(), "", describe(rc)));
                }
            }
            if (objDiffs.isEmpty()) {
                unchanged++;
            } else {
                changed++;
                diffs.addAll(objDiffs);
            }
        }
        for (Map.Entry<String, TableInfo> e : rightTables.entrySet()) {
            String key = e.getKey();
            if (leftTables.containsKey(key)) {
                continue;
            }
            TableInfo rt = e.getValue();
            extra++;
            diffs.add(new SchemaDiff(Change.MISSING_IN_SOURCE, rt.name(), kind(rt),
                    "Object only exists in target", "", SchemaDdlGenerator.generateTableDdl(rightSession, rt)));
        }
        return new SchemaCompareReport(List.copyOf(diffs), compared, unchanged, missing, extra, changed);
    }

    /** Flattens a schema comparison report into a result grid. */
    public static QueryResultSet toResultSet(SchemaCompareReport report) {
        List<ResultColumn> columns = List.of(
                column("Change", Types.VARCHAR),
                column("Object", Types.VARCHAR),
                column("Kind", Types.VARCHAR),
                column("Detail", Types.VARCHAR),
                column("Left", Types.VARCHAR),
                column("Right", Types.VARCHAR));
        List<Object[]> rows = new ArrayList<>();
        if (report != null) {
            for (SchemaDiff d : report.diffs()) {
                rows.add(new Object[]{d.change().name(), d.objectName(), d.kind(), d.detail(), d.left(), d.right()});
            }
        }
        return QueryResultSet.rows("Schema comparison", columns, rows, false, 0);
    }

    private static ResultColumn column(String label, int jdbcType) {
        return new ResultColumn(label, label, "VARCHAR", jdbcType, 0, 0, true, null);
    }

    private static Map<String, TableInfo> tableMap(List<TableInfo> tables, String filter) {
        Map<String, TableInfo> out = new LinkedHashMap<>();
        for (TableInfo t : tables) {
            if (filter != null && (t.schema() == null || !t.schema().equalsIgnoreCase(filter))) {
                continue;
            }
            out.putIfAbsent(t.name().toLowerCase(Locale.ROOT), t);
        }
        return out;
    }

    private static String kind(TableInfo t) {
        return t.view() ? "VIEW" : "TABLE";
    }

    private static String typeText(TableColumn c) {
        return SchemaDdlGenerator.columnType(c);
    }

    private static String describe(TableColumn c) {
        return SchemaDdlGenerator.columnType(c)
                + (c.nullable() ? "" : " NOT NULL")
                + (c.primaryKey() ? " PRIMARY KEY" : "");
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
