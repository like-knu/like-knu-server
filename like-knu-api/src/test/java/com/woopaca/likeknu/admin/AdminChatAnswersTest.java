package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.ChatAnswerFilter;
import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.entity.ChatConversation;
import com.woopaca.likeknu.entity.ChatMessage;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.ChatConversationRepository;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.service.chat.ChatConversationService;
import com.woopaca.likeknu.service.chat.ChatConversationService.AnswerReview;
import com.woopaca.likeknu.service.chat.ChatConversationService.ConversationReview;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(roles = "ADMIN")
class AdminChatAnswersTest {

    private static final String SOURCES = "[{\"type\": \"PLACE\", \"title\": \"신관캠 드림하우스\"}]";

    @MockitoBean
    private SlackClient slackClient;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ChatConversationService conversationService;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private ChatConversationRepository conversationRepository;
    @Autowired
    private ChatMessageRepository messageRepository;

    private Device device;

    @BeforeEach
    void setUp() {
        device = deviceRepository.save(Device.builder().id("secret-device").campus(Campus.SINGWAN)
                .registeredAt(LocalDateTime.now()).build());
    }

    @Test
    @DisplayName("최근 답변부터 보여 주고, 기준에 맞는 답변만 고른다")
    void filtersAnswers() {
        answer("장소", ChatMessageStatus.COMPLETED, "드림하우스에 있어요", SOURCES);
        answer("실패", ChatMessageStatus.FAILED, "", null);
        answer("중지", ChatMessageStatus.STOPPED, "찾아", null);
        answer("인사", ChatMessageStatus.COMPLETED, "안녕하세요", null);
        answer("등록", ChatMessageStatus.COMPLETED, "2월 3일까지예요", SOURCES).evaluate(ChatFeedback.BAD);
        pending(newConversation(), "만드는 중", LocalDateTime.now());
        pending(newConversation(), "서버 꺼짐", LocalDateTime.now().minusMinutes(10));

        assertThat(questions(ChatAnswerFilter.ALL)).containsExactly("서버 꺼짐", "등록", "인사", "중지", "실패", "장소");
        assertThat(questions(ChatAnswerFilter.BAD)).containsExactly("등록");
        assertThat(questions(ChatAnswerFilter.FAILED)).containsExactly("서버 꺼짐", "실패");
        assertThat(questions(ChatAnswerFilter.NO_SOURCE)).containsExactly("인사");
        assertThat(questions(ChatAnswerFilter.DATE_OR_AMOUNT)).containsExactly("등록");
        assertThat(answers(ChatAnswerFilter.FAILED)).extracting(AnswerReview::status)
                .containsOnly(ChatMessageStatus.FAILED);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "**1월 2일**부터예요 | true", "3일 안에 내세요 | true", "2027-01-02까지 | true", "1/2(토) | true",
            "1.2.(토)까지 | true", "5,000원이에요 | true", "10만 원을 받아요 | true",
            "기숙사비는 **850,000**원이에요 | true", "**3** 일 안에 내세요 | true", "3 **만 원**이에요 | true", "**1.2**(토)까지 | true",
            "신청 기간은 12.25 ~ 12.31이에요 | true", "12.25~12.31 | true", "**12.25** - **12.31** | true",
            "12.25까지 내세요 | true", "12.25부터 신청해요 | true",
            "평점 3.5 이상이어야 해요 | false", "공학관 2.5층이에요 | false",
            "장학금 지원 안내는 원문에서 볼 수 있어요 | false", "3학년만 신청할 수 있어요 | false", "월요일에 운행해요 | false"
    })
    @DisplayName("날짜나 금액이 들어간 답변을 가려낸다")
    void findsDateOrAmount(String content, boolean isFound) {
        answer("질문", ChatMessageStatus.COMPLETED, content, SOURCES);

        assertThat(questions(ChatAnswerFilter.DATE_OR_AMOUNT)).hasSize(isFound ? 1 : 0);
    }

    @Test
    @DisplayName("확인한 답변은 목록에서 빠지고, 학생이 나중에 아쉽다고 하면 다시 나온다")
    void reviewsAnswers() throws Exception {
        Long first = answer("첫째", ChatMessageStatus.COMPLETED, "하나", SOURCES).getId();
        Long second = answer("둘째", ChatMessageStatus.COMPLETED, "둘", SOURCES).getId();

        mockMvc.perform(post("/admin/chat/answers").with(csrf()).param("ids", first.toString(), second.toString())
                        .param("reviewed", "true").param("filter", "NO_SOURCE"))
                .andExpect(redirectedUrl("/admin/chat/answers?filter=NO_SOURCE&reviewed=false"));
        assertThat(questions(ChatAnswerFilter.ALL)).isEmpty();
        assertThat(find(ChatAnswerFilter.ALL, true)).hasSize(2);

        conversationService.evaluate("secret-device", first, ChatFeedback.GOOD);
        assertThat(questions(ChatAnswerFilter.ALL)).isEmpty();
        conversationService.evaluate("secret-device", first, ChatFeedback.BAD);
        assertThat(questions(ChatAnswerFilter.ALL)).containsExactly("첫째");

        mockMvc.perform(post("/admin/chat/answers").with(csrf()).param("ids", second.toString())
                        .param("reviewed", "false"))
                .andExpect(redirectedUrl("/admin/chat/answers?filter=ALL&reviewed=true"));
        assertThat(questions(ChatAnswerFilter.ALL)).containsExactly("둘째", "첫째");
    }

    @Test
    @DisplayName("목록을 연 뒤 아쉽다고 한 답변은 확인한 것으로 바꾸지 않는다")
    void keepsAnswerEvaluatedAfterOpening() throws Exception {
        String seen = answer("이미 아쉬움", ChatMessageStatus.COMPLETED, "하나", SOURCES).getId().toString();
        String late = answer("나중에 아쉬움", ChatMessageStatus.COMPLETED, "둘", SOURCES).getId().toString();
        String good = answer("좋음", ChatMessageStatus.COMPLETED, "셋", SOURCES).getId().toString();
        conversationService.evaluate("secret-device", Long.valueOf(seen), ChatFeedback.BAD);
        conversationService.evaluate("secret-device", Long.valueOf(good), ChatFeedback.GOOD);
        String page = mockMvc.perform(get("/admin/chat/answers")).andReturn().getResponse().getContentAsString();
        // 대화마다 있는 양식과 모두 확인하는 양식에 하나씩
        assertThat(page.split("name=\"seenBadIds\" value=\"" + seen + "\"", -1)).hasSize(3);
        assertThat(page).contains("name=\"ids\" value=\"" + String.join(",", good, late, seen) + "\"");

        conversationService.evaluate("secret-device", Long.valueOf(late), ChatFeedback.BAD);
        mockMvc.perform(post("/admin/chat/answers").with(csrf()).param("ids", String.join(",", good, late, seen))
                        .param("seenBadIds", seen).param("reviewed", "true"))
                .andExpect(flash().attribute("notice", "답변 2개를 확인했어요. 그사이 바뀐 답변 1개는 표시하지 않았어요."));

        assertThat(questions(ChatAnswerFilter.ALL)).containsExactly("나중에 아쉬움");
    }

    @Test
    @DisplayName("학생이 쓴 글은 글자 그대로 보여 주고 기기 ID는 보여 주지 않으며, 많으면 나눠 보여 준다")
    void rendersPage() throws Exception {
        for (int i = 0; i < 20; i++) {
            answer("질문 " + i, ChatMessageStatus.COMPLETED, "답변", SOURCES);
        }
        answer("편의점 <b>어디</b>야?", ChatMessageStatus.FAILED, "", null);

        mockMvc.perform(get("/admin/chat/answers")).andExpect(status().isOk())
                .andExpect(content().string(containsString("편의점 &lt;b&gt;어디")))
                .andExpect(content().string(containsString("답변 실패")))
                .andExpect(content().string(containsString("신관캠 드림하우스")))
                .andExpect(content().string(containsString("대화 21개")))
                .andExpect(content().string(containsString("page=1")))
                .andExpect(content().string(not(containsString("secret-device"))));
        mockMvc.perform(get("/admin/chat/answers?page=1")).andExpect(status().isOk())
                .andExpect(content().string(containsString("질문 0")));
        mockMvc.perform(get("/admin/chat/answers?filter=BAD&reviewed=true")).andExpect(status().isOk())
                .andExpect(content().string(containsString("확인한 대화가 없어요")));
    }

    @Test
    @DisplayName("공지를 보면서 한 질문에만 어떤 공지를 물었는지 보여 준다")
    void showsAskedAnnouncement() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        ChatConversation conversation = newConversation();
        messageRepository.save(ChatMessage.question(conversation, "언제까지야?", """
                [{"type": "ANNOUNCEMENT", "title": "근로장학생 <모집>", "url": "https://example.com/notice/1"}]""", now));
        ChatMessage answer = ChatMessage.pendingAnswer(conversation, now);
        answer.finish(ChatMessageStatus.COMPLETED, "1월 2일까지예요", SOURCES);
        messageRepository.save(answer);
        answer("그냥 질문", ChatMessageStatus.COMPLETED, "답변", SOURCES);

        assertThat(answers(ChatAnswerFilter.ALL)).extracting(review -> review.askedAnnouncements().size())
                .containsExactly(0, 1);
        String page = mockMvc.perform(get("/admin/chat/answers")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(page).containsOnlyOnce("물어본 공지").containsPattern(
                "href=\"https://example.com/notice/1\"[^>]*>근로장학생 &lt;모집&gt;</a>");
    }

    @Test
    @DisplayName("대화의 답변을 순서대로 모두 보여 주고, 기준에 맞는 답변이 하나라도 있으면 그 대화를 고른다")
    void showsWholeConversation() throws Exception {
        ChatConversation conversation = newConversation();
        Long first = answer(conversation, "첫 질문", ChatMessageStatus.COMPLETED, "답변", SOURCES).getId();
        answer("다른 대화", ChatMessageStatus.COMPLETED, "답변", SOURCES);
        Long failed = answer(conversation, "이어서 질문", ChatMessageStatus.FAILED, "", null).getId();
        pending(conversation, "만드는 중", LocalDateTime.now());

        assertThat(find(ChatAnswerFilter.ALL, false)).extracting(this::questionsOf).containsExactly(
                List.of("첫 질문", "이어서 질문", "만드는 중"), List.of("다른 대화"));
        ConversationReview found = find(ChatAnswerFilter.FAILED, false).get(0);
        assertThat(questionsOf(found)).containsExactly("첫 질문", "이어서 질문", "만드는 중");
        // 만들고 있는 답변은 내용을 보지 못했으므로 확인한 것으로 바꾸지 않는다.
        assertThat(found.answerIds(false)).containsExactly(first, failed);
        mockMvc.perform(get("/admin/chat/answers")).andExpect(content().string(containsString("답변을 만들고 있어요")));

        mockMvc.perform(post("/admin/chat/answers").with(csrf()).param("ids", first + "," + failed)
                        .param("seenBadIds", "").param("reviewed", "true"))
                .andExpect(flash().attribute("notice", "답변 2개를 확인했어요."));
        assertThat(questions(ChatAnswerFilter.ALL)).containsExactly("다른 대화");
        assertThat(find(ChatAnswerFilter.ALL, true)).hasSize(1);
    }

    private ChatConversation newConversation() {
        return conversationRepository.save(new ChatConversation(device, LocalDateTime.now()));
    }

    private void pending(ChatConversation conversation, String question, LocalDateTime now) {
        messageRepository.save(ChatMessage.question(conversation, question, now));
        messageRepository.save(ChatMessage.pendingAnswer(conversation, now));
    }

    private ChatMessage answer(String question, ChatMessageStatus status, String content, String sources) {
        return answer(newConversation(), question, status, content, sources);
    }

    private ChatMessage answer(ChatConversation conversation, String question, ChatMessageStatus status,
                               String content, String sources) {
        LocalDateTime now = LocalDateTime.now();
        messageRepository.save(ChatMessage.question(conversation, question, now));
        ChatMessage answer = ChatMessage.pendingAnswer(conversation, now);
        answer.finish(status, content, sources);
        return messageRepository.save(answer);
    }

    private List<String> questions(ChatAnswerFilter filter) {
        return answers(filter).stream().map(AnswerReview::question).toList();
    }

    private List<String> questionsOf(ConversationReview conversation) {
        return conversation.answers().stream().map(AnswerReview::question).toList();
    }

    private List<AnswerReview> answers(ChatAnswerFilter filter) {
        return find(filter, false).stream().flatMap(conversation -> conversation.answers().stream()).toList();
    }

    private List<ConversationReview> find(ChatAnswerFilter filter, boolean reviewed) {
        return conversationService.findConversationReviews(filter, reviewed, PageRequest.of(0, 20)).getContent();
    }
}
