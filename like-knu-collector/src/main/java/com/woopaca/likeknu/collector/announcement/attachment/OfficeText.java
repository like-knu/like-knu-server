package com.woopaca.likeknu.collector.announcement.attachment;

import com.woopaca.likeknu.collector.announcement.attachment.DocumentTable.Cell;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * 워드(docx)와 파워포인트(pptx)의 글자와 표를 읽는다. 두 형식은 문단과 표의 태그 이름이 같다.
 */
final class OfficeText {

    private static final String WORD = "word/document.xml";
    private static final String PRESENTATION = "ppt/presentation.xml";

    private final PeopleNames people = new PeopleNames();

    private OfficeText() {
    }

    static boolean matches(Map<String, byte[]> entries) {
        return entries.containsKey(WORD) || entries.containsKey(PRESENTATION);
    }

    /** @throws IllegalArgumentException 표에 사람 이름이 나열된 문서일 때 */
    static String read(Map<String, byte[]> entries) throws Exception {
        OfficeText document = new OfficeText();
        String text = document.toText(entries);
        document.people.validate();
        return text;
    }

    private String toText(Map<String, byte[]> entries) throws Exception {
        StringBuilder text = new StringBuilder();
        if (entries.containsKey(WORD)) {
            appendChildren(ZippedXml.parse(entries.get(WORD)), text);
            return text.toString();
        }
        // 슬라이드 파일의 번호는 보이는 순서와 다를 수 있다.
        Map<String, String> relations = ZippedXml.readRelations(entries, "ppt/", "presentation.xml");
        List<Element> slides = ZippedXml.children(ZippedXml.parse(entries.get(PRESENTATION)), "sldIdLst")
                .flatMap(list -> ZippedXml.children(list, "sldId"))
                .toList();
        for (Element slide : slides) {
            byte[] xml = entries.get(relations.get(ZippedXml.relationId(slide)));
            if (xml == null) {
                continue;
            }
            Element root = ZippedXml.parse(xml);
            if (!isFalse(root.getAttribute("show"))) {
                appendChildren(root, text);
            }
        }
        return text.toString();
    }

    private void appendChildren(Node parent, StringBuilder text) {
        ZippedXml.children(parent)
                .filter(Element.class::isInstance)
                .forEach(child -> append((Element) child, text));
    }

    private void append(Element element, StringBuilder text) {
        switch (element.getLocalName()) {
            case "t" -> text.append(element.getTextContent());
            case "p" -> {
                appendChildren(element, text);
                text.append('\n');
            }
            case "br", "cr" -> text.append('\n');
            case "noBreakHyphen" -> text.append('-');
            case "tab" -> text.append(' ');
            case "tbl" -> text.append('\n').append(toTable(element)).append('\n');
            case "fld" -> {
                if (!"slidenum".equals(element.getAttribute("type"))) {
                    appendChildren(element, text);
                }
            }
            // 지운 글자, 글자 모양, 옛 프로그램을 위해 한 번 더 적은 내용은 읽지 않는다.
            case "del", "moveFrom", "pPr", "rPr", "Fallback" -> {
            }
            default -> appendChildren(element, text);
        }
    }

    private String toTable(Element table) {
        List<Cell> cells = new ArrayList<>();
        // 열마다 마지막으로 나온 칸의 위치. 아래로 합쳐진 칸을 만나면 이 칸을 늘린다.
        Map<Integer, Integer> last = new HashMap<>();
        List<Element> rows = descend(table, "tr").toList();
        for (int row = 0; row < rows.size(); row++) {
            int column = property(rows.get(row), "trPr", "gridBefore").map(OfficeText::number).orElse(0);
            for (Element cell : descend(rows.get(row), "tc").toList()) {
                int columnSpan = Math.max(1, property(cell, "tcPr", "gridSpan").map(OfficeText::number)
                        .orElseGet(() -> number(cell.getAttribute("gridSpan"))));
                if (isTrue(cell.getAttribute("hMerge"))) {
                    column++;
                    continue;
                }
                // 파워포인트는 합쳐진 칸도 하나씩 적고 hMerge로 표시한다.
                boolean isPowerPoint = cell.hasAttribute("gridSpan");
                boolean isMerged = isTrue(cell.getAttribute("vMerge")) || property(cell, "tcPr", "vMerge")
                        .filter(value -> !"restart".equals(value)).isPresent();
                Integer above = last.get(column);
                if (isMerged && above != null) {
                    Cell merged = cells.get(above);
                    cells.set(above, new Cell(merged.row(), merged.column(), row - merged.row() + 1,
                            merged.columnSpan(), merged.text()));
                } else {
                    StringBuilder text = new StringBuilder();
                    appendChildren(cell, text);
                    last.put(column, cells.size());
                    cells.add(new Cell(row, column, 1, columnSpan, text.toString()));
                }
                column += isPowerPoint ? 1 : columnSpan;
            }
        }
        Map<Integer, Map<Integer, String>> texts = new TreeMap<>();
        cells.forEach(cell -> texts.computeIfAbsent(cell.row(), row -> new TreeMap<>()).put(cell.column(), cell.text()));
        people.add(texts.values());
        return DocumentTable.toText(cells);
    }

    /** 입력 칸(sdt)으로 감싼 행과 칸도 찾는다. */
    private static Stream<Element> descend(Element parent, String name) {
        return ZippedXml.children(parent)
                .filter(Element.class::isInstance)
                .map(Element.class::cast)
                .flatMap(child -> {
                    if (name.equals(child.getLocalName())) {
                        return Stream.of(child);
                    }
                    return List.of("sdt", "sdtContent", "ins").contains(child.getLocalName())
                            ? descend(child, name) : Stream.empty();
                });
    }

    private static Optional<String> property(Element element, String group, String name) {
        return ZippedXml.children(element, group)
                .flatMap(properties -> ZippedXml.children(properties, name))
                .map(property -> ZippedXml.attribute(property, "val"))
                .findFirst();
    }

    private static int number(String value) {
        return value.isEmpty() ? 0 : Integer.parseInt(value);
    }

    private static boolean isTrue(String value) {
        return "1".equals(value) || "true".equals(value);
    }

    private static boolean isFalse(String value) {
        return "0".equals(value) || "false".equals(value);
    }
}
