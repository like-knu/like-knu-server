package com.woopaca.likeknu.service.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** AI를 부르지 않고 평가 질문의 채점 기준이 맞는지 확인한다. */
class ChatEvalCaseTest {

    @DisplayName("맞는 답변은 통과하고, 실제로 틀렸던 답변은 걸린다")
    @Test
    void should_judgeExamples() throws IOException {
        List<ChatEvalCase> cases = ChatEvalCase.load();
        List<String> titles = ChatEvalData.load().announcements().stream().map(ChatEvalData.Notice::title).toList();

        assertThat(cases).extracting(ChatEvalCase::name).doesNotHaveDuplicates();
        cases.forEach(item -> item.turns().forEach(turn -> {
            String label = item.name() + " / " + turn.question();
            if (turn.notice() != null) {
                assertThat(titles).as(label).contains(turn.notice());
            }
            if (turn.answer() != null) {
                return;
            }
            assertThat(turn.findFailures(turn.right())).as(label).isEmpty();
            assertThat(turn.findSoftFailures(turn.right())).as(label).isEmpty();
            assertThat(turn.wrong()).as(label).isNotEmpty().allSatisfy(wrong ->
                    assertThat(turn.findFailures(wrong)).as(wrong).isNotEmpty());
        }));
    }

    @DisplayName("다르게 적은 날짜, 시각, 금액을 같은 모양으로 바꾼다")
    @Test
    void should_normalize() {
        assertThat(ChatEvalCase.normalize("2027. 1. 13.(수) 18:00")).isEqualTo("1/13(수) 18시");
        assertThat(ChatEvalCase.normalize("**2027-02-11**(목) ~ 2월 17일")).isEqualTo("2/11(목) ~ 2/17");
        assertThat(ChatEvalCase.normalize("1. 5.(화) 오후 6시, 1.15(금) 09:30")).isEqualTo("1/5(화) 18시, 1/15(금) 09:30");
        assertThat(ChatEvalCase.normalize("12,790원, 월 80시간, 3.0/4.5, 041-850-8021"))
                .isEqualTo("12790원, 월 80시간, 3.0/4.5, 041-850-8021");
    }
}
