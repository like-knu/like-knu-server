package com.woopaca.likeknu.collector.announcement.attachment;

import kr.dogfoot.hwplib.object.HWPFile;
import kr.dogfoot.hwplib.org.apache.poi.poifs.filesystem.DirectoryEntry;
import kr.dogfoot.hwplib.org.apache.poi.poifs.filesystem.POIFSFileSystem;
import kr.dogfoot.hwplib.tool.blankfilemaker.BlankFileMaker;
import kr.dogfoot.hwplib.writer.HWPWriter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttachmentTextReaderTest {

    private final AttachmentTextReader reader = new AttachmentTextReader();

    @DisplayName("PDF, hwp, hwpx만 읽을 수 있다")
    @Test
    void should_checkFormat() {
        assertThat(AttachmentTextReader.isReadable("안내문.PDF")).isTrue();
        assertThat(AttachmentTextReader.isReadable("안내문..hwp ")).isTrue();
        assertThat(AttachmentTextReader.isReadable("안내문.hwpx")).isTrue();
        assertThat(AttachmentTextReader.isReadable("목록.xlsx")).isFalse();
        assertThat(AttachmentTextReader.isReadable("hwp 안내.png")).isFalse();
    }

    @DisplayName("PDF의 합쳐진 칸은 걸쳐 있는 행마다 적고, 표 바깥의 글은 순서대로 적는다")
    @Test
    void should_readPdfTable() throws IOException {
        String text = reader.read("일정.pdf", createPdf(true)).orElseThrow();

        assertThat(text).isEqualTo("""
                Dormitory schedule
                Target | Apply | Payment
                Student | Dec 14 | Jan 19
                Freshman | Jan 5 | Jan 19
                Contact 041-850-8611""");
    }

    @DisplayName("글자 정보가 없는 PDF와 잘못된 파일은 읽지 않는다")
    @Test
    void should_returnEmpty_when_unreadable() throws IOException {
        assertThat(reader.read("스캔.pdf", createPdf(false))).isEmpty();
        assertThat(reader.read("깨짐.pdf", "%PDF-1.4 broken".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(reader.read("깨짐.hwp", new byte[]{1, 2, 3})).isEmpty();
        assertThat(reader.read("빈.hwp", new byte[0])).isEmpty();
        assertThat(reader.read("본문 없음.hwpx", zip("mimetype", "application/hwp+zip"))).isEmpty();
    }

    @DisplayName("hwpx의 표와 각주를 읽고, 학번은 가린다")
    @Test
    void should_readHwpx() throws IOException {
        String text = reader.read("안내.hwpx", zip("Contents/section0.xml", """
                <sec xmlns:hp="p"><hp:p><hp:run><hp:secPr><hp:p><hp:run><hp:t>쪽 설정</hp:t></hp:run></hp:p></hp:secPr>
                <hp:t>2027학년도 입실신청 안내입니다. 기간을 지켜 주세요.</hp:t></hp:run></hp:p>
                <hp:p><hp:run><hp:tbl>
                <hp:tr>%s%s</hp:tr><hp:tr>%s</hp:tr>
                </hp:tbl></hp:run></hp:p>
                <hp:p><hp:run><hp:t>단가<hp:footNote><hp:subList><hp:p><hp:run><hp:t>하루 기준</hp:t></hp:run></hp:p>
                </hp:subList></hp:footNote></hp:t><hp:t> 202601234 A20260103 010-2026-1234</hp:t></hp:run></hp:p></sec>"""
                .formatted(cell(0, 0, 2, "입실신청"), cell(0, 1, 1, "재학생 12. 14."), cell(1, 1, 1, "신입생 1. 5."))))
                .orElseThrow();

        assertThat(text).isEqualTo("""
                2027학년도 입실신청 안내입니다. 기간을 지켜 주세요.
                입실신청 | 재학생 12. 14.
                입실신청 | 신입생 1. 5.
                단가 (각주: 하루 기준) (학번) (학번) 010-2026-1234""");
    }

    @DisplayName("압축을 풀면 너무 커지는 hwpx는 읽지 않는다")
    @Test
    void should_returnEmpty_when_hwpxIsTooLarge() throws IOException {
        assertThat(reader.read("큰 파일.hwpx", zip("Contents/section0.xml",
                "<sec>" + " ".repeat(9 * 1024 * 1024) + "</sec>"))).isEmpty();
    }

    @DisplayName("hwp의 글자를 읽는다")
    @Test
    void should_readHwp() throws Exception {
        HWPFile file = BlankFileMaker.make();
        file.getBodyText().getSectionList().get(0).getParagraph(0).getText()
                .addString("2027학년도 천안캠퍼스 학생생활관 입실신청 기간: 1. 5.(화) ~ 1. 7.(목)");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        HWPWriter.toStream(file, output);

        assertThat(reader.read("안내.hwp", output.toByteArray())).get().asString()
                .contains("천안캠퍼스 학생생활관 입실신청 기간: 1. 5.(화) ~ 1. 7.(목)");
    }

    @DisplayName("압축을 풀면 너무 커지는 hwp는 읽지 않는다")
    @Test
    void should_returnEmpty_when_hwpIsTooLarge() throws Exception {
        ByteArrayOutputStream blank = new ByteArrayOutputStream();
        HWPWriter.toStream(BlankFileMaker.make(), blank);
        ByteArrayOutputStream section = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflater = new DeflaterOutputStream(section, new Deflater(9, true))) {
            deflater.write(new byte[9 * 1024 * 1024]);
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        POIFSFileSystem file = new POIFSFileSystem(new ByteArrayInputStream(blank.toByteArray()));
        DirectoryEntry body = (DirectoryEntry) file.getRoot().getEntry("BodyText");
        body.getEntry("Section0").delete();
        body.createDocument("Section0", new ByteArrayInputStream(section.toByteArray()));
        file.writeFilesystem(output);

        assertThatThrownBy(() -> HwpText.read(output.toByteArray())).hasMessage("본문이 너무 큰 문서");
        assertThat(reader.read("큰 파일.hwp", output.toByteArray())).isEmpty();
    }

    @DisplayName("칸 안에 든 표는 바깥 표의 칸을 밀어내지 않는다")
    @Test
    void should_keepColumns_when_tableIsNested() throws IOException {
        String inner = "</hp:t><hp:tbl><hp:tr>" + cell(0, 0, 1, "1학년") + cell(0, 1, 1, "50만원")
                + "</hp:tr></hp:tbl><hp:t>";

        assertThat(reader.read("안내.hwpx", zip("Contents/section0.xml", "<sec xmlns:hp='p'><hp:p><hp:run><hp:tbl><hp:tr>"
                + cell(0, 0, 1, "장학금 구분") + cell(0, 1, 1, "지원 내용") + cell(0, 2, 1, "신청 기간") + "</hp:tr><hp:tr>"
                + cell(1, 0, 1, "신입생 장학금") + cell(1, 1, 1, inner) + cell(1, 2, 1, "1. 5.까지")
                + "</hp:tr></hp:tbl></hp:run></hp:p></sec>"))).contains("""
                장학금 구분 | 지원 내용 | 신청 기간
                신입생 장학금 | 1학년, 50만원 | 1. 5.까지""");
    }

    @DisplayName("학번이나 가린 이름이 여럿 적힌 문서는 읽지 않는다")
    @Test
    void should_returnEmpty_when_peopleAreListed() throws IOException {
        for (String person : List.of("202601234", "김*수", "이○○")) {
            assertThat(reader.read("공고.hwpx", paragraph("장학생으로 선발된 학생은 다음과 같습니다. 축하합니다. "
                    + (person + " ").repeat(5)))).isEmpty();
        }
        assertThat(reader.read("안내.hwpx", paragraph("예시: 김○○ 202601234. "
                + "금액*은 바뀔 수 있음 ○신청 방법 ".repeat(6)))).isPresent();
    }

    @DisplayName("나란히 놓인 두 표를 섞지 않고, 닫기 명령으로 그린 칸도 읽는다")
    @Test
    void should_readPdfTables_when_sideBySide() throws IOException {
        StringBuilder expected = new StringBuilder();
        for (String table : List.of("L", "R")) {
            for (int row = 0; row < 8; row++) {
                expected.append("%1$s%2$dc0 | %1$s%2$dc1 | %1$s%2$dc2\n".formatted(table, row));
            }
        }

        assertThat(reader.read("일정.pdf", createSideBySidePdf())).contains(expected.toString().strip());
    }

    @DisplayName("테두리 상자 안에 든 표도 칸마다 읽는다")
    @Test
    void should_readPdfTable_when_framed() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.addRect(50, 500, 400, 230);
                content.stroke();
                write(content, 60, 710, "Refund rules for dormitory");
                for (int cell = 0; cell < 6; cell++) {
                    int x = 80 + cell % 2 * 150;
                    int y = 650 - cell / 2 * 40;
                    content.addRect(x, y, 150, 40);
                    content.stroke();
                    write(content, x + 5, y + 15, "r" + cell / 2 + "c" + cell % 2);
                }
            }
            document.save(output);
        }

        assertThat(reader.read("환불.pdf", output.toByteArray())).get().asString()
                .contains("Refund rules for dormitory", "r0c0 | r0c1", "r1c0 | r1c1", "r2c0 | r2c1");
    }

    private static byte[] paragraph(String text) throws IOException {
        return zip("Contents/section0.xml",
                "<sec xmlns:hp='p'><hp:p><hp:run><hp:t>" + text + "</hp:t></hp:run></hp:p></sec>");
    }

    private static byte[] createSideBySidePdf() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (int cell = 0; cell < 48; cell++) {
                    int column = cell % 3;
                    int row = cell / 3 % 8;
                    int x = (cell < 24 ? 40 : 320) + column * 80;
                    int y = 700 - row * 25;
                    content.moveTo(x, y);
                    content.lineTo(x + 80, y);
                    content.lineTo(x + 80, y - 25);
                    content.lineTo(x, y - 25);
                    content.closePath();
                    content.stroke();
                    write(content, x + 5, y - 16, (cell < 24 ? "L" : "R") + row + "c" + column);
                }
            }
            document.save(output);
        }
        return output.toByteArray();
    }

    private static String cell(int row, int column, int rowSpan, String text) {
        return """
                <hp:tc><hp:subList><hp:p><hp:run><hp:t>%s</hp:t></hp:run></hp:p></hp:subList>
                <hp:cellAddr colAddr="%d" rowAddr="%d"/><hp:cellSpan colSpan="1" rowSpan="%d"/></hp:tc>"""
                .formatted(text, column, row, rowSpan);
    }

    private static byte[] zip(String name, String content) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return output.toByteArray();
    }

    /** 마지막 열은 두 행이 합쳐진 표를 그린다. */
    private static byte[] createPdf(boolean hasText) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (int y : new int[]{700, 670, 610}) {
                    drawLine(content, 100, y, 400, y);
                }
                drawLine(content, 100, 640, 300, 640);
                for (int x : new int[]{100, 200, 300, 400}) {
                    drawLine(content, x, 610, x, 700);
                }
                if (hasText) {
                    write(content, 100, 730, "Dormitory schedule");
                    write(content, 110, 680, "Target");
                    write(content, 210, 680, "Apply");
                    write(content, 310, 680, "Payment");
                    write(content, 110, 650, "Student");
                    write(content, 210, 650, "Dec 14");
                    write(content, 310, 635, "Jan 19");
                    write(content, 110, 620, "Freshman");
                    write(content, 210, 620, "Jan 5");
                    write(content, 100, 580, "Contact 041-850-8611");
                }
            }
            document.save(output);
        }
        return output.toByteArray();
    }

    private static void drawLine(PDPageContentStream content, int x1, int y1, int x2, int y2) throws IOException {
        content.moveTo(x1, y1);
        content.lineTo(x2, y2);
        content.stroke();
    }

    private static void write(PDPageContentStream content, int x, int y, String text) throws IOException {
        content.beginText();
        content.setFont(new PDType1Font(FontName.HELVETICA), 12);
        content.newLineAtOffset(x, y);
        content.showText(text);
        content.endText();
    }
}
