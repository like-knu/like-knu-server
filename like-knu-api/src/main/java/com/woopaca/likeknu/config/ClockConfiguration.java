package com.woopaca.likeknu.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 챗봇 답변 평가에서 오늘 날짜를 고정할 수 있게 시계를 주입한다.
 */
@Configuration
public class ClockConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
