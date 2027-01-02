package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeReactionType;
import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.admin.AdminLinks;
import com.woopaca.likeknu.controller.dto.lounge.LoungeFeedResponse;
import com.woopaca.likeknu.controller.dto.lounge.LoungePostDto;
import com.woopaca.likeknu.controller.dto.lounge.LoungePreviewResponse;
import com.woopaca.likeknu.controller.dto.lounge.LoungeQuestionDto;
import com.woopaca.likeknu.controller.dto.lounge.LoungeReactionStatusResponse;
import com.woopaca.likeknu.controller.dto.lounge.LoungeReplyDto;
import com.woopaca.likeknu.entity.LoungePost;
import com.woopaca.likeknu.entity.LoungeQuestion;
import com.woopaca.likeknu.entity.LoungeReaction;
import com.woopaca.likeknu.entity.LoungeReply;
import com.woopaca.likeknu.entity.LoungeReport;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.external.slack.SlackText;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.LoungePostRepository;
import com.woopaca.likeknu.repository.LoungeQuestionRepository;
import com.woopaca.likeknu.repository.LoungeReactionRepository;
import com.woopaca.likeknu.repository.LoungeReplyRepository;
import com.woopaca.likeknu.repository.LoungeReportRepository;
import com.woopaca.likeknu.service.lounge.LoungeContentValidator;
import com.woopaca.likeknu.service.lounge.LoungeIdentityGenerator;
import com.woopaca.likeknu.service.lounge.LoungeQuestionSelector;
import com.woopaca.likeknu.service.lounge.LoungeReplyPushService;
import com.woopaca.likeknu.service.lounge.LoungeVoteService;
import com.woopaca.likeknu.service.lounge.event.LoungeReplyCreatedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class LoungeService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    public static final Duration VISIBLE_WINDOW = Duration.ofHours(24);
    private static final Duration POST_COOLDOWN = Duration.ofSeconds(30);
    private static final Duration REPLY_COOLDOWN = Duration.ofSeconds(3);
    private static final int MAX_POST_LENGTH = 120;
    private static final int MAX_REPLY_LENGTH = 80;
    private static final int HOT_POST_MIN_PARTICIPANTS = 3;
    private static final int PREVIEW_LIMIT = 4;

    private final DeviceRepository deviceRepository;
    private final LoungePostRepository loungePostRepository;
    private final LoungeReplyRepository loungeReplyRepository;
    private final LoungeReactionRepository loungeReactionRepository;
    private final LoungeReportRepository loungeReportRepository;
    private final LoungeQuestionRepository loungeQuestionRepository;
    private final LoungeQuestionSelector loungeQuestionSelector;
    private final LoungeVoteService loungeVoteService;
    private final LoungeContentValidator loungeContentValidator;
    private final LoungeReplyPushService loungeReplyPushService;
    private final ApplicationEventPublisher eventPublisher;
    private final SlackClient slackClient;
    private final AdminLinks adminLinks;

    public LoungeFeedResponse getFeed(Campus campus, String viewerDeviceId) {
        return getFeedAt(campus, viewerDeviceId, LocalDateTime.now(SEOUL));
    }

    LoungeFeedResponse getFeedAt(Campus campus, String viewerDeviceId, LocalDateTime now) {
        LocalDateTime since = now.minus(VISIBLE_WINDOW);
        Campus targetCampus = campus == null ? Campus.ALL : campus;
        LoungeQuestionDto todayQuestion = loungeQuestionSelector.selectFor(now.toLocalDate())
                .map(question -> LoungeQuestionDto.of(question,
                        loungeVoteService.getVote(question, now.toLocalDate(), viewerDeviceId)))
                .orElse(null);

        List<LoungePost> posts = targetCampus == Campus.ALL
                ? loungePostRepository.findAllByDeletedFalseAndHiddenFalseAndCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(since)
                : loungePostRepository.findAllByCampusAndDeletedFalseAndHiddenFalseAndCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(targetCampus, since);

        if (posts.isEmpty()) {
            return new LoungeFeedResponse(todayQuestion, null, List.of());
        }

        List<Long> postIds = posts.stream().map(LoungePost::getId).toList();

        List<LoungeReply> replies = loungeReplyRepository
                .findAllByPostIdInAndDeletedFalseAndHiddenFalseOrderByCreatedAtAscIdAsc(postIds);
        List<LoungeReaction> reactions = loungeReactionRepository.findAllByPostIdIn(postIds);

        Map<Long, List<LoungeReply>> repliesByPostId = replies.stream()
                .collect(Collectors.groupingBy(LoungeReply::getPostId));

        Map<Long, List<LoungeReactionType>> reactionsByPostId = reactions.stream()
                .filter(reaction -> reaction.getDeviceId().equals(viewerDeviceId))
                .collect(Collectors.groupingBy(
                        LoungeReaction::getPostId,
                        Collectors.mapping(LoungeReaction::getReactionType, Collectors.toList())
                ));

        Map<Long, LoungePostDto> dtoById = posts.stream()
                .collect(Collectors.toMap(
                        LoungePost::getId,
                        post -> {
                            List<LoungeReplyDto> replyDtos = repliesByPostId.getOrDefault(post.getId(), List.of())
                                    .stream()
                                    .map(reply -> LoungeReplyDto.of(reply, post.getDeviceId(), viewerDeviceId))
                                    .toList();
                            List<LoungeReactionType> myReactions = reactionsByPostId.getOrDefault(post.getId(), List.of());
                            return LoungePostDto.of(post, myReactions, replyDtos, viewerDeviceId);
                        }
                ));

        List<LoungePostDto> orderedDtos = posts.stream()
                .map(post -> dtoById.get(post.getId()))
                .toList();

        LoungePostDto hotPost = findHotPost(posts, countParticipants(posts, replies, reactions))
                .map(post -> dtoById.get(post.getId()))
                .orElse(null);

        return new LoungeFeedResponse(todayQuestion, hotPost, orderedDtos);
    }

    public LoungePreviewResponse getHomePreview(Campus campus) {
        return getHomePreviewAt(campus, LocalDateTime.now(SEOUL));
    }

    LoungePreviewResponse getHomePreviewAt(Campus campus, LocalDateTime now) {
        validateConcreteCampus(campus);
        LocalDateTime since = now.minus(VISIBLE_WINDOW);
        // 앱에서 차단한 작성자의 글을 빼면 보여줄 글이 없을 수 있어, 글이 있을 때도 함께 보낸다.
        String todayQuestion = loungeQuestionSelector.selectFor(now.toLocalDate())
                .map(LoungeQuestion::getQuestion)
                .orElse(null);

        List<LoungePost> campusPosts = loungePostRepository
                .findAllByCampusAndDeletedFalseAndHiddenFalseAndCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(campus, since);

        // 내 캠퍼스 글을 먼저 보여주고, 부족한 자리만 다른 캠퍼스 글로 채운다.
        List<LoungePost> otherCampusPosts = campusPosts.size() >= PREVIEW_LIMIT
                ? List.of()
                : loungePostRepository
                        .findAllByDeletedFalseAndHiddenFalseAndCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(since)
                        .stream()
                        .filter(post -> post.getCampus() != campus)
                        .toList();

        if (campusPosts.isEmpty() && otherCampusPosts.isEmpty()) {
            return new LoungePreviewResponse(todayQuestion, List.of(), 0, false);
        }

        boolean fallbackToAll = campusPosts.isEmpty();
        int activePostCount = fallbackToAll ? otherCampusPosts.size() : campusPosts.size();
        List<LoungePost> candidates = Stream.concat(campusPosts.stream(), otherCampusPosts.stream()).toList();
        List<Long> candidateIds = candidates.stream().map(LoungePost::getId).toList();
        List<LoungeReply> replies = loungeReplyRepository
                .findAllByPostIdInAndDeletedFalseAndHiddenFalseOrderByCreatedAtAscIdAsc(candidateIds);
        Map<Long, Integer> participantCounts = countParticipants(
                candidates, replies, loungeReactionRepository.findAllByPostIdIn(candidateIds));

        List<LoungePost> topPosts = Stream.concat(
                        selectPreviewPosts(campusPosts, participantCounts).stream(),
                        selectPreviewPosts(otherCampusPosts, participantCounts).stream()
                )
                .limit(PREVIEW_LIMIT)
                .toList();
        Map<Long, Long> replyCounts = replies.stream()
                .collect(Collectors.groupingBy(LoungeReply::getPostId, Collectors.counting()));

        List<LoungePreviewResponse.PreviewItem> items = topPosts.stream()
                .map(post -> LoungePreviewResponse.PreviewItem.of(
                        post,
                        replyCounts.getOrDefault(post.getId(), 0L).intValue()
                ))
                .toList();

        return new LoungePreviewResponse(todayQuestion, items, activePostCount, fallbackToAll);
    }

    /**
     * 글마다 반응하거나 답글을 단 사람 수를 센다. 한 사람이 여러 번 참여해도 한 명으로 세고, 글쓴이는 제외한다.
     */
    private static Map<Long, Integer> countParticipants(List<LoungePost> posts, List<LoungeReply> replies,
                                                        List<LoungeReaction> reactions) {
        Map<Long, Set<String>> participants = new HashMap<>();
        replies.forEach(reply -> participants
                .computeIfAbsent(reply.getPostId(), id -> new HashSet<>()).add(reply.getDeviceId()));
        reactions.forEach(reaction -> participants
                .computeIfAbsent(reaction.getPostId(), id -> new HashSet<>()).add(reaction.getDeviceId()));

        return posts.stream().collect(Collectors.toMap(LoungePost::getId, post -> {
            Set<String> deviceIds = participants.getOrDefault(post.getId(), Set.of());
            return deviceIds.contains(post.getDeviceId()) ? deviceIds.size() - 1 : deviceIds.size();
        }));
    }

    private static Optional<LoungePost> findHotPost(List<LoungePost> posts, Map<Long, Integer> participantCounts) {
        return posts.stream()
                .filter(post -> participantCounts.get(post.getId()) >= HOT_POST_MIN_PARTICIPANTS)
                .max(Comparator.comparingInt((LoungePost post) -> participantCounts.get(post.getId()))
                        .thenComparing(LoungePost::getCreatedAt)
                        .thenComparing(LoungePost::getId));
    }

    private static List<LoungePost> selectPreviewPosts(List<LoungePost> posts, Map<Long, Integer> participantCounts) {
        Optional<LoungePost> hotPost = findHotPost(posts, participantCounts);

        if (hotPost.isEmpty()) {
            return posts.stream().limit(PREVIEW_LIMIT).toList();
        }

        LoungePost hot = hotPost.get();
        List<LoungePost> rest = posts.stream()
                .filter(post -> !post.getId().equals(hot.getId()))
                .limit(PREVIEW_LIMIT - 1)
                .toList();

        return Stream.concat(Stream.of(hot), rest.stream()).toList();
    }

    @Transactional
    public LoungePostDto createPost(String deviceId, Campus campus, Long questionId, String rawContent) {
        return createPostAt(deviceId, campus, questionId, rawContent, LocalDateTime.now(SEOUL));
    }

    @Transactional
    LoungePostDto createPostAt(String deviceId, Campus campus, Long questionId, String rawContent, LocalDateTime now) {
        validateDeviceId(deviceId);
        validateRegisteredDevice(deviceId);
        validateConcreteCampus(campus);
        LoungeQuestion question = questionId == null ? null : findActiveQuestion(questionId);
        String content = loungeContentValidator.normalizeAndValidate(rawContent, MAX_POST_LENGTH);

        loungePostRepository.findFirstByDeviceIdOrderByCreatedAtDescIdDesc(deviceId)
                .ifPresent(lastPost -> enforceCooldown(lastPost.getCreatedAt(), now, POST_COOLDOWN, "글"));

        LoungePost saved = loungePostRepository.save(LoungePost.builder()
                .deviceId(deviceId)
                .campus(campus)
                .nickname(LoungeIdentityGenerator.generateNickname(deviceId, now.toLocalDate()))
                .authorToken(LoungeIdentityGenerator.generateAuthorToken(deviceId))
                .question(question == null ? null : question.getQuestion())
                .questionOption(question == null ? null
                        : loungeVoteService.findChosenOption(question, deviceId, now.toLocalDate()).orElse(null))
                .content(content)
                .createdAt(now)
                .build());

        return LoungePostDto.of(saved, List.of(), List.of(), deviceId);
    }

    /** 자정 직전에 답을 쓰기 시작한 경우도 있어, 오늘 질문이 아니어도 사용 중인 질문이면 허용한다. */
    private LoungeQuestion findActiveQuestion(Long questionId) {
        return loungeQuestionRepository.findByIdAndActiveTrue(questionId)
                .orElseThrow(() -> new BusinessException("지금은 답할 수 없는 질문이에요. 질문을 지우고 다시 등록해 주세요."));
    }

    @Transactional
    public void deletePost(Long postId, String deviceId) {
        validateDeviceId(deviceId);
        LoungePost post = loungePostRepository.findById(postId)
                .filter(it -> !it.isDeleted())
                .orElseThrow(() -> new BusinessException("삭제되었거나 존재하지 않는 글이에요."));

        if (!post.getDeviceId().equals(deviceId)) {
            throw new BusinessException("본인이 작성한 글만 삭제할 수 있어요.");
        }

        post.markDeleted();
        loungeReplyPushService.removeNotifications(loungeReplyRepository.findIdsByPostId(postId));
    }

    @Transactional
    public LoungeReplyDto createReply(Long postId, String deviceId, Campus campus, String rawContent) {
        return createReplyAt(postId, deviceId, campus, rawContent, LocalDateTime.now(SEOUL));
    }

    @Transactional
    LoungeReplyDto createReplyAt(Long postId, String deviceId, Campus campus, String rawContent, LocalDateTime now) {
        validateDeviceId(deviceId);
        validateRegisteredDevice(deviceId);
        validateConcreteCampus(campus);
        String content = loungeContentValidator.normalizeAndValidate(rawContent, MAX_REPLY_LENGTH);

        LocalDateTime since = now.minus(VISIBLE_WINDOW);
        LoungePost post = loungePostRepository.findById(postId)
                .filter(it -> it.isVisibleSince(since))
                .orElseThrow(() -> new BusinessException("24시간이 지났거나 삭제된 글에는 답글을 달 수 없어요."));

        loungeReplyRepository.findFirstByDeviceIdOrderByCreatedAtDescIdDesc(deviceId)
                .ifPresent(lastReply -> enforceCooldown(lastReply.getCreatedAt(), now, REPLY_COOLDOWN, "답글"));

        LoungeReply saved = loungeReplyRepository.save(LoungeReply.builder()
                .postId(post.getId())
                .deviceId(deviceId)
                .campus(campus)
                .nickname(getReplyNickname(post, deviceId, now.toLocalDate()))
                .authorToken(LoungeIdentityGenerator.generateAuthorToken(deviceId))
                .content(content)
                .createdAt(now)
                .build());

        eventPublisher.publishEvent(new LoungeReplyCreatedEvent(post.getId(), saved.getId()));
        return LoungeReplyDto.of(saved, post.getDeviceId(), deviceId);
    }

    /** 자정이 지나도 대화가 이어져 보이도록, 같은 글 안에서는 처음 쓴 닉네임을 계속 쓴다. */
    private String getReplyNickname(LoungePost post, String deviceId, LocalDate today) {
        if (post.getDeviceId().equals(deviceId)) {
            return post.getNickname();
        }
        return loungeReplyRepository.findFirstByPostIdAndDeviceIdOrderByIdAsc(post.getId(), deviceId)
                .map(LoungeReply::getNickname)
                .orElseGet(() -> LoungeIdentityGenerator.generateNickname(deviceId, today));
    }

    @Transactional
    public void deleteReply(Long replyId, String deviceId) {
        validateDeviceId(deviceId);
        LoungeReply reply = loungeReplyRepository.findById(replyId)
                .filter(it -> !it.isDeleted())
                .orElseThrow(() -> new BusinessException("삭제되었거나 존재하지 않는 답글이에요."));

        if (!reply.getDeviceId().equals(deviceId)) {
            throw new BusinessException("본인이 작성한 답글만 삭제할 수 있어요.");
        }

        reply.markDeleted();
        loungeReplyPushService.removeNotifications(List.of(replyId));
    }

    @Transactional
    public LoungeReactionStatusResponse toggleReaction(Long postId, String deviceId, LoungeReactionType reactionType) {
        return toggleReactionAt(postId, deviceId, reactionType, LocalDateTime.now(SEOUL));
    }

    @Transactional
    LoungeReactionStatusResponse toggleReactionAt(Long postId, String deviceId, LoungeReactionType reactionType, LocalDateTime now) {
        validateDeviceId(deviceId);
        if (reactionType == null) {
            throw new BusinessException("남길 수 없는 반응이에요.");
        }

        // 같은 글에 대한 리액션 요청을 직렬화한다.
        // - 동시 요청 간 카운터 갱신 유실(lost update) 방지
        // - 같은 기기의 연타로 인한 유니크 제약 위반(500) 방지
        LocalDateTime since = now.minus(VISIBLE_WINDOW);
        LoungePost post = loungePostRepository.findByIdForUpdate(postId)
                .filter(it -> it.isVisibleSince(since))
                .orElseThrow(() -> new BusinessException("24시간이 지났거나 삭제된 글이에요."));

        validateRegisteredDevice(deviceId);
        if (post.getDeviceId().equals(deviceId)) {
            throw new BusinessException("내 글에는 반응을 남길 수 없어요.");
        }

        // 한 사람은 글마다 반응을 하나만 남길 수 있다. 따라서 반응 합계는 반응한 사람 수와 같다.
        Optional<LoungeReaction> existing = loungeReactionRepository.findByPostIdAndDeviceId(postId, deviceId);

        if (existing.isEmpty()) {
            loungeReactionRepository.save(LoungeReaction.builder()
                    .postId(postId)
                    .deviceId(deviceId)
                    .reactionType(reactionType)
                    .createdAt(now)
                    .build());
            post.incrementReaction(reactionType);
            return LoungeReactionStatusResponse.of(post, List.of(reactionType));
        }

        LoungeReaction reaction = existing.get();
        post.decrementReaction(reaction.getReactionType());
        if (reaction.getReactionType() == reactionType) {
            loungeReactionRepository.delete(reaction);
            return LoungeReactionStatusResponse.of(post, List.of());
        }

        reaction.changeType(reactionType);
        post.incrementReaction(reactionType);
        return LoungeReactionStatusResponse.of(post, List.of(reactionType));
    }

    @Transactional
    public void reportContent(String reporterDeviceId, LoungeReportTargetType targetType, Long targetId, String reason) {
        validateDeviceId(reporterDeviceId);
        if (targetType == null || targetId == null) {
            throw new BusinessException("신고 대상을 확인할 수 없어요.");
        }
        String normalizedReason = StringUtils.hasText(reason) ? reason.strip() : "기타";
        if (normalizedReason.length() > 100) {
            normalizedReason = normalizedReason.substring(0, 100);
        }

        // 신고 대상 행을 먼저 잠근 뒤 중복 여부를 확인한다.
        // 잠금 이후에 조회해야 동시 신고 시 카운터 유실과 유니크 제약 위반(500)을 막을 수 있다.
        String targetSummary;
        int totalReports;
        boolean autoHidden;
        Campus targetCampus;

        if (targetType == LoungeReportTargetType.POST) {
            LoungePost post = loungePostRepository.findByIdForUpdate(targetId)
                    .filter(it -> !it.isDeleted())
                    .orElseThrow(() -> new BusinessException("이미 삭제된 글이에요."));
            validateRegisteredDevice(reporterDeviceId);
            validateNotReportedYet(targetType, targetId, reporterDeviceId);
            autoHidden = post.registerReport();
            if (autoHidden) {
                loungeReplyPushService.removeNotifications(loungeReplyRepository.findIdsByPostId(targetId));
            }
            totalReports = post.getReportCount();
            targetCampus = post.getCampus();
            targetSummary = String.format("[원글 #%d] %s: %s", post.getId(), post.getNickname(), SlackText.escape(post.getContent()));
        } else {
            LoungeReply reply = loungeReplyRepository.findByIdForUpdate(targetId)
                    .filter(it -> !it.isDeleted())
                    .orElseThrow(() -> new BusinessException("이미 삭제된 답글이에요."));
            validateRegisteredDevice(reporterDeviceId);
            validateNotReportedYet(targetType, targetId, reporterDeviceId);
            autoHidden = reply.registerReport();
            if (autoHidden) {
                loungeReplyPushService.removeNotifications(List.of(targetId));
            }
            totalReports = reply.getReportCount();
            targetCampus = reply.getCampus();
            targetSummary = String.format("[답글 #%d (원글 #%d)] %s: %s",
                    reply.getId(), reply.getPostId(), reply.getNickname(), SlackText.escape(reply.getContent()));
        }

        loungeReportRepository.save(LoungeReport.builder()
                .targetType(targetType)
                .targetId(targetId)
                .reporterDeviceId(reporterDeviceId)
                .reason(normalizedReason)
                .createdAt(LocalDateTime.now(SEOUL))
                .build());

        String slackMessage = String.format(
                "🚨 *라운지 신고 접수* (%s)\n• 대상: %s\n• 사유: %s\n• 누적 신고: %d회%s\n%s",
                targetCampus.getName(),
                targetSummary,
                SlackText.escape(normalizedReason),
                totalReports,
                autoHidden ? " *(5회 누적 자동 숨김 처리됨)*" : "",
                adminLinks.reports()
        );
        slackClient.sendMessageAsync(slackMessage, SlackChannels.REPORT);
    }

    private void validateNotReportedYet(LoungeReportTargetType targetType, Long targetId, String reporterDeviceId) {
        if (loungeReportRepository.existsByTargetTypeAndTargetIdAndReporterDeviceId(targetType, targetId, reporterDeviceId)) {
            throw new BusinessException("이미 신고한 내용이에요.");
        }
    }

    private void enforceCooldown(LocalDateTime lastCreatedAt, LocalDateTime now, Duration cooldown, String label) {
        LocalDateTime availableAt = lastCreatedAt.plus(cooldown);
        if (now.isBefore(availableAt)) {
            long remainingSeconds = Math.max(1L, Duration.between(now, availableAt).toSeconds() + 1L);
            throw new BusinessException(String.format("%d초 뒤에 다시 %s을 작성할 수 있어요.", remainingSeconds, label));
        }
    }

    private void validateDeviceId(String deviceId) {
        if (!StringUtils.hasText(deviceId) || deviceId.strip().length() > 64) {
            throw new BusinessException("기기 정보를 확인할 수 없어요.");
        }
    }

    /**
     * 임의로 만든 기기 ID로 글, 반응, 신고를 조작하지 못하도록 앱이 등록한 기기인지 확인한다.
     * 행 잠금을 사용하는 작업에서는 반드시 잠금 이후에 호출한다. 잠금 전에 조회하면 REPEATABLE READ 스냅샷이
     * 먼저 만들어져, 이후의 중복 확인이 다른 트랜잭션의 결과를 보지 못한다.
     */
    private void validateRegisteredDevice(String deviceId) {
        if (!deviceRepository.existsById(deviceId)) {
            throw new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요.");
        }
    }

    private void validateConcreteCampus(Campus campus) {
        if (campus == null || campus == Campus.ALL) {
            throw new BusinessException("캠퍼스를 선택해 주세요.");
        }
    }
}
