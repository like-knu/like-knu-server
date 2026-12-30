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
import org.apache.poi.hssf.usermodel.HSSFCellStyle;
import org.apache.poi.hssf.usermodel.HSSFRow;
import org.apache.poi.hssf.usermodel.HSSFSheet;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttachmentTextReaderTest {

    private final AttachmentTextReader reader = new AttachmentTextReader();

    @DisplayName("PDF, 한글, 워드, 엑셀, 파워포인트만 읽을 수 있다")
    @Test
    void should_checkFormat() {
        assertThat(AttachmentTextReader.isReadable("안내문.PDF")).isTrue();
        assertThat(AttachmentTextReader.isReadable("안내문..hwp ")).isTrue();
        assertThat(AttachmentTextReader.isReadable("안내문.hwpx")).isTrue();
        assertThat(List.of("목록.xlsx", "목록.XLS", "안내.docx", "매뉴얼.pptx")).allMatch(AttachmentTextReader::isReadable);
        assertThat(List.of("안내.doc", "안내.ppt", "영상.mp4")).noneMatch(AttachmentTextReader::isReadable);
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

    @DisplayName("본문이 3MB를 넘는 문서는 읽지 않는다")
    @Test
    void should_returnEmpty_when_documentIsTooLarge() throws IOException {
        String text = "<w:p><w:t>근로장학생 모집 기간과 신청 방법을 알려 드립니다.</w:t></w:p>";
        for (String name : List.of("Contents/section0.xml", "word/document.xml")) {
            assertThat(reader.read("문서", zip(name, "<w:sec xmlns:w='w'>" + " ".repeat(2 * 1024 * 1024) + text + "</w:sec>")))
                    .isPresent();
            assertThatThrownBy(() -> ZippedXml.read(zip(name, " ".repeat(3 * 1024 * 1024 + 1))))
                    .hasMessage("본문이 너무 큰 문서");
        }
        assertThatThrownBy(() -> XlsText.read(new byte[3 * 1024 * 1024 + 1])).hasMessage("본문이 너무 큰 문서");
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

    @DisplayName("docx의 합쳐진 칸은 행마다 적고, 지운 글자는 읽지 않는다")
    @Test
    void should_readDocx() throws IOException {
        String text = reader.read("안내.docx", zip(Map.of("word/document.xml", """
                <w:document xmlns:w="w"><w:body>
                <w:p><w:r><w:t>2027학년도 </w:t></w:r><w:del><w:r><w:t>옛 글자</w:t></w:r></w:del><w:r><w:t>근로장학생 모집 안내</w:t></w:r></w:p>
                <w:tbl>
                <w:tr><w:tc><w:p><w:r><w:t>구분</w:t></w:r></w:p></w:tc>
                <w:tc><w:tcPr><w:gridSpan w:val="2"/></w:tcPr><w:p><w:r><w:t>신청 기간</w:t></w:r></w:p></w:tc></w:tr>
                <w:tr><w:tc><w:tcPr><w:vMerge w:val="restart"/></w:tcPr><w:p><w:r><w:t>공주</w:t></w:r></w:p></w:tc>
                <w:tc><w:p><w:r><w:t>재학생</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>1. 5.</w:t></w:r></w:p></w:tc></w:tr>
                <w:tr><w:tc><w:tcPr><w:vMerge/></w:tcPr><w:p/></w:tc>
                <w:tc><w:p><w:r><w:t>신입생</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>2. 3.</w:t></w:r></w:p></w:tc></w:tr>
                </w:tbl></w:body></w:document>"""))).orElseThrow();

        assertThat(text).isEqualTo("""
                2027학년도 근로장학생 모집 안내
                구분 | 신청 기간
                공주 | 재학생 | 1. 5.
                공주 | 신입생 | 2. 3.""");
    }

    @DisplayName("pptx는 보이는 순서대로 읽고 숨긴 슬라이드는 뺀다")
    @Test
    void should_readPptx() throws IOException {
        String slide = """
                <p:sld xmlns:p="p" xmlns:a="a" show="%s"><a:p><a:r><a:t>%s</a:t></a:r></a:p>%s</p:sld>""";
        String table = """
                <a:tbl><a:tr><a:tc gridSpan="2"><a:p><a:r><a:t>운영 시간</a:t></a:r></a:p></a:tc><a:tc hMerge="1"><a:p/></a:tc>
                <a:tc><a:p><a:r><a:t>장소</a:t></a:r></a:p></a:tc></a:tr>
                <a:tr><a:tc><a:p><a:r><a:t>평일</a:t></a:r></a:p></a:tc><a:tc><a:p><a:r><a:t>08:00</a:t></a:r></a:p></a:tc>
                <a:tc><a:p><a:r><a:t>학생식당</a:t></a:r></a:p></a:tc></a:tr></a:tbl>""";
        String text = reader.read("안내.pptx", zip(Map.of(
                "ppt/presentation.xml", """
                        <p:presentation xmlns:p="p" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                        <p:sldIdLst><p:sldId id="256" r:id="r2"/><p:sldId id="257" r:id="r3"/><p:sldId id="258" r:id="r1"/>
                        </p:sldIdLst></p:presentation>""",
                "ppt/_rels/presentation.xml.rels", relations("slides/slide1.xml", "slides/slide2.xml", "slides/slide3.xml"),
                "ppt/slides/slide1.xml", slide.formatted("1", "두 번째 화면", table),
                "ppt/slides/slide2.xml", slide.formatted("1", "천원의 아침밥 이용 안내", ""),
                "ppt/slides/slide3.xml", slide.formatted("0", "숨긴 화면", "")))).orElseThrow();

        assertThat(text).isEqualTo("""
                천원의 아침밥 이용 안내
                두 번째 화면
                운영 시간 | | 장소
                평일 | 08:00 | 학생식당""");
    }

    @DisplayName("xlsx의 날짜와 금액을 보이는 대로 읽고, 숨긴 시트와 행, 열은 뺀다")
    @Test
    void should_readXlsx() throws IOException {
        String text = reader.read("여석.xlsx", createXlsx("""
                <cols><col min="4" max="4" hidden="1"/></cols><sheetData>
                <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="inlineStr"><is><t>신청일</t></is></c>
                <c r="C1" t="inlineStr"><is><t>금액</t></is></c><c r="D1" t="inlineStr"><is><t>숨긴 열</t></is></c>
                <c r="F1" t="inlineStr"><is><t>면접</t></is></c></row>
                <row r="2"><c r="A2" t="inlineStr"><is><t>컴퓨터공학과</t></is></c><c r="B2" s="1"><v>46392</v></c>
                <c r="C2" s="2"><v>1250000</v></c><c r="F2" s="3"><v>46392</v></c></row>
                <row r="3"><c r="B3" s="1"><v>46393</v></c><c r="C3"><f>1+1</f><v>2</v></c></row>
                <row r="4" hidden="1"><c r="A4" t="inlineStr"><is><t>숨긴 행</t></is></c></row>
                </sheetData><mergeCells><mergeCell ref="A2:A3"/></mergeCells>""")).orElseThrow();

        assertThat(text).isEqualTo("""
                모집 학과 | 신청일 | 금액 | 면접
                컴퓨터공학과 | 2027-01-05 | 1,250,000 | 1월 5일 (화)
                컴퓨터공학과 | 2027-01-06 | 2""");
    }

    @DisplayName("엑셀의 여러 날짜와 숫자 형식을 화면에 보이는 대로 적는다")
    @Test
    void should_formatSheetNumber() {
        Map.of("yyyy\"년\"\\ m\"월\"\\ d\"일\";@", "2027년 1월 5일",
                "yyyy\\.\\ m\\.\\ d\\.\\(aaa\\)", "2027. 1. 5.(화)",
                "[$-F800]dddd\\,\\ mmmm\\ dd\\,\\ yyyy", "화요일, 1월 05, 2027",
                "[$-412]AM/PM\\ h:mm;@", "오후 1:30", "m/d h:mm", "1/5 13:30", "mm:ss", "30:00",
                "#,##0\"명\"", "46,393명", "General", "46392.5625", "0_ ", "46393", "@", "46392.5625")
                .forEach((format, expected) ->
                        assertThat(SheetNumber.format(46392.5625, 200, format, false).strip()).isEqualTo(expected));
        assertThat(SheetNumber.format(0.375, 20, null, false)).isEqualTo("9:00");
        assertThat(SheetNumber.format(0.85, 9, null, false)).isEqualTo("85%");
    }

    @DisplayName("이름 열에 여러 사람이 적힌 엑셀은 읽지 않고, 빈 양식은 읽는다")
    @Test
    void should_returnEmpty_when_sheetListsPeople() throws IOException {
        assertThat(reader.read("배정.xlsx", createXlsx(names("김하나", "이두리", "박세찬", "최 넷", "정다섯")))).isEmpty();
        assertThat(reader.read("양식.xlsx", createXlsx(names("홍길동", "", "", "", "")))).isPresent();
    }

    @DisplayName("xls의 날짜와 합쳐진 칸을 읽는다")
    @Test
    void should_readXls() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (HSSFWorkbook workbook = new HSSFWorkbook()) {
            HSSFSheet sheet = workbook.createSheet("일정");
            HSSFCellStyle date = workbook.createCellStyle();
            date.setDataFormat((short) 14);
            for (int i = 0; i < 2; i++) {
                HSSFRow row = sheet.createRow(i);
                row.createCell(1).setCellValue(i == 0 ? "근로장학생 신청 기간" : "");
                row.createCell(2).setCellValue(46392 + i);
                row.getCell(2).setCellStyle(date);
            }
            sheet.addMergedRegion(new CellRangeAddress(0, 1, 1, 1));
            workbook.createSheet("숨김").createRow(0).createCell(0).setCellValue("숨긴 시트");
            workbook.setSheetHidden(1, true);
            workbook.write(output);
        }

        assertThat(reader.read("일정.xls", output.toByteArray())).contains("""
                근로장학생 신청 기간 | 2027-01-05
                근로장학생 신청 기간 | 2027-01-06""");
    }

    @DisplayName("윈도우에서 압축한 한글 이름을 읽고, 맥의 숨은 파일은 건너뛴다")
    @Test
    void should_readArchive() throws IOException {
        for (Charset charset : List.of(Charset.forName("MS949"), StandardCharsets.UTF_8)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(output, charset)) {
                for (String name : List.of("매뉴얼/", "매뉴얼/신청 안내.pdf", "__MACOSX/._안내.pdf")) {
                    zip.putNextEntry(new ZipEntry(name));
                    if (!name.endsWith("/")) {
                        zip.write(name.getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
            byte[] archive = output.toByteArray();

            assertThat(AttachmentArchive.list(archive)).containsExactly("매뉴얼/신청 안내.pdf");
            assertThat(AttachmentArchive.read(archive, "매뉴얼/신청 안내.pdf")).get()
                    .isEqualTo("매뉴얼/신청 안내.pdf".getBytes(StandardCharsets.UTF_8));
            assertThat(AttachmentArchive.read(archive, "없는 파일.pdf")).isEmpty();
        }
    }

    @DisplayName("이름 열의 제목이 달라도, 여러 열에 나뉘어 있어도 명단을 알아본다")
    @Test
    void should_countPeople() {
        List<String> people = List.of("김하나", "이두리", "박세찬", "최 넷", "정다섯(2학년)");
        for (String header : List.of("신청자 성명", "성명/학번", "대상자", "신청자명", "이 름", "학생 이름")) {
            assertThat(isPeopleList(header, people)).as(header).isTrue();
        }
        assertThat(isPeopleList("성명", people.subList(0, 4))).isFalse();
        assertThat(isPeopleList("동아리 이름", List.of("고요한", "하모니", "한마음", "소리샘", "유도부"))).isFalse();
        assertThat(isPeopleList("대상자", List.of("신입생", "전학년", "휴학생", "재학생", "신입생", "편입생"))).isFalse();
        assertThat(isPeopleList("성명", List.of("소속", "연락처", "주소", "이메일", "전공", "지도교수", "성별"))).isFalse();

        SheetTable sheet = new SheetTable();
        for (int column = 0; column < 2; column++) {
            sheet.add(0, column, "성명");
            for (int row = 0; row < 3; row++) {
                sheet.add(row + 1, column, people.get(row));
            }
        }
        assertThatThrownBy(() -> XlsxText.join(Map.of("명단", sheet))).hasMessage("이름이 나열된 문서");
    }

    private static boolean isPeopleList(String header, List<String> cells) {
        PeopleNames people = new PeopleNames();
        // 시트마다 한 명씩 나눠 적은 문서도 모두 더한다.
        cells.forEach(cell -> people.add(List.of(Map.of(1, header), Map.of(1, cell))));
        try {
            people.validate();
            return false;
        } catch (IllegalArgumentException exception) {
            return true;
        }
    }

    @DisplayName("docx 표에 적힌 명단은 읽지 않고, 줄이 나뉘지 않는 붙임표는 남긴다")
    @Test
    void should_checkDocx() throws IOException {
        StringBuilder rows = new StringBuilder();
        for (String name : List.of("성명", "김하나", "이두리", "박세찬", "최넷", "정다섯")) {
            rows.append("<w:tr><w:tc><w:p><w:t>학생지원과 근로장학생</w:t></w:p></w:tc><w:tc><w:p><w:t>").append(name)
                    .append("</w:t></w:p></w:tc></w:tr>");
        }
        String document = "<w:document xmlns:w='w'>%s</w:document>";
        assertThat(reader.read("배정.docx", zip("word/document.xml", document.formatted("<w:tbl>" + rows + "</w:tbl>"))))
                .isEmpty();
        assertThat(reader.read("안내.docx", zip("word/document.xml", document.formatted(
                "<w:p><w:t>2027학년도 근로장학생 모집 문의 전화 041</w:t><w:noBreakHyphen/><w:t>850</w:t></w:p>"))))
                .contains("2027학년도 근로장학생 모집 문의 전화 041-850");
    }

    @DisplayName("여러 행에 걸친 긴 칸은 아래 행에 위와 같다고 적는다")
    @Test
    void should_markLongMergedCell() {
        SheetTable sheet = new SheetTable();
        String condition = "가".repeat(70);
        sheet.add(0, 0, "재학생");
        sheet.add(0, 1, condition);
        sheet.add(1, 0, "신입생");
        sheet.merge(0, 1, 1);

        assertThat(sheet.toText()).isEqualTo("재학생 | " + condition + "\n신입생 | (위와 같음)");
    }

    private static String names(String... names) {
        StringBuilder rows = new StringBuilder("<sheetData><row><c t='inlineStr'><is><t>근로장학생 배정 부서와 근무 시간 안내표</t></is></c>"
                + "<c t='inlineStr'><is><t>성 명</t></is></c></row>");
        for (String name : names) {
            rows.append("<row><c t='inlineStr'><is><t>학생지원과</t></is></c><c t='inlineStr'><is><t>").append(name)
                    .append("</t></is></c></row>");
        }
        return rows.append("</sheetData>").toString();
    }

    /** 첫 시트는 숨긴 시트다. */
    private static byte[] createXlsx(String sheet) throws IOException {
        return zip(Map.of(
                "xl/workbook.xml", """
                        <workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>
                        <sheet name="코드" state="hidden" r:id="r1"/><sheet name="여석" r:id="r2"/></sheets></workbook>""",
                "xl/_rels/workbook.xml.rels", relations("worksheets/sheet1.xml", "/xl/worksheets/sheet2.xml"),
                "xl/sharedStrings.xml", "<sst><si><r><t>모집 </t></r><r><t>학과</t></r><rPh><t>소리</t></rPh></si></sst>",
                "xl/styles.xml", """
                        <styleSheet><numFmts><numFmt numFmtId="176" formatCode="m&quot;월&quot;\\ d&quot;일&quot;\\ \\(aaa\\)"/></numFmts>
                        <cellXfs><xf numFmtId="0"/><xf numFmtId="14"/><xf numFmtId="3"/><xf numFmtId="176"/></cellXfs></styleSheet>""",
                "xl/worksheets/sheet1.xml", "<worksheet><sheetData><row><c><v>1</v></c></row></sheetData></worksheet>",
                "xl/worksheets/sheet2.xml", "<worksheet>" + sheet + "</worksheet>"));
    }

    private static String relations(String... targets) {
        StringBuilder relations = new StringBuilder("<Relationships>");
        for (int i = 0; i < targets.length; i++) {
            relations.append("<Relationship Id='r%d' Target='%s'/>".formatted(i + 1, targets[i]));
        }
        return relations.append("</Relationships>").toString();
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
        return zip(Map.of(name, content));
    }

    private static byte[] zip(Map<String, String> files) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (Map.Entry<String, String> file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
            }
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
