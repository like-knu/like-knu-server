package com.woopaca.likeknu.collector.announcement.content;

import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 공지 본문 HTML을 줄과 표의 구조가 남는 글자로 바꾼다.
 */
final class HtmlText {

    private static final int MAX_SPAN = 50;
    private static final Pattern SPACES = Pattern.compile("[\\s\\u00A0\\u200B]+");

    private final StringBuilder text = new StringBuilder();

    private HtmlText() {
    }

    static String from(Element body) {
        HtmlText html = new HtmlText();
        html.appendChildren(body);
        return html.text.toString()
                .lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .reduce((previous, line) -> previous + "\n" + line)
                .orElse("");
    }

    private void appendChildren(Element parent) {
        parent.childNodes().forEach(this::append);
    }

    private void append(Node node) {
        if (node instanceof TextNode textNode) {
            text.append(SPACES.matcher(textNode.getWholeText()).replaceAll(" "));
            return;
        }
        if (!(node instanceof Element element) || element.is("script, style")) {
            return;
        }
        if (element.is("br")) {
            text.append('\n');
            return;
        }
        if (element.is("table") && !isLayout(element)) {
            text.append('\n');
            appendTable(element);
            return;
        }
        if (element.isBlock()) {
            text.append('\n');
            appendChildren(element);
            text.append('\n');
            return;
        }
        appendChildren(element);
    }

    /** 한글 문서를 붙여 넣은 공지는 본문 전체가 표 한 칸에 들어 있기도 하다. */
    private boolean isLayout(Element table) {
        return !table.select("table table").isEmpty() || table.select("td, th").size() <= 1;
    }

    /**
     * 여러 줄에 걸친 칸은 줄마다 다시 적는다. 비워 두면 값이 다른 제목의 것으로 읽힌다.
     */
    private void appendTable(Element table) {
        Map<Integer, Cell> spanning = new HashMap<>();
        for (Element row : table.select("tr")) {
            List<String> values = new ArrayList<>();
            for (Element cell : row.select("> td, > th")) {
                fillSpanning(values, spanning);
                String value = SPACES.matcher(cell.text()).replaceAll(" ").strip();
                int columns = span(cell, "colspan");
                int rows = span(cell, "rowspan");
                for (int i = 0; i < columns; i++) {
                    String columnValue = i == 0 ? value : "";
                    if (rows > 1) {
                        spanning.put(values.size(), new Cell(columnValue, rows - 1));
                    }
                    values.add(columnValue);
                }
            }
            fillSpanning(values, spanning);
            if (values.stream().anyMatch(value -> !value.isEmpty())) {
                text.append(String.join(" | ", values)).append('\n');
            }
        }
    }

    private void fillSpanning(List<String> values, Map<Integer, Cell> spanning) {
        Cell cell = spanning.get(values.size());
        while (cell != null) {
            int column = values.size();
            if (cell.remainingRows() == 1) {
                spanning.remove(column);
            } else {
                spanning.put(column, new Cell(cell.value(), cell.remainingRows() - 1));
            }
            values.add(cell.value());
            cell = spanning.get(values.size());
        }
    }

    private int span(Element cell, String attribute) {
        String value = cell.attr(attribute).strip();
        return value.matches("\\d{1,4}") ? Math.max(1, Math.min(Integer.parseInt(value), MAX_SPAN)) : 1;
    }

    private record Cell(String value, int remainingRows) {
    }
}
