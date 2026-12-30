package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.entity.ChatOpenPercent;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import com.woopaca.likeknu.repository.ChatUsageRepository;
import com.woopaca.likeknu.repository.ChatUsageRepository.DailyDevices;
import com.woopaca.likeknu.repository.ChatUsageRepository.DailyTotal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 공개 비율을 올려도 되는지 판단할 수 있도록 질문 수, 실패한 답변, 비용을 모은다.
 */
@Component
@RequiredArgsConstructor
public class ChatUsageReport {

    private static final int DAYS = 14;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("M. d.(E)", Locale.KOREAN);

    private final ChatUsageRepository usageRepository;
    private final ChatMessageRepository messageRepository;
    private final ChatRollout rollout;
    private final ChatProperties properties;

    @Transactional(readOnly = true)
    public Report create() {
        LocalDate today = LocalDate.now();
        LocalDate monthStart = ChatBudget.monthStart(today, properties.budgetStartDay());
        return new Report(
                usageRepository.sumCostFrom(today.atStartOfDay()), properties.dailyBudget(),
                usageRepository.sumCostFrom(monthStart.atStartOfDay()), properties.monthlyBudget(), monthStart,
                properties.dailyQuestions(), summarizeCurrentPercent(today), findDays(today));
    }

    /** 비율을 바꾼 적이 없으면 표와 같은 기간을 본다. */
    private Period summarizeCurrentPercent(LocalDate today) {
        LocalDateTime changedAt = rollout.findRecentChanges().stream()
                .findFirst()
                .map(ChatOpenPercent::getCreatedAt)
                .orElse(null);
        LocalDateTime from = changedAt == null ? firstDay(today).atStartOfDay() : changedAt;
        List<DailyTotal> totals = usageRepository.findDailyTotals(from);
        return new Period(changedAt, Usage.of(totals),
                messageRepository.countByFeedbackAndCreatedAtGreaterThanEqual(ChatFeedback.BAD, from),
                estimateFullyOpenDailyCost(totals));
    }

    /**
     * 가장 많이 쓴 날의 비용으로 모두에게 열었을 때의 하루 비용을 어림한다.
     *
     * @return 아직 쓴 비용이 없거나, 아무에게도 열지 않았거나, 이미 모두에게 열었으면 null
     */
    private BigDecimal estimateFullyOpenDailyCost(List<DailyTotal> totals) {
        int percent = rollout.getPercent();
        if (percent == 0 || percent == 100) {
            return null;
        }
        return totals.stream()
                .collect(Collectors.groupingBy(DailyTotal::getDay,
                        Collectors.reducing(BigDecimal.ZERO, DailyTotal::getCost, BigDecimal::add)))
                .values().stream()
                .max(BigDecimal::compareTo)
                .map(cost -> cost.multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(percent), 8, RoundingMode.HALF_UP))
                .orElse(null);
    }

    private List<Day> findDays(LocalDate today) {
        LocalDateTime from = firstDay(today).atStartOfDay();
        Map<LocalDate, List<DailyTotal>> totals = usageRepository.findDailyTotals(from).stream()
                .collect(Collectors.groupingBy(DailyTotal::getDay));
        Map<LocalDate, DailyDevices> devices = usageRepository
                .findDailyDevices(from, properties.dailyQuestions(), properties.openDevices()).stream()
                .collect(Collectors.toMap(DailyDevices::getDay, Function.identity()));
        return IntStream.range(0, DAYS)
                .mapToObj(today::minusDays)
                .map(date -> {
                    DailyDevices device = devices.get(date);
                    return new Day(date, Usage.of(totals.getOrDefault(date, List.of())),
                            device == null ? 0 : device.getDevices(),
                            device == null ? 0 : device.getLimitedDevices());
                })
                .toList();
    }

    private static LocalDate firstDay(LocalDate today) {
        return today.minusDays(DAYS - 1);
    }

    private static String formatCost(BigDecimal cost) {
        if (cost.signum() > 0 && cost.compareTo(new BigDecimal("0.01")) < 0) {
            return "$0.01 미만";
        }
        return "$" + cost.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** @param monthStart 이번 달 예산이 시작한 날 */
    public record Report(BigDecimal todayCost, BigDecimal dailyBudget, BigDecimal monthCost, BigDecimal monthlyBudget,
                         LocalDate monthStart, int dailyQuestions, Period period, List<Day> days) {

        public String todayCostText() {
            return formatCost(todayCost);
        }

        public String monthCostText() {
            return formatCost(monthCost);
        }

        public boolean isExpectedToExceedBudget() {
            return period.fullyOpenDailyCost() != null && period.fullyOpenDailyCost().compareTo(dailyBudget) >= 0;
        }
    }

    /**
     * @param changedAt 지금 비율로 바꾼 때. 바꾼 적이 없으면 null
     * @param fullyOpenDailyCost 모두에게 열었을 때 예상하는 하루 비용. 어림할 수 없으면 null
     */
    public record Period(LocalDateTime changedAt, Usage usage, long badAnswers, BigDecimal fullyOpenDailyCost) {

        public String fullyOpenDailyCostText() {
            return formatCost(fullyOpenDailyCost);
        }
    }

    /** @param limitedDevices 하루 질문 횟수를 모두 쓴 기기 수. 횟수를 제한하지 않는 기기는 뺀다. */
    public record Day(LocalDate date, Usage usage, long devices, long limitedDevices) {

        public String dateText() {
            return DATE_FORMAT.format(date);
        }
    }

    /** @param questions 답변을 만드는 중인 질문도 센다. */
    public record Usage(long questions, long finished, long failed, BigDecimal cost) {

        static Usage of(List<DailyTotal> totals) {
            return new Usage(count(totals, ChatMessageStatus.values()),
                    count(totals, ChatMessageStatus.COMPLETED, ChatMessageStatus.STOPPED, ChatMessageStatus.FAILED),
                    count(totals, ChatMessageStatus.FAILED),
                    totals.stream().map(DailyTotal::getCost).reduce(BigDecimal.ZERO, BigDecimal::add));
        }

        private static long count(List<DailyTotal> totals, ChatMessageStatus... statuses) {
            return totals.stream()
                    .filter(total -> List.of(statuses).contains(total.getStatus()))
                    .mapToLong(DailyTotal::getQuestions)
                    .sum();
        }

        public String failedPercentText() {
            return finished == 0 ? "-" : BigDecimal.valueOf(failed * 100)
                    .divide(BigDecimal.valueOf(finished), 1, RoundingMode.HALF_UP).toPlainString() + "%";
        }

        public String costText() {
            return formatCost(cost);
        }

        public String costPerQuestionText() {
            return questions == 0 ? "-" : "$" + cost
                    .divide(BigDecimal.valueOf(questions), 4, RoundingMode.HALF_UP).toPlainString();
        }
    }
}
