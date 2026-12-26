package com.woopaca.likeknu.service.chat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ChatProperties.class)
class ChatLimitConfiguration {

    /** 요금을 모르는 모델로 바꾸면 상한이 틀어지지 않게 서버가 켜지지 않는다. */
    @Bean
    ChatPrice chatPrice(@Value("${spring.ai.anthropic.chat.model}") String model) {
        return ChatPrice.of(model);
    }
}
