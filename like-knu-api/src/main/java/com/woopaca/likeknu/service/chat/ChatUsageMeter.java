package com.woopaca.likeknu.service.chat;

import org.springframework.ai.chat.metadata.Usage;

import java.math.BigDecimal;

/**
 * 질문 하나에 쓴 토큰과 비용을 AI 요청마다 더한다. AI는 요청이 끝날 때만 사용량을 알려 주므로,
 * 도중에 멈춘 요청은 넉넉하게 어림한 값으로 계산한다.
 */
class ChatUsageMeter {

    static final String CONTEXT_KEY = "chatUsageMeter";

    /** 시스템 프롬프트와 도구 설명의 길이. 한글은 한 글자를 한 토큰으로 어림한다. */
    private static final long BASE_INPUT_TOKENS = 5_000;
    private static final long MAX_OUTPUT_TOKENS = 4_096;

    private final ChatPrice price;
    private Total finished = Total.ZERO;
    private Total current = Total.ZERO;

    ChatUsageMeter(ChatPrice price) {
        this.price = price;
    }

    synchronized void start(long promptLength) {
        finished = finished.plus(current);
        current = toTotal(BASE_INPUT_TOKENS + promptLength, MAX_OUTPUT_TOKENS, 0, 0);
    }

    synchronized void report(Usage usage) {
        long cacheRead = orZero(usage.getCacheReadInputTokens());
        long cacheWrite = orZero(usage.getCacheWriteInputTokens());
        // getPromptTokens()에는 캐시에서 읽고 쓴 토큰도 들어 있다.
        current = toTotal(Math.max(0, usage.getPromptTokens() - cacheRead - cacheWrite),
                usage.getCompletionTokens(), cacheRead, cacheWrite);
    }

    /** AI가 요청을 받지 않아 비용이 들지 않았다. */
    synchronized void reject() {
        current = Total.ZERO;
    }

    synchronized Total total() {
        return finished.plus(current);
    }

    private Total toTotal(long input, long output, long cacheRead, long cacheWrite) {
        return new Total(input, output, cacheRead, cacheWrite, price.costOf(input, output, cacheRead, cacheWrite));
    }

    private static long orZero(Long tokens) {
        return tokens == null ? 0 : tokens;
    }

    record Total(long inputTokens, long outputTokens, long cacheReadTokens, long cacheWriteTokens, BigDecimal cost) {

        static final Total ZERO = new Total(0, 0, 0, 0, BigDecimal.ZERO);

        private Total plus(Total other) {
            return new Total(inputTokens + other.inputTokens, outputTokens + other.outputTokens,
                    cacheReadTokens + other.cacheReadTokens, cacheWriteTokens + other.cacheWriteTokens,
                    cost.add(other.cost));
        }
    }
}
