package com.woopaca.likeknu.service.chat;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AI가 글도 도구 요청도 없이 끝내면 한 번만 다시 요청한다. 도구를 더 쓸 수 없을 때 가끔 이렇게 끝난다.
 */
class EmptyAnswerRetryAdvisor implements StreamAdvisor {

    private static final String REQUEST_ANSWER = "지금까지 조회한 내용으로 위 질문에 대한 답변을 작성한다.";

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        return Flux.defer(() -> {
            AtomicBoolean isAnswered = new AtomicBoolean();
            Flux<ChatClientResponse> retry = Flux.defer(() -> isAnswered.get()
                    ? Flux.empty() : chain.copy(this).nextStream(withAnswerRequest(request)));
            return chain.copy(this)
                    .nextStream(request)
                    .doOnNext(response -> {
                        if (isAnswer(response.chatResponse())) {
                            isAnswered.set(true);
                        }
                    })
                    .concatWith(retry);
        });
    }

    /** 거절은 다시 요청해도 같으므로 답변으로 본다. */
    private static boolean isAnswer(ChatResponse response) {
        if (response == null || response.getResult() == null) {
            return false;
        }
        return response.hasToolCalls()
                || StringUtils.hasText(response.getResult().getOutput().getText())
                || response.getResult().getMetadata().getFinishReasonCategory() == FinishReasonCategory.FILTERED;
    }

    private static ChatClientRequest withAnswerRequest(ChatClientRequest request) {
        List<Message> messages = new ArrayList<>(request.prompt().getInstructions());
        messages.add(new UserMessage(REQUEST_ANSWER));
        return request.mutate()
                .prompt(new Prompt(messages, request.prompt().getOptions()))
                .build();
    }

    @Override
    public String getName() {
        return getClass().getSimpleName();
    }

    /** 도구를 쓴 뒤의 요청마다 확인하도록 도구 처리보다 안쪽에 둔다. */
    @Override
    public int getOrder() {
        return ToolCallingAdvisor.DEFAULT_ORDER + 1;
    }
}
