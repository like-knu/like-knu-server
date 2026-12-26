package com.woopaca.likeknu.service.datareport;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.DataReportReason;
import com.woopaca.likeknu.DataReportTargetType;
import com.woopaca.likeknu.admin.AdminLinks;
import com.woopaca.likeknu.controller.dto.datareport.DataReportRequest;
import com.woopaca.likeknu.entity.DataReport;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.external.slack.SlackText;
import com.woopaca.likeknu.repository.DataReportRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.service.chat.PersonalInfoMasker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DataReportService {

    private static final int MAX_CONTENT_LENGTH = 200;
    private static final int MAX_DETAIL_LENGTH = 100;
    private static final int DAILY_LIMIT = 10;
    private static final String MESSAGE_TEMPLATE = """
            📝 *%s 들어왔어요.*

            ● 대상: %s
            ● 유형: %s
            ● 내용: %s
            %s
            """;

    private final DataReportRepository dataReportRepository;
    private final DeviceRepository deviceRepository;
    private final SlackClient slackClient;
    private final AdminLinks adminLinks;
    private final List<DataReportTargetFinder> targetFinders;

    @Transactional
    public void report(String deviceId, DataReportRequest request) {
        String content = validateContent(request);
        String detail = validateDetail(request.targetDetail());
        if (request.targetType() == null || request.reason() == null) {
            throw new BusinessException("제보 유형을 골라주세요.");
        }
        if (!StringUtils.hasText(deviceId) || !deviceRepository.existsById(deviceId)) {
            throw new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요.");
        }
        if (dataReportRepository.countByDeviceIdAndCreatedAtGreaterThanEqual(
                deviceId, LocalDate.now().atStartOfDay()) >= DAILY_LIMIT) {
            throw new BusinessException(String.format("제보는 하루에 %d번까지 할 수 있어요.", DAILY_LIMIT));
        }

        DataReportTarget target = findTarget(deviceId, request);
        Campus campus = target == null ? request.campus() : target.campus();
        if (campus == null) {
            throw new BusinessException("캠퍼스를 선택해 주세요.");
        }

        dataReportRepository.save(DataReport.builder()
                .targetType(request.targetType())
                .targetId(request.targetId())
                .targetName(target == null ? null : target.name())
                .targetDetail(detail)
                .campus(campus)
                .deviceId(deviceId)
                .reason(request.reason())
                .content(content)
                .build());

        slackClient.sendMessageAsync(String.format(
                MESSAGE_TEMPLATE,
                request.targetType() == DataReportTargetType.CHAT_ANSWER
                        ? "챗봇 답변 의견이" : request.targetType().getDescription() + " 정보 제보가",
                describeTarget(request.targetType(), campus, target, detail),
                request.reason().describe(request.targetType()),
                content == null ? "-" : SlackText.escape(content),
                request.targetType() == DataReportTargetType.CHAT_ANSWER
                        ? adminLinks.chatFeedback() : adminLinks.feedback()
        ), SlackChannels.REPORT);
    }

    private String describeTarget(DataReportTargetType targetType, Campus campus, DataReportTarget target,
                                  String detail) {
        String description = campus.getName() + " "
                + (target == null ? "(" + targetType.getMissingDescription() + ")" : target.name());
        return detail == null ? description : description + " · " + SlackText.escape(detail);
    }

    private String validateContent(DataReportRequest request) {
        if (!StringUtils.hasText(request.content())) {
            if (request.targetId() == null || request.reason() == DataReportReason.ETC) {
                throw new BusinessException("내용을 입력해 주세요.");
            }
            return null;
        }
        String stripped = request.content().strip();
        if (stripped.length() > MAX_CONTENT_LENGTH) {
            throw new BusinessException(String.format("최대 %d자까지 입력할 수 있어요.", MAX_CONTENT_LENGTH));
        }
        if (request.targetType() != DataReportTargetType.CHAT_ANSWER) {
            return stripped;
        }
        // 질문에 적은 개인정보를 가리므로 평가에 옮겨 적은 것도 가린다. 가린 표시가 원래보다 길 수 있다.
        String masked = PersonalInfoMasker.mask(stripped);
        return masked.substring(0, Math.min(masked.length(), MAX_CONTENT_LENGTH));
    }

    private String validateDetail(String detail) {
        if (!StringUtils.hasText(detail)) {
            return null;
        }
        if (detail.strip().length() > MAX_DETAIL_LENGTH) {
            throw new BusinessException("제보할 정보를 확인할 수 없어요.");
        }
        return detail.strip();
    }

    private DataReportTarget findTarget(String deviceId, DataReportRequest request) {
        if (request.targetId() == null) {
            if (request.targetType() == DataReportTargetType.CHAT_ANSWER) {
                throw new BusinessException("제보할 정보를 찾을 수 없어요.");
            }
            return null;
        }
        return targetFinders.stream()
                .filter(finder -> finder.targetType() == request.targetType())
                .findAny()
                .flatMap(finder -> finder.find(deviceId, request.targetId()))
                .orElseThrow(() -> new BusinessException("제보할 정보를 찾을 수 없어요."));
    }
}
