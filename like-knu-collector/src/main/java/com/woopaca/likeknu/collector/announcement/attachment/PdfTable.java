package com.woopaca.likeknu.collector.announcement.attachment;

import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;

import java.awt.geom.Point2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;

/**
 * PDF 한 쪽에 그려진 선으로 찾은 표. 좌표는 왼쪽 위가 0이다.
 */
record PdfTable(double left, double top, double right, double bottom, List<Region> cells) {

    /** 같은 선으로 볼 거리 */
    private static final double TOLERANCE = 3;
    private static final double MAX_THICKNESS = 1.5;
    private static final double MIN_LENGTH = 4;
    /** 글자 강조나 장식으로 그린 작은 상자를 표로 보지 않는다. */
    private static final double MIN_WIDTH = 80;
    private static final double MIN_HEIGHT = 12;
    /** 선이 이보다 많으면 표가 아니라 그림이다. */
    private static final int MAX_LINES = 3_000;
    private static final int MAX_CELLS = 3_000;

    /** 겹친 표는 칸이 많은 것만 남긴다. */
    static List<PdfTable> findAll(PDPage page) throws IOException {
        LineReader reader = new LineReader(page);
        reader.processPage(page);
        if (reader.lines.size() > MAX_LINES) {
            return List.of();
        }
        List<PdfTable> tables = new ArrayList<>();
        groupTouching(List.copyOf(reader.lines))
                .stream()
                .map(PdfTable::from)
                .filter(table -> table != null)
                .sorted(Comparator.comparingInt((PdfTable table) -> table.cells().size()).reversed())
                .filter(table -> tables.stream().noneMatch(table::overlaps))
                .forEach(tables::add);
        tables.sort(Comparator.comparingDouble(PdfTable::top).thenComparingDouble(PdfTable::left));
        return tables;
    }

    private boolean overlaps(PdfTable other) {
        return left < other.right && other.left < right && top < other.bottom && other.top < bottom;
    }

