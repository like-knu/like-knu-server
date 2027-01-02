package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * chat-eval/cases.yml에 적은 질문과 채점 기준
 *
 * @param department 학생이 고른 학과. 고르지 않았으면 null
 */
record ChatEvalCase(String name, String reason, Campus campus, String department, List<Turn> turns) {

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    static List<ChatEvalCase> load() throws IOException {
        try (InputStream input = new ClassPathResource("chat-eval/cases.yml").getInputStream()) {
            List<?> cases = new Yaml().load(input);
            return cases.stream().map(item -> MAPPER.convertValue(item, ChatEvalCase.class)).toList();
        }
    }

    /**
     * @param notice 학생이 보면서 묻는 공지의 제목. 없으면 null
     * @param answer AI에 묻지 않고 이전 답변으로 넣을 글. 없으면 null
     */
    record Turn(String question, String notice, String answer, Map<String, String> must, Map<String, String> mustNot,
                Map<String, String> soft, Map<String, String> softNot, Integer maxLength, String right,
                List<String> wrong) {

        /** @return 지키지 못한 기준 */
        List<String> findFailures(String content) {
            List<String> failures = new ArrayList<>(check(content, must, mustNot));
            if (LEAKED_REASONING.matcher(content).find()) {
                failures.add("있으면 안 됨: 속으로 판단한 내용");
            }
            if (maxLength != null && content.length() > maxLength) {
                failures.add("너무 김: %d자 (최대 %d자)".formatted(content.length(), maxLength));
            }
            return failures;
        }

        List<String> findSoftFailures(String content) {
            return check(content, soft, softNot);
        }

        private static List<String> check(String content, Map<String, String> must, Map<String, String> mustNot) {
            String text = normalize(content);
            List<String> failures = new ArrayList<>();
            orEmpty(must).forEach((name, pattern) -> {
                if (!Pattern.compile(pattern).matcher(text).find()) {
                    failures.add("없음: " + name);
                }
            });
            orEmpty(mustNot).forEach((name, pattern) -> {
                if (Pattern.compile(pattern).matcher(text).find()) {
                    failures.add("있으면 안 됨: " + name);
                }
            });
            return failures;
        }

        private static Map<String, String> orEmpty(Map<String, String> checks) {
            return checks == null ? Map.of() : checks;
        }
    }

    /** AI가 생각 단계를 건너뛰면 어떻게 답할지 판단한 내용을 답변에 적는 일이 있어 모든 질문에서 확인한다. */
    private static final Pattern LEAKED_REASONING = Pattern.compile(
            "(짧게|없이|문장으로) (답하면|답한다|답합니다|받아)|받아 ?(준다|주면)|(묻는|아닌) (질문|말)(이니|이므로|이라|이다)"
                    + "|감사 인사(다|이다|예요|네요|에 대한)|도구 (조회|없이)|학생이 [^\\n.]{0,40}(했으니|말이라|말투|물었|묻)");
    private static final Pattern FULL_DATE = Pattern.compile(
            "20\\d{2}\\s*[-./년]\\s*(\\d{1,2})\\s*[-./월]\\s*(\\d{1,2})(?!\\d)\\s*(?:일|\\.)?");
    private static final Pattern SHORT_DATE = Pattern.compile(
            "(?<![\\d./])(1[0-2]|0?[1-9])\\s*(?:월\\s*(3[01]|[12]\\d|0?[1-9])\\s*일"
                    + "|\\.\\s*(3[01]|[12]\\d|0?[1-9])(?:\\.(?!\\d)|(?=\\s*\\([월화수목금토일]\\))))");
    private static final Pattern AFTERNOON = Pattern.compile("(?:오후|밤|저녁)\\s*(\\d{1,2})(?=시|:\\d{2})");
    private static final Pattern HOUR = Pattern.compile("(?<![\\d:])0?(\\d{1,2})(?::00시?|시)(?!간)");

    /** 같은 날짜, 시각, 금액을 다르게 적어도 한 가지 정규식으로 찾게 한다. */
    static String normalize(String content) {
        String text = content.replace("**", "").replaceAll("(?<=\\d),(?=\\d{3})", "");
        text = FULL_DATE.matcher(text).replaceAll(match -> toDate(match.group(1), match.group(2)));
        text = SHORT_DATE.matcher(text).replaceAll(match ->
                toDate(match.group(1), match.group(2) == null ? match.group(3) : match.group(2)));
        text = AFTERNOON.matcher(text).replaceAll(match -> {
            int hour = Integer.parseInt(match.group(1));
            return String.valueOf(hour < 12 ? hour + 12 : hour);
        });
        return HOUR.matcher(text).replaceAll(match -> Matcher.quoteReplacement(match.group(1) + "시"));
    }

    private static String toDate(String month, String day) {
        return Integer.parseInt(month) + "/" + Integer.parseInt(day);
    }
}
