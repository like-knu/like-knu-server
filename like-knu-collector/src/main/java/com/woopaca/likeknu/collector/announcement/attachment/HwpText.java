package com.woopaca.likeknu.collector.announcement.attachment;

import com.woopaca.likeknu.collector.announcement.attachment.DocumentTable.Cell;
import kr.dogfoot.hwplib.object.bodytext.Section;
import kr.dogfoot.hwplib.object.bodytext.control.Control;
import kr.dogfoot.hwplib.object.bodytext.control.ControlEquation;
import kr.dogfoot.hwplib.object.bodytext.control.ControlFootnote;
import kr.dogfoot.hwplib.object.bodytext.control.ControlTable;
import kr.dogfoot.hwplib.object.bodytext.control.gso.ControlContainer;
import kr.dogfoot.hwplib.object.bodytext.control.gso.ControlEllipse;
import kr.dogfoot.hwplib.object.bodytext.control.gso.ControlPolygon;
import kr.dogfoot.hwplib.object.bodytext.control.gso.ControlRectangle;
import kr.dogfoot.hwplib.object.bodytext.control.gso.textbox.TextBox;
import kr.dogfoot.hwplib.object.bodytext.control.table.ListHeaderForCell;
import kr.dogfoot.hwplib.object.bodytext.paragraph.Paragraph;
import kr.dogfoot.hwplib.object.docinfo.DocInfo;
import kr.dogfoot.hwplib.object.fileheader.FileHeader;
import kr.dogfoot.hwplib.reader.ForFileHeader;
import kr.dogfoot.hwplib.reader.bodytext.ForSection;
import kr.dogfoot.hwplib.reader.docinfo.ForDocInfo;
import kr.dogfoot.hwplib.util.compoundFile.reader.CompoundFileReader;
import kr.dogfoot.hwplib.util.compoundFile.reader.StreamReader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * 한글(hwp) 문서의 글자와 표를 읽는다.
 */
final class HwpText {

    /** 압축을 풀었을 때 메모리를 다 쓰지 않도록 막는 크기. 공지에 붙은 문서는 대부분 1MB가 안 된다. */
    private static final int MAX_SIZE = 8 * 1024 * 1024;
    /** 배포용 문서의 본문 앞에 붙는, 암호를 푸는 정보의 크기 */
    private static final int DISTRIBUTION_HEADER_SIZE = 260;

    private HwpText() {
    }

