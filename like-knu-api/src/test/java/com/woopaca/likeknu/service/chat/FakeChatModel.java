package com.woopaca.likeknu.service.chat;

import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/** 실제 AI를 부르지 않고 정해진 답변을 돌려준다. */
class FakeChatModel implements ChatModel {

    final List<Prompt> prompts = new CopyOnWriteArrayList<>();
    private volatile IntFunction<Flux<ChatResponse>> script;

    /** @param script 몇 번째 호출인지(0부터) 받아 그때의 답변을 만든다 */
    void answerWith(IntFunction<Flux<ChatResponse>> script) {
        prompts.clear();
        this.script = script;
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        prompts.add(prompt);
        return script.apply(prompts.size() - 1);
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ChatOptions getOptions() {
        return AnthropicChatOptions.builder().model("fake").maxTokens(100).build();
    }

    static ChatResponse text(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    static ChatResponse end(String finishReason) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(""),
                ChatGenerationMetadata.builder().finishReason(finishReason).build())));
    }

    /** 실제 AI처럼 요청의 마지막 조각에 사용량을 담는다. */
    static ChatResponse end(int promptTokens, int completionTokens) {
        return ChatResponse.builder().from(end("end_turn"))
                .metadata(ChatResponseMetadata.builder()
                        .usage(new DefaultUsage(promptTokens, completionTokens)).build())
                .build();
    }

    static Flux<ChatResponse> toolCalls(int round, int count, String name, String arguments) {
        List<ToolCall> calls = IntStream.range(0, count)
                .mapToObj(i -> new ToolCall("call-" + round + "-" + i, "function", name, arguments))
                .toList();
        return Flux.just(new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").properties(Map.of()).toolCalls(calls).build(),
                ChatGenerationMetadata.builder().finishReason("tool_use").build()))));
    }
}
