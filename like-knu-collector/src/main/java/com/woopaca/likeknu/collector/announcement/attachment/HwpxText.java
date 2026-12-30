package com.woopaca.likeknu.collector.announcement.attachment;

import com.woopaca.likeknu.collector.announcement.attachment.DocumentTable.Cell;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * 한글(hwpx) 문서의 글자와 표를 읽는다. 본문이 XML로 들어 있는 압축 파일이다.
 */
final class HwpxText {

    private static final Pattern SECTION = Pattern.compile("Contents/section(\\d+)\\.xml");

    private HwpxText() {
    }

    static boolean matches(Map<String, byte[]> entries) {
        return entries.keySet().stream().anyMatch(name -> SECTION.matcher(name).matches());
    }

    static String read(Map<String, byte[]> entries) throws Exception {
        Map<Integer, byte[]> sections = new TreeMap<>();
        entries.forEach((name, xml) -> {
            Matcher section = SECTION.matcher(name);
            if (section.matches()) {
                sections.put(Integer.parseInt(section.group(1)), xml);
            }
        });
        StringBuilder text = new StringBuilder();
        for (byte[] xml : sections.values()) {
            appendChildren(ZippedXml.parse(xml), text);
        }
        return text.toString();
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
