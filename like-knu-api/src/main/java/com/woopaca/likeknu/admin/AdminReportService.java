package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.entity.LoungePost;
import com.woopaca.likeknu.entity.LoungeReply;
import com.woopaca.likeknu.entity.LoungeReport;
import com.woopaca.likeknu.entity.TrayStackingNicknameReport;
import com.woopaca.likeknu.entity.TrayStackingPlayer;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.LoungePostRepository;
import com.woopaca.likeknu.repository.LoungeReplyRepository;
import com.woopaca.likeknu.repository.LoungeReportRepository;
import com.woopaca.likeknu.repository.TrayStackingNicknameReportRepository;
import com.woopaca.likeknu.repository.TrayStackingPlayerRepository;
import com.woopaca.likeknu.service.LoungeService;
import com.woopaca.likeknu.service.lounge.LoungeReplyPushService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AdminReportService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final LoungeReportRepository loungeReportRepository;
    private final LoungePostRepository postRepository;
    private final LoungeReplyRepository replyRepository;
    private final LoungeReplyPushService replyPushService;
    private final TrayStackingNicknameReportRepository nicknameReportRepository;
    private final TrayStackingPlayerRepository playerRepository;

    public long countUnhandledLounge() {
        return loungeReportRepository.countUnhandledTargets(LoungeReportTargetType.POST)
                + loungeReportRepository.countUnhandledTargets(LoungeReportTargetType.REPLY);
    }

    public long countUnhandledNicknames() {
        return nicknameReportRepository.countUnhandledNicknames();
    }

    public Slice<LoungeReportView> findLoungeReports(boolean handled, Pageable pageable) {
        LocalDateTime visibleSince = LocalDateTime.now(SEOUL).minus(LoungeService.VISIBLE_WINDOW);
        Slice<LoungeReportRepository.Target> targets = handled
                ? loungeReportRepository.findHandledTargets(pageable)
                : loungeReportRepository.findUnhandledTargets(pageable);
        return targets.map(target -> {
            List<LoungeReport> reports = loungeReportRepository
                    .findAllByTargetTypeAndTargetIdOrderByIdDesc(target.getTargetType(), target.getTargetId());
            return target.getTargetType() == LoungeReportTargetType.POST
                    ? toView(findPost(target.getTargetId()), reports, visibleSince)
                    : toView(findReply(target.getTargetId()), reports, visibleSince);
        });
    }

    private LoungeReportView toView(LoungePost post, List<LoungeReport> reports, LocalDateTime visibleSince) {
        return new LoungeReportView(LoungeReportTargetType.POST, post.getId(), post.getCampus().getName(),
                post.getNickname(), post.getContent(), post.getQuestion(), post.getCreatedAt(),
                statusOf(post.isDeleted(), post.isHidden(), post.getCreatedAt().isBefore(visibleSince)),
                reports.size(), summarizeReasons(reports), reports.get(0).getCreatedAt());
    }

    private LoungeReportView toView(LoungeReply reply, List<LoungeReport> reports, LocalDateTime visibleSince) {
        LoungePost post = findPost(reply.getPostId());
        return new LoungeReportView(LoungeReportTargetType.REPLY, reply.getId(), reply.getCampus().getName(),
                reply.getNickname(), reply.getContent(), post.getContent(), reply.getCreatedAt(),
                // 답글은 원글이 보일 때만 보인다.
                statusOf(reply, post, visibleSince),
                reports.size(), summarizeReasons(reports), reports.get(0).getCreatedAt());
    }

    private static ContentStatus statusOf(LoungeReply reply, LoungePost post, LocalDateTime visibleSince) {
        ContentStatus status = statusOf(reply.isDeleted() || post.isDeleted(), reply.isHidden(),
                post.getCreatedAt().isBefore(visibleSince));
        return status == ContentStatus.VISIBLE && post.isHidden() ? ContentStatus.POST_HIDDEN : status;
    }

    private static ContentStatus statusOf(boolean deleted, boolean hidden, boolean expired) {
        if (deleted) {
            return ContentStatus.DELETED;
        }
        if (hidden) {
            return ContentStatus.HIDDEN;
        }
        return expired ? ContentStatus.EXPIRED : ContentStatus.VISIBLE;
    }

    /** '욕설 2건, 기타 1건'처럼 사유마다 몇 번 신고됐는지 많은 순서로 보여준다. */
    private static String summarizeReasons(List<LoungeReport> reports) {
        return reports.stream()
                .collect(Collectors.groupingBy(LoungeReport::getReason, Collectors.counting()))
                .entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                // 사유와 건수 사이에서 줄이 바뀌지 않게 한다.
                .map(entry -> entry.getKey() + "\u00a0" + entry.getValue() + "건")
                .collect(Collectors.joining(", "));
    }

    public Slice<NicknameReportView> findNicknameReports(boolean handled, Pageable pageable) {
        Slice<Long> latestIds = handled
                ? nicknameReportRepository.findHandledLatestIds(pageable)
                : nicknameReportRepository.findUnhandledLatestIds(pageable);
        Map<Long, TrayStackingNicknameReport> latestReports = nicknameReportRepository.findAllById(latestIds.getContent())
                .stream()
                .collect(Collectors.toMap(TrayStackingNicknameReport::getId, Function.identity()));
        return latestIds.map(id -> {
            TrayStackingNicknameReport report = latestReports.get(id);
            String currentNickname = playerRepository.findById(report.getDeviceId())
                    .map(TrayStackingPlayer::getNickname)
                    .orElse(null);
            int reportCount = nicknameReportRepository
                    .countByDeviceIdAndNickname(report.getDeviceId(), report.getNickname());
            return new NicknameReportView(id, report.getNickname(), currentNickname,
                    report.getNickname().equalsIgnoreCase(currentNickname),
                    report.isNicknameBlocked(), reportCount, report.getCreatedAt());
        });
    }

    /** 신고 접수와 겹치지 않도록 글을 먼저 잠근 뒤 처리한다. */
    @Transactional
    public void handleLounge(LoungeReportTargetType targetType, Long targetId, Action action) {
        if (targetType == LoungeReportTargetType.POST) {
            handlePost(targetId, action);
        } else {
            handleReply(targetId, action);
        }
        loungeReportRepository.findAllByTargetTypeAndTargetIdOrderByIdDesc(targetType, targetId)
                .forEach(LoungeReport::markHandled);
    }

    private void handlePost(Long postId, Action action) {
        LoungePost post = postRepository.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException("글을 찾을 수 없어요."));
        if (action == Action.KEEP) {
            post.restore();
            return;
        }
        if (action == Action.HIDE) {
            post.hide();
        } else {
            post.markDeleted();
        }
        replyPushService.removeNotifications(replyRepository.findIdsByPostId(postId));
    }

    private void handleReply(Long replyId, Action action) {
        LoungeReply reply = replyRepository.findByIdForUpdate(replyId)
                .orElseThrow(() -> new BusinessException("답글을 찾을 수 없어요."));
        if (action == Action.KEEP) {
            reply.restore();
            return;
        }
        if (action == Action.HIDE) {
            reply.hide();
        } else {
            reply.markDeleted();
        }
        replyPushService.removeNotifications(List.of(replyId));
    }

    private LoungePost findPost(Long postId) {
        return postRepository.findById(postId).orElseThrow();
    }

    private LoungeReply findReply(Long replyId) {
        return replyRepository.findById(replyId).orElseThrow();
    }

    public enum Action {
        HIDE, KEEP, DELETE
    }

    public enum ContentStatus {
        VISIBLE("노출 중"), HIDDEN("숨김"), POST_HIDDEN("원글 숨김"),
        DELETED("삭제됨"), EXPIRED("24시간 지남");

        private final String description;

        ContentStatus(String description) {
            this.description = description;
        }

        public String getDescription() {
            return description;
        }
    }

    /** @param context 글이면 답한 '오늘의 질문', 답글이면 원글 내용 */
    public record LoungeReportView(LoungeReportTargetType targetType, Long targetId, String campus, String nickname,
                                   String content, String context, LocalDateTime createdAt, ContentStatus status,
                                   int reportCount, String reasons, LocalDateTime reportedAt) {
    }

    /** @param using 신고받은 닉네임을 지금도 쓰고 있는지 여부 */
    public record NicknameReportView(Long reportId, String nickname, String currentNickname, boolean using,
                                     boolean blocked, int reportCount, LocalDateTime reportedAt) {
    }
}
