package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.ChatRole;
import com.woopaca.likeknu.DataReportTargetType;
import com.woopaca.likeknu.entity.DataReport;
import com.woopaca.likeknu.entity.Suggestion;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import com.woopaca.likeknu.repository.DataReportRepository;
import com.woopaca.likeknu.repository.SuggestionRepository;
import com.woopaca.likeknu.service.chat.ChatConversationService;
import com.woopaca.likeknu.service.chat.ChatConversationService.AnswerReview;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AdminFeedbackService {

    private static final int SUMMARY_DAYS = 30;

    private final DataReportRepository dataReportRepository;
    private final ChatMessageRepository messageRepository;
    private final ChatConversationService conversationService;
    private final SuggestionRepository suggestionRepository;

    public long countUnhandledDataReports() {
        return dataReportRepository.countByHandledFalseAndTargetTypeNot(DataReportTargetType.CHAT_ANSWER);
    }

    public long countUnhandledChatReports() {
        return dataReportRepository.countByHandledFalseAndTargetType(DataReportTargetType.CHAT_ANSWER);
    }

    public long countUnhandledSuggestions() {
        return suggestionRepository.countByHandledFalse();
    }

    public Slice<DataReport> findDataReports(boolean handled, Pageable pageable) {
        return dataReportRepository.findAllByHandledAndTargetTypeNotOrderByIdDesc(
                handled, DataReportTargetType.CHAT_ANSWER, pageable);
    }

    public Slice<ChatReport> findChatReports(boolean handled, Pageable pageable) {
        return dataReportRepository.findAllByHandledAndTargetTypeOrderByIdDesc(
                        handled, DataReportTargetType.CHAT_ANSWER, pageable)
                .map(report -> new ChatReport(report, Optional.ofNullable(report.getTargetId())
                        .flatMap(messageId -> conversationService.findReview(Long.valueOf(messageId)))
                        .orElse(null)));
    }

    public ChatFeedbackSummary summarizeChatFeedback() {
        LocalDateTime from = LocalDate.now().minusDays(SUMMARY_DAYS).atStartOfDay();
        return new ChatFeedbackSummary(
                messageRepository.countByRoleAndStatusAndCreatedAtGreaterThanEqual(
                        ChatRole.ASSISTANT, ChatMessageStatus.COMPLETED, from),
                messageRepository.countByFeedbackAndCreatedAtGreaterThanEqual(ChatFeedback.GOOD, from),
                messageRepository.countByFeedbackAndCreatedAtGreaterThanEqual(ChatFeedback.BAD, from));
    }

    public Slice<Suggestion> findSuggestions(boolean handled, Pageable pageable) {
        return suggestionRepository.findAllByHandledOrderByIdDesc(handled, pageable);
    }

    @Transactional
    public void changeDataReportHandled(Long id, boolean handled) {
        dataReportRepository.findById(id)
                .orElseThrow(() -> new BusinessException("제보를 찾을 수 없어요."))
                .changeHandled(handled);
    }

    @Transactional
    public void changeSuggestionHandled(Long id, boolean handled) {
        suggestionRepository.findById(id)
                .orElseThrow(() -> new BusinessException("건의를 찾을 수 없어요."))
                .changeHandled(handled);
    }

    /** @param answer 학생이 대화를 지웠거나 보관 기간이 지났으면 null */
    public record ChatReport(DataReport report, AnswerReview answer) {
    }

    /** 최근 30일의 평가. 학생이 지운 대화는 세지 않는다. */
    public record ChatFeedbackSummary(long answers, long good, long bad) {

        /** 평가한 답변 중 좋다고 한 비율. 평가가 없으면 null */
        public Long goodPercent() {
            return good + bad == 0 ? null : Math.round(good * 100.0 / (good + bad));
        }
    }
}