    /** HWPReader로 열면 문서 안의 이미지까지 모두 메모리에 풀리므로 본문만 골라 읽는다. */
    static String read(byte[] file) throws Exception {
        CompoundFileReader reader = new CompoundFileReader(new ByteArrayInputStream(file));
        try {
            FileHeader header = new FileHeader();
            StreamReader headerStream = reader.getChildStreamReader("FileHeader", false, null);
            ForFileHeader.read(header, headerStream);
            headerStream.close();
            if (header.hasPassword()) {
                throw new IllegalArgumentException("암호가 걸린 문서");
            }
            long remaining = MAX_SIZE - measure(reader, "DocInfo", false, header);
            DocInfo info = new DocInfo();
            StreamReader infoStream = reader.getChildStreamReader("DocInfo", header.isCompressed(), header.getVersion());
            new ForDocInfo().read(info, infoStream);
            infoStream.close();

            reader.moveChildStorage(header.isDistribution() ? "ViewText" : "BodyText");
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < info.getDocumentProperties().getSectionCount(); i++) {
                remaining -= measure(reader, "Section" + i, header.isDistribution(), header);
                if (remaining < 0) {
                    throw new IllegalArgumentException("본문이 너무 큰 문서");
                }
                StreamReader stream = header.isDistribution()
                        ? reader.getChildStreamReaderForDistribution("Section" + i, header.isCompressed(), header.getVersion())
                        : reader.getChildStreamReader("Section" + i, header.isCompressed(), header.getVersion());
                stream.setDocInfo(info);
                Section section = new Section();
                ForSection.read(section, stream);
                stream.close();
                text.append(toText(section));
            }
            return text.toString();
        } finally {
            reader.close();
        }
    }

    /** hwplib는 압축을 크기 제한 없이 풀므로 먼저 크기만 잰다. 제한을 넘으면 거기서 멈춘다. */
    private static long measure(CompoundFileReader reader, String name, boolean isDistribution, FileHeader header)
            throws Exception {
        if (!header.isCompressed()) {
            return 0;
        }
        StreamReader stream = isDistribution
                ? reader.getChildStreamReaderForDistribution(name, false, header.getVersion())
                : reader.getChildStreamReader(name, false, header.getVersion());
        InputStream compressed = toInputStream(stream, stream.getSize() - (isDistribution ? DISTRIBUTION_HEADER_SIZE : 0));
        Inflater inflater = new Inflater(true);
        try (InputStream content = new InflaterInputStream(compressed, inflater)) {
            byte[] buffer = new byte[8192];
            long size = 0;
            for (int read = content.read(buffer); read != -1; read = content.read(buffer)) {
                size += read;
                if (size > MAX_SIZE) {
                    throw new IllegalArgumentException("본문이 너무 큰 문서");
                }
            }
            return size;
        } finally {
            inflater.end();
            stream.close();
        }
    }

    /** StreamReader는 여러 글자를 한 번에 읽으면 덜 읽고도 알리지 않아 하나씩 읽는다. */
    private static InputStream toInputStream(StreamReader stream, long size) {
        return new InputStream() {
            private final byte[] next = new byte[1];
            private long remaining = size;

            @Override
            public int read() throws IOException {
                if (remaining <= 0) {
                    return -1;
                }
                stream.readBytes(next);
                remaining--;
                return next[0] & 0xFF;
            }
        };
    }

    private static String toText(Iterable<Paragraph> paragraphs) throws Exception {
        StringBuilder text = new StringBuilder();
        for (Paragraph paragraph : paragraphs) {
            if (paragraph.getText() != null) {
                text.append(paragraph.getNormalString());
            }
            if (paragraph.getControlList() != null) {
                for (Control control : paragraph.getControlList()) {
                    text.append(toText(control));
                }
            }
            text.append('\n');
        }
        return text.toString();
    }

    private static String toText(Control control) throws Exception {
        if (control instanceof ControlTable table) {
            return "\n" + toText(table) + "\n";
        }
        if (control instanceof ControlEquation equation) {
            return " " + equation.getEQEdit().getScript().toUTF16LEString() + " ";
        }
        if (control instanceof ControlFootnote footnote) {
            return " (각주: " + toText(footnote.getParagraphList()).strip() + ") ";
        }
        if (control instanceof ControlRectangle rectangle) {
            return toText(rectangle.getTextBox());
        }
        if (control instanceof ControlEllipse ellipse) {
            return toText(ellipse.getTextBox());
        }
        if (control instanceof ControlPolygon polygon) {
            return toText(polygon.getTextBox());
        }
        if (control instanceof ControlContainer container) {
            StringBuilder text = new StringBuilder();
            for (Control child : container.getChildControlList()) {
                text.append(toText(child));
            }
            return text.toString();
        }
        return "";
    }

    private static String toText(TextBox box) throws Exception {
        return box == null ? "" : "\n" + toText(box.getParagraphList());
    }

    private static String toText(ControlTable table) throws Exception {
        List<Cell> cells = new ArrayList<>();
        for (var row : table.getRowList()) {
            for (var cell : row.getCellList()) {
                ListHeaderForCell header = cell.getListHeader();
                cells.add(new Cell(header.getRowIndex(), header.getColIndex(), header.getRowSpan(),
                        header.getColSpan(), toText(cell.getParagraphList())));
            }
        }
        return DocumentTable.toText(cells);
    }
}
