package com.woopaca.likeknu.collector.announcement.attachment;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 첨부파일에서 글자를 읽는다. PDF, 한글(hwp, hwpx), 워드(docx), 엑셀(xlsx, xls), 파워포인트(pptx)만 읽을 수 있다.
 */
@Slf4j
@Component
public class AttachmentTextReader {

    private static final Pattern READABLE = Pattern.compile(".*\\.(pdf|hwpx?|docx|xlsx?|pptx)$");
    /** 글자 정보가 없는 스캔 문서로 보는 길이 */
    private static final int MIN_LETTERS = 20;
    /** 포스터처럼 글꼴 정보가 없는 PDF는 엉뚱한 기호로 읽힌다. */
    private static final double MAX_BROKEN = 0.1;
    private static final Pattern STUDENT_NUMBER = Pattern.compile("(?<![\\w-])(?:20\\d{7}|[A-Z]20\\d{6})(?![\\w-])");

    /** "김*수", "김○○"처럼 가린 이름 */
    private static final Pattern MASKED_NAME = Pattern.compile("(?<![가-힣])[가-힣][*○〇][가-힣*○〇](?![가-힣*○〇])");
    /** 학번이나 가린 이름이 이만큼 나오면 합격자 명단처럼 사람을 적은 문서로 본다. */
    private static final int MAX_PEOPLE = 5;

    public static boolean isReadable(String fileName) {
        return READABLE.matcher(fileName.strip().toLowerCase(Locale.ROOT)).matches();
    }

    /** @return 문서의 글자. 읽을 수 없는 문서면 비어 있다. */
    public Optional<String> read(String fileName, byte[] file) {
        try {
            String text = clean(readDocument(file));
            if (isBroken(text)) {
                log.info("[AttachmentTextReader] 글자를 읽을 수 없는 문서. fileName: {}", fileName);
                return Optional.empty();
            }
            if (countMatches(STUDENT_NUMBER, text) >= MAX_PEOPLE || countMatches(MASKED_NAME, text) >= MAX_PEOPLE) {
                log.info("[AttachmentTextReader] 여러 사람의 정보가 적힌 문서. fileName: {}", fileName);
                return Optional.empty();
            }
            return Optional.of(STUDENT_NUMBER.matcher(text).replaceAll("(학번)"));
        } catch (Exception | StackOverflowError exception) {
            log.info("[AttachmentTextReader] 문서 읽기 실패. fileName: {}, error: {}", fileName, exception.toString());
            return Optional.empty();
        }
    }

    /** 확장자가 실제 형식과 다른 파일이 있어 파일의 첫 글자로 구분한다. */
    private String readDocument(byte[] file) throws Exception {
        if (startsWith(file, '%', 'P', 'D', 'F')) {
            return PdfText.read(file);
        }
        if (startsWith(file, 'P', 'K')) {
            return readZipped(ZippedXml.read(file));
        }
        return XlsText.matches(file) ? XlsText.read(file) : HwpText.read(file);
    }

    private static String readZipped(Map<String, byte[]> entries) throws Exception {
        if (HwpxText.matches(entries)) {
            return HwpxText.read(entries);
        }
        if (XlsxText.matches(entries)) {
            return XlsxText.read(entries);
        }
        if (OfficeText.matches(entries)) {
            return OfficeText.read(entries);
        }
        throw new IllegalArgumentException("본문이 없는 문서");
    }

    private static boolean startsWith(byte[] file, char... signature) {
        for (int i = 0; i < signature.length; i++) {
            if (file.length <= i || file[i] != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private static String clean(String text) {
        return text.lines()
                .map(line -> line.replaceAll("[\\p{Zs}\\t\\u200B]+", " ").strip())
                .filter(line -> !line.isEmpty())
                .reduce(new StringBuilder(), (result, line) -> result.append(line).append('\n'), StringBuilder::append)
                .toString()
                .strip();
    }

    private static long countMatches(Pattern pattern, String text) {
        return pattern.matcher(text).results().count();
    }

    private static boolean isBroken(String text) {
        long letters = text.chars().filter(Character::isLetterOrDigit).count();
        long visible = text.chars().filter(character -> !Character.isWhitespace(character)).count();
        long broken = text.chars()
                .filter(character -> character >= 0x80 && character < 0x250 && "·×÷°±§²³".indexOf(character) < 0
                        || character == 0xFFFD || Character.isISOControl(character) && character != '\n')
                .count();
        return letters < MIN_LETTERS || broken > visible * MAX_BROKEN;
    }
}
