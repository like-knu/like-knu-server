package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.DataReportReason;
import com.woopaca.likeknu.DataReportTargetType;
import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.entity.ChatConversation;
import com.woopaca.likeknu.entity.ChatMessage;
import com.woopaca.likeknu.entity.DataReport;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.LoungePost;
import com.woopaca.likeknu.entity.LoungeReport;
import com.woopaca.likeknu.entity.ReleaseVersion;
import com.woopaca.likeknu.entity.Suggestion;
import com.woopaca.likeknu.entity.TrayStackingNicknameReport;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.ChatConversationRepository;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import com.woopaca.likeknu.repository.DataReportRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.LoungePostRepository;
import com.woopaca.likeknu.repository.LoungeReportRepository;
import com.woopaca.likeknu.repository.ReleaseVersionRepository;
import com.woopaca.likeknu.repository.SuggestionRepository;
import com.woopaca.likeknu.repository.TrayStackingNicknameReportRepository;
import com.woopaca.univclub.club.controller.ClubController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.handler;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
@SpringBootTest
@AutoConfigureMockMvc
class AdminSecurityTest {

    @MockitoBean
    private SlackClient slackClient;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private LoungePostRepository postRepository;
    @Autowired
    private LoungeReportRepository reportRepository;
    @Autowired
    private TrayStackingNicknameReportRepository nicknameReportRepository;
    @Autowired
    private DataReportRepository dataReportRepository;
    @Autowired
    private ChatConversationRepository conversationRepository;
    @Autowired
    private ChatMessageRepository messageRepository;
    @Autowired
    private SuggestionRepository suggestionRepository;
    @Autowired
    private ReleaseVersionRepository versionRepository;

