package com.woopaca.likeknu.service.chat;

import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.core.io.Resource;

import java.nio.charset.StandardCharsets;
import java.time.Clock;

public final class ChatAssistantFactory {

    private ChatAssistantFactory() {
    }

    public static ChatAssistant create(ChatModel chatModel, AnthropicChatOptions.Builder options,
                                       ToolCallingManager toolCallingManager, ChatTools chatTools,
                                       ChatCampusTools campusTools, Resource systemPrompt, int maxToolCalls,
                                       Clock clock) {
        return new ChatAssistant(ChatClient.builder(chatModel)
                .defaultSystem(systemPrompt, StandardCharsets.UTF_8)
                .defaultOptions(options)
                .defaultTools(chatTools, campusTools)
                .defaultAdvisors(new LimitedToolCallingAdvisor(toolCallingManager, maxToolCalls),
                        new EmptyAnswerRetryAdvisor(), new UsageMeterAdvisor())
                .build(), clock);
    }
}
