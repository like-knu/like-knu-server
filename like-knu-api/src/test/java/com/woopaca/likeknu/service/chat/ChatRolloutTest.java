package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.entity.ChatOpenPercent;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.ChatOpenPercentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatRolloutTest {

    private static final List<String> DEVICES = IntStream.range(0, 10_000)
            .mapToObj(number -> String.format("00000000-0000-4000-8000-%012d", number))
            .toList();

    @EnableConfigurationProperties(ChatProperties.class)
    static class Configuration {
    }

    private final ChatOpenPercentRepository repository = mock(ChatOpenPercentRepository.class);

    @DisplayName("정한 비율만큼의 기기에 열고, 비율을 올려도 먼저 열린 기기는 닫히지 않는다")
    @Test
    void should_openByPercent() {
        ChatRollout rollout = rolloutOf(0, "");
        List<String> five = openDevices(rollout, 5);
        List<String> twenty = openDevices(rollout, 20);

        assertThat(five.size()).isCloseTo(500, within(100));
        assertThat(twenty.size()).isCloseTo(2000, within(200));
        assertThat(twenty).containsAll(five);
        assertThat(openDevices(rollout, 0)).isEmpty();
        assertThat(openDevices(rollout, 100)).hasSameSizeAs(DEVICES);
    }

    @DisplayName("어드민에서 정한 비율이 설정보다 먼저이고, 0이어도 따로 등록한 기기에는 연다")
    @Test
    void should_preferAdminPercent() {
        ChatRollout rollout = rolloutOf(100, "my-device, second-device");
        assertThat(rollout.isOpenTo("other-device")).isTrue();

        when(repository.findFirstByOrderByIdDesc()).thenReturn(Optional.of(percentOf(0)));
        assertThat(rollout.isOpenTo("other-device")).isFalse();
        assertThat(rollout.isOpenTo(null)).isFalse();
        assertThat(rollout.isOpenTo("my-device")).isTrue();
        assertThat(rollout.isOpenTo("second-device")).isTrue();
    }

    @DisplayName("0부터 100까지만 저장하고, 같은 값이면 기록을 쌓지 않는다")
    @Test
    void should_validatePercent() {
        ChatRollout rollout = rolloutOf(5, "");

        assertThatThrownBy(() -> rollout.changePercent(-1)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> rollout.changePercent(101)).isInstanceOf(BusinessException.class);
        rollout.changePercent(5);
        verify(repository, never()).save(any());
        rollout.changePercent(20);
        verify(repository).save(any());
    }

    @DisplayName("운영 서버는 어드민에서 비율을 정하기 전에는 아무에게도 열지 않는다")
    @Test
    void should_beClosedByDefaultInProduction() throws IOException {
        assertThat(new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml")))
                .filteredOn(source -> "prod".equals(source.getProperty("spring.config.activate.on-profile")))
                .singleElement()
                .satisfies(source -> assertThat(source.getProperty("chat.open-percent")).hasToString("0"));
    }

    private List<String> openDevices(ChatRollout rollout, int percent) {
        when(repository.findFirstByOrderByIdDesc()).thenReturn(Optional.of(percentOf(percent)));
        return DEVICES.stream().filter(rollout::isOpenTo).toList();
    }

    private static ChatOpenPercent percentOf(int percent) {
        return new ChatOpenPercent(percent, LocalDateTime.now());
    }

    /** 쉼표로 나눈 기기 ID를 읽는 것까지 확인하려고 설정으로 만든다. */
    private ChatRollout rolloutOf(int percent, String devices) {
        ChatProperties[] properties = new ChatProperties[1];
        new ApplicationContextRunner().withUserConfiguration(Configuration.class)
                .withPropertyValues("chat.answer-timeout=60s", "chat.max-concurrent=1", "chat.budget-start-day=1",
                        "chat.open-percent=" + percent, "chat.open-devices=" + devices)
                .run(context -> properties[0] = context.getBean(ChatProperties.class));
        return new ChatRollout(repository, properties[0]);
    }
}
