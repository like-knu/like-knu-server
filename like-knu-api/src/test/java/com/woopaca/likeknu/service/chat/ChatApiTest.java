package com.woopaca.likeknu.service.chat;

import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.UnauthorizedException;
import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBody;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBodyClient;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.ChatMessage;
import com.woopaca.likeknu.entity.ChatUsage;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import com.woopaca.likeknu.repository.AnnouncementContentRepository;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import com.woopaca.likeknu.repository.ChatOpenPercentRepository;
import com.woopaca.likeknu.repository.ChatUsageRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.Resource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

import static com.woopaca.likeknu.service.chat.FakeChatModel.end;
import static com.woopaca.likeknu.service.chat.FakeChatModel.text;
import static com.woopaca.likeknu.service.chat.FakeChatModel.toolCalls;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 실제 HTTP 연결로 답변 스트리밍을 확인한다. AI만 가짜다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"chat.answer-timeout=3s", "chat.max-concurrent=4",
        "chat.open-devices=" + ChatApiTest.OPERATOR_DEVICE})
class ChatApiTest {

    static final String OPERATOR_DEVICE = "00000000-0000-0000-0000-000000000001";

    @TestConfiguration
    static class FakeAiConfiguration {

        @Bean
        FakeChatModel fakeChatModel() {
            return new FakeChatModel();
        }

        @Bean
        ChatAssistant chatAssistant(FakeChatModel model, ToolCallingManager toolCallingManager, ChatTools chatTools,
                                    ChatCampusTools campusTools,
                                    @Value("classpath:prompts/chat-system.txt") Resource systemPrompt, Clock clock) {
            return ChatAssistantFactory.create(
                    model, AnthropicChatOptions.builder(), toolCallingManager, chatTools, campusTools, systemPrompt, 5, clock);
        }
    }

    record Event(String name, JsonNode data) {
    }

    @LocalServerPort
    private int port;
    @MockitoBean
    private SlackClient slackClient;
    @Autowired
    private ChatUsageRepository usageRepository;
    @Autowired
    private ChatService chatService;
    @Autowired
    private ChatBudget budget;
    @Autowired
    private ChatRollout rollout;
    @Autowired
    private ChatOpenPercentRepository openPercentRepository;
    @MockitoBean
    private AnnouncementBodyClient bodyClient;
    @Autowired
    private AnnouncementRepository announcementRepository;
    @Autowired
    private AnnouncementContentRepository contentRepository;
    @MockitoSpyBean
    private ChatConversationService conversationService;
    @Autowired
    private FakeChatModel model;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private ChatMessageRepository messageRepository;
    @Autowired
    private HikariDataSource dataSource;
    @Autowired
    private AcademicCalendarRepository calendarRepository;

    private final HttpClient http = HttpClient.newHttpClient();
    private String deviceId;

    @BeforeEach
    void setUp() {
        deviceId = saveDevice();
        calendarRepository.save(AcademicCalendar.builder().contents("1학기 수강신청기간")
                .startDate(LocalDate.now().plusDays(3)).endDate(LocalDate.now().plusDays(5)).build());
    }

    @AfterEach
    void tearDown() throws Exception {
        // 남은 답변을 끝내고, 어떤 경우로 끝나도 자리를 돌려줬는지 확인한다.
        chatService.stopAll();
        await(() -> slots().availablePermits() == 4);
        calendarRepository.deleteAll();
        usageRepository.deleteAll();
        openPercentRepository.deleteAll();
    }

