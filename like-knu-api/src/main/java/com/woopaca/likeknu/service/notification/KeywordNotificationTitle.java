package com.woopaca.likeknu.service.notification;

import java.util.List;

/**
 * 어떤 키워드 때문에 온 알림인지 알려 주는 제목을 만든다.
 */
final class KeywordNotificationTitle {

    /** 두 키워드의 글자 수를 더해 이보다 길면 알림 목록에서 제목이 잘린다. */
    private static final int MAX_PAIR_LENGTH = 10;

    private KeywordNotificationTitle() {
    }

    static String of(List<String> keywords) {
        // '장학'과 '장학금'처럼 겹치면 더 긴 키워드만 보여준다.
        List<String> shown = keywords.stream()
                .distinct()
                .filter(keyword -> keywords.stream()
                        .noneMatch(other -> !other.equals(keyword) && other.contains(keyword)))
                .toList();
        return summarize(shown) + " 키워드 공지가 올라왔어요";
    }

    private static String summarize(List<String> keywords) {
        String first = quote(keywords.get(0));
        if (keywords.size() == 1) {
            return first;
        }
        if (keywords.size() == 2 && keywords.get(0).length() + keywords.get(1).length() <= MAX_PAIR_LENGTH) {
            return first + ", " + quote(keywords.get(1));
        }
        return first + " 외 " + (keywords.size() - 1) + "개";
    }

    private static String quote(String keyword) {
        return "'" + keyword + "'";
    }
}
