package com.woopaca.likeknu.service.lounge;

import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.LoungePost;
import com.woopaca.likeknu.entity.LoungeReply;
import com.woopaca.likeknu.repository.DeviceNotificationRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.LoungeBlockRepository;
import com.woopaca.likeknu.repository.LoungePostRepository;
import com.woopaca.likeknu.repository.LoungeReplyRepository;
import com.woopaca.likeknu.repository.NotificationRepository;
import com.woopaca.likeknu.service.LoungeService;
import com.woopaca.likeknu.service.lounge.event.LoungeReplyCreatedEvent;
import com.woopaca.likeknu.service.notification.PushNotification;
import com.woopaca.likeknu.service.notification.PushNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 라운지 글에 답글이 달리면 글쓴이와 먼저 답글을 남긴 사람에게 알린다.
 */
@Service
@RequiredArgsConstructor
public class LoungeReplyPushService {

    /** 같은 글의 답글이 몰려도 이 시간 안에는 푸시를 한 번만 보낸다. 나머지는 알림 내역에만 남긴다. */
    private static final Duration PUSH_INTERVAL = Duration.ofMinutes(10);

    private final LoungePostRepository loungePostRepository;
    private final LoungeReplyRepository loungeReplyRepository;
    private final LoungeBlockRepository loungeBlockRepository;
    private final DeviceRepository deviceRepository;
    private final NotificationRepository notificationRepository;
    private final DeviceNotificationRepository deviceNotificationRepository;
    private final PushNotificationService pushNotificationService;

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener
    public void onReplyCreated(LoungeReplyCreatedEvent event) {
        // 글과 답글을 먼저 잠근다. 다른 조회를 먼저 하면 잠금을 기다리는 동안 저장된 내용을 보지 못한다.
        // - 같은 글의 답글을 하나씩 처리해, 동시에 달려도 푸시가 한 번만 나가게 한다.
        // - 알림을 저장하는 도중에 삭제되어 알림만 남는 것을 막는다.
        LoungePost post = loungePostRepository.findByIdForUpdate(event.postId())
                .filter(it -> !it.isDeleted() && !it.isHidden())
                .orElse(null);
        if (post == null) {
            return;
        }
        LoungeReply reply = loungeReplyRepository.findByIdForUpdate(event.replyId())
                .filter(it -> !it.isDeleted() && !it.isHidden())
                .orElse(null);
        if (reply == null) {
            return;
        }

        List<LoungeReply> replies = loungeReplyRepository
                .findAllByPostIdInAndDeletedFalseAndHiddenFalseOrderByCreatedAtAscIdAsc(List.of(post.getId()));
        List<Device> recipients = findRecipients(post, reply, replies);
        if (recipients.isEmpty()) {
            return;
        }
        Set<String> recentlyPushed = deviceNotificationRepository.findDeviceIdsPushedSince(
                NotificationType.LOUNGE_REPLY, toTargetIds(replies.stream().map(LoungeReply::getId).toList()),
                LocalDateTime.now().minus(PUSH_INTERVAL));

        boolean repliedByPostAuthor = reply.getDeviceId().equals(post.getDeviceId());
        String participantTitle = repliedByPostAuthor
                ? "글쓴이가 새 답글을 남겼어요"
                : "내가 답글을 남긴 글에 새 답글이 달렸어요";

        publish("내 글에 새 답글이 달렸어요", post, reply, recentlyPushed, recipients.stream()
                .filter(device -> device.getId().equals(post.getDeviceId()))
                .toList());
        publish(participantTitle, post, reply, recentlyPushed, recipients.stream()
                .filter(device -> !device.getId().equals(post.getDeviceId()))
                .toList());
    }

    private List<Device> findRecipients(LoungePost post, LoungeReply reply, List<LoungeReply> replies) {
        Set<String> deviceIds = replies.stream()
                .map(LoungeReply::getDeviceId)
                .collect(Collectors.toSet());
        deviceIds.add(post.getDeviceId());
        deviceIds.remove(reply.getDeviceId());
        if (deviceIds.isEmpty()) {
            return List.of();
        }

        // 글쓴이를 차단한 사람에게는 글 자체가 보이지 않으므로 함께 제외한다.
        Set<String> blocking = loungeBlockRepository.findDeviceIdsBlockingAny(
                deviceIds, List.of(reply.getAuthorToken(), post.getAuthorToken()));
        return deviceRepository.findAllById(deviceIds)
                .stream()
                .filter(Device::isLoungeNotification)
                .filter(device -> !blocking.contains(device.getId()))
                .toList();
    }

    private void publish(String title, LoungePost post, LoungeReply reply, Set<String> recentlyPushed,
                         List<Device> recipients) {
        String body = String.format("%s: %s", reply.getNickname(), reply.getContent());
        pushNotificationService.publish(
                // 글이 라운지에서 사라지면 답글 내용이 담긴 알림도 함께 숨긴다.
                PushNotification.ofExpiringTarget(NotificationType.LOUNGE_REPLY, title, body,
                        reply.getId().toString(), post.getCreatedAt().plus(LoungeService.VISIBLE_WINDOW)),
                recipients,
                device -> !recentlyPushed.contains(device.getId())
        );
    }

    /**
     * 삭제되거나 숨겨진 답글의 내용이 알림 내역에 남지 않도록 알림을 지운다.
     */
    @Transactional
    public void removeNotifications(Collection<Long> replyIds) {
        if (replyIds.isEmpty()) {
            return;
        }
        List<String> targetIds = toTargetIds(replyIds);
        deviceNotificationRepository.deleteAllByTarget(NotificationType.LOUNGE_REPLY, targetIds);
        notificationRepository.deleteAllByTarget(NotificationType.LOUNGE_REPLY, targetIds);
    }

    private static List<String> toTargetIds(Collection<Long> replyIds) {
        return replyIds.stream().map(String::valueOf).toList();
    }
}
