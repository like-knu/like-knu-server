package com.woopaca.likeknu.service.datareport;

import com.woopaca.likeknu.ChatRole;
import com.woopaca.likeknu.DataReportTargetType;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 제보는 대화보다 오래 남고 Slack에도 보내므로 질문과 답변의 내용은 담지 않고 답변 번호만 남긴다.
 */
@Component
@RequiredArgsConstructor
public class ChatAnswerReportTargetFinder implements DataReportTargetFinder {

    private final ChatMessageRepository chatMessageRepository;

    @Override
    public DataReportTargetType targetType() {
        return DataReportTargetType.CHAT_ANSWER;
    }

    @Override
    public Optional<DataReportTarget> find(String deviceId, String targetId) {
        try {
            return chatMessageRepository.findByIdAndConversation_Device_IdAndConversation_DeletedFalse(Long.valueOf(targetId), deviceId)
                    .filter(message -> message.getRole() == ChatRole.ASSISTANT)
                    .map(message -> new DataReportTarget(message.getConversation().getDevice().getCampus(),
                            "답변 " + message.getId()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
