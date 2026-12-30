package com.woopaca.likeknu.collector.announcement.attachment;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 여러 문서를 묶은 압축 파일(zip)에서 문서를 하나씩 꺼낸다.
 */
public final class AttachmentArchive {

    private static final int MAX_FILES = 200;
    private static final int MAX_FILE_SIZE = 10 * 1024 * 1024;
    /** 작은 파일이 끝없이 풀리지 않도록 막는 크기 */
    private static final long MAX_TOTAL_SIZE = 100L * 1024 * 1024;

    private AttachmentArchive() {
    }

    public static boolean isArchive(String fileName) {
        return fileName.strip().toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    /** @return 압축 파일 안의 파일 경로 */
    public static List<String> list(byte[] archive) throws IOException {
        List<String> paths = new ArrayList<>();
        walk(archive, (path, content) -> {
            paths.add(path);
            return paths.size() >= MAX_FILES;
        });
        return paths;
    }

    /** @return 파일 내용. 없거나 너무 크면 비어 있다. */
    public static Optional<byte[]> read(byte[] archive, String path) throws IOException {
        List<byte[]> found = new ArrayList<>();
        walk(archive, (name, content) -> {
            if (!name.equals(path)) {
                return false;
            }
            found.add(content.readNBytes(MAX_FILE_SIZE + 1));
            return true;
        });
        return found.stream().filter(file -> file.length <= MAX_FILE_SIZE).findFirst();
    }

    /** 맥에서 압축하면 함께 들어가는 숨은 파일은 건너뛴다. */
    private static void walk(byte[] archive, Visitor visitor) throws IOException {
        byte[] buffer = new byte[8192];
        long size = 0;
        // 이름을 바이트 그대로 받아 decode에서 푼다. UTF-8이라고 표시된 이름은 자바가 알아서 푼다.
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive), StandardCharsets.ISO_8859_1)) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                String path = decode(entry.getName());
                String name = path.substring(path.lastIndexOf('/') + 1);
                if (!entry.isDirectory() && !path.startsWith("__MACOSX/") && !name.startsWith(".")
                        && visitor.visit(path, zip)) {
                    return;
                }
                for (int read = zip.read(buffer); read != -1; read = zip.read(buffer)) {
                    size += read;
                    if (size > MAX_TOTAL_SIZE) {
                        throw new IOException("압축을 풀면 너무 큰 파일");
                    }
                }
            }
        }
    }

    /** 윈도우에서 압축한 파일의 한글 이름은 MS949로, 맥에서는 UTF-8로 적혀 있다. */
    private static String decode(String name) {
        if (name.chars().anyMatch(character -> character > 0xFF)) {
            return Normalizer.normalize(name, Normalizer.Form.NFC);
        }
        byte[] bytes = name.getBytes(StandardCharsets.ISO_8859_1);
        try {
            return Normalizer.normalize(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)),
                    Normalizer.Form.NFC);
        } catch (CharacterCodingException exception) {
            return new String(bytes, Charset.forName("MS949"));
        }
    }

    @FunctionalInterface
    private interface Visitor {

        /** @return 그만 찾을지 */
        boolean visit(String path, InputStream content) throws IOException;
    }
}
