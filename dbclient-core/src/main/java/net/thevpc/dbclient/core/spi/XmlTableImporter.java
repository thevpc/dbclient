package net.thevpc.dbclient.core.spi;

import net.thevpc.dbclient.core.DbClientException;
import net.thevpc.dbclient.core.session.JdbcSession;
import net.thevpc.dbclient.core.session.TableColumn;
import net.thevpc.dbclient.core.sql.CsvImporter;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Built-in XML table importer. Supports row elements containing child elements per column
 * (the layout produced by the XML result exporter), repeated record elements under the root,
 * and a single flat record. Column names are matched to table columns by name or can be
 * overridden through an explicit column mapping.
 */
public final class XmlTableImporter implements DbTableImporter {
    @Override
    public String id() {
        return "xml";
    }

    @Override
    public String label() {
        return "XML";
    }

    @Override
    public String fileExtension() {
        return "xml";
    }

    @Override
    public int order() {
        return 27;
    }

    @Override
    public int importFile(JdbcSession session, String table, Path file, boolean hasHeader,
                          Map<String, Object> options) throws IOException, SQLException {
        Parsed parsed = parse(file);
        if (parsed.rows.isEmpty()) {
            return 0;
        }
        Map<Integer, String> mapping = CsvTableImporter.columnMapping(options);
        if (mapping != null) {
            return CsvImporter.importRecords(session, table, parsed.rows, false, true, mapping);
        }
        List<TableColumn> meta = session.columns(table);
        if (meta.isEmpty()) {
            throw new DbClientException("Cannot determine target columns for table '" + table + "'");
        }
        List<List<String>> records = new ArrayList<>();
        for (List<String> row : parsed.rows) {
            List<String> values = new ArrayList<>();
            for (TableColumn col : meta) {
                int idx = parsed.columns.indexOf(col.name());
                if (idx < 0) {
                    idx = indexIgnoreCase(parsed.columns, col.name());
                }
                values.add(idx >= 0 && idx < row.size() ? row.get(idx) : "");
            }
            records.add(values);
        }
        return CsvImporter.importRecords(session, table, records, false, true);
    }

    @Override
    public ImportPreview preview(Path file, boolean hasHeader, Map<String, Object> options, int maxRows) throws IOException {
        Parsed parsed = parse(file);
        int limit = maxRows <= 0 ? 25 : maxRows;
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < parsed.rows.size() && rows.size() < limit; i++) {
            rows.add(parsed.rows.get(i));
        }
        return new ImportPreview(parsed.columns, rows);
    }

    private record Parsed(List<String> columns, List<List<String>> rows) {
    }

    private static Parsed parse(Path file) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            try {
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            } catch (Exception ignored) {
            }
            try {
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            } catch (Exception ignored) {
            }
            Document doc;
            try (var in = Files.newInputStream(file)) {
                doc = factory.newDocumentBuilder().parse(in);
            }
            Element root = doc.getDocumentElement();
            if (root == null) {
                return new Parsed(List.of(), List.of());
            }
            List<Element> rowElements = selectRowElements(root);
            if (rowElements.isEmpty()) {
                return new Parsed(List.of(), List.of());
            }
            List<String> columns = new ArrayList<>();
            List<Map<String, String>> maps = new ArrayList<>();
            for (Element row : rowElements) {
                List<Element> fields = childElements(row);
                Map<String, String> map = new LinkedHashMap<>();
                if (!fields.isEmpty()) {
                    for (Element field : fields) {
                        String name = field.getTagName();
                        if (!containsIgnoreCase(columns, name)) {
                            columns.add(name);
                        }
                        map.put(name.toLowerCase(Locale.ROOT), field.getTextContent());
                    }
                } else {
                    String value = row.getTextContent();
                    if (!value.isEmpty()) {
                        if (!containsIgnoreCase(columns, "value")) {
                            columns.add("value");
                        }
                        map.put("value", value);
                    }
                }
                maps.add(map);
            }
            List<List<String>> rows = new ArrayList<>();
            for (Map<String, String> map : maps) {
                List<String> row = new ArrayList<>();
                for (String col : columns) {
                    row.add(map.getOrDefault(col.toLowerCase(Locale.ROOT), ""));
                }
                rows.add(row);
            }
            return new Parsed(columns, rows);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new DbClientException("Cannot parse XML import file: " + e.getMessage(), e);
        }
    }

    private static List<Element> selectRowElements(Element root) {
        List<Element> children = childElements(root);
        if (children.isEmpty()) {
            return List.of();
        }
        String[] preferred = {"row", "record", "item", "entry"};
        for (String name : preferred) {
            List<Element> found = new ArrayList<>();
            for (Element child : children) {
                if (child.getTagName().equalsIgnoreCase(name)) {
                    found.add(child);
                }
            }
            if (!found.isEmpty()) {
                return found;
            }
        }
        Map<String, List<Element>> byTag = new LinkedHashMap<>();
        for (Element child : children) {
            byTag.computeIfAbsent(child.getTagName(), k -> new ArrayList<>()).add(child);
        }
        // Repeated record elements with child fields are the most likely row layout
        for (List<Element> group : byTag.values()) {
            if (group.size() > 1 && group.stream().anyMatch(e -> !childElements(e).isEmpty())) {
                return group;
            }
        }
        // A single record represented by direct children of the root
        if (children.stream().anyMatch(e -> childElements(e).isEmpty())) {
            Element wrapped = root.getOwnerDocument().createElement("row");
            // cannot easily wrap; return root children as field list via synthetic approach
        }
        if (children.size() > 1) {
            return List.of(root);
        }
        Element only = children.get(0);
        List<Element> nested = childElements(only);
        if (!nested.isEmpty()) {
            return nested;
        }
        return List.of(only);
    }

    private static List<Element> childElements(Element parent) {
        List<Element> out = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node n = nodes.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE) {
                out.add((Element) n);
            }
        }
        return out;
    }

    private static boolean containsIgnoreCase(List<String> list, String value) {
        return indexIgnoreCase(list, value) >= 0;
    }

    private static int indexIgnoreCase(List<String> list, String value) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).equalsIgnoreCase(value)) {
                return i;
            }
        }
        return -1;
    }
}
