package com.woopaca.likeknu.service.chat;

import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.ChatUsageRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.metadata.DefaultUsage;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ChatBudgetTest {

    private final ChatUsageRepository usageRepository = mock(ChatUsageRepository.class);
    private final SlackClient slackClient = mock(SlackClient.class);
    private final ChatProperties properties = new ChatProperties(Duration.ofSeconds(60), 10, 20, 2,
            new BigDecimal("10"), new BigDecimal("1000"), 1, 100, Set.of());
    private final ChatBudget budget = new ChatBudget(usageRepository, slackClient, properties);

    @DisplayName("하루 상한에 이르면 닫고, 50%, 80%, 100%를 넘을 때 한 번씩만 알린다")
    @Test
    void should_closeAndAlert() {
        for (String spent : new String[]{"4.99", "5", "6", "9.5", "9.99", "10", "11"}) {
            when(usageRepository.sumCostFrom(any())).thenReturn(new BigDecimal(spent));
            assertThat(budget.isAvailable()).isEqualTo(new BigDecimal(spent).compareTo(BigDecimal.TEN) < 0);
            budget.alertIfNeeded();
        }
        verify(slackClient).sendMessageAsync(contains("50%"), any());
        verify(slackClient).sendMessageAsync(contains("80%"), any());
        verify(slackClient).sendMessageAsync(contains("100%"), any());
        verifyNoMoreInteractions(slackClient);
    }

    @DisplayName("한 달 예산은 정한 날부터 세고, 그날이 없는 달은 마지막 날부터 센다")
    @ParameterizedTest
    @CsvSource({"2026-12-26, 1, 2026-12-01", "2026-12-26, 26, 2026-12-26", "2026-12-26, 27, 2026-11-27",
            "2027-02-27, 31, 2027-01-31", "2027-02-28, 31, 2027-02-28", "2027-01-05, 20, 2026-12-20"})
    void should_findMonthStart(LocalDate today, int startDay, LocalDate expected) {
        assertThat(ChatBudget.monthStart(today, startDay)).isEqualTo(expected);
    }

    @DisplayName("크레딧이 부족하거나 키를 쓸 수 없으면 닫고 한 번만 알린다. 일시적인 오류로는 닫지 않는다")
    @Test
    void should_suspend_when_accountIsUnusable() {
        when(usageRepository.sumCostFrom(any())).thenReturn(BigDecimal.ZERO);
        assertThat(budget.suspendIfAccountError(RateLimitException.builder()
                .headers(Headers.builder().build()).body(body("rate limited")).build())).isFalse();
        assertThat(budget.suspendIfAccountError(badRequest("messages: invalid"))).isFalse();
        assertThat(budget.isAvailable()).isTrue();

        assertThat(budget.suspendIfAccountError(new IllegalStateException(
                badRequest("Your credit balance is too low to access the Anthropic API")))).isTrue();
        assertThat(budget.suspendIfAccountError(UnauthorizedException.builder()
                .headers(Headers.builder().build()).body(body("invalid x-api-key")).build())).isTrue();
        assertThat(budget.isAvailable()).isFalse();
        verify(slackClient, times(1)).sendMessageAsync(any(), any());
    }

    @DisplayName("요청마다 캐시와 긴 입력의 요금을 나눠 계산하고, 끝나지 않은 요청은 어림해 더한다")
    @Test
    void should_calculateCost() {
        ChatUsageMeter meter = new ChatUsageMeter(ChatPrice.of("claude-haiku-5-5"));
        meter.start(100);
        meter.report(new DefaultUsage(10_000, 1_000, 11_000, null, 6_000L, 2_000L));
        assertThat(meter.total().inputTokens()).isEqualTo(2_000);
        // 2,000 × $0.10 + 1,000 × $0.50 + 6,000 × $0.01 + 2,000 × $0.125, 100만 토큰당
        assertThat(meter.total().cost()).isEqualByComparingTo("0.00101");

        meter.start(100);
        meter.reject();
        assertThat(meter.total().cost()).isEqualByComparingTo("0.00101");

        meter.start(100);
        meter.report(new DefaultUsage(200_000, 0, 200_000));
        assertThat(meter.total().cost()).isEqualByComparingTo("0.10101");

        meter.start(100);
        assertThat(meter.total().cost()).isGreaterThan(new BigDecimal("0.10101"));
        assertThatThrownBy(() -> ChatPrice.of("claude-unknown")).isInstanceOf(IllegalArgumentException.class);
    }

    @DisplayName("IP마다 따로 세고 정한 횟수를 넘으면 막는다")
    @Test
    void should_limitByIp() {
        ChatIpLimiter limiter = new ChatIpLimiter(properties);
        limiter.record("192.0.2.1");
        assertThat(limiter.isExceeded("192.0.2.1")).isFalse();
        limiter.record("192.0.2.1");
        assertThat(limiter.isExceeded("192.0.2.1")).isTrue();
        assertThat(limiter.isExceeded("192.0.2.2")).isFalse();
    }

    private static BadRequestException badRequest(String message) {
        return BadRequestException.builder().headers(Headers.builder().build()).body(body(message)).build();
    }

    private static JsonValue body(String message) {
        return JsonValue.from(Map.of("type", "error",
                "error", Map.of("type", "invalid_request_error", "message", message)));
    }
}
