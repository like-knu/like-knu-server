package com.woopaca.likeknu.service.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class AnnouncementImageTest {

    @DisplayName("보통 이미지는 그대로 보내고 아이콘은 읽지 않는다")
    @Test
    void should_keepOriginal() throws IOException {
        byte[] poster = png(1080, 1560);
        assertThat(AnnouncementImage.split(poster).orElseThrow().images()).singleElement().satisfies(image -> {
            assertThat(image.type()).hasToString("image/png");
            assertThat(image.data()).isSameAs(poster);
        });
        assertThat(AnnouncementImage.split(png(2480, 5455)).orElseThrow().images()).hasSize(1);
        assertThat(AnnouncementImage.split(png(800, 180)).orElseThrow().images()).hasSize(1);
        assertThat(AnnouncementImage.split(png(150, 150)).orElseThrow().images()).isEmpty();
        assertThat(AnnouncementImage.split(png(800, 5)).orElseThrow().images()).isEmpty();
    }

    @DisplayName("세로로 긴 이미지는 조금씩 겹치게 나누고 끝까지 담는다")
    @Test
    void should_splitLongImage() throws IOException {
        BufferedImage source = new BufferedImage(1081, 10026, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = source.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 10016, 1081, 10);
        graphics.dispose();

        List<AnnouncementImage> pieces = AnnouncementImage.split(write(source)).orElseThrow().images();

        assertThat(pieces).hasSize(5).allSatisfy(piece -> assertThat(piece.type()).hasToString("image/jpeg"));
        int total = 0;
        for (AnnouncementImage piece : pieces) {
            total += read(piece).getHeight();
        }
        assertThat(total).isEqualTo(10026 + 4 * 128);
        assertThat(new Color(read(pieces.get(0)).getRGB(10, 10)).getBlue()).isGreaterThan(240);
        BufferedImage last = read(pieces.get(4));
        Color bottom = new Color(last.getRGB(500, last.getHeight() - 2));
        assertThat(bottom.getRed()).isGreaterThan(200);
        assertThat(bottom.getBlue()).isLessThan(60);
    }

    @DisplayName("AI가 받지 않는 크기는 줄여서 보낸다")
    @Test
    void should_reduceLargeImage() throws IOException {
        assertThat(AnnouncementImage.split(png(9000, 4000)).orElseThrow().images()).singleElement()
                .satisfies(image -> assertThat(read(image).getWidth()).isEqualTo(3000));

        BufferedImage noise = new BufferedImage(1500, 1500, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(1);
        for (int y = 0; y < 1500; y++) {
            for (int x = 0; x < 1500; x++) {
                noise.setRGB(x, y, random.nextInt());
            }
        }
        assertThat(AnnouncementImage.split(write(noise)).orElseThrow().images()).singleElement()
                .satisfies(image -> assertThat(image.data()).hasSizeLessThan(5 * 1024 * 1024));
    }

    @DisplayName("지원하지 않는 형식과 깨진 파일은 읽지 못한다")
    @Test
    void should_rejectUnreadable() throws IOException {
        assertThat(AnnouncementImage.split("<html>".getBytes())).isEmpty();
        assertThat(AnnouncementImage.split(new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2})).isEmpty();
        assertThat(AnnouncementImage.split(new byte[0])).isEmpty();
    }

    @DisplayName("좁고 긴 이미지는 나눠 읽고, 너무 길면 앞부분만 읽었다고 알린다")
    @Test
    void should_truncateTooLongImage() throws IOException {
        assertThat(AnnouncementImage.split(png(700, 19_000))).get().satisfies(pieces -> {
            assertThat(pieces.images()).hasSize(8);
            assertThat(pieces.isTruncated()).isFalse();
        });
        assertThat(AnnouncementImage.split(png(700, 25_000))).get().satisfies(pieces -> {
            assertThat(pieces.images()).hasSize(8);
            assertThat(pieces.isTruncated()).isTrue();
        });
    }

    @DisplayName("나눌 수 없는 WebP는 길면 읽지 않는다")
    @Test
    void should_checkWebpSize() {
        for (String format : List.of("VP8 ", "VP8L", "VP8X")) {
            assertThat(AnnouncementImage.split(webp(format, 800, 1200)).orElseThrow().images()).hasSize(1);
            assertThat(AnnouncementImage.split(webp(format, 800, 7500))).isEmpty();
            assertThat(AnnouncementImage.split(webp(format, 100, 90)).orElseThrow().images()).isEmpty();
        }
    }

    private static byte[] webp(String format, int width, int height) {
        ByteBuffer file = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN);
        file.put("RIFF".getBytes()).putInt(32).put("WEBP".getBytes()).put(format.getBytes());
        switch (format) {
            case "VP8 " -> file.putShort(26, (short) width).putShort(28, (short) height);
            case "VP8L" -> file.put(20, (byte) 0x2F).putInt(21, width - 1 | height - 1 << 14);
            default -> file.putInt(24, width - 1).putInt(27, height - 1);
        }
        return file.array();
    }

    private static byte[] png(int width, int height) throws IOException {
        return write(new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY));
    }

    private static byte[] write(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    private static BufferedImage read(AnnouncementImage image) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(image.data()));
    }
}
