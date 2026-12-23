package com.woopaca.likeknu.service.lounge;

import com.woopaca.likeknu.LoungeQuestionDayType;
import com.woopaca.likeknu.entity.LoungeQuestion;
import com.woopaca.likeknu.repository.LoungeQuestionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * 오늘의 질문은 lounge_question 테이블에서 관리한다. 조회할 때마다 읽으므로 테이블을 수정하면 배포 없이 바로 적용된다.
 * 요일별 질문은 개수로 순서를 계산하므로, 추가하거나 내리면 그날 보이는 질문이 바뀔 수 있다.
 */
@Component
@RequiredArgsConstructor
public class LoungeQuestionSelector {

    private static final LocalDate FIRST_MONDAY = LocalDate.of(1969, 12, 29);

    private final LoungeQuestionRepository loungeQuestionRepository;

    public Optional<LoungeQuestion> selectFor(LocalDate date) {
        return loungeQuestionRepository.findByQuestionDateAndActiveTrue(date)
                .or(() -> selectByDayType(date));
    }

    private Optional<LoungeQuestion> selectByDayType(LocalDate date) {
        DayOfWeek dayOfWeek = date.getDayOfWeek();
        LoungeQuestionDayType dayType = LoungeQuestionDayType.from(dayOfWeek);
        List<LoungeQuestion> questions = loungeQuestionRepository.findAllByDayTypeAndActiveTrueOrderByIdAsc(dayType);
        if (questions.isEmpty()) {
            return Optional.empty();
        }

        long week = ChronoUnit.WEEKS.between(FIRST_MONDAY, date);
        return Optional.of(questions.get((int) (dayType.sequenceOf(week, dayOfWeek) % questions.size())));
    }
}
