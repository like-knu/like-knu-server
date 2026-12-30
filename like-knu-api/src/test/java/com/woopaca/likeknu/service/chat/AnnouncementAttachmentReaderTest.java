package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.collector.announcement.attachment.AttachmentTextReader;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementAttachment;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBodyClient;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementAttachmentContent;
import com.woopaca.likeknu.repository.AnnouncementAttachmentContentRepository;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(AnnouncementAttachmentReader.class)
class AnnouncementAttachmentReaderTest {

    @MockitoBean
    private AnnouncementBodyClient bodyClient;
    @MockitoBean
    private AttachmentTextReader textReader;
    @Autowired
    private AnnouncementAttachmentReader reader;
    @Autowired
    private AnnouncementRepository announcementRepository;
    @Autowired
    private AnnouncementAttachmentContentRepository contentRepository;

    private Announcement announcement;

    @BeforeEach
    void setUp() {
        announcement = announcementRepository.save(Announcement.builder().announcementTitle("공지")
                .announcementUrl("https://www.kongju.ac.kr/1").announcementDate(LocalDate.now())
                .campus(Campus.ALL).category(Category.STUDENT_NEWS).tag(Tag.ETC).build());
        when(bodyClient.download(any(), any())).thenReturn(Optional.of(new byte[0]));
        when(textReader.read(any(), any())).thenAnswer(call -> Optional.of(call.getArgument(0) + " 내용"));
    }

    @AfterEach
    void tearDown() {
        contentRepository.deleteAll();
        announcementRepository.delete(announcement);
    }

    @DisplayName("안내문을 신청서보다 먼저 읽고, 하루 안에 다시 물으면 저장한 글자를 쓴다")
    @Test
    void should_readGuideFirstAndReuse() {
        attach("신청서.hwp", "모집 안내.pdf", "모집 안내.hwp", "포스터.png");

        AnnouncementAttachmentContent content = reader.read(announcement).orElseThrow();
        assertThat(content.getContent()).isEqualTo("""
                [첨부파일: 모집 안내.pdf]
                모집 안내.pdf 내용

                [첨부파일: 신청서.hwp]
                신청서.hwp 내용""");
        assertThat(content.getUnreadFileNames()).containsExactly("포스터.png");
        reader.read(announcement);
        verify(bodyClient, times(1)).fetchAttachments(any());
    }

    @DisplayName("압축 파일 안의 안내문을 먼저 읽고, 명단과 이미지는 읽지 않았다고 적는다")
    @Test
    void should_readArchive() throws IOException {
        attach("매뉴얼.zip");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (String name : List.of("폴더/신청서.hwp", "폴더/포스터.png", "합격자 명단/공주.hwp", "폴더/신청 안내.pdf", "천안/신청 안내.pdf")) {
                zip.putNextEntry(new ZipEntry(name));
            }
        }
        when(bodyClient.download(any(), any())).thenReturn(Optional.of(output.toByteArray()));

