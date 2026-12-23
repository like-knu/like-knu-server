package com.woopaca.likeknu.service.lounge;

import com.woopaca.likeknu.LoungeFilterRuleType;
import com.woopaca.likeknu.entity.LoungeFilterRule;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.LoungeFilterRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 단순 금칙어와 홍보 링크는 lounge_filter_rule 테이블에서 관리한다.
 * 작성할 때마다 조회하므로 테이블을 수정하면 배포 없이 바로 적용된다.
 * <p>
 * '보지', '자지', '꺼져', '걸레', '애미', '토토'는 '자지 마', '보지 못했어', '불이 꺼져', '걸레질',
 * '스포츠토토' 등 일상 표현과 겹쳐 오탐이 많아 등록하지 않는다. 해당 표현은 신고/차단으로 대응한다.
 */
@Component
@RequiredArgsConstructor
public class LoungeContentValidator {

    private static final Pattern EXCESSIVE_NEWLINES = Pattern.compile("\\R{3,}");
    private static final Pattern WHITESPACES = Pattern.compile("\\s+");

    /**
     * '씨발'은 '날씨 발표', '아저씨 발', '민수 씨 발표'처럼 단어 경계에서 자주 겹쳐 별도 패턴으로 검사한다.
     * - 붙여 쓴 경우: '날씨발표'처럼 '씨'로 끝나는 일상 단어 뒤가 아니면 차단
     * - 띄어 쓴 경우: '씨'와 '발'이 각각 독립된 글자이거나 '씨 발놈' 같은 욕설 형태일 때만 차단
     */
    private static final Pattern SSIBAL_PATTERN = Pattern.compile(
            "(?<!날|글|솜|아저|아가)씨발"
                    + "|(?<![가-힣])씨\\s+발(?:(?![가-힣])|(?=\\s*(?:놈|년|새끼)))"
    );

    private final LoungeFilterRuleRepository loungeFilterRuleRepository;

    public String normalizeAndValidate(String rawContent, int maxLength) {
        if (!StringUtils.hasText(rawContent)) {
            throw new BusinessException("내용을 입력해 주세요.");
        }

        String normalized = EXCESSIVE_NEWLINES.matcher(rawContent.strip()).replaceAll("\n\n");
        if (normalized.isEmpty()) {
            throw new BusinessException("내용을 입력해 주세요.");
        }

        if (normalized.length() > maxLength) {
            throw new BusinessException(String.format("최대 %d자까지 입력할 수 있어요.", maxLength));
        }

        if (isBlocked(normalized, loungeFilterRuleRepository.findAllByActiveTrue())) {
            throw new BusinessException("부적절한 표현이나 홍보성 링크가 포함되어 있어요.");
        }

        return normalized;
    }

    private boolean isBlocked(String content, List<LoungeFilterRule> rules) {
        String original = content.toLowerCase(Locale.ROOT);
        if (containsAny(original, patternsOf(rules, LoungeFilterRuleType.LINK))) {
            return true;
        }

        List<String> allowedPhrases = patternsOf(rules, LoungeFilterRuleType.ALLOW);
        String text = removeAll(original, allowedPhrases);
        if (SSIBAL_PATTERN.matcher(text).find()
                || containsAny(text, patternsOf(rules, LoungeFilterRuleType.TEXT))) {
            return true;
        }

        String compact = removeAll(removeWhitespaces(text), allowedPhrases);
        List<String> compactPatterns = patternsOf(rules, LoungeFilterRuleType.COMPACT).stream()
                .map(LoungeContentValidator::removeWhitespaces)
                .toList();
        return containsAny(compact, compactPatterns);
    }

    /**
     * 빈 규칙은 모든 글과 일치하므로 제외한다.
     * 긴 표현부터 적용해 ALLOW 규칙끼리 겹쳐도 등록 순서에 영향받지 않게 한다.
     */
    private static List<String> patternsOf(List<LoungeFilterRule> rules, LoungeFilterRuleType type) {
        return rules.stream()
                .filter(rule -> rule.getType() == type)
                .map(rule -> rule.getPattern().strip().toLowerCase(Locale.ROOT))
                .filter(pattern -> !pattern.isEmpty())
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();
    }

    private static boolean containsAny(String content, List<String> patterns) {
        return patterns.stream().anyMatch(content::contains);
    }

    private static String removeAll(String content, List<String> phrases) {
        String result = content;
        for (String phrase : phrases) {
            result = result.replace(phrase, " ");
        }
        return result;
    }

    private static String removeWhitespaces(String content) {
        return WHITESPACES.matcher(content).replaceAll("");
    }
}
