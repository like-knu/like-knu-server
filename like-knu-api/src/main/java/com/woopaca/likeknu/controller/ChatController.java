package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.config.ClientAddress;
import com.woopaca.likeknu.controller.dto.base.ResponseDto;
import com.woopaca.likeknu.controller.dto.chat.ChatConversationResponse;
import com.woopaca.likeknu.controller.dto.chat.ChatFeedbackRequest;
import com.woopaca.likeknu.controller.dto.chat.ChatQuestionRequest;
import com.woopaca.likeknu.controller.dto.chat.ChatStatusResponse;
import com.woopaca.likeknu.service.chat.ChatEvent;
import com.woopaca.likeknu.service.chat.ChatService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;

@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

    /** 답변이 없는 동안에도 연결이 끊기지 않고, 앱이 떠난 것을 서버가 알 수 있게 빈 신호를 보낸다. */
    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(10);
    private static final ServerSentEvent<ChatEvent> HEARTBEAT =
            ServerSentEvent.<ChatEvent>builder().comment("").build();
    private static final ServerSentEvent<ChatEvent> END = ServerSentEvent.<ChatEvent>builder().build();

    private final ChatService chatService;

    @PostMapping("/messages")
    public ResponseEntity<Flux<ServerSentEvent<ChatEvent>>> ask(
            @RequestBody ChatQuestionRequest request,
            @RequestHeader(name = "Device-Id", required = false) String deviceId,
            HttpServletRequest httpRequest
    ) {
        Flux<ServerSentEvent<ChatEvent>> events = chatService
                .ask(deviceId, ClientAddress.of(httpRequest), request.conversationId(), request.content(),
                        request.announcementId())
                .map(event -> ServerSentEvent.<ChatEvent>builder(event).event(event.name()).build());
        Flux<ServerSentEvent<ChatEvent>> heartbeats = Flux.interval(HEARTBEAT_INTERVAL)
                .onBackpressureDrop()
                .map(ignored -> HEARTBEAT);
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .cacheControl(CacheControl.noStore())
                // nginx가 답변을 모아서 보내지 않게 한다.
                .header("X-Accel-Buffering", "no")
                .body(Flux.merge(events.concatWith(Mono.just(END)), heartbeats)
                        .takeWhile(event -> event != END));
    }

    @PostMapping("/messages/{messageId}/stop")
    public ResponseDto<Void> stop(
            @PathVariable("messageId") Long messageId,
            @RequestHeader(name = "Device-Id", required = false) String deviceId
    ) {
        chatService.stop(deviceId, messageId);
        return ResponseDto.of("답변을 중지했어요.");
    }

    @PutMapping("/messages/{messageId}/feedback")
    public ResponseDto<Void> evaluate(
            @PathVariable("messageId") Long messageId,
            @RequestBody ChatFeedbackRequest request,
            @RequestHeader(name = "Device-Id", required = false) String deviceId
    ) {
        chatService.evaluate(deviceId, messageId, request.feedback());
        return ResponseDto.of("평가를 저장했어요.");
    }

    @GetMapping("/status")
    public ResponseDto<ChatStatusResponse> getStatus(
            @RequestHeader(name = "Device-Id", required = false) String deviceId
    ) {
        return ResponseDto.of(chatService.getStatus(deviceId));
    }

    @GetMapping("/conversations/{conversationId}")
    public ResponseDto<ChatConversationResponse> getConversation(
            @PathVariable("conversationId") String conversationId,
            @RequestHeader(name = "Device-Id", required = false) String deviceId
    ) {
        return ResponseDto.of(chatService.getConversation(deviceId, conversationId));
    }

    @DeleteMapping("/conversations/{conversationId}")
    public ResponseDto<Void> deleteConversation(
            @PathVariable("conversationId") String conversationId,
            @RequestHeader(name = "Device-Id", required = false) String deviceId
    ) {
        chatService.deleteConversation(deviceId, conversationId);
        return ResponseDto.of("대화를 삭제했어요.");
    }
}
