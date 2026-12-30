package com.woopaca.likeknu.collector.announcement.attachment;

import org.w3c.dom.Attr;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * hwpx, docx, xlsx, pptx처럼 XML을 압축한 문서를 푼다.
 */
final class ZippedXml {

    /** 글자가 들어 있는 파일. 이미지나 글꼴은 풀지 않는다. */
    private static final Pattern NEEDED = Pattern.compile("Contents/section\\d+\\.xml|word/document\\.xml"
            + "|xl/(?:workbook|sharedStrings|styles|worksheets/[^/]+)\\.xml|xl/_rels/workbook\\.xml\\.rels"
            + "|ppt/(?:presentation|slides/[^/]+)\\.xml|ppt/_rels/presentation\\.xml\\.rels");
    /**
     * 압축을 풀었을 때 메모리를 다 쓰지 않도록 막는 크기. XML을 펼치면 이보다 10배쯤 커지는데 운영 서버의 힙은 256MB다.
     * 2026년 12월에 공지 715개를 확인했을 때 가장 큰 본문이 1MB였다.
     */
    private static final int MAX_SIZE = 3 * 1024 * 1024;

    private ZippedXml() {
    }

    static Map<String, byte[]> read(byte[] file) throws IOException {
        Map<String, byte[]> entries = new HashMap<>();
        int remaining = MAX_SIZE;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (!NEEDED.matcher(entry.getName()).matches()) {
                    continue;
                }
                byte[] xml = zip.readNBytes(remaining + 1);
                remaining -= xml.length;
                if (remaining < 0) {
                    throw new IllegalArgumentException("본문이 너무 큰 문서");
                }
                entries.put(entry.getName(), xml);
            }
        }
        return entries;
    }

    static Element parse(byte[] xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml)).getDocumentElement();
    }

    /** @return 문서 안에서 가리키는 id와 파일 경로 */
    static Map<String, String> readRelations(Map<String, byte[]> entries, String folder, String name) throws Exception {
        Map<String, String> relations = new LinkedHashMap<>();
        byte[] xml = entries.get(folder + "_rels/" + name + ".rels");
        if (xml != null) {
            children(parse(xml), "Relationship").forEach(relation -> {
                String target = relation.getAttribute("Target");
                relations.put(relation.getAttribute("Id"), target.startsWith("/") ? target.substring(1) : folder + target);
            });
        }
        return relations;
    }

    /** @return r:id 속성 */
    static String relationId(Element element) {
        return attributes(element)
                .filter(attribute -> "id".equals(attribute.getLocalName())
                        && String.valueOf(attribute.getNamespaceURI()).contains("relationships"))
                .map(Attr::getValue)
                .findFirst()
                .orElse("");
    }

    /** @return 이름 앞의 구분(w: 같은 것)과 관계없이 찾은 속성. 없으면 빈 문자열 */
    static String attribute(Element element, String name) {
        return attributes(element)
                .filter(attribute -> name.equals(attribute.getLocalName()))
                .map(Attr::getValue)
                .findFirst()
                .orElse("");
    }

    static Stream<Element> children(Node parent, String name) {
        return children(parent)
                .filter(child -> child instanceof Element && name.equals(child.getLocalName()))
                .map(Element.class::cast);
    }

    static Stream<Node> children(Node parent) {
        return IntStream.range(0, parent.getChildNodes().getLength()).mapToObj(parent.getChildNodes()::item);
    }

    private static Stream<Attr> attributes(Element element) {
        return IntStream.range(0, element.getAttributes().getLength())
                .mapToObj(index -> (Attr) element.getAttributes().item(index));
    }
}
