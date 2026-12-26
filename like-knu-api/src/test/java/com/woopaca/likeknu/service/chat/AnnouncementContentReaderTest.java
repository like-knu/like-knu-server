package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBody;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBodyClient;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementDeletedException;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementContent;
import com.woopaca.likeknu.repository.AnnouncementContentRepository;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest
@Import(AnnouncementContentReader.class)
class AnnouncementContentReaderTest {

    @MockitoBean
    private AnnouncementBodyClient bodyClient;
    @Autowired
    private AnnouncementContentReader reader;
    @Autowired
    private AnnouncementRepository announcementRepository;
    @Autowired
    private AnnouncementContentRepository contentRepository;

    private Announcement announcement;

    @BeforeEach
    void setUp() {
        announcement = announcementRepository.save(Announcement.builder().announcementTitle("공지")
                .announcementUrl("https://www.kongju.ac.kr/1").announcementDate(LocalDate.now())
                .campus(Campus.ALL).category(Category.STUDENT_NEWS).tag(Tag.ETC).build());
    }

    @DisplayName("하루 안에 다시 물으면 저장한 본문을 쓴다")
    @Test
    void should_reuseSavedContent() {
        when(bodyClient.fetch(any())).thenReturn(Optional.of(
                new AnnouncementBody("본문", true, List.of("a.hwp", "b.pdf"))));

        reader.read(announcement);

        assertThat(reader.read(announcement)).get().satisfies(content -> {
            assertThat(content.getContent()).isEqualTo("본문");
            assertThat(content.isHasImage()).isTrue();
            assertThat(content.getAttachmentNames()).containsExactly("a.hwp", "b.pdf");
        });
        verify(bodyClient, times(1)).fetch(any());
    }

    @DisplayName("하루가 지나면 다시 읽고, 읽지 못하면 전에 저장한 본문을 쓴다")
    @Test
    void should_readAgain_when_contentIsExpired() {
        saveContent("공지", LocalDateTime.now().minusHours(25));

        when(bodyClient.fetch(any())).thenThrow(new ResourceAccessException("시간 초과"));
        assertThat(reader.read(announcement)).get().extracting(AnnouncementContent::getContent).isEqualTo("옛 본문");

        doReturn(Optional.of(new AnnouncementBody("새 본문", false, List.of()))).when(bodyClient).fetch(any());
        assertThat(reader.read(announcement)).get().extracting(AnnouncementContent::getContent).isEqualTo("새 본문");
        assertThat(contentRepository.findAll()).singleElement()
                .extracting(AnnouncementContent::getContent).isEqualTo("새 본문");
    }

    @DisplayName("읽은 뒤에 제목이 바뀌었으면 하루가 지나지 않아도 다시 읽는다")
    @Test
    void should_readAgain_when_titleIsChanged() {
        saveContent("바뀌기 전 공지", LocalDateTime.now());
        when(bodyClient.fetch(any())).thenReturn(Optional.of(new AnnouncementBody("새 본문", false, List.of())));

        assertThat(reader.read(announcement)).get().extracting(AnnouncementContent::getContent).isEqualTo("새 본문");
        reader.read(announcement);
        verify(bodyClient, times(1)).fetch(any());
    }

    @DisplayName("저장한 본문이 너무 오래됐거나 원문에서 글이 사라졌으면 쓰지 않는다")
    @Test
    void should_notUseSavedContent_when_tooOldOrDeleted() {
        saveContent("공지", LocalDateTime.now().minusDays(8));
        when(bodyClient.fetch(any())).thenThrow(new ResourceAccessException("시간 초과"));
        assertThat(reader.read(announcement)).isEmpty();

        saveContent("공지", LocalDateTime.now().minusDays(2));
        doReturn(Optional.empty()).when(bodyClient).fetch(any());
        assertThat(reader.read(announcement)).isEmpty();
    }

    @DisplayName("학교가 지운 공지는 지워졌다고 저장하고, 연결 오류로는 지워졌다고 보지 않는다")
    @Test
    void should_markDeleted() {
        saveContent("공지", LocalDateTime.now().minusDays(2));
        when(bodyClient.fetch(any())).thenThrow(new ResourceAccessException("시간 초과"));
        assertThat(reader.read(announcement)).get().extracting(AnnouncementContent::isDeleted).isEqualTo(false);

        doThrow(new AnnouncementDeletedException()).when(bodyClient).fetch(any());
        assertThat(reader.read(announcement)).get().extracting(AnnouncementContent::isDeleted).isEqualTo(true);
        assertThat(contentRepository.findAll()).singleElement().satisfies(content -> {
            assertThat(content.isDeleted()).isTrue();
            assertThat(content.getContent()).isEmpty();
        });
    }

    @DisplayName("원문이 제한 시간 안에 오지 않으면 기다리지 않고 전에 저장한 본문을 쓴다")
    @Test
    void should_stopWaiting_when_sourceIsSlow() {
        saveContent("공지", LocalDateTime.now().minusDays(2));
        when(bodyClient.fetch(any())).thenAnswer(invocation -> {
            Thread.sleep(5_000);
            return Optional.empty();
        });
        long start = System.nanoTime();
        assertThat(reader.read(announcement, Duration.ofMillis(200))).get()
                .extracting(AnnouncementContent::getContent).isEqualTo("옛 본문");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));

        doThrow(new AnnouncementDeletedException()).when(bodyClient).fetch(any());
        assertThat(reader.read(announcement, Duration.ofSeconds(3))).get()
                .extracting(AnnouncementContent::isDeleted).isEqualTo(true);
    }

    private void saveContent(String title, LocalDateTime fetchedAt) {
        contentRepository.save(AnnouncementContent.builder().announcementId(announcement.getId()).title(title)
                .content("옛 본문").attachments(List.of()).fetchedAt(fetchedAt).build());
    }

    @DisplayName("저장한 본문도 없으면 비어 있고, 너무 긴 본문은 잘라서 저장한다")
    @Test
    void should_handleMissingAndLongBody() {
        when(bodyClient.fetch(any())).thenReturn(Optional.empty());
        assertThat(reader.read(announcement)).isEmpty();

        when(bodyClient.fetch(any())).thenReturn(Optional.of(new AnnouncementBody("가".repeat(7_000), false, List.of())));
        assertThat(reader.read(announcement)).get().satisfies(content ->
                assertThat(content.getContent()).hasSizeLessThan(6_100).endsWith("생략됨)"));
    }
}
