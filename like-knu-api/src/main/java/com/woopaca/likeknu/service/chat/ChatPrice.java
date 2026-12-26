package com.woopaca.likeknu.service.chat;

import java.math.BigDecimal;

/**
 * 모델의 100만 토큰당 요금(달러). 모델을 바꾸면 요금도 추가해야 예산 상한이 맞는다.
 */
enum ChatPrice {

    CLAUDE_HAIKU_5_5("claude-haiku-5-5", "0.10", "0.50", "0.01", "0.125", 100_000, 5);

    private final String model;
    private final BigDecimal input;
    private final BigDecimal output;
    private final BigDecimal cacheRead;
    private final BigDecimal cacheWrite;
    /** 한 요청의 입력이 이보다 길면 모든 요금이 longMultiplier배가 된다. */
    private final long longPromptTokens;
    private final BigDecimal longMultiplier;

    ChatPrice(String model, String input, String output, String cacheRead, String cacheWrite,
              long longPromptTokens, int longMultiplier) {
        this.model = model;
        this.input = new BigDecimal(input);
        this.output = new BigDecimal(output);
        this.cacheRead = new BigDecimal(cacheRead);
        this.cacheWrite = new BigDecimal(cacheWrite);
        this.longPromptTokens = longPromptTokens;
        this.longMultiplier = BigDecimal.valueOf(longMultiplier);
    }

    static ChatPrice of(String model) {
        for (ChatPrice price : values()) {
            if (price.model.equals(model)) {
                return price;
            }
        }
        throw new IllegalArgumentException("요금을 모르는 모델이라 예산을 계산할 수 없다. ChatPrice에 추가한다: " + model);
    }

    String model() {
        return model;
    }

    /** 요청 하나의 비용. 입력 길이에 따라 요금이 달라져 여러 요청을 합쳐 계산하면 안 된다. */
    BigDecimal costOf(long inputTokens, long outputTokens, long cacheReadTokens, long cacheWriteTokens) {
        BigDecimal cost = input.multiply(BigDecimal.valueOf(inputTokens))
                .add(output.multiply(BigDecimal.valueOf(outputTokens)))
                .add(cacheRead.multiply(BigDecimal.valueOf(cacheReadTokens)))
                .add(cacheWrite.multiply(BigDecimal.valueOf(cacheWriteTokens)))
                .movePointLeft(6);
        return inputTokens + cacheReadTokens + cacheWriteTokens > longPromptTokens
                ? cost.multiply(longMultiplier) : cost;
    }
}
