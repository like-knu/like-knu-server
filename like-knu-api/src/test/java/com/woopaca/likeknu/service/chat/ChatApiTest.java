package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBody;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBodyClient;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import com.woopaca.likeknu.repository.AnnouncementContentRepository;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import com.woopaca.likeknu.repository.ChatMessageRepository;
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
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "chat.answer-timeout=3s")
class ChatApiTest {

    @TestConfiguration
    static class FakeAiConfiguration {

        @Bean
        FakeChatModel fakeChatModel() {
            return new FakeChatModel();
        }

        @Bean
        ChatAssistant chatAssistant(FakeChatModel model, ToolCallingManager toolCallingManager, ChatTools chatTools,
                                    @Value("classpath:prompts/chat-system.txt") Resource systemPrompt) {
            return ChatAssistantFactory.create(
                    model, AnthropicChatOptions.builder(), toolCallingManager, chatTools, systemPrompt, 5);
        }
    }

    record Event(String name, JsonNode data) {
    }

    @LocalServerPort
    private int port;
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
    void tearDown() {
        calendarRepository.deleteAll();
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
        Long messageId = conversationService.begin(deviceId, null, "질문").messageId();
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        assertThat(status("POST", "/messages", deviceId, "{\"content\": \"다음 질문\"}")).isEqualTo(400);

        assertThat(status("POST", "/messages/" + messageId + "/stop", deviceId, "")).isEqualTo(200);

        assertThat(messageRepository.findById(messageId).orElseThrow().getStatus())
                .isEqualTo(ChatMessageStatus.STOPPED);
        assertThat(ask(null, "다음 질문")).extracting(Event::name).endsWith("done");
    }

    @DisplayName("답변 저장은 한 번 더 시도하고, 그래도 실패하면 완료가 아닌 오류로 알린다")
    @Test
    void should_reportError_when_saveFails() throws Exception {
        model.answerWith(call -> Flux.just(text("답변"), end("end_turn")));
        doThrow(new IllegalStateException("저장 실패")).doCallRealMethod()
                .when(conversationService).finish(any(), any(), any(), any());
        List<Event> retried = ask(null, "질문");
        assertThat(retried).extracting(Event::name).endsWith("done");
        assertThat(statusOf(retried.get(0))).isEqualTo(ChatMessageStatus.COMPLETED);

        doThrow(new IllegalStateException("저장 실패"))
                .when(conversationService).finish(any(), any(), any(), any());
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
        List<CompletableFuture<Integer>> requests = IntStream.range(0, 5)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return status("POST", "/messages", deviceId, "{\"content\": \"질문\"}");
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                }))
                .toList();
        assertThat(requests).extracting(CompletableFuture::join)
                .containsExactlyInAnyOrder(200, 400, 400, 400, 400);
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

    @DisplayName("다른 기기의 대화는 볼 수도 지울 수도 없고, 내 대화는 지울 수 있다")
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
        assertThat(messageRepository.findById(created.data().path("messageId").asLong())).isEmpty();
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

    private String saveDevice() {
        return deviceRepository.save(Device.builder().id(UUID.randomUUID().toString()).campus(Campus.CHEONAN)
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
        List<Event> events = new ArrayList<>();
        try (InputStream body = open(conversationId, content)) {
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
        String json = objectMapper.createObjectNode()
                .put("conversationId", conversationId).put("content", content).toString();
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
