package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBodyClient;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementImageContent;
import com.woopaca.likeknu.repository.AnnouncementImageContentRepository;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({AnnouncementImageReader.class, ImageTextReader.class})
class AnnouncementImageReaderTest {

    @TestConfiguration
    static class PriceConfiguration {

        @Bean
        ChatPrice chatPrice() {
            return ChatPrice.CLAUDE_HAIKU_5_5;
        }
    }

    @MockitoBean
    private AnnouncementBodyClient bodyClient;
    @MockitoBean
    private ChatModel chatModel;
    @Autowired
    private AnnouncementImageReader reader;
    @Autowired
    private AnnouncementRepository announcementRepository;
    @Autowired
    private AnnouncementImageContentRepository contentRepository;

    private static final Duration LIMIT = Duration.ofSeconds(30);

    private final ChatUsageMeter meter = new ChatUsageMeter(ChatPrice.CLAUDE_HAIKU_5_5);
    private Announcement announcement;

    @BeforeEach
    void setUp() throws IOException {
        announcement = announcementRepository.save(Announcement.builder().announcementTitle("공지")
                .announcementUrl("https://www.kongju.ac.kr/1").announcementDate(LocalDate.now())
                .campus(Campus.ALL).category(Category.STUDENT_NEWS).tag(Tag.ETC).build());
        when(bodyClient.downloadImage(any(), any())).thenReturn(Optional.of(png(500)));
    }

    @AfterEach
    void tearDown() {
        contentRepository.deleteAll();
        announcementRepository.delete(announcement);
    }

