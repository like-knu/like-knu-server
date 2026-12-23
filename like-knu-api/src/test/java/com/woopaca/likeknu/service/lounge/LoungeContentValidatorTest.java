package com.woopaca.likeknu.service.lounge;

import com.woopaca.likeknu.LoungeFilterRuleType;
import com.woopaca.likeknu.entity.LoungeFilterRule;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.LoungeFilterRuleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 실제 배포되는 규칙을 검증하기 위해 마이그레이션 파일의 초기 데이터를 그대로 사용한다.
 */
class LoungeContentValidatorTest {

    private static final Pattern SEED_ROW = Pattern.compile("\\('([^']+)', '(TEXT|COMPACT|ALLOW|LINK)'\\)");

    private final LoungeFilterRuleRepository repository = mock(LoungeFilterRuleRepository.class);
    private final LoungeContentValidator validator = new LoungeContentValidator(repository);

    @BeforeEach
    void setUp() throws IOException {
        String sql = new ClassPathResource("db/V25__add_lounge_filter_rule_table.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        List<LoungeFilterRule> rules = SEED_ROW.matcher(sql).results()
                .map(row -> rule(row.group(1), LoungeFilterRuleType.valueOf(row.group(2))))
                .toList();
        assertThat(rules).hasSize(26);
        when(repository.findAllByActiveTrue()).thenReturn(rules);
    }

    private static LoungeFilterRule rule(String pattern, LoungeFilterRuleType type) {
        return LoungeFilterRule.builder().pattern(pattern).type(type).active(true).build();
    }

    @Test
    @DisplayName("빈 규칙이 등록되어도 정상 글을 차단하지 않는다")
    void ignoresBlankRules() {
        when(repository.findAllByActiveTrue()).thenReturn(List.of(
                rule(" ", LoungeFilterRuleType.TEXT),
                rule(" ", LoungeFilterRuleType.COMPACT),
                rule("", LoungeFilterRuleType.ALLOW),
                rule("", LoungeFilterRuleType.LINK)
        ));

        assertThat(validator.normalizeAndValidate("학식 줄 길어요", 120)).isEqualTo("학식 줄 길어요");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "오늘은 일찍 자지 말고 공부하자",
            "어제 공지 보지 못했어요",
            "도서관 불이 꺼져있네요",
            "동아리방 걸레질 같이 해요",
            "스포츠토토 말고 축구 직관 가실 분",
            "2시 발표 준비 다 했어요?",
            "버스 시발점이 어디예요?",
            "질병 신고서 어디서 내요?",
            "오늘 날씨 발표 들었어?",
            "날씨발표 언제 해요?",
            "날씨 발 시려울 정도로 춥다",
            "아저씨 발 밟아서 죄송해요",
            "글씨 발로 썼냐",
            "민수 씨 발표 잘하더라",
            "고등학교 동창 녀석 만났어요"
    })
    @DisplayName("일상 표현은 금칙어로 오탐하지 않는다")
    void allowsEverydayExpressions(String content) {
        assertThat(validator.normalizeAndValidate(content, 120)).isEqualTo(content);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "씨발 진짜",
            "씨 발 진짜",
            "아 씨  발",
            "씨\n발",
            "씨 발놈아",
            "개씨발",
            "니가씨발",
            "아 시발",
            "ㅅㅂ 오늘 왜이래",
            "이 병신아",
            "미친 놈 아니야?",
            "카 지 노 홍보",
            "https://OPEN.kakao.com/o/abc 들어오세요"
    })
    @DisplayName("금칙어와 띄어쓰기 우회, 홍보 링크는 차단한다")
    void blocksBannedWords(String content) {
        assertThatThrownBy(() -> validator.normalizeAndValidate(content, 120))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("부적절한 표현");
    }
}
