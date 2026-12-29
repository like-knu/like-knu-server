package com.woopaca.likeknu.service.chat;

import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/**
 * AI에 보낼 이미지 조각. AI는 큰 이미지를 줄여서 읽으므로, 세로로 긴 이미지는 글자가 뭉개지지 않게 나눈다.
 */
record AnnouncementImage(MimeType type, byte[] data) {

    /** 두 변이 모두 이보다 짧으면 아이콘이다. 글자가 적힌 가로로 긴 배너는 읽는다. */
    private static final int ICON_SIDE = 200;
    /** 한 변이라도 이보다 짧으면 구분선이다. */
    private static final int LINE_SIDE = 50;
    /** AI가 받는 한 변의 최대 길이 */
    private static final int MAX_SIDE = 8_000;
    /** AI가 줄이지 않고 읽는 긴 변의 길이 */
    private static final int CLEAR_SIDE = 2_576;
    private static final double LONG_RATIO = 2.5;
    /** 이보다 큰 파일은 서버 메모리를 많이 써 줄여서 보낸다. */
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    /** 메모리를 넘지 않도록 제한한, 한 번에 펼치는 픽셀 수 */
    private static final int MAX_PIXELS = 6_000_000;
    private static final int MAX_WIDTH = 2_500;
    private static final int REDUCED_SIDE = 3_000;
    static final int MAX_PIECES = 8;

    /**
     * @return 조각. 지원하지 않는 형식이거나 글자를 알아볼 수 있는 크기로 보낼 수 없으면 빈 값
     */
    static Optional<Pieces> split(byte[] file) {
        Optional<MimeType> type = findType(file);
        if (type.isEmpty()) {
            return Optional.empty();
        }
        if (type.get().getSubtype().equals("webp")) {
            return readWebp(type.get(), file);
        }
        try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return Optional.empty();
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                return split(reader, type.get(), file);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException exception) {
            return Optional.empty();
        }
    }

    /** 자바는 WebP를 펼칠 수 없어 나누지 못한다. AI가 줄여서 읽으면 글자를 잘못 옮기므로 긴 이미지는 읽지 않는다. */
    private static Optional<Pieces> readWebp(MimeType type, byte[] file) {
        if (file.length < 30) {
            return Optional.empty();
        }
        ByteBuffer header = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        int width;
        int height;
        switch (new String(file, 12, 4, StandardCharsets.US_ASCII)) {
            case "VP8 " -> {
                width = header.getShort(26) & 0x3FFF;
                height = header.getShort(28) & 0x3FFF;
            }
            case "VP8L" -> {
                int size = header.getInt(21);
                width = (size & 0x3FFF) + 1;
                height = (size >> 14 & 0x3FFF) + 1;
            }
            case "VP8X" -> {
                width = (header.getInt(23) >>> 8) + 1;
                height = (header.getInt(26) >>> 8) + 1;
            }
            default -> {
                return Optional.empty();
            }
        }
        if (isDecoration(width, height)) {
            return Optional.of(Pieces.NONE);
        }
        return file.length > MAX_BYTES || Math.max(width, height) > MAX_SIDE || isLong(width, height)
                ? Optional.empty() : Optional.of(Pieces.of(new AnnouncementImage(type, file)));
    }

    private static boolean isDecoration(int width, int height) {
        return Math.max(width, height) < ICON_SIDE || Math.min(width, height) < LINE_SIDE;
    }

    private static boolean isLong(int width, int height) {
        return height > CLEAR_SIDE && height > width * LONG_RATIO;
    }

    private static Optional<Pieces> split(ImageReader reader, MimeType type, byte[] file)
            throws IOException {
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if (isDecoration(width, height)) {
            return Optional.of(Pieces.NONE);
        }
        if (isLong(width, height)) {
            return Optional.of(splitLong(reader, width, height));
        }
        int longSide = Math.max(width, height);
        if (file.length <= MAX_BYTES && longSide <= MAX_SIDE) {
            return Optional.of(Pieces.of(new AnnouncementImage(type, file)));
        }
        return Optional.of(Pieces.of(read(reader, new Rectangle(width, height), divideUp(longSide, REDUCED_SIDE))));
    }

    /** 끝까지 담지 못할 만큼 길면 앞부분만 담는다. */
    private static Pieces splitLong(ImageReader reader, int width, int height)
            throws IOException {
        int scale = divideUp(width, MAX_WIDTH);
        int pieceHeight = (int) Math.min(Math.max(width * 2L, CLEAR_SIDE), (long) MAX_PIXELS * scale * scale / width);
        // 경계에 걸린 줄도 한쪽에는 온전히 나오도록 겹친다.
        int overlap = pieceHeight / 20;
        int step = pieceHeight - overlap;
        List<AnnouncementImage> pieces = new ArrayList<>();
        for (int top = 0; top + overlap < height && pieces.size() < MAX_PIECES; top += step) {
            pieces.add(read(reader, new Rectangle(0, top, width, Math.min(pieceHeight, height - top)), scale));
        }
        return new Pieces(pieces, divideUp(height - overlap, step) > MAX_PIECES);
    }

    private static AnnouncementImage read(ImageReader reader, Rectangle region, int scale) throws IOException {
        ImageReadParam param = reader.getDefaultReadParam();
        param.setSourceRegion(region);
        param.setSourceSubsampling(scale, scale, 0, 0);
        return new AnnouncementImage(MimeTypeUtils.IMAGE_JPEG, toJpeg(reader.read(0, param)));
    }

    private static byte[] toJpeg(BufferedImage image) throws IOException {
        BufferedImage opaque = image;
        if (image.getType() != BufferedImage.TYPE_3BYTE_BGR) {
            opaque = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_3BYTE_BGR);
            Graphics2D graphics = opaque.createGraphics();
            graphics.drawImage(image, 0, 0, Color.WHITE, null);
            graphics.dispose();
        }
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.9f);
            writer.setOutput(output);
            writer.write(null, new IIOImage(opaque, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /** 확장자와 내용이 다른 파일이 있어 첫 바이트로 확인한다. */
    private static Optional<MimeType> findType(byte[] file) {
        if (startsWith(file, 0, 0xFF, 0xD8, 0xFF)) {
            return Optional.of(MimeTypeUtils.IMAGE_JPEG);
        }
        if (startsWith(file, 0, 0x89, 'P', 'N', 'G')) {
            return Optional.of(MimeTypeUtils.IMAGE_PNG);
        }
        if (startsWith(file, 0, 'G', 'I', 'F', '8')) {
            return Optional.of(MimeTypeUtils.IMAGE_GIF);
        }
        return startsWith(file, 0, 'R', 'I', 'F', 'F') && startsWith(file, 8, 'W', 'E', 'B', 'P')
                ? Optional.of(MimeType.valueOf("image/webp")) : Optional.empty();
    }

    private static boolean startsWith(byte[] file, int offset, int... signature) {
        if (file.length < offset + signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((file[offset + i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private static int divideUp(int value, int divisor) {
        return (value + divisor - 1) / divisor;
    }

    /**
     * @param images      위에서부터 차례로 나눈 조각. 아이콘이나 구분선이라 읽을 필요가 없으면 비어 있다.
     * @param isTruncated 너무 길어 뒷부분을 담지 못했는지
     */
    record Pieces(List<AnnouncementImage> images, boolean isTruncated) {

        private static final Pieces NONE = new Pieces(List.of(), false);

        private static Pieces of(AnnouncementImage image) {
            return new Pieces(List.of(image), false);
        }
    }
}
