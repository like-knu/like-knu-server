package com.woopaca.likeknu.service.chat;

import com.anthropic.errors.AnthropicServiceException;
import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.ChatUsageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 하루와 한 달의 비용 상한을 지킨다. 상한에 이르거나 AI 계정을 쓸 수 없으면 챗봇을 닫는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ChatBudget {

    private static final int[] ALERT_PERCENTS = {100, 80, 50};
    /** 크레딧을 채우거나 키를 고치면 서버를 다시 켜지 않아도 열리도록, 이 시간이 지나면 다시 시도한다. */
    private static final Duration SUSPENSION = Duration.ofMinutes(10);
    /** 인증 실패, 결제 문제, 권한 없음 */
    private static final Set<Integer> ACCOUNT_ERROR_CODES = Set.of(401, 402, 403);

    private final ChatUsageRepository usageRepository;
    private final SlackClient slackClient;
    private final ChatProperties properties;

    /** 기간마다 이미 알린 비율. 서버를 다시 켜면 한 번 더 알릴 수 있다. */
    private final Map<String, Alerted> alerted = new HashMap<>();
    private volatile Instant suspendedUntil = Instant.MIN;
    private boolean isSuspensionAlerted;

    boolean isAvailable() {
        LocalDate today = LocalDate.now();
        return !Instant.now().isBefore(suspendedUntil)
                && spentFrom(today).compareTo(properties.dailyBudget()) < 0
                && spentFrom(monthStart(today, properties.budgetStartDay())).compareTo(properties.monthlyBudget()) < 0;
    }

    /** 답변을 끝낼 때마다 불러, 비용이 상한의 50%, 80%, 100%를 넘으면 한 번씩 알린다. */
    void alertIfNeeded() {
        LocalDate today = LocalDate.now();
        alertIfNeeded("하루", today, properties.dailyBudget());
        alertIfNeeded("한 달", monthStart(today, properties.budgetStartDay()), properties.monthlyBudget());
    }

    /**
     * 크레딧이 없거나 키가 막혀 다시 시도해도 실패할 오류면 챗봇을 잠시 닫는다.
     *
     * @return 닫았는지 여부
     */
    synchronized boolean suspendIfAccountError(Throwable error) {
        if (!isAccountError(error)) {
            return false;
        }
        suspendedUntil = Instant.now().plus(SUSPENSION);
        if (!isSuspensionAlerted) {
            isSuspensionAlerted = true;
            slackClient.sendMessageAsync("🚨 *챗봇을 잠시 닫았어요.* AI 크레딧이 부족하거나 API 키를 쓸 수 없어요. "
                    + "Console의 결제와 키 상태를 확인해 주세요. " + SUSPENSION.toMinutes() + "분마다 다시 시도해요.",
                    SlackChannels.ERROR);
        }
        return true;
    }

    synchronized void resume() {
        isSuspensionAlerted = false;
    }

    static LocalDate monthStart(LocalDate today, int startDay) {
        LocalDate start = startOf(YearMonth.from(today), startDay);
        return start.isAfter(today) ? startOf(YearMonth.from(today).minusMonths(1), startDay) : start;
    }

    private static LocalDate startOf(YearMonth month, int startDay) {
        return month.atDay(Math.min(startDay, month.lengthOfMonth()));
    }

    private static boolean isAccountError(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof AnthropicServiceException exception) {
                String message = String.valueOf(exception.getMessage()).toLowerCase();
                // 크레딧이나 지출 한도가 모자라면 일반적인 잘못된 요청과 같은 400으로 온다.
                return ACCOUNT_ERROR_CODES.contains(exception.statusCode()) || exception.statusCode() == 400
                        && (message.contains("credit balance") || message.contains("usage limit"));
            }
        }
        return false;
    }

    private synchronized void alertIfNeeded(String period, LocalDate start, BigDecimal limit) {
        BigDecimal spent = spentFrom(start);
        for (int percent : ALERT_PERCENTS) {
            if (spent.movePointRight(2).compareTo(limit.multiply(BigDecimal.valueOf(percent))) < 0) {
                continue;
            }
            Alerted last = alerted.get(period);
            if (last != null && last.start().equals(start) && last.percent() >= percent) {
                return;
            }
            alerted.put(period, new Alerted(start, percent));
            slackClient.sendMessageAsync("💸 *챗봇의 %s 비용이 상한의 %d%%를 넘었어요.* $%s / $%s%s".formatted(
                    period, percent, spent.setScale(2, RoundingMode.HALF_UP), limit.toPlainString(),
                    percent == 100 ? "\n새 기간이 시작될 때까지 챗봇을 닫아요." : ""), SlackChannels.ERROR);
            return;
        }
    }

    private BigDecimal spentFrom(LocalDate start) {
        return usageRepository.sumCostFrom(start.atStartOfDay());
    }

    private record Alerted(LocalDate start, int percent) {
    }
}