    @Test
    @DisplayName("로그인하지 않으면 로그인 화면으로 보내고, 로그인하면 열려던 화면으로 돌아간다")
    void requiresLogin() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/admin/reports?type=nickname").session(session))
                .andExpect(redirectedUrl("/admin/login"));
        mockMvc.perform(get("/admin/login")).andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"_csrf\"")));
        for (String asset : List.of("admin.css", "favicon.png", "favicon.svg", "apple-touch-icon.png")) {
            mockMvc.perform(get("/admin/assets/" + asset)).andExpect(status().isOk());
        }

        mockMvc.perform(post("/admin/login").session(session).with(csrf())
                        .param("username", "test").param("password", "wrong"))
                .andExpect(redirectedUrl("/admin/login?error"));
        mockMvc.perform(post("/admin/login").session(session).with(csrf())
                        .param("username", "test").param("password", "test").param("remember-me", "on"))
                .andExpect(header().string("Location", "/admin/reports?type=nickname"))
                .andExpect(cookie().exists("remember-me"));
    }

    @Test
    @DisplayName("여러 번 틀린 곳은 주소를 바꿔 써도 막고, 다른 곳에서는 로그인할 수 있다")
    void locksLoginByClient() throws Exception {
        for (int i = 0; i < 10; i++) {
            login("/admin/login", "wrong", "1.1.1.1, 2.2.2.2").andExpect(redirectedUrl("/admin/login?error"));
        }
        login("/admin/login", "test", "9.9.9.9, 2.2.2.2").andExpect(redirectedUrl("/admin/login?locked"));
        login("/%61dmin/login", "test", "2.2.2.2").andExpect(redirectedUrl("/admin/login?locked"));
        login("/admin/login", "test", "2.2.2.2, 3.3.3.3").andExpect(redirectedUrl("/admin"));
    }

    private ResultActions login(String path, String password, String forwardedFor) throws Exception {
        return mockMvc.perform(post(URI.create(path)).with(csrf()).header("X-Forwarded-For", forwardedFor)
                .param("username", "test").param("password", password));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("어드민은 확인 값이 없는 요청을 받지 않는다")
    void rejectsForgedRequest() throws Exception {
        mockMvc.perform(post("/admin/versions").param("version", "9.0.0"))
                .andExpect(redirectedUrl("/admin?expired"));
        assertThat(versionRepository.findLatestVersion()).isNull();
    }

    @Test
    @DisplayName("앱과 동아리 주소는 로그인과 확인 값 없이도 막지 않는다")
    void keepsPublicPathsOpen() throws Exception {
        for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE)) {
            for (String path : List.of("/api/none", "/univ-club/none", "/collect/none")) {
                mockMvc.perform(request(method, path)).andExpect(status().isNotFound());
            }
        }
        // 테스트 DB에는 동아리 테이블이 없어 응답 대신 요청이 컨트롤러까지 가는지만 확인한다.
        for (HttpMethod method : List.of(HttpMethod.PUT, HttpMethod.DELETE)) {
            mockMvc.perform(request(method, "/univ-club/api/v1/clubs/1"))
                    .andExpect(handler().handlerType(ClubController.class));
        }
        mockMvc.perform(post("/univ-club/api/v1/clubs")).andExpect(handler().handlerType(ClubController.class));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("데이터가 있을 때 모든 화면을 그리고, 사용자가 쓴 글은 그대로 글자로 보여준다")
    void rendersPages() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        Device device = deviceRepository.save(Device.builder().id("secret-device").campus(Campus.SINGWAN).registeredAt(now).build());
        LoungePost post = postRepository.save(LoungePost.builder().deviceId("secret-device").campus(Campus.SINGWAN)
                .nickname("졸린 수달").authorToken("token").content("<script>alert(1)</script>").createdAt(now).build());
        reportRepository.save(LoungeReport.builder().targetType(LoungeReportTargetType.POST).targetId(post.getId())
                .reporterDeviceId("secret-device").reason("욕설").build());
        nicknameReportRepository.save(new TrayStackingNicknameReport("secret-device", "이상한이름", "reporter", now));
        dataReportRepository.save(DataReport.builder().targetType(DataReportTargetType.CAFETERIA).campus(Campus.SINGWAN)
                .deviceId("secret-device").reason(DataReportReason.ETC).content("메뉴가 달라요").build());
        suggestionRepository.save(Suggestion.of(device, "건의해요"));
        ChatConversation conversation = conversationRepository.save(new ChatConversation(device, now));
        messageRepository.save(ChatMessage.question(conversation, "앞의 질문", now));
        messageRepository.save(ChatMessage.pendingAnswer(conversation, now));
        messageRepository.save(ChatMessage.question(conversation, "편의점 <b>어디</b>야?",
                "[{\"type\": \"ANNOUNCEMENT\", \"title\": \"편의점 운영 안내\"}]", now));
        ChatMessage answer = ChatMessage.pendingAnswer(conversation, now);
        answer.finish(ChatMessageStatus.COMPLETED, "드림하우스에 있어요",
                "[{\"type\": \"PLACE\", \"title\": \"신관캠 드림하우스\"}]");
        answer.evaluate(ChatFeedback.BAD);
        messageRepository.save(answer);
        dataReportRepository.save(chatReport(answer.getId().toString(), "한 곳 더 있어요"));
        dataReportRepository.save(chatReport("999999", "지운 대화"));
        versionRepository.save(new ReleaseVersion("7.0.0", LocalDate.now()));
        versionRepository.save(new ReleaseVersion("7.1.0", LocalDate.now()));
        mockMvc.perform(post("/admin/banners").with(csrf()).param("title", "배너 제목").param("body", "내용")
                        .param("startsAt", "2026-01-01T09:00").param("endsAt", "2099-01-01T09:00"))
                .andExpect(redirectedUrl("/admin/banners"));

        String[][] pages = {
                {"/admin", "배너 제목"}, {"/admin/reports", "&lt;script&gt;alert(1)"},
                {"/admin/reports?type=nickname", "이상한이름"}, {"/admin/reports?handled=true", "처리한 내역이 없어요"},
                {"/admin/feedback", "메뉴가 달라요"}, {"/admin/feedback?type=suggestion", "건의해요"},
                {"/admin/feedback?type=chat", "편의점 &lt;b&gt;어디"}, {"/admin/feedback?type=chat", "신관캠 드림하우스"},
                {"/admin/feedback?type=chat", "편의점 운영 안내"},
                {"/admin/feedback?type=chat", "필요한 내용이 빠졌어요"}, {"/admin/feedback?type=chat", "한 곳 더 있어요"},
                {"/admin/feedback?type=chat", "0%"}, {"/admin/feedback?type=chat", "질문과 답변을 볼 수 없어요"},
                {"/admin/banners", "배너 제목"}, {"/admin/banners/new", "새 배너"}, {"/admin/versions", "7.1.0"}
        };
        for (String[] page : pages) {
            mockMvc.perform(get(page[0])).andExpect(status().isOk())
                    .andExpect(content().string(containsString(page[1])))
                    .andExpect(content().string(not(containsString("secret-device"))));
        }
        mockMvc.perform(get("/admin/feedback")).andExpect(content().string(not(containsString("한 곳 더 있어요"))));
        mockMvc.perform(get("/admin/feedback?type=chat")).andExpect(content().string(not(containsString("앞의 질문"))));
        mockMvc.perform(post("/admin/chat/percent").with(csrf()).param("percent", "7"))
                .andExpect(redirectedUrl("/admin/chat"));
        mockMvc.perform(get("/admin/chat")).andExpect(status().isOk())
                .andExpect(content().string(containsString("<b>7%</b>")))
                .andExpect(content().string(containsString("지금 비율로 바꾼 뒤")))
                .andExpect(content().string(containsString("날짜별 사용")));
        mockMvc.perform(post("/admin/chat/percent").with(csrf()).param("percent", "101"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/admin/banners/999999")).andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("배너를 찾을 수 없어요.")));
        mockMvc.perform(post("/admin/versions").with(csrf()).param("version", "1.0.0")
                        .header("Referer", "https://server.like-knu.com/admin/versions"))
                .andExpect(redirectedUrl("/admin/versions"))
                .andExpect(flash().attributeExists("error"));
        mockMvc.perform(post("/admin/reports/lounge/POST/" + post.getId()).with(csrf()).param("action", "HIDE"))
                .andExpect(redirectedUrl("/admin/reports?type=lounge&handled=false"));
        assertThat(post.isHidden()).isTrue();
    }

    private static DataReport chatReport(String messageId, String content) {
        return DataReport.builder().targetType(DataReportTargetType.CHAT_ANSWER).targetId(messageId)
                .campus(Campus.SINGWAN).deviceId("secret-device").reason(DataReportReason.MISSING).content(content).build();
    }
}