    private static List<List<Area>> groupTouching(List<Area> lines) {
        int[] parents = IntStream.range(0, lines.size()).toArray();
        for (int i = 0; i < lines.size(); i++) {
            for (int j = i + 1; j < lines.size(); j++) {
                if (lines.get(i).touches(lines.get(j))) {
                    parents[root(parents, i)] = root(parents, j);
                }
            }
        }
        Map<Integer, List<Area>> groups = new LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            groups.computeIfAbsent(root(parents, i), ignored -> new ArrayList<>()).add(lines.get(i));
        }
        return List.copyOf(groups.values());
    }

    private static PdfTable from(List<Area> lines) {
        List<Area> horizontals = lines.stream().filter(Area::isHorizontal).toList();
        List<Area> verticals = lines.stream().filter(line -> !line.isHorizontal()).toList();
        double[] xs = mergeClose(verticals.stream().mapToDouble(Area::centerX));
        double[] ys = mergeClose(horizontals.stream().mapToDouble(Area::centerY));
        int columns = xs.length - 1;
        int rows = ys.length - 1;
        if (columns < 1 || rows < 1 || rows * columns < 2 || rows * columns > MAX_CELLS
                || xs[columns] - xs[0] < MIN_WIDTH || ys[rows] - ys[0] < MIN_HEIGHT) {
            return null;
        }
        // 사이에 선이 없는 칸은 합쳐진 칸이다.
        int[] parents = IntStream.range(0, rows * columns).toArray();
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int cell = row * columns + column;
                double x = (xs[column] + xs[column + 1]) / 2;
                double y = (ys[row] + ys[row + 1]) / 2;
                if (column + 1 < columns && !hasVertical(verticals, xs[column + 1], y)) {
                    parents[root(parents, cell)] = root(parents, cell + 1);
                }
                if (row + 1 < rows && !hasHorizontal(horizontals, x, ys[row + 1])) {
                    parents[root(parents, cell)] = root(parents, cell + columns);
                }
            }
        }
        Map<Integer, List<Integer>> merged = new LinkedHashMap<>();
        for (int cell = 0; cell < parents.length; cell++) {
            merged.computeIfAbsent(root(parents, cell), ignored -> new ArrayList<>()).add(cell);
        }
        List<Region> regions = merged.values().stream().map(cells -> toRegion(cells, columns, xs, ys)).toList();
        return new PdfTable(xs[0], ys[0], xs[columns], ys[rows], regions);
    }

    private static Region toRegion(List<Integer> cells, int columns, double[] xs, double[] ys) {
        int top = cells.stream().mapToInt(cell -> cell / columns).min().orElseThrow();
        int bottom = cells.stream().mapToInt(cell -> cell / columns).max().orElseThrow() + 1;
        int left = cells.stream().mapToInt(cell -> cell % columns).min().orElseThrow();
        int right = cells.stream().mapToInt(cell -> cell % columns).max().orElseThrow() + 1;
        return new Region(top, left, bottom - top, right - left, new Area(xs[left], ys[top], xs[right], ys[bottom]));
    }

    private static boolean hasVertical(List<Area> verticals, double x, double y) {
        return verticals.stream().anyMatch(line ->
                Math.abs(line.centerX() - x) < TOLERANCE && line.top() - 1 <= y && y <= line.bottom() + 1);
    }

    private static boolean hasHorizontal(List<Area> horizontals, double x, double y) {
        return horizontals.stream().anyMatch(line ->
                Math.abs(line.centerY() - y) < TOLERANCE && line.left() - 1 <= x && x <= line.right() + 1);
    }

    private static double[] mergeClose(DoubleStream values) {
        List<Double> merged = new ArrayList<>();
        values.sorted().forEach(value -> {
            if (merged.isEmpty() || value - merged.get(merged.size() - 1) > TOLERANCE) {
                merged.add(value);
            }
        });
        return merged.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private static int root(int[] parents, int index) {
        while (parents[index] != index) {
            parents[index] = parents[parents[index]];
            index = parents[index];
        }
        return index;
    }

    record Region(int row, int column, int rowSpan, int columnSpan, Area area) {
    }

    record Area(double left, double top, double right, double bottom) {

        private boolean isHorizontal() {
            return right - left >= bottom - top;
        }

        private double centerX() {
            return (left + right) / 2;
        }

        private double centerY() {
            return (top + bottom) / 2;
        }

        private boolean touches(Area other) {
            return left - TOLERANCE <= other.right && other.left - TOLERANCE <= right
                    && top - TOLERANCE <= other.bottom && other.top - TOLERANCE <= bottom;
        }
    }

    /** 화면에 그려지는 가로선과 세로선만 모은다. 얇게 칠한 사각형도 선으로 본다. */
    private static final class LineReader extends PDFGraphicsStreamEngine {

        private final Set<Area> lines = new HashSet<>();
        private final List<Area> path = new ArrayList<>();
        private final PDRectangle box;
        private Point2D start = new Point2D.Double();
        private Point2D current = new Point2D.Double();

        private LineReader(PDPage page) {
            super(page);
            this.box = page.getCropBox();
        }

        @Override
        public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
            addLine(p0, p1);
            addLine(p1, p2);
            addLine(p2, p3);
            addLine(p3, p0);
        }

        @Override
        public void moveTo(float x, float y) {
            start = new Point2D.Double(x, y);
            current = start;
        }

        @Override
        public void lineTo(float x, float y) {
            Point2D next = new Point2D.Double(x, y);
            addLine(current, next);
            current = next;
        }

        @Override
        public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
            current = new Point2D.Double(x3, y3);
        }

        @Override
        public Point2D getCurrentPoint() {
            return current;
        }

        @Override
        public void strokePath() {
            drawPath();
        }

        @Override
        public void fillPath(int windingRule) {
            drawPath();
        }

        @Override
        public void fillAndStrokePath(int windingRule) {
            drawPath();
        }

        @Override
        public void endPath() {
            path.clear();
        }

        @Override
        public void closePath() {
            addLine(current, start);
            current = start;
        }

        @Override
        public void clip(int windingRule) {
        }

        @Override
        public void shadingFill(COSName shadingName) {
        }

        @Override
        public void drawImage(PDImage image) {
        }

        private void drawPath() {
            path.stream()
                    .filter(line -> Math.min(line.right() - line.left(), line.bottom() - line.top()) < MAX_THICKNESS)
                    .filter(line -> Math.max(line.right() - line.left(), line.bottom() - line.top()) > MIN_LENGTH)
                    .forEach(lines::add);
            path.clear();
        }

        private void addLine(Point2D from, Point2D to) {
            path.add(new Area(
                    round(Math.min(from.getX(), to.getX()) - box.getLowerLeftX()),
                    round(box.getUpperRightY() - Math.max(from.getY(), to.getY())),
                    round(Math.max(from.getX(), to.getX()) - box.getLowerLeftX()),
                    round(box.getUpperRightY() - Math.min(from.getY(), to.getY()))));
        }

        /** 겹쳐 그린 같은 선을 한 번만 센다. */
        private static double round(double value) {
            return Math.round(value * 10) / 10.0;
        }
    }
}
