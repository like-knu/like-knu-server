package com.woopaca.likeknu.job.citybus.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 버스 정보를 받는 곳이 느려져도 푸시 알림 같은 다른 예약 작업이 늦어지지 않도록 스레드를 나눈다.
 */
@Configuration
public class CityBusSchedulerConfiguration {

    static final String SCHEDULER = "cityBusScheduler";
    static final String ZONE = "Asia/Seoul";

    /** 기본 스케줄러를 대신하지 않도록 이름으로만 쓰게 한다. */
    @Bean(name = SCHEDULER, defaultCandidate = false)
    public ThreadPoolTaskScheduler cityBusScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("city-bus-");
        return scheduler;
    }
}
