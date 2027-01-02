package com.woopaca.likeknu.config;

import com.anthropic.models.messages.OutputConfig;
import com.woopaca.likeknu.service.chat.ChatAssistant;
import com.woopaca.likeknu.service.chat.ChatAssistantFactory;
import com.woopaca.likeknu.service.chat.ChatCampusTools;
import com.woopaca.likeknu.service.chat.ChatTools;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import java.time.Clock;

/**
 * spring.ai.model.chat을 anthropic으로 설정한 환경에서만 챗봇을 켠다.
 */
@Configuration
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "anthropic")
public class ChatConfiguration {

    @Bean
    public ChatAssistant chatAssistant(
            ChatModel chatModel, ToolCallingManager toolCallingManager, ChatTools chatTools,
            ChatCampusTools campusTools,
            @Value("classpath:prompts/chat-system.txt") Resource systemPrompt,
            @Value("${spring.ai.tools.limits.max-total-tool-calls}") int maxToolCalls,
            Clock clock
    ) {
        // effort는 설정 파일로 지정할 수 없어 여기서 정한다.
        // LOW로 낮추면 생각을 더 자주 건너뛰고 '감사 인사이므로 짧게 답한다'처럼 판단한 내용을 답변에 적는 일이 있다.
        AnthropicChatOptions.Builder options = AnthropicChatOptions.builder()
                .thinkingAdaptive()
                .effort(OutputConfig.Effort.MEDIUM);
        return ChatAssistantFactory.create(
                chatModel, options, toolCallingManager, chatTools, campusTools, systemPrompt, maxToolCalls, clock);
    }
}
