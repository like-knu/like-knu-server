package com.woopaca.likeknu.collector.announcement.attachment;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 옛 엑셀(xls) 문서의 글자를 읽는다. 숨긴 시트와 행, 열은 읽지 않는다.
 */
final class XlsText {

    /** 파일 전체를 메모리에 펼쳐서 읽으므로 다른 문서의 본문과 같은 크기로 막는다. */
    private static final int MAX_SIZE = 3 * 1024 * 1024;

    private XlsText() {
    }

    /** hwp와 파일의 첫 글자가 같아 안에 든 것으로 구분한다. */
    static boolean matches(byte[] file) {
        try (POIFSFileSystem files = new POIFSFileSystem(new ByteArrayInputStream(file))) {
            return files.getRoot().hasEntryCaseInsensitive("Workbook");
        } catch (IOException | RuntimeException exception) {
            return false;
        }
    }

    static String read(byte[] file) throws IOException {
        if (file.length > MAX_SIZE) {
            throw new IllegalArgumentException("본문이 너무 큰 문서");
        }
        try (HSSFWorkbook workbook = new HSSFWorkbook(new ByteArrayInputStream(file))) {
            boolean is1904 = workbook.getInternalWorkbook().isUsing1904DateWindowing();
            Map<String, SheetTable> sheets = new LinkedHashMap<>();
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                if (!workbook.isSheetHidden(i) && !workbook.isSheetVeryHidden(i)) {
                    sheets.put(workbook.getSheetName(i), toTable(workbook.getSheetAt(i), is1904));
                }
            }
            return XlsxText.join(sheets);
        }
    }

    private static SheetTable toTable(Sheet sheet, boolean is1904) {
        SheetTable table = new SheetTable();
        for (Row row : sheet) {
            if (row.getZeroHeight()) {
                continue;
            }
            for (Cell cell : row) {
                if (sheet.isColumnHidden(cell.getColumnIndex())) {
                    continue;
                }
                table.add(row.getRowNum(), cell.getColumnIndex(), toText(cell, is1904));
            }
        }
        for (CellRangeAddress range : sheet.getMergedRegions()) {
            table.merge(range.getFirstRow(), range.getLastRow(), range.getFirstColumn());
        }
        return table;
    }

    private static String toText(Cell cell, boolean is1904) {
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return switch (type) {
            case STRING -> cell.getStringCellValue();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case NUMERIC -> SheetNumber.format(cell.getNumericCellValue(), cell.getCellStyle().getDataFormat(),
                    cell.getCellStyle().getDataFormatString(), is1904);
            default -> "";
        };
    }
}
