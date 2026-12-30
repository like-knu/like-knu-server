package com.woopaca.likeknu.collector.announcement.attachment;

import org.w3c.dom.Element;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 엑셀(xlsx) 문서의 글자를 읽는다. 시트는 다른 문서보다 훨씬 커서 메모리에 다 올리지 않고 차례로 읽는다.
 * 숨긴 시트와 행, 열은 읽지 않는다.
 */
final class XlsxText {

    private static final String WORKBOOK = "xl/workbook.xml";

    private XlsxText() {
    }

    static boolean matches(Map<String, byte[]> entries) {
        return entries.containsKey(WORKBOOK);
    }

    static String read(Map<String, byte[]> entries) throws Exception {
        Element workbook = ZippedXml.parse(entries.get(WORKBOOK));
        String date1904 = ZippedXml.children(workbook, "workbookPr").map(element -> element.getAttribute("date1904"))
                .findFirst().orElse("");
        boolean is1904 = "1".equals(date1904) || "true".equals(date1904);
        Map<String, String> relations = ZippedXml.readRelations(entries, "xl/", "workbook.xml");
        List<String> strings = readStrings(entries.get("xl/sharedStrings.xml"));
        List<Format> formats = readFormats(entries.get("xl/styles.xml"));
        List<Element> sheets = ZippedXml.children(workbook, "sheets")
                .flatMap(list -> ZippedXml.children(list, "sheet"))
                .toList();
        Map<String, SheetTable> tables = new LinkedHashMap<>();
        for (Element sheet : sheets) {
            byte[] xml = entries.get(relations.get(ZippedXml.relationId(sheet)));
            String state = sheet.getAttribute("state");
            if (xml != null && (state.isEmpty() || "visible".equals(state))) {
                tables.put(sheet.getAttribute("name"), readSheet(xml, strings, formats, is1904));
            }
        }
        return join(tables);
    }

    /**
     * 시트가 여럿이면 시트마다 이름을 적는다.
     *
     * @throws IllegalArgumentException 시트를 모두 합쳐 사람 이름이 나열된 문서일 때
     */
    static String join(Map<String, SheetTable> sheets) {
        PeopleNames people = new PeopleNames();
        sheets.values().forEach(sheet -> sheet.countPeople(people));
        people.validate();
        StringBuilder text = new StringBuilder();
        sheets.forEach((name, sheet) -> {
            String content = sheet.toText();
            if (!content.isEmpty()) {
                text.append(sheets.size() > 1 ? "[시트: " + name + "]\n" : "").append(content).append('\n');
            }
        });
        return text.toString();
    }

    private static List<String> readStrings(byte[] xml) throws XMLStreamException {
        List<String> strings = new ArrayList<>();
        if (xml == null) {
            return strings;
        }
        XMLStreamReader reader = open(xml);
        while (reader.hasNext()) {
            if (reader.next() == XMLStreamConstants.START_ELEMENT && "si".equals(reader.getLocalName())) {
                strings.add(readText(reader, "si"));
            }
        }
        return strings;
    }

