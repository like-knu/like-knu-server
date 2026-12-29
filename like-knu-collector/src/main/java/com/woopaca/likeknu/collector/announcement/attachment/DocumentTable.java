package com.woopaca.likeknu.collector.announcement.attachment;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 문서의 표를 한 줄에 한 행씩, 칸을 '|'로 나눈 글자로 바꾼다.
 */
final class DocumentTable {

    private static final int MAX_CELLS = 5_000;
    /** 여러 행에 걸친 칸을 행마다 다시 적는 길이. 긴 설명은 한 번만 적는다. */
    private static final int MAX_REPEATED_LENGTH = 60;
    private static final String SAME_AS_ABOVE = "(위와 같음)";

    private DocumentTable() {
    }

    /** 여러 행에 걸친 칸을 비워 두면 값이 다른 제목의 것으로 읽히므로 행마다 적는다. */
    static String toText(List<Cell> cells) {
        int rows = cells.stream().mapToInt(cell -> cell.row() + cell.rowSpan()).max().orElse(0);
        int columns = cells.stream().mapToInt(cell -> cell.column() + cell.columnSpan()).max().orElse(0);
        // 문서를 꾸미려고 쓴 한 칸짜리 표는 표로 적지 않는다.
        if (cells.size() == 1 || (long) rows * columns > MAX_CELLS) {
            return cells.stream().map(Cell::text).collect(Collectors.joining("\n"));
        }
        String[][] grid = new String[rows][columns];
        for (Cell cell : cells) {
            // 칸 안에 든 표의 '|'를 남기면 바깥 표의 칸이 밀린다.
            String text = cell.text().strip().replaceAll("\\s*\\n\\s*", " / ").replaceAll("\\s*\\|\\s*", ", ");
            for (int row = 0; row < cell.rowSpan(); row++) {
                grid[cell.row() + row][cell.column()] =
                        row == 0 || text.length() <= MAX_REPEATED_LENGTH ? text : SAME_AS_ABOVE;
            }
        }
        return Arrays.stream(grid)
                .map(DocumentTable::toLine)
                .filter(line -> !line.isEmpty())
                .collect(Collectors.joining("\n"));
    }

    private static String toLine(String[] row) {
        return Arrays.stream(row)
                .map(text -> text == null ? "" : text)
                .collect(Collectors.joining(" | "))
                .replaceAll("[|\\s]+$", "");
    }

    record Cell(int row, int column, int rowSpan, int columnSpan, String text) {
    }
}
