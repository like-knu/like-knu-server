package com.woopaca.likeknu.job.citybus.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class CityBusSchedulerConfigurationTest {

    @Test
    @DisplayName("시내버스 작업만 따로 실행하고 다른 예약 작업은 기본 스케줄러를 쓴다")
    void separateScheduler() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        TaskSchedulingAutoConfiguration.class, TaskExecutionAutoConfiguration.class))
                .withUserConfiguration(CityBusSchedulerConfiguration.class, Jobs.class)
                .run(context -> {
                    Jobs jobs = context.getBean(Jobs.class);
                    assertThat(jobs.cityBusThread().get(5, TimeUnit.SECONDS)).startsWith("city-bus-");
                    assertThat(jobs.otherThread().get(5, TimeUnit.SECONDS)).startsWith("scheduling-");
                    assertThat(jobs.asyncCityBus().get(5, TimeUnit.SECONDS)).startsWith("city-bus-");
                    assertThat(jobs.asyncOther().get(5, TimeUnit.SECONDS)).startsWith("task-");
                });
    }

    @EnableAsync(proxyTargetClass = true)
    @EnableScheduling
    static class Jobs {

        final CompletableFuture<String> cityBusThread = new CompletableFuture<>();
        final CompletableFuture<String> otherThread = new CompletableFuture<>();

        CompletableFuture<String> cityBusThread() {
            return cityBusThread;
        }

        CompletableFuture<String> otherThread() {
            return otherThread;
        }

        @Async(CityBusSchedulerConfiguration.SCHEDULER)
        CompletableFuture<String> asyncCityBus() {
            return CompletableFuture.completedFuture(Thread.currentThread().getName());
        }

        @Async
        CompletableFuture<String> asyncOther() {
            return CompletableFuture.completedFuture(Thread.currentThread().getName());
        }

        @Scheduled(fixedDelay = 60_000, scheduler = CityBusSchedulerConfiguration.SCHEDULER)
        void cityBus() {
            cityBusThread.complete(Thread.currentThread().getName());
        }

        @Scheduled(fixedDelay = 60_000)
        void other() {
            otherThread.complete(Thread.currentThread().getName());
        }
    }
}