        AnnouncementAttachmentContent content = reader.read(announcement).orElseThrow();
        assertThat(content.getContent()).isEqualTo("""
                [첨부파일: 매뉴얼.zip]
                (이 압축 파일에서 읽지 못한 파일: 폴더/포스터.png, 합격자 명단/공주.hwp)
                [압축 파일 안의 파일: 폴더/신청 안내.pdf]
                폴더/신청 안내.pdf 내용
                [압축 파일 안의 파일: 천안/신청 안내.pdf]
                천안/신청 안내.pdf 내용
                [압축 파일 안의 파일: 폴더/신청서.hwp]
                폴더/신청서.hwp 내용""");
        assertThat(content.getUnreadFileNames()).isEmpty();
        verify(textReader, never()).read(eq("합격자 명단/공주.hwp"), any());
    }

    @DisplayName("깨진 압축 파일은 이름만 남기고, 엑셀보다 일반 문서를 먼저 읽는다")
    @Test
    void should_preferDocuments() {
        attach("깨짐.zip", "여석.xlsx", "선발기준.hwp", "규정.hwp", "일정.docx");

        AnnouncementAttachmentContent content = reader.read(announcement).orElseThrow();
        assertThat(content.getContent()).contains("선발기준.hwp 내용", "규정.hwp 내용", "일정.docx 내용");
        assertThat(content.getUnreadFileNames()).containsExactly("깨짐.zip", "여석.xlsx");

        contentRepository.deleteAll();
        attach("모집 공고.hwp", "세부 계획.hwp", "모집 학과.xlsx", "지원자격.hwp");
        assertThat(reader.read(announcement).orElseThrow().getUnreadFileNames()).containsExactly("모집 학과.xlsx");

        contentRepository.deleteAll();
        attach("깨짐.zip");
        assertThat(reader.read(announcement).orElseThrow().getUnreadFileNames()).containsExactly("깨짐.zip");
    }

    @DisplayName("이름이 같아도 엑셀은 문서와 따로 읽는다")
    @Test
    void should_readSheet_when_documentHasSameName() {
        attach("부복수전공 여석.hwp", "부복수전공 여석.pdf", "부복수전공 여석.xlsx");

        assertThat(reader.read(announcement).orElseThrow().getContent())
                .contains("여석.hwp 내용", "여석.xlsx 내용").doesNotContain("여석.pdf 내용");
    }

    @DisplayName("사람 이름이 적힌 명단은 내려받지 않는다")
    @Test
    void should_skipPeopleList() {
        attach("본선진출자 명단.pdf");

        assertThat(reader.read(announcement)).get().satisfies(content -> {
            assertThat(content.getContent()).isEmpty();
            assertThat(content.getUnreadFileNames()).containsExactly("본선진출자 명단.pdf");
        });
        verify(bodyClient, never()).download(any(), any());
        assertThat(AnnouncementAttachmentReader.isReadable("신입생(수시합격자) 입실신청 안내문.pdf")).isTrue();
    }

    @DisplayName("이름에 명단이 없어도 합격자를 알리는 파일은 읽지 않고, 합격자를 위한 안내문은 읽는다")
    @Test
    void should_recognizePeopleList() {
        assertThat(List.of("☆ 최종합격자 공고_공업.hwp", "최종합격자공고.hwp", "추가합격자 공고(안).hwp", "장학생 선발 결과.pdf",
                "서류전형 합격자 발표 및 면접시험 안내 공고문.hwp", "수상자.pdf"))
                .noneMatch(AnnouncementAttachmentReader::isReadable);
        assertThat(List.of("신입생(수시합격자) 입실신청 안내문.pdf", "합격자 발표 일정.pdf", "지원대상자 선발 공고.hwp",
                "연구결과발표회 안내.pdf")).allMatch(AnnouncementAttachmentReader::isReadable);
    }

    @DisplayName("일부 파일에 연결하지 못하면 읽은 만큼 답하고 저장하지 않는다")
    @Test
    void should_returnPartialContent_when_oneDownloadFails() {
        attach("모집 안내.pdf", "신청서.hwp");
        when(bodyClient.download(any(), argThat(file -> file != null && file.name().equals("신청서.hwp"))))
                .thenThrow(new ResourceAccessException("시간 초과"));

        assertThat(reader.read(announcement)).get().satisfies(content -> {
            assertThat(content.getContent()).contains("모집 안내.pdf 내용");
            assertThat(content.getUnreadFileNames()).containsExactly("신청서.hwp");
        });
        assertThat(contentRepository.count()).isZero();
    }

    @DisplayName("먼저 나온 형식을 읽지 못하면 이름이 같은 다른 형식을 읽는다")
    @Test
    void should_readOtherFormat_when_firstIsUnreadable() {
        attach("모집 안내.pdf", "모집 안내.hwp");
        when(textReader.read(eq("모집 안내.pdf"), any())).thenReturn(Optional.empty());

        assertThat(reader.read(announcement).orElseThrow().getContent()).contains("모집 안내.hwp 내용");
    }

    @DisplayName("첨부파일 목록을 찾지 못하면 저장한 글자를 지우지 않는다")
    @Test
    void should_keepSavedContent_when_listIsMissing() {
        attach();
        assertThat(reader.read(announcement)).isEmpty();
        assertThat(contentRepository.count()).isZero();

        contentRepository.save(AnnouncementAttachmentContent.builder().announcementId(announcement.getId()).title("공지")
                .content("옛 글자").unreadNames(List.of()).fetchedAt(LocalDateTime.now().minusDays(2)).build());
        assertThat(reader.read(announcement)).get()
                .extracting(AnnouncementAttachmentContent::getContent).isEqualTo("옛 글자");
    }

    @DisplayName("같은 공지를 함께 물으면 한 번만 읽고, 느린 파일을 받는 동안 다른 공지도 읽는다")
    @Test
    void should_shareReading() throws Exception {
        attach("안내.pdf");
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        when(bodyClient.download(eq(announcement.getAnnouncementUrl()), any())).thenAnswer(call -> {
            started.countDown();
            finish.await(10, TimeUnit.SECONDS);
            return Optional.of(new byte[0]);
        });
        Announcement other = announcementRepository.save(Announcement.builder().announcementTitle("다른 공지")
                .announcementUrl("https://www.kongju.ac.kr/2").announcementDate(LocalDate.now())
                .campus(Campus.ALL).category(Category.STUDENT_NEWS).tag(Tag.ETC).build());
        CompletableFuture<?> first = CompletableFuture.supplyAsync(() -> reader.read(announcement));
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<?> second = CompletableFuture.supplyAsync(() -> reader.read(announcement));

        assertThat(reader.read(other)).isPresent();
        assertThat(first).isNotDone();
        finish.countDown();
        assertThat((Optional<?>) first.get(5, TimeUnit.SECONDS)).isPresent();
        assertThat((Optional<?>) second.get(5, TimeUnit.SECONDS)).isPresent();
        verify(bodyClient, times(1)).fetchAttachments(announcement.getAnnouncementUrl());
        contentRepository.deleteAll();
        announcementRepository.delete(other);
    }

    @DisplayName("긴 파일은 잘라서 저장하고, 읽을 수 없는 파일은 이름만 남긴다")
    @Test
    void should_limitLength() {
        attach("안내.pdf", "포스터.pdf");
        when(textReader.read(eq("안내.pdf"), any())).thenReturn(Optional.of("가".repeat(AnnouncementAttachmentReader.MAX_LENGTH - 100)));
        when(textReader.read(eq("포스터.pdf"), any())).thenReturn(Optional.empty());
        assertThat(reader.read(announcement).orElseThrow().getUnreadFileNames()).containsExactly("포스터.pdf");

        contentRepository.deleteAll();
        when(textReader.read(eq("안내.pdf"), any())).thenReturn(Optional.of("가".repeat(AnnouncementAttachmentReader.MAX_LENGTH + 1)));
        assertThat(reader.read(announcement).orElseThrow().getContent())
                .hasSizeLessThan(AnnouncementAttachmentReader.MAX_LENGTH + 100).endsWith("생략됨)");
    }

    @DisplayName("연결하지 못하면 저장하지 않고, 전에 저장한 글자가 있으면 대신 쓴다")
    @Test
    void should_useSavedContent_when_downloadFails() {
        attach("안내.pdf");
        when(bodyClient.download(any(), any())).thenThrow(new ResourceAccessException("시간 초과"));
        assertThat(reader.read(announcement)).isEmpty();
        assertThat(contentRepository.count()).isZero();

        contentRepository.save(AnnouncementAttachmentContent.builder().announcementId(announcement.getId()).title("공지")
                .content("옛 글자").unreadNames(List.of()).fetchedAt(LocalDateTime.now().minusDays(2)).build());
        assertThat(reader.read(announcement)).get()
                .extracting(AnnouncementAttachmentContent::getContent).isEqualTo("옛 글자");
    }

    private void attach(String... names) {
        when(bodyClient.fetchAttachments(any())).thenReturn(Stream.of(names)
                .map(name -> new AnnouncementAttachment(name, "/download/" + name.hashCode())).toList());
    }

    @DisplayName("공지 제목으로 명단일 수 있는 공지를 넓게 가려내고, 안내 파일은 계속 읽는다")
    @Test
    void should_findPeopleListTitles() {
        assertThat(List.of("(천안캠) 2026학년도 월간 공대도서관 12월 당첨자 및 2학기 우수 참여자 안내",
                "2026년 캄보디아 해외봉사단 추가합격자 안내", "근로장학생 선발자 발표", "제20회 사진공모전 수상작 발표",
                "2026학년도 차이나챌린저 프로그램 선발팀 발표", "교수-학생 협업 러닝 콘텐츠 프로그램 선정 팀 발표",
                "도서관 이용자 만족도 조사 참여자 경품 추첨 결과 발표", "서류전형 합격자 및 면접시험 일정 공고",
                "웰니스프로그램 신청자 명단 공지")).allMatch(AnnouncementAttachmentReader::isPeopleListTitle);
        assertThat(List.of("2027학년도 학생생활관 신입생(수시합격자) 입실신청 안내", "2026학년도 전기 졸업대상자 안내",
                "서류합격자 발표일정 변경안내", "2027년 중국정부초청 장학생 어학연수과정 대상자 선발 안내",
                "2027년 지방 국립대학 전액 장학금 안내", "2027학년도 학생생활관 입실대상자 선발 일정 사전 안내"))
                .noneMatch(AnnouncementAttachmentReader::isPeopleListTitle);
        assertThat(AnnouncementAttachmentReader.isReadable("장학생 선정자 안내사항.hwp")).isTrue();
    }
}