    /** t 안의 글자를 모은다. 한자의 읽는 소리(rPh)는 뺀다. */
    private static String readText(XMLStreamReader reader, String end) throws XMLStreamException {
        StringBuilder text = new StringBuilder();
        boolean isPhonetic = false;
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                if ("rPh".equals(reader.getLocalName())) {
                    isPhonetic = true;
                } else if ("t".equals(reader.getLocalName())) {
                    String part = reader.getElementText();
                    text.append(isPhonetic ? "" : part);
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if ("rPh".equals(reader.getLocalName())) {
                    isPhonetic = false;
                } else if (end.equals(reader.getLocalName())) {
                    break;
                }
            }
        }
        return text.toString();
    }

    private static List<Format> readFormats(byte[] xml) throws Exception {
        if (xml == null) {
            return List.of();
        }
        Element styles = ZippedXml.parse(xml);
        Map<Integer, String> patterns = new HashMap<>();
        ZippedXml.children(styles, "numFmts")
                .flatMap(list -> ZippedXml.children(list, "numFmt"))
                .forEach(format -> patterns.put(
                        Integer.parseInt(format.getAttribute("numFmtId")), format.getAttribute("formatCode")));
        return ZippedXml.children(styles, "cellXfs")
                .flatMap(list -> ZippedXml.children(list, "xf"))
                .map(style -> style.getAttribute("numFmtId"))
                .map(id -> id.isEmpty() ? 0 : Integer.parseInt(id))
                .map(id -> new Format(id, patterns.get(id)))
                .toList();
    }

    private static SheetTable readSheet(byte[] xml, List<String> strings, List<Format> formats, boolean is1904)
            throws XMLStreamException {
        SheetTable table = new SheetTable();
        XMLStreamReader reader = open(xml);
        int row = -1;
        int column = -1;
        boolean isHidden = false;
        while (reader.hasNext()) {
            if (reader.next() != XMLStreamConstants.START_ELEMENT) {
                continue;
            }
            switch (reader.getLocalName()) {
                case "col" -> {
                    if (isTrue(reader, "hidden")) {
                        // 마지막 열(XFD)까지 숨긴 시트가 있어도 16,384번에 그친다.
                        for (int i = number(reader, "min"); i <= Math.min(number(reader, "max"), 16_384); i++) {
                            table.hideColumn(i - 1);
                        }
                    }
                }
                case "row" -> {
                    row = reader.getAttributeValue(null, "r") == null ? row + 1 : number(reader, "r") - 1;
                    column = -1;
                    isHidden = isTrue(reader, "hidden");
                }
                case "c" -> {
                    String address = reader.getAttributeValue(null, "r");
                    column = address == null ? column + 1 : columnOf(address);
                    String text = readCell(reader, strings, formats, is1904);
                    if (!isHidden) {
                        table.add(row, column, text);
                    }
                }
                case "mergeCell" -> {
                    String[] range = reader.getAttributeValue(null, "ref").split(":");
                    table.merge(rowOf(range[0]), rowOf(range[range.length - 1]), columnOf(range[0]));
                }
                default -> {
                }
            }
        }
        return table;
    }

    private static String readCell(XMLStreamReader reader, List<String> strings, List<Format> formats, boolean is1904)
            throws XMLStreamException {
        String type = reader.getAttributeValue(null, "t");
        String style = reader.getAttributeValue(null, "s");
        String value = "";
        String inline = "";
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT && "v".equals(reader.getLocalName())) {
                value = reader.getElementText();
            } else if (event == XMLStreamConstants.START_ELEMENT && "is".equals(reader.getLocalName())) {
                inline = readText(reader, "is");
            } else if (event == XMLStreamConstants.END_ELEMENT && "c".equals(reader.getLocalName())) {
                break;
            }
        }
        if ("inlineStr".equals(type)) {
            return inline;
        }
        if (value.isBlank() || "e".equals(type)) {
            return "";
        }
        if ("s".equals(type)) {
            return strings.get(Integer.parseInt(value.strip()));
        }
        if ("b".equals(type)) {
            return String.valueOf("1".equals(value));
        }
        if ("str".equals(type) || "d".equals(type)) {
            return value;
        }
        int index = style == null ? 0 : Integer.parseInt(style);
        Format format = index < formats.size() ? formats.get(index) : new Format(0, null);
        return SheetNumber.format(Double.parseDouble(value), format.index(), format.pattern(), is1904);
    }

    private static XMLStreamReader open(byte[] xml) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory.createXMLStreamReader(new ByteArrayInputStream(xml));
    }

    private static boolean isTrue(XMLStreamReader reader, String name) {
        String value = reader.getAttributeValue(null, name);
        return "1".equals(value) || "true".equals(value);
    }

    private static int number(XMLStreamReader reader, String name) {
        return Integer.parseInt(reader.getAttributeValue(null, name));
    }

    /** "AB12"의 열 */
    private static int columnOf(String address) {
        int column = 0;
        for (char letter : address.replaceAll("[^A-Z]", "").toCharArray()) {
            column = column * 26 + letter - 'A' + 1;
        }
        return column - 1;
    }

    private static int rowOf(String address) {
        String row = address.replaceAll("\\D", "");
        return row.isEmpty() ? 0 : Integer.parseInt(row) - 1;
    }

    private record Format(int index, String pattern) {
    }
}
