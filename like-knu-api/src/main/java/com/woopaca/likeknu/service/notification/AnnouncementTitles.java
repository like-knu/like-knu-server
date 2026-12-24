package com.woopaca.likeknu.service.notification;

import java.util.List;
import java.util.Locale;

/**
 * 학과 게시판에는 학생소식의 글을 옮겨 적은 공지가 많다. 같은 사람에게 두 번 알리지 않도록 제목으로 같은 공지인지 가린다.
 * 다른 공지를 놓치는 것보다 두 번 알리는 편이 나으므로, 확실할 때만 같은 공지로 본다.
 */
final class AnnouncementTitles {

    /** 게시판 목록은 긴 제목을 50자에서 자른다. */
    private static final int TRUNCATED_LENGTH = 49;
    private static final int MIN_COMPARABLE_LENGTH = 10;
    private static final int MAX_LABEL_LENGTH = 10;
    /** 한쪽에만 있으면 다른 내용을 알리는 공지다. */
    private static final List<String> CHANGE_WORDS =
            List.of("재공고", "재공지", "재안내", "수정", "변경", "정정", "연장", "추가", "결과", "취소", "마감");

    private AnnouncementTitles() {
    }

    static boolean isSame(String first, String second) {
        String a = normalize(first);
        String b = normalize(second);
        if (a.equals(b)) {
            return !a.isEmpty() && hasSameChangeWords(first, second);
        }
        String longer = a.length() >= b.length() ? a : b;
        String shorter = a.length() >= b.length() ? b : a;
        if (shorter.length() < MIN_COMPARABLE_LENGTH) {
            return false;
        }
        String shorterOriginal = a.length() >= b.length() ? second : first;
        if (shorterOriginal.strip().length() >= TRUNCATED_LENGTH && longer.startsWith(shorter)) {
            return true;
        }
        // '안내 - 국가장학금 신청 안내'처럼 앞에 붙인 말머리만 다른 경우
        String label = longer.substring(0, longer.length() - shorter.length());
        return longer.endsWith(shorter)
                && label.length() <= MAX_LABEL_LENGTH
                && label.chars().noneMatch(Character::isDigit)
                && hasSameChangeWords(first, second);
    }

    private static String normalize(String title) {
        return title.toLowerCase(Locale.ROOT)
                .replaceFirst("^(\\s*\\[[^\\]]*])+", "")
                .replaceAll("[^0-9a-z가-힣]", "");
    }

    private static boolean hasSameChangeWords(String first, String second) {
        return CHANGE_WORDS.stream().allMatch(word -> first.contains(word) == second.contains(word));
    }
}
