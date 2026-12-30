package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.service.chat.ChatTurn.AskedAnnouncement;
import com.woopaca.likeknu.service.chat.ChatTurn.Exchange;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import reactor.core.publisher.Flux;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 질문과 이전 대화를 AI에 보내고 답변 조각을 받는다. AI 설정이 없는 환경에는 등록되지 않는다.
 */
public class ChatAssistant {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter WEEKDAY_FORMAT = DateTimeFormatter.ofPattern("M/d(E)", Locale.KOREAN);
    private static final int WEEKDAY_DAYS = 35;

    private static final String FOLLOW_UP = " [이전 답변에 나온 공지를 더 물으면 그 공지를 다시 찾아 본문을 읽은 뒤에 답한다. "
            + "이전 질문에 보고 있던 공지의 number가 적혀 있으면 찾지 말고 그 number로 읽는다.]";

    /** 이전 질문에 붙인다. 답변에는 공지 제목을 적지 않으므로, 이것이 없으면 이어서 물을 때 어떤 공지인지 알 수 없다. */
    private static final String PREVIOUSLY_ASKED = "[이 질문을 할 때 보고 있던 공지: number %d, 제목 '%s', 게시일 %s]\n";

    private static final String READ_PREVIOUSLY_ASKED = " [학생이 가장 최근에 보고 있던 공지: number %d, 제목 '%s'. "
            + "이번 질문이 이 공지나 그 뒤에 이어진 대화에 대한 말이면, 검색하지 말고 read_announcement로 이 number의 본문을 읽은 "
            + "뒤에 답한다. 문의처와 신청 방법도 이 본문에 적힌 것만 말한다.]";

    private static final String PREVIOUS_QUESTION = " [바로 앞 질문: '%s'. 이번 질문이 '지금도?', '왜?'처럼 짧으면 더 앞의 "
            + "대화가 아니라 바로 앞 질문과 그 답변에 대한 말이다. '지금도?'는 바로 앞 질문을 지금 다시 하는 것으로 보고 답한다.]";

    private static final int MAX_PREVIOUS_LENGTH = 100;

    private static final String ASKED_ANNOUNCEMENT = " [학생이 보고 있는 공지: number %d, 제목 '%s', 게시일 %s. "
            + "이 공지에 대한 질문이거나 무엇에 대한 것인지 밝히지 않은 질문이면, 검색하지 말고 read_announcement로 이 number의 "
            + "본문을 읽은 뒤에 답한다. 본문과 첨부파일에 없으면 다른 공지를 찾지 말고 이 공지에는 적혀 있지 않다고 답한다. "
            + "이 공지와 관련 없는 질문이면 이 공지를 언급하지 않고 평소처럼 답한다.]";

    /** 규칙과 조회 결과가 모두 한국어라, 시스템 프롬프트에만 적으면 영어 질문에도 한국어로 답한다. */
    private static final String OTHER_LANGUAGE = "\n[Write the entire answer in the language of the question above, not in "
            + "Korean. Start with the answer itself and do not mention which language you use.]";

    private static final Pattern HANGUL = Pattern.compile("[가-힣ㄱ-ㅎㅏ-ㅣ]");
    private static final Pattern NON_LATIN_LETTER = Pattern.compile("[\\p{L}&&[^\\p{IsLatin}]]");
    private static final Pattern WORD = Pattern.compile("\\p{L}+");
    /** 'LMS'나 'ATM'처럼 한국어로 물으면서 영어 약자만 쓴 질문을 영어 질문으로 보지 않는다. */
    private static final int MIN_FOREIGN_WORDS = 3;

    private final ChatClient chatClient;
    private final Clock clock;

    public ChatAssistant(ChatClient chatClient, Clock clock) {
        this.chatClient = chatClient;
        this.clock = clock;
    }

    Flux<ChatResponse> answer(ChatTurn turn, ChatToolSession session, ChatUsageMeter meter) {
        List<Message> messages = new ArrayList<>();
        turn.history().forEach(exchange -> {
            messages.add(new UserMessage(describePreviouslyAsked(exchange.announcement(), session) + exchange.question()));
            messages.add(new AssistantMessage(exchange.answer()));
        });
        messages.add(new UserMessage(withContext(turn, session)));

        return chatClient.prompt()
                .messages(messages)
                .toolContext(session.toContext())
                .advisors(advisors -> advisors.param(ChatUsageMeter.CONTEXT_KEY, meter))
                .stream()
                .chatResponse();
    }

    /** 매번 바뀌는 값을 시스템 프롬프트에 넣으면 캐시를 쓸 수 없어 질문 앞에 붙인다. */
    private String withContext(ChatTurn turn, ChatToolSession session) {
        LocalDateTime now = LocalDateTime.now(clock);
        return "[현재: %s %s, 학생 캠퍼스: %s, 달력: %s]%s%s%n%s%s".formatted(ChatTools.formatDate(now.toLocalDate()),
                now.format(TIME_FORMAT), turn.campus().getName(), listWeekdays(now.toLocalDate()),
                describePrevious(turn, session), describeAsked(turn.announcement()),
                turn.question(), isOtherLanguage(turn.question()) ? OTHER_LANGUAGE : "");
    }

    static boolean isOtherLanguage(String question) {
        return !HANGUL.matcher(question).find() && (NON_LATIN_LETTER.matcher(question).find()
                || WORD.matcher(question).results().count() >= MIN_FOREIGN_WORDS);
    }

    /**
     * 짧게 이어 묻는 질문을 더 앞의 대화에 대한 것으로 오해하지 않게 바로 앞 질문을 짚어 준다.
     * 공지를 보면서 물으면 짧은 질문도 그 공지에 대한 것이므로 짚어 주지 않는다.
     */
    private static String describePrevious(ChatTurn turn, ChatToolSession session) {
        List<Exchange> history = turn.history();
        if (history.isEmpty()) {
            return "";
        }
        if (turn.announcement() != null) {
            return FOLLOW_UP;
        }
        Exchange previous = history.get(history.size() - 1);
        String question = previous.question().replaceAll("\\s+", " ");
        // 공지를 보고 물은 뒤 여러 번 이어서 물어도 어떤 공지인지 잊지 않게, 바로 앞이 아니어도 가장 최근 것을 알려 준다.
        AskedAnnouncement latest = history.stream()
                .map(Exchange::announcement)
                .filter(Objects::nonNull)
                .reduce((first, second) -> second)
                .orElse(null);
        return (latest == null ? FOLLOW_UP
                : READ_PREVIOUSLY_ASKED.formatted(session.numberOf(latest.id()), latest.title()))
                + PREVIOUS_QUESTION.formatted(question.length() <= MAX_PREVIOUS_LENGTH
                ? question : question.substring(0, MAX_PREVIOUS_LENGTH) + "…");
    }

    private static String describePreviouslyAsked(AskedAnnouncement announcement, ChatToolSession session) {
        return announcement == null ? "" : PREVIOUSLY_ASKED.formatted(session.numberOf(announcement.id()),
                announcement.title(), ChatTools.formatDate(announcement.date()));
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
