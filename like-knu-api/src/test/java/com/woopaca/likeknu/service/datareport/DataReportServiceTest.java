package com.woopaca.likeknu.service.datareport;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.DataReportReason;
import com.woopaca.likeknu.DataReportTargetType;
import com.woopaca.likeknu.admin.AdminLinks;
import com.woopaca.likeknu.controller.dto.datareport.DataReportRequest;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.CampusPlace;
import com.woopaca.likeknu.entity.ChatConversation;
import com.woopaca.likeknu.entity.ChatMessage;
import com.woopaca.likeknu.entity.DataReport;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.DataReportRepository;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import com.woopaca.likeknu.repository.CampusPlaceRepository;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DataReportServiceTest {

    private static final String DEVICE_ID = "device";

    private DataReportService dataReportService;

    @Mock
    private DataReportRepository dataReportRepository;
    @Mock
    private CampusPlaceRepository campusPlaceRepository;
    @Mock
    private CafeteriaRepository cafeteriaRepository;
    @Mock
    private ChatMessageRepository chatMessageRepository;
    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private SlackClient slackClient;

    @BeforeEach
    void setUp() {
        dataReportService = new DataReportService(dataReportRepository, deviceRepository, slackClient,
                new AdminLinks("https://test.local"),
                List.of(new CampusPlaceReportTargetFinder(campusPlaceRepository),
                        new CafeteriaReportTargetFinder(cafeteriaRepository),
                        new ChatAnswerReportTargetFinder(chatMessageRepository)));
        when(deviceRepository.existsById(DEVICE_ID)).thenReturn(true);
        when(campusPlaceRepository.findById(1L)).thenReturn(Optional.of(CampusPlace.builder()
                .campus(Campus.CHEONAN)
                .name("학생회관")
                .build()));
    }

    @Test
    @DisplayName("제보를 저장하고 Slack으로 알리며, 내용으로 전체 멘션을 만들 수 없다")
    void saveAndNotify() {
        dataReportService.report(DEVICE_ID, request("1", Campus.SINGWAN, " <!channel> 3층으로 옮겼어요 "));

        ArgumentCaptor<DataReport> report = ArgumentCaptor.forClass(DataReport.class);
        verify(dataReportRepository).save(report.capture());
        assertThat(report.getValue().getCampus()).isEqualTo(Campus.CHEONAN);
        assertThat(report.getValue().getTargetName()).isEqualTo("학생회관");
        assertThat(report.getValue().getContent()).isEqualTo("<!channel> 3층으로 옮겼어요");
        assertThat(report.getValue().isHandled()).isFalse();

        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(slackClient).sendMessageAsync(message.capture(), eq(SlackChannels.REPORT));
        assertThat(message.getValue()).contains("정보 제보가 들어왔어요", "천안캠 학생회관", "이름, 층, 메뉴 등이 달라요", "&lt;!channel&gt;")
                .doesNotContain("<!channel>");
    }

    @Test
    @DisplayName("식당메뉴는 유형만 골라도 보고 있던 날짜와 함께 제보할 수 있다")
    void reportCafeteria() {
        when(cafeteriaRepository.findById("cafeteria")).thenReturn(Optional.of(Cafeteria.builder()
                .campus(Campus.SINGWAN)
                .cafeteriaName("학생식당")
                .build()));

        dataReportService.report(DEVICE_ID, new DataReportRequest(DataReportTargetType.CAFETERIA, "cafeteria",
                "12월 25일(금)", null, DataReportReason.CLOSED, " "));

        ArgumentCaptor<DataReport> report = ArgumentCaptor.forClass(DataReport.class);
        verify(dataReportRepository).save(report.capture());
        assertThat(report.getValue().getTargetDetail()).isEqualTo("12월 25일(금)");
        assertThat(report.getValue().getContent()).isNull();

        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(slackClient).sendMessageAsync(message.capture(), eq(SlackChannels.REPORT));
        assertThat(message.getValue()).contains("식당메뉴", "신관캠 학생식당 · 12월 25일(금)", "운영하지 않아요");
    }

    @Test
    @DisplayName("챗봇 답변은 내용 없이도 평가하고 개인정보는 가리며, 질문이나 다른 기기의 답변은 평가할 수 없다")
    void reportChatAnswer() {
        LocalDateTime now = LocalDateTime.now();
        ChatConversation conversation = new ChatConversation(
                Device.builder().id(DEVICE_ID).campus(Campus.CHEONAN).build(), now);
        when(chatMessageRepository.findByIdAndConversation_Device_IdAndConversation_DeletedFalse(7L, DEVICE_ID))
                .thenReturn(Optional.of(ChatMessage.pendingAnswer(conversation, now)));
        when(chatMessageRepository.findByIdAndConversation_Device_IdAndConversation_DeletedFalse(6L, DEVICE_ID))
                .thenReturn(Optional.of(ChatMessage.question(conversation, "학생 질문", now)));

        dataReportService.report(DEVICE_ID, new DataReportRequest(DataReportTargetType.CHAT_ANSWER, "7", null, null,
                DataReportReason.INAPPROPRIATE, ""));

        ArgumentCaptor<DataReport> report = ArgumentCaptor.forClass(DataReport.class);
        verify(dataReportRepository).save(report.capture());
        assertThat(report.getValue().getTargetId()).isEqualTo("7");
        assertThat(report.getValue().getCampus()).isEqualTo(Campus.CHEONAN);

        dataReportService.report(DEVICE_ID, new DataReportRequest(DataReportTargetType.CHAT_ANSWER, "7", null, null,
                DataReportReason.WRONG_INFO, "010-0000-0000이 아니에요"));
        verify(dataReportRepository, times(2)).save(report.capture());
        assertThat(report.getValue().getContent()).isEqualTo("(개인정보 가림)이 아니에요");
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(slackClient, times(2)).sendMessageAsync(message.capture(), eq(SlackChannels.REPORT));
        assertThat(message.getValue()).contains("*챗봇 답변 의견이 들어왔어요.*", "내용이 틀렸어요", "/admin/feedback?type=chat")
                .doesNotContain("010-0000-0000");

        assertRejected(new DataReportRequest(DataReportTargetType.CHAT_ANSWER, "6", null, null,
                DataReportReason.INAPPROPRIATE, ""), "제보할 정보를 찾을 수 없어요");
        assertRejected(new DataReportRequest(DataReportTargetType.CHAT_ANSWER, null, null, Campus.CHEONAN,
                DataReportReason.WRONG_INFO, "답변 번호 없는 제보"), "제보할 정보를 찾을 수 없어요");
        when(deviceRepository.existsById("other-device")).thenReturn(true);
        assertThatThrownBy(() -> dataReportService.report("other-device", new DataReportRequest(
                DataReportTargetType.CHAT_ANSWER, "7", null, null, DataReportReason.INAPPROPRIATE, "")))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("대상 없이도 찾는 곳이 없다고 제보할 수 있다")
    void reportWithoutTarget() {
        dataReportService.report(DEVICE_ID, request(null, Campus.YESAN, "프린터"));

        verify(dataReportRepository).save(any());
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(slackClient).sendMessageAsync(message.capture(), eq(SlackChannels.REPORT));
        assertThat(message.getValue()).contains("예산캠 (지도에 없는 곳)");
    }

    @Test
    @DisplayName("학과 목록에 없는 학과를 제보할 수 있고, 학과 이름은 꼭 적어야 한다")
    void reportMissingDepartment() {
        dataReportService.report(DEVICE_ID, new DataReportRequest(DataReportTargetType.DEPARTMENT, null, null,
                Campus.CHEONAN, DataReportReason.MISSING, "인공지능학부"));

        ArgumentCaptor<DataReport> report = ArgumentCaptor.forClass(DataReport.class);
        verify(dataReportRepository).save(report.capture());
        assertThat(report.getValue().getTargetType()).isEqualTo(DataReportTargetType.DEPARTMENT);
        assertThat(report.getValue().getContent()).isEqualTo("인공지능학부");

        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(slackClient).sendMessageAsync(message.capture(), eq(SlackChannels.REPORT));
        assertThat(message.getValue()).contains("학과 정보 제보가 들어왔어요", "천안캠 (목록에 없는 학과)", "인공지능학부");

        assertRejected(new DataReportRequest(DataReportTargetType.DEPARTMENT, null, null, Campus.CHEONAN,
                DataReportReason.MISSING, " "), "입력해 주세요");
    }

    @Test
    @DisplayName("하루 제한을 넘거나 내용이 잘못되면 저장하지 않는다")
    void reject() {
        assertRejected(request(null, Campus.YESAN, "  "), "입력해 주세요");
        assertRejected(new DataReportRequest(DataReportTargetType.CAMPUS_PLACE, "1", null, null,
                DataReportReason.ETC, " "), "입력해 주세요");
        assertRejected(request("1", null, "가".repeat(201)), "200자");
        assertRejected(request("99", null, "내용"), "제보할 정보를 찾을 수 없어요");
        assertRejected(request(null, null, "내용"), "캠퍼스");

        when(dataReportRepository.countByDeviceIdAndCreatedAtGreaterThanEqual(eq(DEVICE_ID), any()))
                .thenReturn(10L);
        assertRejected(request("1", null, "내용"), "10번");

        verify(dataReportRepository, never()).save(any());
        verify(slackClient, never()).sendMessageAsync(anyString(), anyString());
    }

    private void assertRejected(DataReportRequest request, String message) {
        assertThatThrownBy(() -> dataReportService.report(DEVICE_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining(message);
    }

    private DataReportRequest request(String targetId, Campus campus, String content) {
        return new DataReportRequest(DataReportTargetType.CAMPUS_PLACE, targetId, null, campus, DataReportReason.WRONG_INFO, content);
    }
}
