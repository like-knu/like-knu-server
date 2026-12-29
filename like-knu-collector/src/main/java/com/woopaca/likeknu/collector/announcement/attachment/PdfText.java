package com.woopaca.likeknu.collector.announcement.attachment;

import com.woopaca.likeknu.collector.announcement.attachment.DocumentTable.Cell;
import com.woopaca.likeknu.collector.announcement.attachment.PdfTable.Area;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.PDFTextStripperByArea;

import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * PDF의 글자와 표를 읽는다. 글자만 차례로 뽑으면 합쳐진 칸의 날짜가 다른 행에 섞이므로, 표는 선을 보고 칸을 나눠 읽는다.
 */
final class PdfText {

    private static final int MAX_PAGES = 30;
    /** 표로 나눠 읽었을 때 빠진 글자가 이보다 많으면 표를 잘못 찾은 것으로 본다. */
    private static final double MAX_LOSS = 0.02;

    private PdfText() {
    }

    static String read(byte[] file) throws IOException {
        try (PDDocument document = Loader.loadPDF(file)) {
            StringBuilder text = new StringBuilder();
            for (int page = 1; page <= Math.min(document.getNumberOfPages(), MAX_PAGES); page++) {
                text.append(readPage(document, page)).append('\n');
            }
            return text.toString();
        }
    }

    private static String readPage(PDDocument document, int number) throws IOException {
        // 문서에 적힌 순서대로 읽어야 여러 단으로 나뉜 글이 섞이지 않는다.
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(number);
        stripper.setEndPage(number);
        String plain = stripper.getText(document);

        PDPage page = document.getPage(number - 1);
        List<PdfTable> tables = page.getRotation() == 0 ? PdfTable.findAll(page) : List.of();
        if (tables.isEmpty()) {
            return plain;
        }
        String structured = readWithTables(page, tables);
        return countLetters(structured) >= countLetters(plain) * (1 - MAX_LOSS) ? structured : plain;
    }

    /** 표의 칸과 표 바깥을 구역으로 나누어 위에서부터 읽는다. */
    private static String readWithTables(PDPage page, List<PdfTable> tables) throws IOException {
        PDFTextStripperByArea stripper = new PDFTextStripperByArea();
        stripper.setSortByPosition(true);
        double width = page.getCropBox().getWidth();
        double height = page.getCropBox().getHeight();
        List<Supplier<String>> parts = new ArrayList<>();
        List<Area> tableAreas = tables.stream()
                .map(table -> new Area(table.left(), table.top(), table.right(), table.bottom()))
                .toList();
        double bottom = 0;
        for (PdfTable table : tables) {
            if (table.top() > bottom) {
                parts.add(addOutside(stripper, new Area(0, bottom, width, table.top()), tableAreas));
            }
            parts.add(addOutside(stripper, new Area(0, table.top(), table.left(), table.bottom()), tableAreas));
            parts.add(addTable(stripper, table));
            parts.add(addOutside(stripper, new Area(table.right(), table.top(), width, table.bottom()), tableAreas));
            bottom = Math.max(bottom, table.bottom());
        }
        parts.add(addOutside(stripper, new Area(0, bottom, width, height), tableAreas));
        stripper.extractRegions(page);
        return parts.stream().map(Supplier::get).collect(Collectors.joining("\n"));
    }

    private static Supplier<String> addTable(PDFTextStripperByArea stripper, PdfTable table) {
        record Region(PdfTable.Region cell, Supplier<String> text) {
        }
        List<Region> regions = table.cells()
                .stream()
                .map(cell -> new Region(cell, addOutside(stripper, cell.area(), findInner(cell, table))))
                .toList();
        return () -> DocumentTable.toText(regions.stream()
                .map(region -> new Cell(region.cell().row(), region.cell().column(), region.cell().rowSpan(),
                        region.cell().columnSpan(), region.text().get()))
                .toList());
    }

    /** 큰 칸이 다른 칸을 둘러싸고 있으면, 큰 칸에서 빼야 할 안쪽 칸을 찾는다. */
    private static List<Area> findInner(PdfTable.Region cell, PdfTable table) {
        return table.cells()
                .stream()
                .filter(other -> other != cell && cell.row() <= other.row() && cell.column() <= other.column()
                        && other.row() + other.rowSpan() <= cell.row() + cell.rowSpan()
                        && other.column() + other.columnSpan() <= cell.column() + cell.columnSpan())
                .map(PdfTable.Region::area)
                .toList();
    }

    /** 한 글자는 한 구역에만 들어가므로, 나란히 놓인 표나 안쪽 칸의 글자를 가져오지 않도록 그 자리를 뺀다. */
    private static Supplier<String> addOutside(PDFTextStripperByArea stripper, Area area, List<Area> excluded) {
        List<Rectangle2D> rectangles = excluded.stream().map(PdfText::toRectangle).toList();
        String name = String.valueOf(stripper.getRegions().size());
        stripper.addRegion(name, new Rectangle2D.Double(
                area.left(), area.top(), area.right() - area.left(), area.bottom() - area.top()) {
            @Override
            public boolean contains(double x, double y) {
                return super.contains(x, y) && rectangles.stream().noneMatch(rectangle -> rectangle.contains(x, y));
            }
        });
        return () -> stripper.getTextForRegion(name);
    }

    private static Rectangle2D toRectangle(Area area) {
        return new Rectangle2D.Double(area.left(), area.top(), area.right() - area.left(), area.bottom() - area.top());
    }

    private static long countLetters(String text) {
        return text.chars().filter(Character::isLetterOrDigit).count();
    }
}
