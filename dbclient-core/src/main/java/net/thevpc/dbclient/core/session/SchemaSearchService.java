package net.thevpc.dbclient.core.session;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Searches schema objects and columns by name across a connection. */
public final class SchemaSearchService {
    public enum Kind {
        TABLE, VIEW, COLUMN, ROUTINE, SEQUENCE, TRIGGER
    }

    public record Hit(Kind kind, String schema, String name, String table, String detail,
                      TableInfo tableInfo, RoutineInfo routine, SequenceInfo sequence, TriggerInfo trigger) {
    }

    private SchemaSearchService() {
    }

    public static List<Hit> search(JdbcSession session, String query, int maxHits) {
        List<Hit> hits = new ArrayList<>();
        if (session == null || query == null || query.isBlank() || maxHits <= 0) {
            return hits;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (TableInfo t : session.tables()) {
            if (hits.size() >= maxHits) {
                return hits;
            }
            if (contains(t.name(), q)) {
                hits.add(new Hit(t.view() ? Kind.VIEW : Kind.TABLE, t.schema(), t.name(), t.name(),
                        t.remarks() == null ? "" : t.remarks(), t, null, null, null));
            }
        }
        for (TableInfo t : session.tables()) {
            if (hits.size() >= maxHits) {
                return hits;
            }
            List<TableColumn> cols;
            try {
                cols = session.columns(t.catalog(), t.schema(), t.name());
            } catch (RuntimeException e) {
                continue;
            }
            for (TableColumn c : cols) {
                if (hits.size() >= maxHits) {
                    return hits;
                }
                if (contains(c.name(), q) || contains(t.name(), q)) {
                    hits.add(new Hit(Kind.COLUMN, t.schema(), c.name(), t.name(),
                            c.typeName() == null ? "" : c.typeName(), t, null, null, null));
                }
            }
        }
        for (RoutineInfo r : session.routines()) {
            if (hits.size() >= maxHits) {
                return hits;
            }
            if (contains(r.name(), q) || contains(r.remarks(), q)) {
                hits.add(new Hit(Kind.ROUTINE, r.schema(), r.name(), "", r.type()
                        + (r.remarks() == null || r.remarks().isBlank() ? "" : "  ·  " + r.remarks()),
                        null, r, null, null));
            }
        }
        for (SequenceInfo s : session.sequences()) {
            if (hits.size() >= maxHits) {
                return hits;
            }
            if (contains(s.name(), q)) {
                hits.add(new Hit(Kind.SEQUENCE, s.schema(), s.name(), "", "", null, null, s, null));
            }
        }
        for (TriggerInfo tr : session.triggers()) {
            if (hits.size() >= maxHits) {
                return hits;
            }
            if (contains(tr.name(), q) || contains(tr.table(), q) || contains(tr.event(), q)) {
                hits.add(new Hit(Kind.TRIGGER, tr.schema(), tr.name(), tr.table() == null ? "" : tr.table(),
                        tr.event() == null ? "" : tr.event(), null, null, null, tr));
            }
        }
        return hits;
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(q);
    }
}
