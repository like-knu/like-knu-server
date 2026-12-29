package com.woopaca.likeknu.service.chat;

import org.springframework.ai.chat.metadata.Usage;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * 질문 하나에 쓴 토큰과 비용을 AI 요청마다 더한다. AI는 요청이 끝날 때만 사용량을 알려 주므로,
 * 도중에 멈춘 요청은 넉넉하게 어림한 값으로 계산한다.
 */
class ChatUsageMeter {

    static final String CONTEXT_KEY = "chatUsageMeter";

    /** 시스템 프롬프트와 도구 설명의 길이. 한글은 한 글자를 한 토큰으로 어림한다. */
    private static final long BASE_INPUT_TOKENS = 5_000;
    private static final long MAX_OUTPUT_TOKENS = 4_096;
    /** AI가 이미지 하나를 읽을 때 쓰는 최대 토큰 */
    private static final long IMAGE_TOKENS = 4_784;
    private static final long IMAGE_INSTRUCTION_TOKENS = 1_000;

    private final ChatPrice price;
    private Total finished = Total.ZERO;
    private Total current = Total.ZERO;
    /** 답변과 나란히 읽는 이미지마다 쓴 양. 답변이 먼저 끝나면 어림한 값이 남는다. */
    private final Map<Object, Total> images = new HashMap<>();
    private boolean closed;

    ChatUsageMeter(ChatPrice price) {
        this.price = price;
    }

    synchronized void start(long promptLength) {
        finished = finished.plus(current);
        current = toTotal(BASE_INPUT_TOKENS + promptLength, MAX_OUTPUT_TOKENS, 0, 0);
    }

    synchronized void report(Usage usage) {
        current = toTotal(usage);
    }

    /** AI가 요청을 받지 않아 비용이 들지 않았다. */
    synchronized void reject() {
        current = Total.ZERO;
    }

    /**
     * 답변이 먼저 끝나도 뒤이어 읽을 이미지의 비용이 빠지지 않게 미리 잡아 둔다.
     *
     * @return 답변이 이미 끝나 비용을 적을 수 없으면 false
     */
    synchronized boolean reserveImages(Collection<?> keys) {
        if (closed) {
            return false;
        }
        keys.forEach(key -> startImage(key, 1));
        return true;
    }

    synchronized boolean isClosed() {
        return closed;
    }

    /** 답변을 끝낼 때 부른다. 그 뒤에 적은 비용은 저장되지 않는다. */
    synchronized Total close() {
        closed = true;
        return total();
    }

    /** @param pieces 긴 이미지를 나눈 조각 수 */
    synchronized void startImage(Object key, int pieces) {
        images.put(key, toTotal(IMAGE_INSTRUCTION_TOKENS + IMAGE_TOKENS * pieces,
                ImageTextReader.MAX_OUTPUT_TOKENS, 0, 0));
    }

    synchronized void reportImage(Object key, Usage usage) {
        images.put(key, toTotal(usage));
    }

    /** AI에 보내지 않았거나 AI가 받지 않아 비용이 들지 않았다. */
    synchronized void rejectImage(Object key) {
        images.remove(key);
    }

    synchronized Total total() {
        return images.values().stream().reduce(finished.plus(current), Total::plus);
    }

    private Total toTotal(Usage usage) {
        long cacheRead = orZero(usage.getCacheReadInputTokens());
        long cacheWrite = orZero(usage.getCacheWriteInputTokens());
        // getPromptTokens()에는 캐시에서 읽고 쓴 토큰도 들어 있다.
        return toTotal(Math.max(0, usage.getPromptTokens() - cacheRead - cacheWrite),
                usage.getCompletionTokens(), cacheRead, cacheWrite);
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
