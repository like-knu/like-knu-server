package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.ChatAnswerFilter;
import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.ChatRole;
import com.woopaca.likeknu.controller.dto.chat.ChatConversationResponse;
import com.woopaca.likeknu.controller.dto.chat.ChatStatusResponse.InProgress;
import com.woopaca.likeknu.controller.dto.chat.ChatStatusResponse.LatestAnswer;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.ChatConversation;
import com.woopaca.likeknu.entity.ChatMessage;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import com.woopaca.likeknu.repository.ChatConversationRepository;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import com.woopaca.likeknu.repository.DeviceDepartmentRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.service.chat.ChatTurn.AskedAnnouncement;
import com.woopaca.likeknu.service.chat.ChatTurn.Exchange;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 대화를 저장하고 불러온다. AI를 기다리는 동안 DB 연결을 잡지 않도록 답변을 만드는 일과 나눠 둔다.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ChatConversationService {

    static final int MAX_QUESTION_LENGTH = 300;
    /** 이보다 오래 진행 중이면 서버가 꺼져 끝내지 못한 답변으로 본다. */
    static final Duration ANSWER_EXPIRY = Duration.ofMinutes(2);
    private static final int MAX_HISTORY_MESSAGES = 10;
    /**
     * 1월 2일, 3일간, 10만 원, **5,000**원, 2027-01-02, 1/2, 1.2., 1.2 ~ 1.5, 1.2까지 같은 표현. 숫자만 굵게 쓴 것도 찾는다.
     * 평점 3.5 같은 소수와 구분할 수 없는 1.2는 찾지 않는다.
     */
    private static final String DATE_OR_AMOUNT =
            "[0-9][*]* ?[*]*(년|월|일|원|천|만|억)|[0-9]{4}[-./][0-9]{1,2}|[0-9]{1,2}/[0-9]{1,2}"
                    + "|[0-9]{1,2}[.] ?[0-9]{1,2}[*]*([.(]| ?([~∼～–-]|까지|부터))";

    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final DeviceRepository deviceRepository;
    private final AnnouncementRepository announcementRepository;
    private final DeviceDepartmentRepository deviceDepartmentRepository;
    private final ChatUsageLimiter usageLimiter;
    private final ObjectMapper objectMapper;

    /**
     * 질문과 빈 답변을 저장한다. 한 기기에서 동시에 하나만 진행되도록 기기 행을 잠그고 확인한다.
     *
     * @param announcementId 학생이 보면서 묻는 공지. 없으면 null
     */
    @Transactional
    public ChatTurn begin(String deviceId, String conversationId, String content, String announcementId) {
        String question = PersonalInfoMasker.mask(validateQuestion(content));
        if (!StringUtils.hasText(deviceId)) {
            throw new BusinessException("기기 정보를 확인할 수 없어요.");
        }
        Device device = deviceRepository.findByIdForUpdate(deviceId)
                .orElseThrow(() -> new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요."));
        if (findInProgress(deviceId).isPresent()) {
            throw new BusinessException("아직 답변을 만들고 있어요. 끝난 뒤에 다시 질문해 주세요.");
        }
        usageLimiter.validateRemaining(deviceId);
        Announcement announcement = StringUtils.hasText(announcementId) ? findAnnouncement(announcementId) : null;

        LocalDateTime now = LocalDateTime.now();
        ChatConversation conversation = StringUtils.hasText(conversationId)
                ? findConversation(deviceId, conversationId)
                : conversationRepository.save(new ChatConversation(device, now));
        conversation.use(now);
        List<Exchange> history = findHistory(conversation);

        messageRepository.save(ChatMessage.question(conversation, question,
                announcement == null ? null : writeSources(List.of(ChatSource.announcement(announcement))), now));
        ChatMessage answer = messageRepository.save(ChatMessage.pendingAnswer(conversation, now));
        usageLimiter.reserve(deviceId, answer.getId(), now);
        Long departmentId = deviceDepartmentRepository.findByDevice_Id(deviceId)
                .map(selected -> selected.getDepartment().getId())
                .orElse(null);
        return new ChatTurn(conversation.getPublicId(), answer.getId(), device.getCampus(), departmentId,
                question, announcement == null ? null : AskedAnnouncement.of(announcement), history);
    }

    @Transactional
    public void finish(Long messageId, ChatMessageStatus status, String content, List<ChatSource> sources,
                       ChatUsageMeter.Total usage) {
        usageLimiter.finish(messageId, status, usage);
        messageRepository.findById(messageId)
                .ifPresent(message -> message.finish(status, content,
                        sources.isEmpty() ? null : writeSources(sources)));
    }

    /** 답변을 만들던 서버가 꺼져 진행 중으로만 남은 답변을 중지로 바꿔, 바로 다시 질문할 수 있게 한다. */
    @Transactional
    public void stopInterrupted(Long messageId) {
        messageRepository.findById(messageId)
                .filter(message -> message.getStatus() == ChatMessageStatus.IN_PROGRESS)
                .ifPresent(message -> {
                    message.finish(ChatMessageStatus.STOPPED, message.getContent(), message.getSources());
                    usageLimiter.interrupt(messageId);
                });
    }

    public int getRemainingQuestions(String deviceId) {
        return usageLimiter.getRemaining(deviceId);
    }

    public Optional<InProgress> getInProgress(String deviceId) {
        return findInProgress(deviceId)
                .map(message -> new InProgress(message.getConversation().getPublicId(), message.getId()));
    }

    public Optional<LatestAnswer> getLatestAnswer(String deviceId) {
        return messageRepository
                .findFirstByConversation_Device_IdAndConversation_DeletedFalseAndRoleOrderByIdDesc(deviceId, ChatRole.ASSISTANT)
                .map(message -> new LatestAnswer(message.getConversation().getPublicId(), message.getId()));
    }

    public ChatConversationResponse getConversation(String deviceId, String conversationId) {
        ChatConversation conversation = findConversation(deviceId, conversationId);
        List<ChatConversationResponse.Message> messages = messageRepository
                .findByConversationOrderByIdAsc(conversation)
                .stream()
                .map(message -> new ChatConversationResponse.Message(message.getId(), message.getRole(),
                        currentStatus(message), message.getContent(), readSources(message),
                        message.getFeedback(), message.getCreatedAt()))
                .toList();
        return new ChatConversationResponse(conversation.getPublicId(), messages);
    }

    /**
     * 앱에서 보이지 않게 하고, 데이터는 보관 기간이 지나면 지운다.
     *
     * @return 만들고 있던 답변의 ID. 더 만들 필요가 없으므로 멈춰야 한다.
     */
    @Transactional
    public List<Long> deleteConversation(String deviceId, String conversationId) {
        // 이 대화에 질문을 저장하는 중이면 끝난 뒤에 지운다. 겹치면 삭제 표시가 사라질 수 있다.
        deviceRepository.findByIdForUpdate(deviceId);
        ChatConversation conversation = findConversation(deviceId, conversationId);
        conversation.markDeleted();
        return messageRepository.findByConversationOrderByIdAsc(conversation)
                .stream()
                .filter(message -> message.getStatus() == ChatMessageStatus.IN_PROGRESS)
                .map(ChatMessage::getId)
                .toList();
    }

    /** @param feedback 평가를 취소하면 null */
    @Transactional
    public void evaluate(String deviceId, Long messageId, ChatFeedback feedback) {
        messageRepository.findByIdAndConversation_Device_IdAndConversation_DeletedFalse(messageId, deviceId)
                .filter(message -> message.getRole() == ChatRole.ASSISTANT
                        && message.getStatus() == ChatMessageStatus.COMPLETED)
                .orElseThrow(() -> new BusinessException("평가할 답변을 찾을 수 없어요."))
                .evaluate(feedback);
    }

    /** 운영자가 확인할 질문과 답변. 학생이 지운 대화도 볼 수 있고, 보관 기간이 지났으면 없다. */
    public Optional<AnswerReview> findReview(Long messageId) {
        return messageRepository.findById(messageId).map(this::toReview);
    }

    /** 운영자가 확인할 답변이 있는 대화 목록. 앞뒤 흐름을 볼 수 있게 대화의 다른 답변도 담고, 학생이 지운 대화도 들어 있다. */
    public Page<ConversationReview> findConversationReviews(ChatAnswerFilter filter, boolean reviewed, Pageable pageable) {
        Page<Long> conversationIds = messageRepository.findConversationIdsToReview(filter.name(), reviewed,
                DATE_OR_AMOUNT, LocalDateTime.now().minus(ANSWER_EXPIRY), pageable);
        Map<Long, List<ChatMessage>> messages = messageRepository
                .findByConversation_IdInOrderByIdAsc(conversationIds.getContent())
                .stream()
                .collect(Collectors.groupingBy(message -> message.getConversation().getId()));
        return conversationIds.map(id -> toConversationReview(messages.get(id)));
    }

    /**
     * @param seenBadIds 운영자가 본 화면에 '아쉬워요'로 나온 답변
     * @return 확인한 것으로 바꾼 답변 수. 화면을 연 뒤 '아쉬워요'를 받은 답변은 다시 봐야 하므로 바꾸지 않는다.
     */
    @Transactional
    public int markReviewed(List<Long> messageIds, List<Long> seenBadIds) {
        return messageRepository.markReviewed(messageIds, seenBadIds);
    }

    @Transactional
    public void cancelReviewed(List<Long> messageIds) {
        messageRepository.cancelReviewed(messageIds);
    }

    private ConversationReview toConversationReview(List<ChatMessage> messages) {
        List<AnswerReview> answers = new ArrayList<>();
        ChatMessage question = null;
        for (ChatMessage message : messages) {
            if (message.getRole() == ChatRole.USER) {
                question = message;
            } else {
                answers.add(toReview(question, message));
            }
        }
        return new ConversationReview(answers);
    }

    private AnswerReview toReview(ChatMessage answer) {
        return toReview(messageRepository.findFirstByConversationAndRoleAndIdLessThanOrderByIdDesc(
                answer.getConversation(), ChatRole.USER, answer.getId()).orElse(null), answer);
    }

    /** @param question 없으면 null */
    private AnswerReview toReview(ChatMessage question, ChatMessage answer) {
        return new AnswerReview(answer.getId(), question == null ? "" : question.getContent(),
                question == null ? List.of() : readSources(question), answer.getContent(), readSources(answer),
                currentStatus(answer), answer.getFeedback(), answer.isReviewed(), answer.getCreatedAt());
    }

    /** @param answers 먼저 한 질문부터 */
    public record ConversationReview(List<AnswerReview> answers) {

        /** 확인 여부를 바꿀 답변. 만들고 있는 답변은 아직 내용을 볼 수 없어 뺀다. */
        public List<Long> answerIds(boolean reviewed) {
            return answers.stream()
                    .filter(answer -> answer.reviewed() == reviewed && answer.status() != ChatMessageStatus.IN_PROGRESS)
                    .map(AnswerReview::id)
                    .toList();
        }

        public List<Long> badIds() {
            return answers.stream()
                    .filter(answer -> answer.feedback() == ChatFeedback.BAD)
                    .map(AnswerReview::id)
                    .toList();
        }
    }

    /**
     * @param askedAnnouncements 학생이 질문할 때 보고 있던 공지. 없으면 비어 있다.
     * @param feedback 학생이 평가하지 않았으면 null
     */
    public record AnswerReview(Long id, String question, List<ChatSource> askedAnnouncements,
                               String answer, List<ChatSource> sources,
                               ChatMessageStatus status, ChatFeedback feedback, boolean reviewed,
                               LocalDateTime createdAt) {
    }

    public void validateOwner(String deviceId, Long messageId) {
        messageRepository.findByIdAndConversation_Device_IdAndConversation_DeletedFalse(messageId, deviceId)
                .orElseThrow(() -> new BusinessException("답변을 찾을 수 없어요."));
    }

    private Announcement findAnnouncement(String announcementId) {
        return announcementRepository.findById(announcementId)
                .orElseThrow(() -> new BusinessException("이 공지를 찾을 수 없어요. 공지를 빼고 질문해 주세요."));
    }

    private String validateQuestion(String content) {
        if (!StringUtils.hasText(content)) {
            throw new BusinessException("질문을 입력해 주세요.");
        }
        String question = content.strip();
        if (question.length() > MAX_QUESTION_LENGTH) {
            throw new BusinessException("질문은 " + MAX_QUESTION_LENGTH + "자까지 입력할 수 있어요.");
        }
        return question;
    }

    private Optional<ChatMessage> findInProgress(String deviceId) {
        return messageRepository.findFirstByConversation_Device_IdAndConversation_DeletedFalseAndStatusAndCreatedAtAfterOrderByIdDesc(
                deviceId, ChatMessageStatus.IN_PROGRESS, LocalDateTime.now().minus(ANSWER_EXPIRY));
    }

    private ChatConversation findConversation(String deviceId, String conversationId) {
        return conversationRepository.findByPublicIdAndDevice_IdAndDeletedFalse(conversationId, deviceId)
                .orElseThrow(() -> new BusinessException("대화를 찾을 수 없어요."));
    }

    /** 답변이 없는 질문은 AI가 다시 답하려 하지 않게 이력에서 뺀다. */
    private List<Exchange> findHistory(ChatConversation conversation) {
        List<ChatMessage> recent = new ArrayList<>(
                messageRepository.findByConversationOrderByIdDesc(conversation, Limit.of(MAX_HISTORY_MESSAGES)));
        List<Exchange> history = new ArrayList<>();
        for (int i = recent.size() - 1; i > 0; i--) {
            ChatMessage question = recent.get(i);
            ChatMessage answer = recent.get(i - 1);
            boolean isAnswered = answer.getStatus() == ChatMessageStatus.COMPLETED
                    || answer.getStatus() == ChatMessageStatus.STOPPED;
            if (question.getRole() == ChatRole.USER && answer.getRole() == ChatRole.ASSISTANT
                    && isAnswered && StringUtils.hasText(answer.getContent())) {
                AskedAnnouncement announcement = readSources(question).stream()
                        .findFirst()
                        .map(AskedAnnouncement::of)
                        .orElse(null);
                history.add(new Exchange(question.getContent(), announcement, answer.getContent()));
            }
        }
        return history;
    }

    private ChatMessageStatus currentStatus(ChatMessage message) {
        boolean isExpired = message.getStatus() == ChatMessageStatus.IN_PROGRESS
                && message.getCreatedAt().isBefore(LocalDateTime.now().minus(ANSWER_EXPIRY));
        return isExpired ? ChatMessageStatus.FAILED : message.getStatus();
    }

    private String writeSources(List<ChatSource> sources) {
        return objectMapper.writeValueAsString(sources);
    }

    private List<ChatSource> readSources(ChatMessage message) {
        if (message.getSources() == null) {
            return List.of();
        }
        return objectMapper.readValue(message.getSources(), new TypeReference<>() {
        });
    }
}
