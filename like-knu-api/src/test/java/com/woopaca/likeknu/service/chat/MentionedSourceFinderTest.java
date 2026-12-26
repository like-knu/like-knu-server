package com.woopaca.likeknu.service.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("답변에서 말한 공지 찾기")
class MentionedSourceFinderTest {

    private static final String WORK_STUDY = "2027년도 1학기 1차 국가근로장학금 신청 안내";
    private static final String FARM = "[장학] 2027년 1학기 농림축산식품부(청년창업농) 장학생 선발 안내";
    private static final String WOOYANG = "[장학] 2027년 우양재단 마루ㆍ나래ㆍ다솜 장학생 모집 공고 안내";
    private static final String CHINA = "2027-2028 중국 정부초청 장학생 선발 안내";
    private static final String CHINA_LANGUAGE = "2027년 중국정부초청 장학생 어학연수과정 대상자 선발 안내";
    private static final String WELFARE_CENTER = "2026학년도 동계방학 국가근로 장학생 모집 안내(금강종합사회복지관)";
    private static final String HIGH_SCHOOL = "2026학년도 동계방학 국가근로 장학생 모집 안내(천안고등학교)";
    private static final String PLANNING = "2026학년도 동계방학 국가근로 장학생 모집 안내(기획과)";

    private final MentionedSourceFinder finder = new MentionedSourceFinder(
            Stream.of(WELFARE_CENTER, HIGH_SCHOOL, PLANNING, CHINA_LANGUAGE, CHINA, WOOYANG, FARM, WORK_STUDY)
                    .map(this::source).toList());

    @DisplayName("제목을 줄이거나 순서를 바꿔 적어도 답변에서 말한 순서로 찾는다")
    @Test
    void should_findShortenedTitles() {
        assertThat(find("""
                지금 신청할 수 있는 장학금은 아래와 같아요.

                - 2027년 1학기 국가근로장학금 1차 신청: 학생 신청은 2027년 1월 7일(목) 18시까지예요.
                - 2027년 농림축산식품부(청년창업농) 장학생 선발: 2027년 1월 5일(화) 17시까지예요.
                - 2027년 우양재단 마루·나래·다솜 장학생 모집: 접수는 2027년 1월 15일(금)까지예요.
                - 2027-2028 중국 정부초청 장학생 선발: 2027년 2월 5일(금) 24시까지예요."""))
                .containsExactly(WORK_STUDY, FARM, WOOYANG, CHINA);
    }

    @DisplayName("기관 이름만 다른 공지는 말한 기관의 것만 찾는다")
    @Test
    void should_distinguishSimilarTitles() {
        assertThat(find("금강종합사회복지관 근로 장학생 모집은 12월 28일까지예요. 천안고등학교 국가근로 장학생 모집은 29일까지예요."))
                .containsExactly(WELFARE_CENTER, HIGH_SCHOOL);
        assertThat(find("- " + PLANNING + ": 12월 30일까지예요.")).containsExactly(PLANNING);
    }

    @DisplayName("같은 공지가 다시 올라왔어도 제목을 거의 다 적었으면 가장 가까운 공지를 찾는다")
    @Test
    void should_findClosest_when_noticeIsRepeated() {
        MentionedSourceFinder repeated = new MentionedSourceFinder(List.of(
                source("2026년도 캄보디아 해외봉사단 모집 공고 (연장)"), source("2026년도 캄보디아 해외봉사단 모집 공고"),
                source("캠퍼스 서포터즈 모집 안내")));

        assertThat(repeated.find("- 2026년도 캄보디아 해외봉사단 모집: 12월 30일까지예요."))
                .extracting(ChatSource::title).containsExactly("2026년도 캄보디아 해외봉사단 모집 공고");
    }

    @DisplayName("주제만 비슷한 답변에서는 찾지 않는다")
    @Test
    void should_findNothing_when_titleIsNotMentioned() {
        assertThat(find("지금 신청할 수 있는 장학금은 확인되지 않았어요. 장학생 선발 안내는 원문을 확인해 주세요.")).isEmpty();
        assertThat(find("모두 2026학년도 동계방학 국가근로 장학생 모집이에요.")).isEmpty();
        assertThat(new MentionedSourceFinder(List.of(source(HIGH_SCHOOL), source(PLANNING)))
                .find("모두 2026학년도 동계방학 국가근로 장학생 모집이에요.")).isEmpty();
        assertThat(find("")).isEmpty();
        assertThat(new MentionedSourceFinder(List.of(source("[안내]"))).find("안내예요.")).isEmpty();
    }

    private List<String> find(String answer) {
        return finder.find(answer).stream().map(ChatSource::title).toList();
    }

    private ChatSource source(String title) {
        return ChatSource.of(ChatSource.Type.ANNOUNCEMENT, title, null);
    }
}
