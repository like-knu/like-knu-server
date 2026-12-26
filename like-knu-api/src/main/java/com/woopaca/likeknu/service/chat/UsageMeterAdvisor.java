package com.woopaca.likeknu.service.chat;

import com.anthropic.errors.AnthropicServiceException;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.metadata.Usage;
import reactor.core.publisher.Flux;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AI에 보내는 요청마다 사용량을 적는다. 다시 보낸 요청까지 세도록 가장 안쪽에 둔다.
 */
class UsageMeterAdvisor implements StreamAdvisor {

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        return Flux.defer(() -> {
            ChatUsageMeter meter = (ChatUsageMeter) request.context().get(ChatUsageMeter.CONTEXT_KEY);
            AtomicBoolean isAccepted = new AtomicBoolean();
            meter.start(lengthOf(request));
            return chain.nextStream(request)
                    .doOnNext(response -> {
                        isAccepted.set(true);
                        report(response, meter);
                    })
                    .doOnError(error -> {
                        if (!isAccepted.get() && error instanceof AnthropicServiceException) {
                            meter.reject();
                        }
                    });
        });
    }

    private static void report(ChatClientResponse response, ChatUsageMeter meter) {
        if (response.chatResponse() == null) {
            return;
        }
        Usage usage = response.chatResponse().getMetadata().getUsage();
        if (usage != null && usage.getTotalTokens() > 0) {
            meter.report(usage);
        }
    }

    private static long lengthOf(ChatClientRequest request) {
        return request.prompt().getInstructions()
                .stream()
                .mapToLong(UsageMeterAdvisor::lengthOf)
                .sum();
    }

    private static long lengthOf(Message message) {
        if (message instanceof ToolResponseMessage toolResponse) {
            return toolResponse.getResponses()
                    .stream()
                    .mapToLong(response -> response.responseData().length())
                    .sum();
        }
        return message.getText() == null ? 0 : message.getText().length();
    }

    @Override
    public String getName() {
        return getClass().getSimpleName();
    }

    @Override
    public int getOrder() {
        return ToolCallingAdvisor.DEFAULT_ORDER + 2;
    }
}
