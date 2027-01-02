package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeFilterRuleType;
import com.woopaca.likeknu.LoungeQuestionDayType;
import com.woopaca.likeknu.LoungeVoteChoice;
import com.woopaca.likeknu.LoungeReactionType;
import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.admin.AdminLinks;
import com.woopaca.likeknu.controller.dto.lounge.LoungeFeedResponse;
import com.woopaca.likeknu.controller.dto.lounge.LoungePostDto;
import com.woopaca.likeknu.controller.dto.lounge.LoungePreviewResponse;
import com.woopaca.likeknu.controller.dto.lounge.LoungeQuestionDto;
import com.woopaca.likeknu.controller.dto.lounge.LoungeReactionStatusResponse;
import com.woopaca.likeknu.controller.dto.lounge.LoungeReplyDto;
import com.woopaca.likeknu.controller.dto.lounge.LoungeVoteDto;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.LoungeFilterRule;
import com.woopaca.likeknu.entity.LoungeQuestion;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.LoungeFilterRuleRepository;
import com.woopaca.likeknu.repository.LoungePostRepository;
import com.woopaca.likeknu.repository.LoungeQuestionRepository;
import com.woopaca.likeknu.service.lounge.LoungeContentValidator;
import com.woopaca.likeknu.service.lounge.LoungeQuestionSelector;
import com.woopaca.likeknu.service.lounge.LoungeVoteService;
import com.woopaca.likeknu.service.lounge.LoungeReplyPushService;
import com.woopaca.likeknu.service.notification.PushNotificationService;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DataJpaTest
@Import({AdminLinks.class, LoungeService.class, LoungeContentValidator.class, LoungeQuestionSelector.class,
        LoungeVoteService.class, LoungeReplyPushService.class, PushNotificationService.class})
class LoungeServiceTest {

    @Autowired
    private LoungeService loungeService;
    @Autowired
    private LoungeVoteService loungeVoteService;

    @Autowired
    private LoungePostRepository loungePostRepository;

    @Autowired
    private LoungeFilterRuleRepository loungeFilterRuleRepository;

    @Autowired
    private LoungeQuestionRepository loungeQuestionRepository;

    @MockitoBean
    private DeviceRepository deviceRepository;

    @MockitoBean
    private SlackClient slackClient;

    @BeforeEach
    void setUp() {
        when(deviceRepository.existsById(anyString())).thenReturn(true);
    }

    @Test
    @DisplayName("등록되지 않은 기기는 글, 답글, 반응, 신고를 남길 수 없고 조회만 할 수 있다")
    void rejectsUnregisteredDevice() {
        LocalDateTime now = LocalDateTime.now();
        String fake = "fake-device";
        when(deviceRepository.existsById(fake)).thenReturn(false);
        Long postId = loungeService.createPostAt("author-1", Campus.SINGWAN, null, "학식 줄 길어요", now).postId();
        Long replyId = loungeService.createReplyAt(postId, "author-1", Campus.SINGWAN, "지금은 괜찮아요", now).replyId();

        List<ThrowingCallable> requests = List.of(
                () -> loungeService.createPostAt(fake, Campus.SINGWAN, null, "가짜 글", now),
                () -> loungeService.createReplyAt(postId, fake, Campus.SINGWAN, "가짜 답글", now),
                () -> loungeService.toggleReactionAt(postId, fake, LoungeReactionType.LIKE, now),
                () -> loungeService.reportContent(fake, LoungeReportTargetType.POST, postId, "기타"),
                () -> loungeService.reportContent(fake, LoungeReportTargetType.REPLY, replyId, "기타")
        );
        assertThat(requests).allSatisfy(request -> assertThatThrownBy(request)
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("앱을 다시 실행해 주세요"));

        LoungePostDto post = loungeService.getFeedAt(Campus.SINGWAN, fake, now).posts().get(0);
        assertThat(post.likeCount()).isZero();
        assertThat(post.replies()).hasSize(1);
        assertThat(loungePostRepository.findById(postId).orElseThrow().getReportCount()).isZero();
    }

