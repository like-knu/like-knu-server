package com.woopaca.likeknu.service.chat;

import com.anthropic.models.messages.ToolChoice;
import com.anthropic.models.messages.ToolChoiceNone;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage.ToolResponse;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;

import java.util.ArrayList;
import java.util.List;

/**
 * 한 질문에서 도구 결과가 정해진 수에 이르면 다음 응답부터 도구를 못 쓰게 해, 찾은 내용으로 답하게 한다.
 * ToolCallingManager의 제한은 도구 실행만 막고 AI의 반복 요청은 막지 못해 토큰이 계속 쓰인다.
 */
class LimitedToolCallingAdvisor extends ToolCallingAdvisor {

    /** 도구 결과의 안내대로 더 조회하려던 AI가 답변 없이 끝내지 않게 한다. */
    private static final String NO_MORE_CALLS = "\n\n[더 조회할 수 없다. 다른 공지를 더 읽으라는 안내는 따르지 말고, "
            + "지금까지 찾은 내용으로 바로 답한다. 찾지 못한 것은 확인한 공지에서는 찾지 못했다고 말한다.]";

    private final int maxToolCalls;

    LimitedToolCallingAdvisor(ToolCallingManager toolCallingManager, int maxToolCalls) {
        super(toolCallingManager, DEFAULT_TOOL_EXECUTION_ELIGIBILITY_CHECKER, DEFAULT_ORDER, true);
        this.maxToolCalls = maxToolCalls;
    }

    @Override
    protected ChatClientRequest doBeforeStream(ChatClientRequest request, StreamAdvisorChain chain) {
        List<ToolResponseMessage> toolResponses = findToolResponses(request.prompt().getInstructions());
        int total = countResults(toolResponses);
        if (total < maxToolCalls) {
            return request;
        }
        int lastRound = toolResponses.get(toolResponses.size() - 1).getResponses().size();
        if (total - lastRound >= maxToolCalls) {
            throw new IllegalStateException("도구를 쓸 수 없는 응답에서 AI가 다시 도구를 요청했다.");
        }
        AnthropicChatOptions options = ((AnthropicChatOptions) request.prompt().getOptions())
                .mutate()
                .toolChoice(ToolChoice.ofNone(ToolChoiceNone.builder().build()))
                .build();
        return request.mutate()
                .prompt(new Prompt(withLastNotice(request.prompt().getInstructions()), options))
                .build();
    }

    private static List<Message> withLastNotice(List<Message> messages) {
        List<Message> noticed = new ArrayList<>(messages);
        int last = messages.size() - 1;
        if (messages.get(last) instanceof ToolResponseMessage message) {
            List<ToolResponse> responses = new ArrayList<>(message.getResponses());
            ToolResponse response = responses.remove(responses.size() - 1);
            responses.add(new ToolResponse(response.id(), response.name(), response.responseData() + NO_MORE_CALLS));
            noticed.set(last, ToolResponseMessage.builder()
                    .responses(responses)
                    .metadata(message.getMetadata())
                    .build());
        }
        return noticed;
    }

    private static List<ToolResponseMessage> findToolResponses(List<Message> messages) {
        int lastQuestion = 0;
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i) instanceof UserMessage) {
                lastQuestion = i;
            }
        }
        return messages.subList(lastQuestion, messages.size())
                .stream()
                .filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast)
                .toList();
    }

    private static int countResults(List<ToolResponseMessage> toolResponses) {
        return toolResponses.stream()
                .mapToInt(message -> message.getResponses().size())
                .sum();
    }
}
