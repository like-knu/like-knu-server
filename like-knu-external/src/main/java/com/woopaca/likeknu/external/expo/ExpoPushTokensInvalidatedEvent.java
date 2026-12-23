package com.woopaca.likeknu.external.expo;

import java.util.List;

/**
 * 앱 삭제 등으로 더 이상 푸시를 받을 수 없는 토큰이 확인되었을 때 발행한다.
 */
public record ExpoPushTokensInvalidatedEvent(List<String> tokens) {
}