    @Test
    @DisplayName("작성 후 24시간 이내 글만 피드에 노출되고 24시간이 지난 글은 화면에서 숨겨지되 DB에는 영구 보관된다")
    void feedShowsOnlyRolling24HoursWhileKeepingExpiredInDb() {
        LocalDateTime base = LocalDateTime.of(2026, 12, 23, 12, 0);
        loungeService.createPostAt("device-old", Campus.SINGWAN, null, "어제 오전 글", base.minusHours(25));
        LoungePostDto recent = loungeService.createPostAt("device-new", Campus.SINGWAN, null, "방금 올라온 글", base.minusHours(2));

        LoungeFeedResponse feed = loungeService.getFeedAt(Campus.ALL, "device-new", base);

        assertThat(feed.posts())
                .extracting(LoungePostDto::postId)
                .containsExactly(recent.postId());
        assertThat(loungePostRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("원글 30초, 답글 3초 쿨타임이 적용되고 원글 작성자의 답글에는 글쓴이 플래그가 표시된다")
    void enforcesCooldownsAndMarksPostAuthorOnReply() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 13, 0);
        LoungePostDto post = loungeService.createPostAt("device-1", Campus.SINGWAN, null, "학생회관 지금 줄 긴가요?", now);

        assertThatThrownBy(() -> loungeService.createPostAt("device-1", Campus.SINGWAN, null, "연속 작성 시도", now.plusSeconds(20)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("초 뒤에 다시 글을 작성할 수 있어요");

        LoungePostDto secondPost = loungeService.createPostAt("device-1", Campus.SINGWAN, null, "30초 뒤 작성", now.plusSeconds(31));
        assertThat(secondPost.nickname()).isEqualTo(post.nickname());

        LoungeReplyDto otherReply = loungeService.createReplyAt(post.postId(), "device-2", Campus.CHEONAN, "방금 나왔는데 널널해요!", now.plusSeconds(5));
        assertThat(otherReply.isPostAuthor()).isFalse();
        assertThat(otherReply.campus()).isEqualTo("cheonan");

        assertThatThrownBy(() -> loungeService.createReplyAt(post.postId(), "device-2", Campus.CHEONAN, "연속 답글", now.plusSeconds(7)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("초 뒤에 다시 답글을 작성할 수 있어요");

        assertThatCode(() -> loungeService.createReplyAt(post.postId(), "device-2", Campus.CHEONAN, "3초 뒤 답글", now.plusSeconds(8)))
                .doesNotThrowAnyException();

        LoungeReplyDto authorReply = loungeService.createReplyAt(post.postId(), "device-1", Campus.SINGWAN, "감사합니다!", now.plusSeconds(20));
        assertThat(authorReply.isPostAuthor()).isTrue();
    }

    @Test
    @DisplayName("같은 글 안에서는 자정이 지나도 처음 쓴 닉네임을 쓰고, 다른 글에서는 그날의 닉네임을 쓴다")
    void keepsNicknameWithinPost() {
        LocalDateTime night = LocalDateTime.of(2026, 12, 23, 23, 50);
        LocalDateTime nextDay = night.plusMinutes(20);
        LoungePostDto post = loungeService.createPostAt("author", Campus.SINGWAN, null, "아직 안 자는 사람?", night);
        LoungeReplyDto firstReply = loungeService.createReplyAt(post.postId(), "user", Campus.CHEONAN, "저요", night.plusMinutes(1));
        loungeService.deleteReply(firstReply.replyId(), "user");

        assertThat(loungeService.createReplyAt(post.postId(), "user", Campus.CHEONAN, "아직도 안 자요", nextDay).nickname())
                .isEqualTo(firstReply.nickname());
        assertThat(loungeService.createReplyAt(post.postId(), "author", Campus.SINGWAN, "저도요", nextDay).nickname())
                .isEqualTo(post.nickname());

        LoungePostDto nextDayPost = loungeService.createPostAt("author", Campus.SINGWAN, null, "이제 잘게요", nextDay);
        assertThat(nextDayPost.nickname()).isNotEqualTo(post.nickname());
        assertThat(loungeService.createReplyAt(nextDayPost.postId(), "user", Campus.CHEONAN, "잘 자요", nextDay.plusMinutes(1)).nickname())
                .isNotEqualTo(firstReply.nickname());
    }

    @Test
    @DisplayName("3명 이상이 반응한 글이 hotPost로 선정된다")
    void selectsHotPostWhenReactionsAtLeastThree() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 14, 0);
        LoungePostDto post = loungeService.createPostAt("author-1", Campus.CHEONAN, null, "9공 앞 붕어빵 트럭 왔어요", now);

        loungeService.toggleReactionAt(post.postId(), "user-1", LoungeReactionType.LIKE, now.plusMinutes(1));
        loungeService.toggleReactionAt(post.postId(), "user-2", LoungeReactionType.FIRE, now.plusMinutes(2));

        assertThat(loungeService.getFeedAt(Campus.CHEONAN, "user-1", now.plusMinutes(3)).hotPost()).isNull();

        loungeService.toggleReactionAt(post.postId(), "user-3", LoungeReactionType.FUNNY, now.plusMinutes(4));

        LoungeFeedResponse feed = loungeService.getFeedAt(Campus.CHEONAN, "user-1", now.plusMinutes(5));
        assertThat(feed.hotPost()).isNotNull();
        assertThat(feed.hotPost().postId()).isEqualTo(post.postId());
        assertThat(feed.hotPost().myReactions()).containsExactly("LIKE");
    }

    @Test
    @DisplayName("핫한 글은 반응하거나 답글을 단 사람 수로 정하고, 글쓴이와 같은 사람의 중복 참여는 세지 않는다")
    void hotPostCountsDistinctParticipants() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 14, 0);
        Long postId = loungeService.createPostAt("author-1", Campus.CHEONAN, null, "공강 때 뭐 해요?", now).postId();
        loungeService.createPostAt("author-2", Campus.CHEONAN, null, "나중에 쓴 글", now.plusMinutes(1));

        // 글쓴이의 답글과 한 사람의 답글 여러 개, 답글을 쓴 사람의 반응은 참여자를 늘리지 않는다.
        loungeService.createReplyAt(postId, "author-1", Campus.CHEONAN, "저는 자요", now.plusMinutes(2));
        loungeService.createReplyAt(postId, "user-1", Campus.CHEONAN, "카페 가요", now.plusMinutes(2));
        loungeService.createReplyAt(postId, "user-1", Campus.CHEONAN, "도서관도 가요", now.plusMinutes(3));
        loungeService.toggleReactionAt(postId, "user-1", LoungeReactionType.LIKE, now.plusMinutes(3));
        loungeService.toggleReactionAt(postId, "user-2", LoungeReactionType.LIKE, now.plusMinutes(3));
        assertThat(loungeService.getFeedAt(Campus.CHEONAN, null, now.plusMinutes(4)).hotPost()).isNull();

        Long replyId = loungeService.createReplyAt(postId, "user-3", Campus.YESAN, "산책해요", now.plusMinutes(5)).replyId();
        assertThat(loungeService.getFeedAt(Campus.CHEONAN, null, now.plusMinutes(6)).hotPost().postId()).isEqualTo(postId);
        assertThat(loungeService.getHomePreviewAt(Campus.CHEONAN, now.plusMinutes(6)).posts().get(0).postId()).isEqualTo(postId);

        loungeService.deleteReply(replyId, "user-3");
        assertThat(loungeService.getFeedAt(Campus.CHEONAN, null, now.plusMinutes(7)).hotPost()).isNull();
    }

