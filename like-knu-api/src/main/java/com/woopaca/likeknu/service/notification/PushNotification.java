package com.woopaca.likeknu.service.notification;

import com.woopaca.likeknu.NotificationType;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 발송할 알림의 내용. 누구에게 보낼지는 담지 않는다.
 *
 * @param url      알림을 눌렀을 때 열 웹 페이지. 없으면 null
 * @param targetId 알림이 가리키는 대상의 ID. 대상의 종류는 type으로 구분하며, 학사일정은 달력에서 열 날짜(yyyy-MM-dd)다. 없으면 null
 * @param expiresAt 이 시각이 지나면 알림 내역에서 숨긴다(한국 시간). 기본 보관 기간을 따르면 null
 * @param data     앱이 알림을 눌렀을 때 추가로 사용할 값
 */
public record PushNotification(NotificationType type, String title, String body, String url, String targetId,
                               LocalDateTime expiresAt, Map<String, String> data) {

    public static PushNotification ofTarget(NotificationType type, String title, String body, String url,
                                            String targetId) {
        return new PushNotification(type, title, body, url, targetId, null, Map.of());
    }

    public static PushNotification ofExpiringTarget(NotificationType type, String title, String body, String targetId,
                                                    LocalDateTime expiresAt) {
        return new PushNotification(type, title, body, null, targetId, expiresAt, Map.of());
    }

    public static PushNotification ofData(NotificationType type, String title, String body, Map<String, String> data) {
        return new PushNotification(type, title, body, null, null, null, data);
    }
}
