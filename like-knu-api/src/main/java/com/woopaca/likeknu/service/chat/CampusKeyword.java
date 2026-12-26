package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;

import java.util.List;
import java.util.regex.Pattern;

/**
 * '천안캠 학생회관'처럼 캠퍼스를 함께 적은 검색어. 적힌 캠퍼스에서 찾고, 검색어에서는 뺀다.
 *
 * @param text 캠퍼스 이름을 뺀 검색어
 * @param campuses 찾을 캠퍼스
 */
record CampusKeyword(String text, List<Campus> campuses) {

    /** '예산분관'처럼 다른 말의 일부는 캠퍼스로 보지 않는다. */
    private static final Pattern CAMPUS_NAME = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(신관|천안|예산)(?:캠퍼스|캠|(?![\\p{L}\\p{N}]))");

    static CampusKeyword of(String keyword, Campus requested, ChatToolSession session) {
        String text = keyword == null ? "" : keyword;
        List<Campus> named = CAMPUS_NAME.matcher(text)
                .results()
                .map(found -> Campus.of(found.group(1) + "캠"))
                .distinct()
                .toList();
        return new CampusKeyword(CAMPUS_NAME.matcher(text).replaceAll(" ").strip(),
                named.isEmpty() ? ChatTools.resolveCampuses(requested, session) : named);
    }
}
