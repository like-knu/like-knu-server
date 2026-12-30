package com.woopaca.likeknu.service.chat;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Set;

/**
 * @param dailyQuestions 기기마다 하루에 답변을 받을 수 있는 횟수
 * @param maxConcurrent 서버가 동시에 만드는 답변 수
 * @param hourlyQuestionsPerIp 한 IP에서 한 시간에 보낼 수 있는 질문 수. 교내 와이파이는 여럿이 함께 쓴다.
 * @param dailyBudget 하루 비용 상한(달러)
 * @param monthlyBudget 한 달 비용 상한(달러)
 * @param budgetStartDay 한 달 예산이 새로 시작하는 날. 그날이 없는 달은 마지막 날에 시작한다.
 * @param openPercent 챗봇을 열 기기의 비율. 어드민에서 바꾼 적이 없을 때만 쓴다.
 * @param openDevices 운영자 기기의 ID. 비율과 관계없이 챗봇을 열고 하루 횟수를 제한하지 않는다.
 */
@ConfigurationProperties("chat")
public record ChatProperties(Duration answerTimeout, int dailyQuestions, int maxConcurrent, int hourlyQuestionsPerIp,
                             BigDecimal dailyBudget, BigDecimal monthlyBudget, int budgetStartDay,
                             int openPercent, @DefaultValue Set<String> openDevices) {

    public ChatProperties {
        if (budgetStartDay < 1 || budgetStartDay > 31) {
            throw new IllegalArgumentException("chat.budget-start-day는 1부터 31까지 넣을 수 있다.");
        }
        if (openPercent < 0 || openPercent > 100) {
            throw new IllegalArgumentException("chat.open-percent는 0부터 100까지 넣을 수 있다.");
        }
    }
}
