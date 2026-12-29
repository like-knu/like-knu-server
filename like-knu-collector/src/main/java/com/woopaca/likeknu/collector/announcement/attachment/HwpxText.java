package com.woopaca.likeknu.collector.announcement.attachment;

import com.woopaca.likeknu.collector.announcement.attachment.DocumentTable.Cell;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.Text;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 한글(hwpx) 문서의 글자와 표를 읽는다. 본문이 XML로 들어 있는 압축 파일이다.
 */
final class HwpxText {

    private static final Pattern SECTION = Pattern.compile("Contents/section(\\d+)\\.xml");
    /** 압축을 풀었을 때 메모리를 다 쓰지 않도록 막는 크기. 공지에 붙은 문서는 대부분 1MB가 안 된다. */
    private static final int MAX_XML_SIZE = 8 * 1024 * 1024;

    private HwpxText() {
    }

    static String read(byte[] file) throws Exception {
        Map<Integer, byte[]> sections = new TreeMap<>();
        int remaining = MAX_XML_SIZE;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                Matcher section = SECTION.matcher(entry.getName());
                if (!section.matches()) {
                    continue;
                }
                byte[] xml = zip.readNBytes(remaining + 1);
                remaining -= xml.length;
                if (remaining < 0) {
                    throw new IllegalArgumentException("본문이 너무 큰 문서");
                }
                sections.put(Integer.parseInt(section.group(1)), xml);
            }
        }
        if (sections.isEmpty()) {
            throw new IllegalArgumentException("본문이 없는 문서");
        }
        DocumentBuilder builder = createBuilder();
        StringBuilder text = new StringBuilder();
        for (byte[] xml : sections.values()) {
            appendChildren(builder.parse(new ByteArrayInputStream(xml)).getDocumentElement(), text);
        }
        return text.toString();
    }

    private static DocumentBuilder createBuilder() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder();
    }

    private static void appendChildren(Node parent, StringBuilder text) {
        children(parent).forEach(child -> append(child, text));
    }

    private static void append(Node node, StringBuilder text) {
        if (node instanceof Text characters) {
            // 글자는 t 안에만 있다. 나머지는 태그 사이의 공백이다.
            if ("t".equals(node.getParentNode().getLocalName())) {
                text.append(characters.getNodeValue());
            }
            return;
        }
        if (!(node instanceof Element)) {
            return;
        }
        switch (node.getLocalName()) {
            case "p" -> {
                appendChildren(node, text);
                text.append('\n');
            }
            case "lineBreak" -> text.append('\n');
            case "tab", "nbSpace", "fwSpace" -> text.append(' ');
            case "tbl" -> text.append('\n').append(toTable(node)).append('\n');
            case "script" -> text.append(' ').append(node.getTextContent()).append(' ');
            case "footNote" -> {
                StringBuilder note = new StringBuilder();
                appendChildren(node, note);
                text.append(" (각주: ").append(note.toString().strip()).append(") ");
            }
            case "secPr", "header", "footer" -> {
            }
            default -> appendChildren(node, text);
        }
    }

    private static String toTable(Node table) {
        List<Cell> cells = new ArrayList<>();
        children(table, "tr").forEach(row -> children(row, "tc").forEach(cell -> cells.add(toCell(cell))));
        return DocumentTable.toText(cells);
    }

    private static Cell toCell(Node cell) {
        Element address = (Element) children(cell, "cellAddr").findFirst().orElseThrow();
        Element span = (Element) children(cell, "cellSpan").findFirst().orElseThrow();
        StringBuilder text = new StringBuilder();
        appendChildren(cell, text);
        return new Cell(number(address, "rowAddr"), number(address, "colAddr"),
                number(span, "rowSpan"), number(span, "colSpan"), text.toString());
    }

    private static int number(Element element, String attribute) {
        return Integer.parseInt(element.getAttribute(attribute));
    }

    private static Stream<Node> children(Node parent, String name) {
        return children(parent).filter(child -> name.equals(child.getLocalName()));
    }

    private static Stream<Node> children(Node parent) {
        return IntStream.range(0, parent.getChildNodes().getLength()).mapToObj(parent.getChildNodes()::item);
    }
}