    @Test
    @DisplayName("한 사람은 글마다 반응을 하나만 남길 수 있고, 다른 반응을 누르면 바뀌고 같은 반응을 누르면 취소된다")
    void keepsSingleReactionPerDevice() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 14, 0);
        Long postId = loungeService.createPostAt("author-1", Campus.CHEONAN, null, "학식 줄 길어요", now).postId();

        loungeService.toggleReactionAt(postId, "user-1", LoungeReactionType.LIKE, now);
        loungeService.toggleReactionAt(postId, "user-1", LoungeReactionType.FUNNY, now);
        LoungeReactionStatusResponse changed = loungeService.toggleReactionAt(postId, "user-1", LoungeReactionType.FIRE, now);

        assertThat(changed.likeCount()).isZero();
        assertThat(changed.funnyCount()).isZero();
        assertThat(changed.fireCount()).isEqualTo(1);
        assertThat(changed.myReactions()).containsExactly("FIRE");
        LoungeFeedResponse feed = loungeService.getFeedAt(Campus.CHEONAN, "user-1", now);
        assertThat(feed.hotPost()).isNull();
        assertThat(feed.posts().get(0).myReactions()).containsExactly("FIRE");

        LoungeReactionStatusResponse canceled = loungeService.toggleReactionAt(postId, "user-1", LoungeReactionType.FIRE, now);
        assertThat(canceled.fireCount()).isZero();
        assertThat(canceled.myReactions()).isEmpty();
        assertThat(loungeService.getFeedAt(Campus.CHEONAN, "user-1", now).posts().get(0).myReactions()).isEmpty();
    }

    @Test
    @DisplayName("내 글에는 반응을 남길 수 없다")
    void rejectsReactionOnOwnPost() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 14, 0);
        Long postId = loungeService.createPostAt("author-1", Campus.CHEONAN, null, "학식 줄 길어요", now).postId();

        assertThatThrownBy(() -> loungeService.toggleReactionAt(postId, "author-1", LoungeReactionType.LIKE, now))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("내 글에는");
        assertThat(loungeService.getFeedAt(Campus.CHEONAN, "author-1", now).posts().get(0).likeCount()).isZero();
    }

    @Test
    @DisplayName("서로 다른 기기 5명이 신고하면 즉시 자동 숨김 처리되고 슬랙 신고 채널로 알림이 전송된다")
    void autoHidesAfterFiveReportsAndSendsSlackAlert() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 15, 0);
        LoungePostDto post = loungeService.createPostAt("bad-user", Campus.SINGWAN, null, "도배 테스트 메시지", now);

        for (int i = 1; i <= 4; i++) {
            loungeService.reportContent("reporter-" + i, LoungeReportTargetType.POST, post.postId(), "도배 · 홍보");
        }
        assertThat(loungeService.getFeedAt(Campus.SINGWAN, "viewer", now.plusMinutes(1)).posts()).hasSize(1);

        assertThatThrownBy(() -> loungeService.reportContent("reporter-1", LoungeReportTargetType.POST, post.postId(), "도배 · 홍보"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("이미 신고한 내용");

        loungeService.reportContent("reporter-5", LoungeReportTargetType.POST, post.postId(), "도배 · 홍보");

        assertThat(loungeService.getFeedAt(Campus.SINGWAN, "viewer", now.plusMinutes(2)).posts()).isEmpty();
        verify(slackClient, times(5)).sendMessageAsync(contains("라운지 신고 접수"), eq(SlackChannels.REPORT));
    }

    @Test
    @DisplayName("홈 미리보기는 내 캠퍼스 글을 먼저 보여주고 부족한 자리는 타 캠퍼스 글로 채운다")
    void homePreviewFillsWithOtherCampuses() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 16, 0);
        loungeService.createPostAt("singwan-user", Campus.SINGWAN, null, "신관캠 비 와요", now);

        LoungePreviewResponse yesanPreview = loungeService.getHomePreviewAt(Campus.YESAN, now.plusMinutes(1));
        assertThat(yesanPreview.fallbackToAll()).isTrue();
        assertThat(yesanPreview.posts()).hasSize(1);
        assertThat(yesanPreview.posts().get(0).campus()).isEqualTo("singwan");

        loungeService.createPostAt("yesan-user", Campus.YESAN, null, "예산캠은 맑음", now.plusMinutes(2));
        LoungePreviewResponse updatedYesanPreview = loungeService.getHomePreviewAt(Campus.YESAN, now.plusMinutes(3));
        assertThat(updatedYesanPreview.fallbackToAll()).isFalse();
        assertThat(updatedYesanPreview.activePostCount()).isEqualTo(1);
        assertThat(updatedYesanPreview.posts())
                .extracting(LoungePreviewResponse.PreviewItem::campus)
                .containsExactly("yesan", "singwan");
    }

    @Test
    @DisplayName("홈 미리보기는 최대 4개이며 내 캠퍼스 글로 채워지면 타 캠퍼스 글을 포함하지 않는다")
    void homePreviewIsLimitedAndPrefersOwnCampus() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 16, 0);
        for (int i = 0; i < 3; i++) {
            loungeService.createPostAt("yesan-" + i, Campus.YESAN, null, "예산 소식", now);
            loungeService.createPostAt("singwan-" + i, Campus.SINGWAN, null, "신관 소식", now.plusMinutes(1));
        }

        assertThat(loungeService.getHomePreviewAt(Campus.YESAN, now.plusMinutes(2)).posts())
                .extracting(LoungePreviewResponse.PreviewItem::campus)
                .containsExactly("yesan", "yesan", "yesan", "singwan");

        loungeService.createPostAt("yesan-3", Campus.YESAN, null, "예산 소식", now.plusMinutes(3));

        assertThat(loungeService.getHomePreviewAt(Campus.YESAN, now.plusMinutes(4)).posts())
                .extracting(LoungePreviewResponse.PreviewItem::campus)
                .containsOnly("yesan")
                .hasSize(4);
    }

    @Test
    @DisplayName("DB에 등록한 규칙은 글과 답글 작성에 바로 적용되고, 비활성 규칙은 무시된다")
    void appliesFilterRulesFromDatabase() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 17, 0);
        String content = "https://new-spam.example 들어오세요";
        LoungePostDto post = loungeService.createPostAt("user-1", Campus.SINGWAN, null, content, now);

        loungeFilterRuleRepository.save(LoungeFilterRule.builder()
                .pattern("들어오세요")
                .type(LoungeFilterRuleType.TEXT)
                .active(false)
                .build());
        loungeService.createPostAt("user-2", Campus.SINGWAN, null, content, now);

        loungeFilterRuleRepository.save(LoungeFilterRule.builder()
                .pattern("New-Spam.example")
                .type(LoungeFilterRuleType.LINK)
                .active(true)
                .build());

        assertThatThrownBy(() -> loungeService.createPostAt("user-3", Campus.SINGWAN, null, content, now))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("부적절한 표현이나 홍보성 링크");
        assertThatThrownBy(() -> loungeService.createReplyAt(post.postId(), "user-3", Campus.SINGWAN, content, now))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("부적절한 표현이나 홍보성 링크");
    }

    @Test
    @DisplayName("오늘의 질문에 답하면 질문 문구가 글에 남고, 질문을 내려도 이미 쓴 글에는 그대로 나온다")
    void keepsAnsweredQuestion() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 14, 0);
        LoungeQuestion question = saveQuestion("공강 시간에 주로 뭐 해요?", LoungeQuestionDayType.MIDWEEK, null, true);
        assertThat(loungeService.getFeedAt(Campus.SINGWAN, "viewer", now).todayQuestion())
                .isEqualTo(new LoungeQuestionDto(question.getId(), question.getQuestion(), null));

        assertThat(loungeService.getHomePreviewAt(Campus.SINGWAN, now))
                .isEqualTo(new LoungePreviewResponse(question.getQuestion(), List.of(), 0, false));

        loungeService.createPostAt("answerer", Campus.SINGWAN, question.getId(), "카페 가요", now);
        loungeService.createPostAt("writer", Campus.SINGWAN, null, "일반 글", now.plusSeconds(1));
        loungeQuestionRepository.delete(question);

        LoungeFeedResponse feed = loungeService.getFeedAt(Campus.SINGWAN, "viewer", now.plusSeconds(2));
        assertThat(feed.todayQuestion()).isNull();
        assertThat(feed.posts())
                .extracting(LoungePostDto::content, LoungePostDto::question)
                .containsExactlyInAnyOrder(tuple("카페 가요", question.getQuestion()), tuple("일반 글", null));
        assertThat(loungeService.getHomePreviewAt(Campus.SINGWAN, now.plusSeconds(2)).todayQuestion()).isNull();
        assertThat(loungeService.getHomePreviewAt(Campus.SINGWAN, now.plusSeconds(2)).posts())
                .extracting(LoungePreviewResponse.PreviewItem::question)
                .containsExactlyInAnyOrder(question.getQuestion(), null);
    }

    @Test
    @DisplayName("둘 중 하나를 고르는 질문은 글이 없을 때도 투표를 함께 보낸다")
    void includesVote() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 14, 0);
        loungeQuestionRepository.save(LoungeQuestion.builder().question("여름 vs 겨울?")
                .dayType(LoungeQuestionDayType.MIDWEEK).optionA("여름").optionB("겨울").active(true).build());
        LoungeVoteDto expected = new LoungeVoteDto("여름", "겨울", 0, null, null);

        assertThat(loungeService.getFeedAt(Campus.SINGWAN, "viewer", now).todayQuestion().vote()).isEqualTo(expected);
        loungeService.createPostAt("writer", Campus.SINGWAN, null, "일반 글", now);
        assertThat(loungeService.getFeedAt(Campus.ALL, null, now).todayQuestion().vote()).isEqualTo(expected);
    }

    @Test
    @DisplayName("투표하고 쓴 글에는 그때 고른 선택지가 남고, 투표를 바꿔도 이미 쓴 글은 그대로다")
    void keepsChosenOption() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 23, 23, 50);
        LoungeQuestion question = loungeQuestionRepository.save(LoungeQuestion.builder().question("여름 vs 겨울?")
                .dayType(LoungeQuestionDayType.MIDWEEK).optionA("여름").optionB("겨울").active(true).build());
        Long id = question.getId();
        when(deviceRepository.findByIdForUpdate("writer")).thenReturn(Optional.of(mock(Device.class)));

        assertThat(loungeService.createPostAt("writer", Campus.SINGWAN, id, "투표 전", now.minusHours(1)).questionOption())
                .isNull();
        loungeVoteService.voteAt("writer", id, Campus.SINGWAN, LoungeVoteChoice.B, now);
        assertThat(loungeService.createPostAt("writer", Campus.SINGWAN, null, "일반 글", now).questionOption()).isNull();
        assertThat(loungeService.createPostAt("writer", Campus.SINGWAN, id, "눈이 좋아요", now.plusMinutes(1))
                .questionOption()).isEqualTo("겨울");
        loungeVoteService.voteAt("writer", id, Campus.SINGWAN, LoungeVoteChoice.A, now.plusMinutes(2));
        // 자정이 지나 올려도 투표한 선택지가 남는다.
        loungeService.createPostAt("writer", Campus.SINGWAN, id, "생각해 보니", now.plusMinutes(15));

        assertThat(loungeService.getFeedAt(Campus.SINGWAN, "viewer", now.plusMinutes(20)).posts())
                .extracting(LoungePostDto::content, LoungePostDto::questionOption)
                .containsExactlyInAnyOrder(tuple("투표 전", null), tuple("일반 글", null),
                        tuple("눈이 좋아요", "겨울"), tuple("생각해 보니", "여름"));
    }

    @Test
    @DisplayName("없거나 내린 질문에는 답할 수 없다")
    void rejectsUnavailableQuestion() {
        LocalDateTime now = LocalDateTime.now();
        Long inactiveId = saveQuestion("내린 질문", LoungeQuestionDayType.MONDAY, null, false).getId();

        for (Long questionId : List.of(inactiveId, 999_999L)) {
            assertThatThrownBy(() -> loungeService.createPostAt("user", Campus.SINGWAN, questionId, "답변", now))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("답할 수 없는 질문");
        }
        assertThat(loungePostRepository.count()).isZero();
    }

    @Test
    @DisplayName("날짜가 지정된 질문을 먼저 보여주고, 없으면 요일에 맞는 질문을 순서대로 돌아가며 보여준다")
    void selectsTodayQuestion() {
        for (int i = 0; i < 4; i++) {
            saveQuestion("평일" + i, LoungeQuestionDayType.MIDWEEK, null, true);
        }
        saveQuestion("월", LoungeQuestionDayType.MONDAY, null, true);
        saveQuestion("금", LoungeQuestionDayType.FRIDAY, null, true);
        saveQuestion("주말0", LoungeQuestionDayType.WEEKEND, null, true);
        saveQuestion("주말1", LoungeQuestionDayType.WEEKEND, null, true);
        saveQuestion("내린 평일", LoungeQuestionDayType.MIDWEEK, null, false);

        LocalDate monday = LocalDate.of(2026, 12, 21);
        assertThat(questionOn(monday)).isEqualTo("월");
        assertThat(questionOn(monday.plusDays(4))).isEqualTo("금");
        assertThat(List.of(questionOn(monday.plusDays(5)), questionOn(monday.plusDays(6))))
                .containsExactlyInAnyOrder("주말0", "주말1");
        // 화, 수, 목과 다음 주 화요일까지 4개가 한 번씩 나온다.
        assertThat(List.of(questionOn(monday.plusDays(1)), questionOn(monday.plusDays(2)),
                questionOn(monday.plusDays(3)), questionOn(monday.plusDays(8))))
                .containsExactlyInAnyOrder("평일0", "평일1", "평일2", "평일3");

        saveQuestion("축제 질문", null, monday.plusDays(1), true);
        saveQuestion("내린 축제 질문", null, monday, false);
        assertThat(questionOn(monday.plusDays(1))).isEqualTo("축제 질문");
        assertThat(questionOn(monday)).isEqualTo("월");
    }

    private String questionOn(LocalDate date) {
        return loungeService.getFeedAt(Campus.ALL, null, date.atTime(12, 0)).todayQuestion().question();
    }

    private LoungeQuestion saveQuestion(String question, LoungeQuestionDayType dayType, LocalDate date, boolean active) {
        return loungeQuestionRepository.save(LoungeQuestion.builder()
                .question(question)
                .dayType(dayType)
                .questionDate(date)
                .active(active)
                .build());
    }
}
