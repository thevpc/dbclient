package net.thevpc.dbclient.core.plugin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Type-safe extension registry of the micro-kernel. Extension points are plain interfaces;
 * plugins register implementations and consumers ask for all implementations of an interface.
 */
public final class DbClientRegistry {
    private final Map<Class<?>, CopyOnWriteArrayList<Object>> extensions = new ConcurrentHashMap<>();

    public <T> void register(Class<T> type, T extension) {
        if (type == null || extension == null) {
            return;
        }
        if (!type.isInstance(extension)) {
            throw new IllegalArgumentException(extension + " does not implement " + type.getName());
        }
        CopyOnWriteArrayList<Object> list = extensions.computeIfAbsent(type, k -> new CopyOnWriteArrayList<>());
        if (extension instanceof DbIdentified identified && identified.id() != null) {
            for (Object existing : list) {
                if (existing instanceof DbIdentified ex && identified.id().equals(ex.id())) {
                    list.remove(existing);
                    break;
                }
            }
        }
        list.add(extension);
    }

    public <T> void unregister(Class<T> type, T extension) {
        CopyOnWriteArrayList<Object> list = extensions.get(type);
        if (list != null) {
            list.remove(extension);
        }
    }

    @SuppressWarnings("unchecked")
    public <T> List<T> extensions(Class<T> type) {
        CopyOnWriteArrayList<Object> list = extensions.get(type);
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        List<T> out = new ArrayList<>(list.size());
        for (Object o : list) {
            out.add((T) o);
        }
        out.sort(Comparator.comparingInt(DbClientRegistry::sortKey));
        return List.copyOf(out);
    }

    public <T> T find(Class<T> type, String id) {
        if (id == null) {
            return null;
        }
        for (T t : extensions(type)) {
            if (t instanceof DbIdentified identified && id.equals(identified.id())) {
                return t;
            }
        }
        return null;
    }

    private static int sortKey(Object o) {
        if (o instanceof DbOrdered ordered) {
            return ordered.order();
        }
        return 100;
    }

    public void clear() {
        extensions.clear();
    }
}
