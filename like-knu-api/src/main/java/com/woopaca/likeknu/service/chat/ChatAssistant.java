package com.woopaca.likeknu.service.chat;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import reactor.core.publisher.Flux;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 질문과 이전 대화를 AI에 보내고 답변 조각을 받는다. AI 설정이 없는 환경에는 등록되지 않는다.
 */
public class ChatAssistant {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final ChatClient chatClient;

    public ChatAssistant(ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    Flux<ChatResponse> answer(ChatTurn turn, ChatToolSession session, ChatUsageMeter meter) {
        List<Message> messages = new ArrayList<>();
        turn.history().forEach(exchange -> {
            messages.add(new UserMessage(exchange.question()));
            messages.add(new AssistantMessage(exchange.answer()));
        });
        messages.add(new UserMessage(withContext(turn)));

        return chatClient.prompt()
                .messages(messages)
                .toolContext(session.toContext())
                .advisors(advisors -> advisors.param(ChatUsageMeter.CONTEXT_KEY, meter))
                .stream()
                .chatResponse();
    }

    /** 매번 바뀌는 값을 시스템 프롬프트에 넣으면 캐시를 쓸 수 없어 질문 앞에 붙인다. */
    private String withContext(ChatTurn turn) {
        LocalDateTime now = LocalDateTime.now();
        return "[현재: %s %s, 학생 캠퍼스: %s]%n%s".formatted(ChatTools.formatDate(now.toLocalDate()),
                now.format(TIME_FORMAT), turn.campus().getName(), turn.question());
    }
}