    @DisplayName("도구로 조회한 뒤 답변을 조각으로 보내고 저장한다")
    @Test
    void should_streamAnswer() throws Exception {
        model.answerWith(call -> call == 0
                ? Flux.concat(Flux.just(text("확인할게요.")),
                toolCalls(call, 1, "search_schedules", "{\"keyword\": \"수강신청 기간\"}"))
                : Flux.just(text("수강신청은 "), text("3일 뒤예요."), end("end_turn")));

        List<Event> events = ask(null, "수강신청 언제야?");

        assertThat(events).extracting(Event::name).containsExactly(
                "created", "delta", "delta", "status", "delta", "delta", "sources", "done");
        assertThat(events.get(6).data().at("/sources/0/type").asString()).isEqualTo("SCHEDULE");
        assertThat(events.get(7).data().path("status").asString()).isEqualTo("COMPLETED");
        assertThat(toolResults(model.prompts.get(1))).singleElement().asString()
                .contains("1학기 수강신청기간", LocalDate.now().plusDays(3).toString());

        JsonNode answer = getConversation(events.get(0)).at("/messages/1");
        assertThat(answer.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(answer.path("content").asString()).isEqualTo("확인할게요.\n\n수강신청은 3일 뒤예요.");
        assertThat(answer.at("/sources/0/title").asString()).isEqualTo("학사일정");
    }

    @DisplayName("답변 맨 앞의 웃음소리는 나뉘어 와도 지우고, 웃음소리뿐이면 그대로 보낸다")
    @Test
    void should_dropLeadingLaugh() throws Exception {
        model.answerWith(call -> Flux.just(text("ㅋ"), text("ㅋ 들"), text("켰네요 ㅋㅋ"), end("end_turn")));
        List<Event> events = ask(null, "야 바보야");
        assertThat(events).extracting(Event::name).containsExactly("created", "delta", "delta", "done");
        assertThat(getConversation(events.get(0)).at("/messages/1/content").asString()).isEqualTo("들켰네요 ㅋㅋ");

        model.answerWith(call -> Flux.just(text("ㅋㅋㅋ"), end("end_turn")));
        events = ask(null, "ㅋㅋㅋ");
        assertThat(events).extracting(Event::name).containsExactly("created", "delta", "done");
        assertThat(getConversation(events.get(0)).at("/messages/1/content").asString()).isEqualTo("ㅋㅋㅋ");
    }

    @DisplayName("공지를 검색해 본문을 읽고, 읽은 공지를 출처로 보낸다")
    @Test
    void should_answerFromAnnouncement() throws Exception {
        Announcement announcement = announcementRepository.save(Announcement.builder()
                .announcementTitle("국가근로 모집").announcementUrl("https://www.kongju.ac.kr/1")
                .announcementDate(LocalDate.now()).campus(Campus.ALL).category(Category.STUDENT_NEWS)
                .tag(Tag.ETC).build());
        when(bodyClient.fetch(announcement.getAnnouncementUrl())).thenReturn(Optional.of(
                new AnnouncementBody("신청기간: 12. 28.까지", false, List.of())));
        model.answerWith(call -> switch (call) {
            case 0 -> toolCalls(call, 1, "search_announcements", "{\"keyword\": \"근로 모집\", \"ongoing\": true}");
            case 1 -> toolCalls(call, 1, "read_announcement", "{\"number\": 1}");
            default -> Flux.just(text("12월 28일까지예요."), end("end_turn"));
        });

        List<Event> events = ask(null, "지금 신청할 수 있는 근로 있어?");

        assertThat(toolResults(model.prompts.get(1))).singleElement().asString()
                .contains("국가근로 모집", "신청기간: 12. 28.까지").doesNotContain(announcement.getId());
        assertThat(toolResults(model.prompts.get(2))).last().asString().contains("신청기간: 12. 28.까지");
        verify(bodyClient, times(1)).fetch(any());
        JsonNode sources = getConversation(events.get(0)).at("/messages/1/sources");
        assertThat(sources).hasSize(1);
        assertThat(sources.at("/0/id").asString()).isEqualTo(announcement.getId());
        assertThat(sources.at("/0/date").asString()).isEqualTo(LocalDate.now().toString());
        contentRepository.deleteAll();
        announcementRepository.delete(announcement);
    }

    @DisplayName("보고 있는 공지를 물으면 검색하지 않고 그 공지를 읽을 수 있다. 없는 공지면 질문을 받지 않는다")
    @Test
    void should_answerAboutAskedAnnouncement() throws Exception {
        Announcement announcement = announcementRepository.save(Announcement.builder()
                .announcementTitle("성적 100% 장학생 모집").announcementUrl("https://www.kongju.ac.kr/2")
                .announcementDate(LocalDate.now()).campus(Campus.ALL).category(Category.STUDENT_NEWS)
                .tag(Tag.ETC).build());
        when(bodyClient.fetch(announcement.getAnnouncementUrl())).thenReturn(Optional.of(
                new AnnouncementBody("신청기간: 12. 28.까지", false, List.of())));
        model.answerWith(call -> call == 0 ? toolCalls(call, 1, "read_announcement", "{\"number\": 1}")
                : Flux.just(text("12월 28일까지예요."), end("end_turn")));

        List<Event> events = ask(null, "언제까지야?", announcement.getId());

        assertThat(events).extracting(Event::name).endsWith("done");
        assertThat(model.prompts.get(0).getInstructions()).last().satisfies(question -> assertThat(question.getText())
                .contains("number 1, 제목 '성적 100% 장학생 모집'").doesNotContain(announcement.getId())
                .endsWith("언제까지야?"));
        assertThat(toolResults(model.prompts.get(1))).singleElement().asString()
                .contains("신청기간: 12. 28.까지", "이 공지에는 적혀 있지 않다고 답하고");
        JsonNode messages = getConversation(events.get(0)).path("messages");
        assertThat(messages.at("/0/content").asString()).isEqualTo("언제까지야?");
        assertThat(messages.at("/0/sources")).singleElement().satisfies(asked -> {
            assertThat(asked.path("type").asString()).isEqualTo("ANNOUNCEMENT");
            assertThat(asked.path("id").asString()).isEqualTo(announcement.getId());
            assertThat(asked.path("title").asString()).isEqualTo("성적 100% 장학생 모집");
            assertThat(asked.path("url").asString()).isEqualTo("https://www.kongju.ac.kr/2");
        });
        assertThat(messages.at("/1/sources/0/id").asString()).isEqualTo(announcement.getId());

        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        Event created = ask(null, "학식 뭐야?").get(0);
        String conversationId = created.data().path("conversationId").asString();
        assertThat(getConversation(created).at("/messages/0/sources")).isEmpty();
        assertThat(model.prompts.get(0).getInstructions()).last().satisfies(question ->
                assertThat(question.getText()).doesNotContain("학생이 보고 있는 공지"));

        // 앞 대화가 있어도 짧은 질문은 보고 있는 공지에 대한 것이다.
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        ask(conversationId, "대상은?", announcement.getId());
        assertThat(model.prompts.get(0).getInstructions()).last().satisfies(question ->
                assertThat(question.getText()).contains("학생이 보고 있는 공지").doesNotContain("바로 앞 질문"));

        // 공지 없이 이어서 물어도 앞에서 보고 있던 공지를 검색하지 않고 읽을 수 있다.
        model.answerWith(call -> call == 0 ? toolCalls(call, 1, "read_announcement", "{\"number\": 1}")
                : Flux.just(text("맞아요."), end("end_turn")));
        ask(conversationId, "정말?");
        List<Message> followUp = model.prompts.get(0).getInstructions();
        assertThat(followUp.get(1).getText()).isEqualTo("학식 뭐야?");
        assertThat(followUp.get(3).getText()).contains("number 1, 제목 '성적 100% 장학생 모집'").endsWith("대상은?");
        assertThat(followUp).last().satisfies(question -> assertThat(question.getText())
                .contains("가장 최근에 보고 있던 공지: number 1, 제목 '성적 100% 장학생 모집'", "[바로 앞 질문: '대상은?'.").endsWith("정말?"));
        assertThat(toolResults(model.prompts.get(1))).singleElement().asString().contains("신청기간: 12. 28.까지");
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        ask(conversationId, "문의처는?");
        assertThat(model.prompts.get(0).getInstructions()).last().satisfies(question -> assertThat(question.getText())
                .contains("가장 최근에 보고 있던 공지: number 1,", "[바로 앞 질문: '정말?'.").endsWith("문의처는?"));
        contentRepository.deleteAll();
        announcementRepository.delete(announcement);
        // 공지가 지워져도 이미 나눈 대화에는 물어본 공지가 남는다.
        assertThat(getConversation(events.get(0)).at("/messages/0/sources/0/title").asString())
                .isEqualTo("성적 100% 장학생 모집");
        assertThat(status("POST", "/messages", deviceId,
                "{\"content\": \"질문\", \"announcementId\": \"" + announcement.getId() + "\"}")).isEqualTo(400);
    }

    @DisplayName("이어서 질문하면 이전 대화를 함께 보내고, 답하지 못한 질문은 뺀다")
    @Test
    void should_sendHistory() throws Exception {
        model.answerWith(call -> Flux.just(text("첫 답변"), end("end_turn")));
        String conversationId = ask(null, "첫 질문").get(0).data().path("conversationId").asString();
        model.answerWith(call -> Flux.error(new IllegalStateException("AI 오류")));
        assertThat(ask(conversationId, "실패한 질문")).extracting(Event::name).containsExactly("created", "error");

        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        ask(conversationId, "다음 질문");

        List<Message> messages = model.prompts.get(0).getInstructions();
        assertThat(messages).hasSize(4);
        assertThat(messages.subList(1, 3)).extracting(Message::getText).containsExactly("첫 질문", "첫 답변");
        assertThat(messages.get(3).getText()).contains("천안캠", LocalDate.now().toString()).endsWith("다음 질문");
        assertThat(messages).extracting(Message::getText).noneMatch(text -> text.contains(deviceId));
        assertThat(messages).last().satisfies(question -> assertThat(question.getText()).contains("[바로 앞 질문: '첫 질문'."));
    }

    @DisplayName("다른 언어로 물으면 그 언어로 답하라고 알리고, 영어 약자만 쓴 질문은 한국어 질문으로 본다")
    @Test
    void should_askForOtherLanguage() throws Exception {
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        ask(null, "When is course registration?");
        assertThat(model.prompts.get(0).getInstructions()).last().satisfies(question ->
                assertThat(question.getText()).contains("When is course registration?\n[Write the entire answer"));

        assertThat(List.of("食堂在哪里?", "Where is the library?")).allMatch(ChatAssistant::isOtherLanguage);
        assertThat(List.of("LMS", "ATM?", "LMS 어디서 봐?", "ㅇㅇ", "123")).noneMatch(ChatAssistant::isOtherLanguage);
    }

    @DisplayName("도구를 5번 쓰면 다음 응답은 도구 없이 답하게 하고, 그래도 요청하면 오류로 끝낸다")
    @Test
    void should_limitToolCalls() throws Exception {
        model.answerWith(call -> call < 2 ? toolCalls(call, 3, "search_schedules", "{\"keyword\": \"개강\"}")
                : Flux.just(text("답변"), end("end_turn")));
        assertThat(ask(null, "질문")).extracting(Event::name).endsWith("done");
        assertThat(model.prompts).extracting(this::isToolBlocked).containsExactly(false, false, true);
        assertThat(toolResults(model.prompts.get(1))).noneMatch(result -> result.contains("더 조회할 수 없다"));
        assertThat(toolResults(model.prompts.get(2))).filteredOn(result -> result.contains("더 조회할 수 없다"))
                .hasSize(1);

        model.answerWith(call -> toolCalls(call, 3, "search_schedules", "{\"keyword\": \"개강\"}"));
        assertThat(ask(null, "질문")).extracting(Event::name).endsWith("error");
        assertThat(model.prompts).hasSize(3);
    }

    @DisplayName("AI가 빈 답변을 내면 한 번만 다시 요청하고, 거절이면 다시 요청하지 않는다")
    @Test
    void should_retryEmptyAnswer() throws Exception {
        model.answerWith(call -> switch (call) {
            case 0 -> toolCalls(call, 5, "search_schedules", "{\"keyword\": \"개강\"}");
            case 1 -> Flux.just(end("end_turn"));
            default -> Flux.just(text("답변"), end("end_turn"));
        });
        assertThat(ask(null, "질문")).extracting(Event::name).endsWith("done");
        assertThat(model.prompts).extracting(this::isToolBlocked).containsExactly(false, true, true);

        model.answerWith(call -> Flux.just(end("end_turn")));
        assertThat(ask(null, "질문")).extracting(Event::name).endsWith("error");
        assertThat(model.prompts).hasSize(2);

        model.answerWith(call -> Flux.just(end("refusal")));
        ask(null, "질문");
        assertThat(model.prompts).hasSize(1);
    }

    @DisplayName("앱의 연결이 끊겨도 답변을 끝까지 만들어 저장한다")
    @Test
    void should_keepAnswering_when_disconnected() throws Exception {
        Sinks.Many<ChatResponse> ai = Sinks.many().unicast().onBackpressureBuffer();
        model.answerWith(call -> ai.asFlux());
        Event created;
        try (InputStream body = open(null, "질문")) {
            created = readEvent(reader(body));
        }
        ai.tryEmitNext(text("끊긴 뒤 "));
        ai.tryEmitNext(text("만든 답변"));
        ai.tryEmitComplete();

        await(() -> statusOf(created) == ChatMessageStatus.COMPLETED);
        assertThat(getConversation(created).at("/messages/1/content").asString()).isEqualTo("끊긴 뒤 만든 답변");
        assertThat(send("GET", "/status", deviceId).at("/data/body/latestAnswer")).isEqualTo(created.data());
        assertThat(send("GET", "/status", saveDevice()).at("/data/body/latestAnswer").isNull()).isTrue();
    }

    @DisplayName("서버를 끌 때 앱을 나간 학생의 답변도 저장할 때까지 기다린다")
    @Test
    void should_waitForAnswer_when_shutdown() throws Exception {
        Sinks.Many<ChatResponse> ai = Sinks.many().unicast().onBackpressureBuffer();
        model.answerWith(call -> ai.asFlux());
        Event created;
        try (InputStream body = open(null, "질문")) {
            created = readEvent(reader(body));
        }
        ChatShutdown shutdown = new ChatShutdown(chatService);
        CompletableFuture<ChatMessageStatus> statusAtEnd = new CompletableFuture<>();

        shutdown.stop(() -> statusAtEnd.complete(statusOf(created)));
        Thread.sleep(300);
        assertThat(statusAtEnd).isNotDone();
        ai.tryEmitNext(text("끝까지 만든 답변"));
        ai.tryEmitComplete();

        assertThat(statusAtEnd.get(3, TimeUnit.SECONDS)).isEqualTo(ChatMessageStatus.COMPLETED);
    }

    @DisplayName("중지하면 AI 호출을 취소하고 그때까지의 내용을 남긴다. 다른 기기는 중지할 수 없다")
    @Test
    void should_stopAnswer() throws Exception {
        AtomicBoolean canceled = new AtomicBoolean();
        model.answerWith(call -> Flux.just(text("절반")).concatWith(Mono.never())
                .doOnCancel(() -> canceled.set(true)));
        try (InputStream body = open(null, "질문")) {
            BufferedReader reader = reader(body);
            Event created = readEvent(reader);
            assertThat(readEvent(reader).name()).isEqualTo("delta");
            assertThat(send("GET", "/status", deviceId).at("/data/body/inProgress/messageId").asLong())
                    .isEqualTo(created.data().path("messageId").asLong());
            assertThat(status("POST", "/messages", deviceId, "{\"content\": \"또 질문\"}")).isEqualTo(400);

            String stopPath = "/messages/" + created.data().path("messageId").asLong() + "/stop";
            assertThat(status("POST", stopPath, saveDevice(), "")).isEqualTo(400);
            assertThat(canceled).isFalse();
            assertThat(status("POST", stopPath, deviceId, "")).isEqualTo(200);

            assertThat(readEvent(reader).data().path("status").asString()).isEqualTo("STOPPED");
            assertThat(canceled).isTrue();
            assertThat(getConversation(created).at("/messages/1/content").asString()).isEqualTo("절반");
        }
    }

    @DisplayName("서버가 꺼져 진행 중으로만 남은 답변을 중지하면 바로 다시 질문할 수 있다")
    @Test
    void should_askAgain_when_interruptedAnswerIsStopped() throws Exception {
        Long messageId = conversationService.begin(deviceId, null, "질문", null).messageId();
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        assertThat(status("POST", "/messages", deviceId, "{\"content\": \"다음 질문\"}")).isEqualTo(400);

        assertThat(status("POST", "/messages/" + messageId + "/stop", deviceId, "")).isEqualTo(200);

        assertThat(messageRepository.findById(messageId).orElseThrow().getStatus())
                .isEqualTo(ChatMessageStatus.STOPPED);
        List<Event> answered = ask(null, "다음 질문");
        assertThat(answered).extracting(Event::name).endsWith("done");

        // 이미 끝난 답변을 중지해도 횟수는 돌아오지 않는다.
        int remaining = remainingQuestions();
        assertThat(status("POST", "/messages/" + answered.get(0).data().path("messageId").asLong() + "/stop",
                deviceId, "")).isEqualTo(200);
        assertThat(remainingQuestions()).isEqualTo(remaining);
    }

    @DisplayName("거절한 질문은 IP의 횟수에 넣지 않는다")
    @Test
    void should_countOnlyAcceptedQuestions() throws Exception {
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        int before = countedByIp();
        assertThat(status("POST", "/messages", deviceId, "{\"content\": \" \"}")).isEqualTo(400);
        assertThat(countedByIp()).isEqualTo(before);
        ask(null, "질문");
        assertThat(countedByIp()).isEqualTo(before + 1);
    }

    @SuppressWarnings("unchecked")
    private int countedByIp() {
        Object limiter = ReflectionTestUtils.getField(chatService, "ipLimiter");
        return ((Map<String, Integer>) ReflectionTestUtils.getField(limiter, "counts")).values()
                .stream().mapToInt(Integer::intValue).sum();
    }

    @DisplayName("답변 저장은 한 번 더 시도하고, 그래도 실패하면 완료가 아닌 오류로 알린다")
    @Test
    void should_reportError_when_saveFails() throws Exception {
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        doThrow(new IllegalStateException("저장 실패")).doCallRealMethod()
                .when(conversationService).finish(any(), any(), any(), any(), any());
        List<Event> retried = ask(null, "질문");
        assertThat(retried).extracting(Event::name).endsWith("done");
        assertThat(statusOf(retried.get(0))).isEqualTo(ChatMessageStatus.COMPLETED);

        doThrow(new IllegalStateException("저장 실패"))
                .when(conversationService).finish(any(), any(), any(), any(), any());
        assertThat(ask(null, "질문")).extracting(Event::name).endsWith("error").doesNotContain("done");
    }

    @DisplayName("거절, 시간 초과, 빈 답변은 안내로 끝내고 길이 초과는 답변에 알린다")
    @Test
    void should_explain_when_answerIsNotNormal() throws Exception {
        model.answerWith(call -> Flux.just(text("일부"), end("refusal")));
        assertThat(lastEvent(ask(null, "질문")).data().path("message").asString()).contains("답변할 수 없어요");
        model.answerWith(call -> Flux.never());
        assertThat(lastEvent(ask(null, "질문")).data().path("message").asString()).contains("너무 오래");
        model.answerWith(call -> Flux.just(end("end_turn")));
        assertThat(lastEvent(ask(null, "질문")).name()).isEqualTo("error");
        model.answerWith(call -> Flux.just(end("max_tokens")));
        assertThat(ask(null, "질문")).extracting(Event::name).containsExactly("created", "error");
        model.answerWith(call -> Flux.just(text("긴 답변"), end("max_tokens")));
        assertThat(ask(null, "질문")).anyMatch(event -> event.data().path("text").asString("").contains("여기까지만"));
    }

    @DisplayName("같은 기기에서 동시에 질문하면 하나만 답한다")
    @Test
    void should_answerOnlyOne_when_concurrent() {
        model.answerWith(call -> Flux.just(text("답변")).delaySequence(Duration.ofSeconds(1)));
        assertThat(askConcurrently(5)).containsExactlyInAnyOrder(200, 400, 400, 400, 400);
    }

    private List<Integer> askConcurrently(int count) {
        List<CompletableFuture<Integer>> requests = IntStream.range(0, count)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return status("POST", "/messages", deviceId, "{\"content\": \"질문\"}");
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                }))
                .toList();
        return requests.stream().map(CompletableFuture::join).toList();
    }

    @DisplayName("답변을 기다리는 동안 DB 연결을 잡지 않는다")
    @Test
    void should_notHoldConnection_when_streaming() throws Exception {
        model.answerWith(call -> Flux.never());
        List<InputStream> streams = new ArrayList<>();
        try {
            for (int i = 0; i < 3; i++) {
                deviceId = saveDevice();
                InputStream body = open(null, "질문");
                streams.add(body);
                assertThat(readEvent(reader(body)).name()).isEqualTo("created");
            }
            await(() -> dataSource.getHikariPoolMXBean().getActiveConnections() == 0);
        } finally {
            for (InputStream stream : streams) {
                stream.close();
            }
        }
    }

    @DisplayName("다른 기기의 대화는 볼 수도 지울 수도 없고, 내 대화를 지우면 앱에서만 보이지 않는다")
    @Test
    void should_protectConversation() throws Exception {
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        Event created = ask(null, "질문").get(0);
        String path = "/conversations/" + created.data().path("conversationId").asString();
        String other = saveDevice();

        assertThat(status("GET", path, other, "")).isEqualTo(400);
        assertThat(status("DELETE", path, other, "")).isEqualTo(400);
        assertThat(status("DELETE", path, deviceId, "")).isEqualTo(200);
        assertThat(status("GET", path, deviceId, "")).isEqualTo(400);
        assertThat(status("DELETE", path, deviceId, "")).isEqualTo(400);

        long answerId = created.data().path("messageId").asLong();
        assertThat(status("PUT", "/messages/" + answerId + "/feedback", deviceId, "{\"feedback\": \"GOOD\"}"))
                .isEqualTo(400);
        assertThat(status("POST", "/messages", deviceId, "{\"conversationId\": \""
                + created.data().path("conversationId").asString() + "\", \"content\": \"질문\"}")).isEqualTo(400);
        assertThat(chatService.getStatus(deviceId).latestAnswer()).isNull();
        assertThat(messageRepository.findById(answerId)).get()
                .extracting(ChatMessage::getContent).isEqualTo("답변");
    }

    @DisplayName("공개 비율을 바꾸면 바로 입구를 숨기고 질문도 받지 않는다")
    @Test
    void should_applyOpenPercentImmediately() throws Exception {
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        assertThat(isAvailable()).isTrue();

        rollout.changePercent(0);
        assertThat(isAvailable()).isFalse();
        assertThat(status("POST", "/messages", deviceId, "{\"content\": \"질문\"}")).isEqualTo(400);
        assertThat(model.prompts).isEmpty();

        rollout.changePercent(100);
        assertThat(isAvailable()).isTrue();
    }

    @DisplayName("끝난 내 답변만 평가하고, 다시 불러와도 평가가 남으며, 취소할 수 있다")
    @Test
    void should_evaluateAnswer() throws Exception {
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        Event created = ask(null, "질문").get(0);
        long answerId = created.data().path("messageId").asLong();
        String path = "/messages/" + answerId + "/feedback";

        assertThat(status("PUT", path, deviceId, "{\"feedback\": \"GOOD\"}")).isEqualTo(200);
        assertThat(getConversation(created).at("/messages/1/feedback").asString()).isEqualTo("GOOD");
        assertThat(status("PUT", path, saveDevice(), "{\"feedback\": \"BAD\"}")).isEqualTo(400);
        assertThat(status("PUT", "/messages/" + (answerId - 1) + "/feedback", deviceId, "{\"feedback\": \"BAD\"}"))
                .isEqualTo(400);
        assertThat(getConversation(created).at("/messages/1/feedback").asString()).isEqualTo("GOOD");

        assertThat(status("PUT", path, deviceId, "{\"feedback\": null}")).isEqualTo(200);
        assertThat(getConversation(created).at("/messages/1/feedback").isNull()).isTrue();
    }

    @DisplayName("등록되지 않은 기기, 빈 질문, 300자를 넘는 질문은 AI를 부르지 않고 안내한다")
    @Test
    void should_reject_when_requestIsInvalid() throws Exception {
        model.answerWith(call -> Flux.just(text("답변")));
        assertThat(status("POST", "/messages", "unknown", "{\"content\": \"질문\"}")).isEqualTo(400);
        assertThat(status("POST", "/messages", deviceId, "{\"content\": \" \"}")).isEqualTo(400);
        assertThat(status("POST", "/messages", deviceId, "{\"content\": \"" + "가".repeat(301) + "\"}")).isEqualTo(400);
        assertThat(model.prompts).isEmpty();
    }

    @DisplayName("횟수가 한 번 남았을 때 겹쳐 질문해도 하나만 답하고, 대화를 지워도 횟수는 돌아오지 않는다")
    @Test
    void should_limitDailyQuestions() throws Exception {
        for (int i = 0; i < 8; i++) {
            saveUsage(deviceId, i % 2 == 0 ? ChatMessageStatus.COMPLETED : ChatMessageStatus.STOPPED, "0", 0);
        }
        saveUsage(deviceId, ChatMessageStatus.FAILED, "0", 0);
        saveUsage(deviceId, ChatMessageStatus.COMPLETED, "0", 1);
        assertThat(remainingQuestions()).isEqualTo(2);

        model.answerWith(call -> Flux.just(text("답변"), end(100, 10)));
        Event created = ask(null, "질문").get(0);
        chatService.deleteConversation(deviceId, created.data().path("conversationId").asString());
        assertThat(remainingQuestions()).isEqualTo(1);

        assertThat(askConcurrently(5)).containsExactlyInAnyOrder(200, 400, 400, 400, 400);
        await(() -> model.prompts.size() == 2 && lastUsage().getStatus() == ChatMessageStatus.COMPLETED);
        assertThat(remainingQuestions()).isZero();
        assertThat(status("POST", "/messages", deviceId, "{\"content\": \"질문\"}")).isEqualTo(400);
        assertThat(model.prompts).hasSize(2);
    }

    @DisplayName("설정에 등록한 기기는 하루 횟수를 넘겨도 질문할 수 있고 사용량은 남긴다")
    @Test
    void should_notLimit_when_operatorDevice() throws Exception {
        deviceId = saveDevice(OPERATOR_DEVICE);
        for (int i = 0; i < 30; i++) {
            saveUsage(deviceId, ChatMessageStatus.COMPLETED, "0", 0);
        }
        assertThat(remainingQuestions()).isEqualTo(10);

        model.answerWith(call -> Flux.just(text("답변"), end(100, 10)));
        assertThat(ask(null, "질문")).extracting(Event::name).endsWith("done");
        assertThat(remainingQuestions()).isEqualTo(10);
        assertThat(usagesOf(deviceId)).hasSize(31);
        assertThat(lastUsage().getCost()).isPositive();
    }

    @DisplayName("답변에 실패하면 횟수는 돌려주고 비용은 남긴다. 실패를 되풀이하면 막는다")
    @Test
    void should_refund_when_failed() throws Exception {
        model.answerWith(call -> Flux.just(text("일부"), end("refusal")));
        assertThat(ask(null, "질문")).extracting(Event::name).endsWith("error");
        assertThat(remainingQuestions()).isEqualTo(10);
        assertThat(lastUsage().getCost()).isPositive();

        for (int i = 0; i < 29; i++) {
            saveUsage(deviceId, ChatMessageStatus.FAILED, "0", 0);
        }
        assertThat(remainingQuestions()).isZero();
        assertThat(status("POST", "/messages", deviceId, "{\"content\": \"질문\"}")).isEqualTo(400);
    }

    @DisplayName("도구를 부른 요청과 마지막 요청의 사용량을 모두 더해 저장하고, 중지하면 어림한 비용을 더한다")
    @Test
    void should_recordUsage() throws Exception {
        model.answerWith(call -> call == 0
                ? toolCalls(call, 1, "search_schedules", "{\"keyword\": \"수강신청\"}").concatWith(
                Flux.just(end(1_000, 100)))
                : Flux.just(text("답변"), end(2_000, 200)));
        assertThat(ask(null, "질문")).extracting(Event::name).endsWith("done");
        assertThat(lastUsage()).satisfies(usage -> {
            assertThat(usage.getStatus()).isEqualTo(ChatMessageStatus.COMPLETED);
            assertThat(usage.getInputTokens()).isEqualTo(3_000);
            assertThat(usage.getOutputTokens()).isEqualTo(300);
            assertThat(usage.getCost()).isEqualByComparingTo("0.00045");
        });

        model.answerWith(call -> Flux.just(text("절반")).concatWith(Mono.never()));
        try (InputStream body = open(null, "질문")) {
            BufferedReader reader = reader(body);
            Event created = readEvent(reader);
            readEvent(reader);
            assertThat(lastUsage().getCost()).isEqualByComparingTo("0.01");
            status("POST", "/messages/" + created.data().path("messageId").asLong() + "/stop", deviceId, "");
        }
        assertThat(lastUsage().getStatus()).isEqualTo(ChatMessageStatus.STOPPED);
        assertThat(lastUsage().getCost()).isBetween(new BigDecimal("0.002"), new BigDecimal("0.01"));
    }

    @DisplayName("예산을 다 썼거나 AI 계정을 쓸 수 없으면 챗봇을 닫고 AI를 부르지 않는다")
    @Test
    void should_close_when_budgetIsSpentOrAccountIsUnusable() throws Exception {
        model.answerWith(call -> Flux.error(UnauthorizedException.builder().headers(Headers.builder().build())
                .body(JsonValue.from("invalid x-api-key")).build()));
        assertThat(isAvailable()).isTrue();
        assertThat(lastEvent(ask(null, "질문")).data().path("message").asString()).contains("사용할 수 없어요");
        assertThat(lastUsage().getCost()).isZero();
        assertThat(isAvailable()).isFalse();
        ReflectionTestUtils.setField(budget, "suspendedUntil", Instant.MIN);
        assertThat(isAvailable()).isTrue();

        saveUsage("other", ChatMessageStatus.COMPLETED, "10", 0);
        assertThat(isAvailable()).isFalse();
        assertThat(status("POST", "/messages", deviceId, "{\"content\": \"질문\"}")).isEqualTo(400);
        assertThat(model.prompts).hasSize(1);
    }

    @DisplayName("개인정보는 저장하거나 AI에 보내기 전에 가린다")
    @Test
    void should_maskPersonalInfo() throws Exception {
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        Event created = ask(null, "내 번호 010-0000-0000인데 장학금 돼?").get(0);
        assertThat(model.prompts.get(0).getContents()).contains("장학금 돼?").doesNotContain("010-0000-0000");
        assertThat(getConversation(created).at("/messages/0/content").asString())
                .isEqualTo("내 번호 (개인정보 가림)인데 장학금 돼?");
    }

    @DisplayName("동시에 만들 수 있는 수를 넘으면 안내하고, 자리가 나면 다시 받는다")
    @Test
    void should_limitConcurrentAnswers() throws Exception {
        model.answerWith(call -> Flux.never());
        List<InputStream> streams = new ArrayList<>();
        try {
            for (int i = 0; i < 4; i++) {
                deviceId = saveDevice();
                streams.add(open(null, "질문"));
            }
            String last = deviceId;
            deviceId = saveDevice();
            assertThat(status("POST", "/messages", deviceId, "{\"content\": \"질문\"}")).isEqualTo(400);
            assertThat(status("POST", "/messages/" + usagesOf(last).get(0).getMessageId() + "/stop", last, ""))
                    .isEqualTo(200);
            // 거절된 질문도 자리를 돌려준다.
            assertThat(status("POST", "/messages", deviceId, "{\"content\": \" \"}")).isEqualTo(400);
            model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
            assertThat(ask(null, "질문")).extracting(Event::name).endsWith("done");
        } finally {
            for (InputStream stream : streams) {
                stream.close();
            }
        }
    }

    private void saveUsage(String device, ChatMessageStatus status, String cost, int daysAgo) {
        ChatUsage usage = new ChatUsage(-Math.abs(UUID.randomUUID().getMostSignificantBits() / 2), device, "모델",
                BigDecimal.ZERO, LocalDateTime.now().minusDays(daysAgo));
        usage.finish(status, 0, 0, 0, 0, new BigDecimal(cost));
        usageRepository.save(usage);
    }

    private List<ChatUsage> usagesOf(String device) {
        return usageRepository.findByDeviceIdAndCreatedAtGreaterThanEqual(device, LocalDate.now().atStartOfDay());
    }

    private ChatUsage lastUsage() {
        List<ChatUsage> usages = usagesOf(deviceId);
        return usages.stream().max(Comparator.comparing(ChatUsage::getId)).orElseThrow();
    }

    private Semaphore slots() {
        return (Semaphore) ReflectionTestUtils.getField(chatService, "slots");
    }

    private int remainingQuestions() {
        return chatService.getStatus(deviceId).remainingQuestions();
    }

    private boolean isAvailable() throws Exception {
        return send("GET", "/status", deviceId).at("/data/body/available").asBoolean();
    }

    private String saveDevice() {
        return saveDevice(UUID.randomUUID().toString());
    }

    private String saveDevice(String id) {
        return deviceRepository.save(Device.builder().id(id).campus(Campus.CHEONAN)
                .registeredAt(LocalDateTime.now()).build()).getId();
    }

    private boolean isToolBlocked(Prompt prompt) {
        AnthropicChatOptions options = (AnthropicChatOptions) prompt.getOptions();
        return options.getToolChoice() != null && options.getToolChoice().isNone();
    }

    private List<String> toolResults(Prompt prompt) {
        return prompt.getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance)
                .flatMap(message -> ((ToolResponseMessage) message).getResponses().stream())
                .map(ToolResponseMessage.ToolResponse::responseData)
                .toList();
    }

    private ChatMessageStatus statusOf(Event created) {
        return messageRepository.findById(created.data().path("messageId").asLong()).orElseThrow().getStatus();
    }

    private JsonNode getConversation(Event created) throws Exception {
        return send("GET", "/conversations/" + created.data().path("conversationId").asString(), deviceId)
                .at("/data/body");
    }

    private List<Event> ask(String conversationId, String content) throws Exception {
        return ask(conversationId, content, null);
    }

    private List<Event> ask(String conversationId, String content, String announcementId) throws Exception {
        List<Event> events = new ArrayList<>();
        try (InputStream body = open(conversationId, content, announcementId)) {
            BufferedReader reader = reader(body);
            for (Event event = readEvent(reader); event != null; event = readEvent(reader)) {
                events.add(event);
            }
        }
        return events;
    }

    private Event lastEvent(List<Event> events) {
        return events.get(events.size() - 1);
    }

    private InputStream open(String conversationId, String content) throws Exception {
        return open(conversationId, content, null);
    }

    private InputStream open(String conversationId, String content, String announcementId) throws Exception {
        String json = objectMapper.createObjectNode()
                .put("conversationId", conversationId).put("content", content)
                .put("announcementId", announcementId).toString();
        HttpResponse<InputStream> response = http.send(
                request("POST", "/messages", deviceId, json), BodyHandlers.ofInputStream());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("text/event-stream"));
        assertThat(response.headers().firstValue("X-Accel-Buffering")).hasValue("no");
        return response.body();
    }

    private Event readEvent(BufferedReader reader) throws Exception {
        String name = null;
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            if (line.startsWith("event:")) {
                name = line.substring(6);
            } else if (line.startsWith("data:")) {
                return new Event(name, objectMapper.readTree(line.substring(5)));
            }
        }
        return null;
    }

    private BufferedReader reader(InputStream body) {
        return new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
    }

    private JsonNode send(String method, String path, String device) throws Exception {
        return objectMapper.readTree(http.send(request(method, path, device, ""), BodyHandlers.ofString()).body());
    }

    private int status(String method, String path, String device, String body) throws Exception {
        return http.send(request(method, path, device, body), BodyHandlers.ofString()).statusCode();
    }

    private HttpRequest request(String method, String path, String device, String body) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/chat" + path))
                .header("Content-Type", "application/json").header("Device-Id", device)
                .timeout(Duration.ofSeconds(10))
                .method(method, HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private void await(BooleanSupplier condition) throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(2);
        while (!condition.getAsBoolean() && Instant.now().isBefore(deadline)) {
            Thread.sleep(50);
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }
}
