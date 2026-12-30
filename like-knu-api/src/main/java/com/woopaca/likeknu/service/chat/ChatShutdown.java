package com.woopaca.likeknu.service.chat;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * 서버를 끌 때 만들고 있는 답변이 끝나기를 기다린다. 웹 서버는 연결된 요청만 기다리므로,
 * 이 처리가 없으면 앱을 나간 학생의 답변이 바로 실패로 끝난다.
 * 웹 서버와 같은 단계에서 함께 기다려 종료가 길어지지 않게 한다. 단계의 제한 시간(기본 30초)이 지나도
 * 끝나지 않은 답변은 {@link ChatService}가 멈춘다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatShutdown implements SmartLifecycle {

    private static final long CHECK_INTERVAL_MS = 100;

    private final ChatService chatService;
    private volatile boolean running;

    @Override
    public void start() {
        running = true;
    }

    /** 종료를 막지 않게 따로 기다리고, 끝나면 callback으로 알린다. */
    @Override
    public void stop(Runnable callback) {
        Thread thread = new Thread(() -> {
            try {
                waitForAnswers();
            } finally {
                running = false;
                callback.run();
            }
        }, "chat-shutdown");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return WebServerApplicationContext.GRACEFUL_SHUTDOWN_PHASE;
    }

    private void waitForAnswers() {
        int count = chatService.countAnswering();
        if (count == 0) {
            return;
        }
        log.info("[ChatShutdown] 만들고 있는 답변 {}개를 기다림.", count);
        try {
            while (chatService.countAnswering() > 0) {
                Thread.sleep(CHECK_INTERVAL_MS);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
