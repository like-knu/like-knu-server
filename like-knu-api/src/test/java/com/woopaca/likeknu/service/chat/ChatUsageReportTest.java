package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.entity.ChatOpenPercent;
import com.woopaca.likeknu.entity.ChatUsage;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import com.woopaca.likeknu.repository.ChatOpenPercentRepository;
import com.woopaca.likeknu.repository.ChatUsageRepository;
import com.woopaca.likeknu.service.chat.ChatUsageReport.Day;
import com.woopaca.likeknu.service.chat.ChatUsageReport.Report;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class ChatUsageReportTest {

    private static final LocalDate TODAY = LocalDate.now();
    private static final String OPERATOR = "operator";

    @Autowired
    private ChatUsageRepository usageRepository;
    @Autowired
    private ChatMessageRepository messageRepository;
    @Autowired
    private ChatOpenPercentRepository openPercentRepository;

    private long messageId;

    @DisplayName("날짜마다 질문, 실패, 기기, 횟수를 모두 쓴 기기, 비용을 센다")
    @Test
    void should_countByDay() {
        save("a", ChatMessageStatus.COMPLETED, "0.01", at(0));
        save("a", ChatMessageStatus.STOPPED, "0.02", at(0));
        save("b", ChatMessageStatus.COMPLETED, "0.03", at(0));
        save("b", ChatMessageStatus.FAILED, "0.04", at(0));
        save(OPERATOR, ChatMessageStatus.COMPLETED, "0", at(1));
        save(OPERATOR, ChatMessageStatus.COMPLETED, "0", at(1));
        save("a", ChatMessageStatus.COMPLETED, "0.5", at(13));
        save("a", ChatMessageStatus.COMPLETED, "7", at(14));

        Report report = report(10);

        assertThat(report.days()).hasSize(14);
        Day today = report.days().get(0);
        assertThat(today.date()).isEqualTo(TODAY);
        assertThat(today.usage().questions()).isEqualTo(4);
        assertThat(today.usage().failed()).isEqualTo(1);
        assertThat(today.usage().failedPercentText()).isEqualTo("25.0%");
        assertThat(today.devices()).isEqualTo(2);
        assertThat(today.limitedDevices()).isEqualTo(1);
        assertThat(today.usage().costText()).isEqualTo("$0.10");
        assertThat(report.todayCostText()).isEqualTo("$0.10");
        assertThat(report.days().get(1).devices()).isEqualTo(1);
        assertThat(report.days().get(1).limitedDevices()).isZero();
        assertThat(report.days().get(2).usage().failedPercentText()).isEqualTo("-");
        assertThat(report.days().get(13).usage().costText()).isEqualTo("$0.50");
        assertThat(report.period().usage().questions()).isEqualTo(7);
    }

    @DisplayName("비율을 바꾼 뒤의 질문만 세고, 가장 많이 쓴 날로 모두에게 열었을 때의 비용을 어림한다")
    @Test
    void should_summarizeAfterPercentChange() {
        openPercentRepository.save(new ChatOpenPercent(10, at(3)));
        save("a", ChatMessageStatus.COMPLETED, "5", at(4));
        save("a", ChatMessageStatus.COMPLETED, "0.6", at(2));
        save("a", ChatMessageStatus.COMPLETED, "0.6", at(2));
        save("a", ChatMessageStatus.COMPLETED, "0.3", at(1));

        Report report = report(10);

        assertThat(report.period().usage().questions()).isEqualTo(3);
        assertThat(report.period().usage().costPerQuestionText()).isEqualTo("$0.5000");
        assertThat(report.period().fullyOpenDailyCostText()).isEqualTo("$12.00");
        assertThat(report.isExpectedToExceedBudget()).isTrue();
        assertThat(report(20).isExpectedToExceedBudget()).isFalse();
    }

    @DisplayName("답변을 만드는 중인 질문은 실패 비율에 넣지 않고, 닫혀 있거나 모두에게 열었으면 비용을 어림하지 않는다")
    @Test
    void should_ignoreInProgress() {
        openPercentRepository.save(new ChatOpenPercent(0, at(3)));
        usageRepository.save(new ChatUsage(++messageId, "a", "model", new BigDecimal("0.001"), at(0)));
        save("a", ChatMessageStatus.FAILED, "0", at(0));

        Report report = report(10);

        assertThat(report.period().usage().questions()).isEqualTo(2);
        assertThat(report.period().usage().failedPercentText()).isEqualTo("100.0%");
        assertThat(report.todayCostText()).isEqualTo("$0.01 미만");
        assertThat(report.period().fullyOpenDailyCost()).isNull();
        openPercentRepository.save(new ChatOpenPercent(100, at(3)));
        assertThat(report(10).period().fullyOpenDailyCost()).isNull();
    }

    private static LocalDateTime at(int daysAgo) {
        return TODAY.minusDays(daysAgo).atStartOfDay();
    }

    private void save(String deviceId, ChatMessageStatus status, String cost, LocalDateTime createdAt) {
        ChatUsage usage = new ChatUsage(++messageId, deviceId, "model", BigDecimal.ONE, createdAt);
        usage.finish(status, 1, 1, 0, 0, new BigDecimal(cost));
        usageRepository.save(usage);
    }

    private Report report(int dailyBudget) {
        ChatProperties properties = new ChatProperties(Duration.ofSeconds(60), 2, 20, 200,
                BigDecimal.valueOf(dailyBudget), BigDecimal.valueOf(100), 1, 0, Set.of(OPERATOR));
        return new ChatUsageReport(usageRepository, messageRepository,
                new ChatRollout(openPercentRepository, properties), properties).create();
    }
}