    @DisplayName("이미지를 읽어 비용을 적고, 하루 안에 다시 물으면 저장한 글자를 쓴다")
    @Test
    void should_readAndReuse() {
        when(bodyClient.fetchImages(any())).thenReturn(List.of("/a.png", "/b.png"));
        when(chatModel.call(any(Prompt.class))).thenReturn(answer("신청기간 12. 28.까지"));

        assertThat(reader.read(announcement, meter, LIMIT)).get().satisfies(content -> {
            assertThat(content.getContent())
                    .isEqualTo("[이미지 1]\n신청기간 12. 28.까지\n\n[이미지 2]\n신청기간 12. 28.까지");
            assertThat(content.getUnreadCount()).isZero();
        });
        // (입력 2,000 × $0.10 + 출력 400 × $0.50) / 100만 × 이미지 2개
        assertThat(meter.total().cost()).isEqualByComparingTo("0.0008");

        ChatUsageMeter next = new ChatUsageMeter(ChatPrice.CLAUDE_HAIKU_5_5);
        assertThat(reader.read(announcement, next, LIMIT)).isPresent();
        assertThat(next.total().cost()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(chatModel, times(2)).call(any(Prompt.class));
    }

    @DisplayName("아이콘과 받을 수 없는 이미지는 AI에 보내지 않는다")
    @Test
    void should_skipIcons() throws IOException {
        when(bodyClient.fetchImages(any())).thenReturn(List.of("/icon.png", "/gone.png"));
        when(bodyClient.downloadImage(any(), eq("/icon.png"))).thenReturn(Optional.of(png(20)));
        when(bodyClient.downloadImage(any(), eq("/gone.png"))).thenReturn(Optional.empty());

        assertThat(reader.read(announcement, meter, LIMIT)).get().satisfies(content -> {
            assertThat(content.getContent()).isEmpty();
            assertThat(content.getUnreadCount()).isEqualTo(1);
        });
        verify(chatModel, never()).call(any(Prompt.class));
        assertThat(meter.total().cost()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @DisplayName("이미지가 많으면 앞의 것만 읽고 나머지는 읽지 못했다고 센다")
    @Test
    void should_limitImages() {
        when(bodyClient.fetchImages(any())).thenReturn(IntStream.range(0, 10).mapToObj(i -> "/" + i + ".png").toList());
        when(chatModel.call(any(Prompt.class))).thenReturn(answer("글"));

        assertThat(reader.read(announcement, meter, LIMIT).orElseThrow().getUnreadCount()).isEqualTo(2);
        verify(chatModel, times(AnnouncementImageReader.MAX_IMAGES)).call(any(Prompt.class));
    }

    @DisplayName("일부를 읽지 못하면 읽은 만큼 답하고 저장하지 않는다")
    @Test
    void should_returnPartialContent_when_oneFails() {
        when(bodyClient.fetchImages(any())).thenReturn(List.of("/a.png", "/b.png"));
        when(bodyClient.downloadImage(any(), eq("/b.png"))).thenThrow(new ResourceAccessException("시간 초과"));
        when(chatModel.call(any(Prompt.class))).thenReturn(answer("글"));

        assertThat(reader.read(announcement, meter, LIMIT)).get().satisfies(content -> {
            assertThat(content.getContent()).isEqualTo("글");
            assertThat(content.getUnreadCount()).isEqualTo(1);
        });
        assertThat(contentRepository.count()).isZero();

        // 다시 물어도 읽은 이미지를 AI에 다시 보내지 않고, 실패한 이미지도 잠시 뒤에 받는다.
        ChatUsageMeter next = new ChatUsageMeter(ChatPrice.CLAUDE_HAIKU_5_5);
        assertThat(reader.read(announcement, next, LIMIT)).get()
                .extracting(AnnouncementImageContent::getContent).isEqualTo("글");
        assertThat(next.total().cost()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(chatModel, times(1)).call(any(Prompt.class));
        verify(bodyClient, times(1)).downloadImage(any(), eq("/b.png"));
    }

    @DisplayName("아이콘이 많아도 뒤에 있는 포스터를 읽는다")
    @Test
    void should_notCountIcons() throws IOException {
        List<String> links = new ArrayList<>(IntStream.range(0, 10).mapToObj(i -> "/icon" + i + ".png").toList());
        links.add("/poster.png");
        byte[] icon = png(20);
        when(bodyClient.fetchImages(any())).thenReturn(links);
        when(bodyClient.downloadImage(any(), startsWith("/icon"))).thenReturn(Optional.of(icon));
        when(chatModel.call(any(Prompt.class))).thenReturn(answer("포스터 글"));

        assertThat(reader.read(announcement, meter, LIMIT)).get().satisfies(content -> {
            assertThat(content.getContent()).isEqualTo("포스터 글");
            assertThat(content.getUnreadCount()).isZero();
        });
    }

    @DisplayName("AI가 옮기다가 거절하면 앞부분을 쓰지 않고 읽지 못했다고 센다")
    @Test
    void should_ignoreRefusedText() {
        when(bodyClient.fetchImages(any())).thenReturn(List.of("/a.png"));
        when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(
                new AssistantMessage("앞부분"), ChatGenerationMetadata.builder().finishReason("refusal")
                .finishReasonCategory(FinishReasonCategory.FILTERED).build())),
                ChatResponseMetadata.builder().usage(new DefaultUsage(2_000, 400)).build()));

        assertThat(reader.read(announcement, meter, LIMIT)).get().satisfies(content -> {
            assertThat(content.getContent()).isEmpty();
            assertThat(content.getUnreadCount()).isEqualTo(1);
        });
    }

    @DisplayName("답변이 이미 끝났거나 더 기다릴 수 없으면 AI로 읽지 않는다")
    @Test
    void should_notRead_when_answerIsClosed() {
        when(bodyClient.fetchImages(any())).thenReturn(List.of("/a.png"));
        when(chatModel.call(any(Prompt.class))).thenReturn(answer("글"));
        assertThat(reader.read(announcement, meter, Duration.ZERO)).isEmpty();
        meter.close();
        assertThat(reader.read(announcement, meter, LIMIT)).isEmpty();
        verify(chatModel, never()).call(any(Prompt.class));

        assertThat(reader.read(announcement, new ChatUsageMeter(ChatPrice.CLAUDE_HAIKU_5_5), LIMIT)).isPresent();
    }

    @DisplayName("먼저 물은 사람이 답변을 멈춰도 함께 기다리던 질문은 이어서 읽는다")
    @Test
    void should_continueReading_when_firstAnswerIsClosed() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch closed = new CountDownLatch(1);
        when(bodyClient.fetchImages(any())).thenAnswer(invocation -> {
            started.countDown();
            closed.await(5, TimeUnit.SECONDS);
            return List.of("/a.png");
        });
        when(chatModel.call(any(Prompt.class))).thenReturn(answer("글"));
        ChatUsageMeter second = new ChatUsageMeter(ChatPrice.CLAUDE_HAIKU_5_5);

        var first = CompletableFuture.supplyAsync(() -> reader.read(announcement, meter, LIMIT));
        started.await(5, TimeUnit.SECONDS);
        var other = CompletableFuture.supplyAsync(() -> reader.read(announcement, second, LIMIT));
        Thread.sleep(300);
        meter.close();
        closed.countDown();

        assertThat(first.get(10, TimeUnit.SECONDS)).isEmpty();
        assertThat(other.get(10, TimeUnit.SECONDS)).isPresent();
        assertThat(second.total().cost()).isGreaterThan(BigDecimal.ZERO);
    }

    @DisplayName("AI가 답하지 않으면 전에 저장한 글자를 쓰고, 쓴 비용은 어림해 남긴다")
    @Test
    void should_useSavedContent_when_aiFails() {
        when(bodyClient.fetchImages(any())).thenReturn(List.of("/a.png"));
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("시간 초과"));
        assertThat(reader.read(announcement, meter, LIMIT)).isEmpty();
        assertThat(meter.total().cost()).isGreaterThan(new BigDecimal("0.004"));

        contentRepository.save(AnnouncementImageContent.builder().announcementId(announcement.getId()).title("공지")
                .content("옛 글자").unreadCount(0).fetchedAt(LocalDateTime.now().minusDays(2)).build());
        assertThat(reader.read(announcement, meter, LIMIT)).get()
                .extracting(AnnouncementImageContent::getContent).isEqualTo("옛 글자");
    }

    private static ChatResponse answer(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text),
                ChatGenerationMetadata.builder().finishReason("end_turn").build())),
                ChatResponseMetadata.builder().usage(new DefaultUsage(2_000, 400)).build());
    }

    private static byte[] png(int side) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(side, side, BufferedImage.TYPE_BYTE_GRAY), "png", bytes);
        return bytes.toByteArray();
    }
}
