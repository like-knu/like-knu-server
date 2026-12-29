package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.service.chat.ChatTurn.AskedAnnouncement;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import reactor.core.publisher.Flux;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 질문과 이전 대화를 AI에 보내고 답변 조각을 받는다. AI 설정이 없는 환경에는 등록되지 않는다.
 */
public class ChatAssistant {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter WEEKDAY_FORMAT = DateTimeFormatter.ofPattern("M/d(E)", Locale.KOREAN);
    private static final int WEEKDAY_DAYS = 35;

    private static final String FOLLOW_UP = " [이전 답변에 나온 공지를 더 물으면 그 공지를 다시 찾아 본문을 읽은 뒤에 답한다.]";

    private static final String ASKED_ANNOUNCEMENT = " [학생이 보고 있는 공지: number %d, 제목 '%s', 게시일 %s. "
            + "이 공지에 대한 질문이거나 무엇에 대한 것인지 밝히지 않은 질문이면, 검색하지 말고 read_announcement로 이 number의 "
            + "본문을 읽은 뒤에 답한다. 본문과 첨부파일에 없으면 다른 공지를 찾지 말고 이 공지에는 적혀 있지 않다고 답한다. "
            + "이 공지와 관련 없는 질문이면 이 공지를 언급하지 않고 평소처럼 답한다.]";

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
        return "[현재: %s %s, 학생 캠퍼스: %s, 요일표: %s]%s%s%n%s".formatted(ChatTools.formatDate(now.toLocalDate()),
                now.format(TIME_FORMAT), turn.campus().getName(), listWeekdays(now.toLocalDate()),
                turn.history().isEmpty() ? "" : FOLLOW_UP, describeAsked(turn.announcement()),
                turn.question());
    }

    private static String describeAsked(AskedAnnouncement announcement) {
        return announcement == null ? "" : ASKED_ANNOUNCEMENT.formatted(ChatToolSession.ASKED_NUMBER,
                announcement.title(), ChatTools.formatDate(announcement.date()));
    }

    /**
     * 공지에 "29일까지"처럼 요일 없이 적힌 날짜의 요일을 AI가 계산하다 틀리지 않게 한다.
     * 연말에 다음 해의 날짜를 올해로 읽지 않도록 해가 바뀌는 곳마다 연도를 적고,
     * '다음 주 월요일'을 한 주 뒤로 미루지 않도록 월요일마다 어느 주인지 적는다.
     */
    static String listWeekdays(LocalDate today) {
        LocalDate thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return today.datesUntil(today.plusDays(WEEKDAY_DAYS))
                .map(date -> (date.equals(today) || date.getDayOfWeek() == DayOfWeek.MONDAY
                        ? nameWeek(ChronoUnit.WEEKS.between(thisMonday, date)) : "")
                        + (date.equals(today) || date.getDayOfYear() == 1 ? date.getYear() + "년 " : "")
                        + date.format(WEEKDAY_FORMAT))
                .collect(Collectors.joining(" "));
    }

    private static String nameWeek(long weeks) {
        if (weeks == 0) {
            return "<이번 주> ";
        }
        return weeks == 1 ? "<다음 주> " : "<" + weeks + "주 뒤> ";
    }
}
