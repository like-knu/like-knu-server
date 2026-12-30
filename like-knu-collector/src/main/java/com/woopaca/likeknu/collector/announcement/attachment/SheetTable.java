package com.woopaca.likeknu.collector.announcement.attachment;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 엑셀 시트 하나를 한 줄에 한 행씩, 칸을 '|'로 나눈 글자로 바꾼다. 빈 행과 빈 열은 뺀다.
 */
final class SheetTable {

    /** 챗봇은 앞부분만 쓰므로 이보다 긴 시트는 뒤를 버린다. */
    private static final int MAX_LENGTH = 100_000;
    /** 여러 행에 걸친 칸을 행마다 다시 적는 길이 */
    private static final int MAX_REPEATED_LENGTH = 60;

    private final TreeMap<Integer, TreeMap<Integer, String>> rows = new TreeMap<>();
    private final List<int[]> merges = new ArrayList<>();
    private final Set<Integer> hiddenColumns = new HashSet<>();
    private int length;

    void add(int row, int column, String text) {
        String value = text.strip().replaceAll("\\s*\\R\\s*", " / ").replaceAll("\\s*\\|\\s*", ", ");
        if (value.isEmpty() || length > MAX_LENGTH) {
            return;
        }
        length += value.length();
        rows.computeIfAbsent(row, key -> new TreeMap<>()).put(column, value);
    }

    void hideColumn(int column) {
        hiddenColumns.add(column);
    }

    void merge(int firstRow, int lastRow, int column) {
        if (lastRow > firstRow) {
            merges.add(new int[]{firstRow, lastRow, column});
        }
    }

    void countPeople(PeopleNames people) {
        removeHidden();
        people.add(rows.values());
    }

    String toText() {
        removeHidden();
        for (int[] merge : merges) {
            String text = rows.getOrDefault(merge[0], new TreeMap<>()).get(merge[2]);
            if (text != null) {
                String repeated = text.length() <= MAX_REPEATED_LENGTH ? text : DocumentTable.SAME_AS_ABOVE;
                rows.subMap(merge[0], false, merge[1], true).values()
                        .forEach(row -> row.putIfAbsent(merge[2], repeated));
            }
        }
        Set<Integer> columns = new TreeSet<>();
        rows.values().forEach(row -> columns.addAll(row.keySet()));
        return rows.values().stream()
                .map(row -> columns.stream()
                        .map(column -> row.getOrDefault(column, ""))
                        .collect(Collectors.joining(" | "))
                        .replaceAll("[|\\s]+$", ""))
                .filter(line -> !line.isEmpty())
                .collect(Collectors.joining("\n"));
    }

    private void removeHidden() {
        rows.values().forEach(row -> row.keySet().removeAll(hiddenColumns));
    }
}
