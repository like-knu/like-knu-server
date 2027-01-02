package com.woopaca.likeknu.service.lounge;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeVoteChoice;
import com.woopaca.likeknu.controller.dto.lounge.LoungeVoteDto;
import com.woopaca.likeknu.controller.dto.lounge.LoungeVoteDto.CampusResult;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.LoungeQuestion;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.LoungeVoteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.woopaca.likeknu.LoungeVoteChoice.A;
import static com.woopaca.likeknu.LoungeVoteChoice.B;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Import({LoungeVoteService.class, LoungeQuestionSelector.class})
class LoungeVoteServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 4);
    private static final LocalDateTime NOW = TODAY.atTime(12, 0);

    @Autowired
    private LoungeVoteService loungeVoteService;
    @Autowired
    private LoungeVoteRepository loungeVoteRepository;
    @Autowired
    private TestEntityManager entityManager;

    private LoungeQuestion question;

    @BeforeEach
    void setUp() {
        question = persistQuestion(TODAY, "금요일", "월요일");
        persistDevice("me");
    }

    @Test
    @DisplayName("투표하기 전에는 참여자 수만 보이고, 투표하면 결과가 보인다")
    void hidesResultUntilVoting() {
        voters("other", 2, Campus.SINGWAN, B);

        assertThat(loungeVoteService.getVote(question, TODAY, "me"))
                .isEqualTo(new LoungeVoteDto("금요일", "월요일", 2, null, null));
        assertThat(loungeVoteService.getVote(question, TODAY, null).result()).isNull();

        LoungeVoteDto voted = vote("me", Campus.CHEONAN, A);
        assertThat(voted.totalCount()).isEqualTo(3);
        assertThat(voted.myChoice()).isEqualTo(A);
        assertThat(voted.result().countA()).isEqualTo(1);
        assertThat(voted.result().countB()).isEqualTo(2);
        assertThat(loungeVoteService.getVote(question, TODAY, "me")).isEqualTo(voted);
    }

    @Test
    @DisplayName("선택을 바꿔도 한 표이고, 캠퍼스는 처음 투표할 때의 것으로 남는다")
    void changesChoice() {
        vote("me", Campus.SINGWAN, A);
        vote("me", Campus.SINGWAN, A);
        LoungeVoteDto changed = vote("me", Campus.YESAN, B);

        assertThat(changed.totalCount()).isEqualTo(1);
        assertThat(changed.myChoice()).isEqualTo(B);
        assertThat(loungeVoteRepository.findAll()).singleElement()
                .satisfies(vote -> assertThat(vote.getCampus()).isEqualTo(Campus.SINGWAN));
    }

    @Test
    @DisplayName("참여자가 5명보다 적은 캠퍼스는 결과를 알려주지 않는다")
    void hidesSmallCampus() {
        voters("singwan", 3, Campus.SINGWAN, A);
        voters("singwan-b", 2, Campus.SINGWAN, B);
        voters("cheonan", 3, Campus.CHEONAN, A);

        assertThat(vote("me", Campus.CHEONAN, B).result().campuses()).containsExactly(
                new CampusResult("singwan", 3L, 2L),
                new CampusResult("cheonan", null, null),
                new CampusResult("yesan", null, null));
    }

    @Test
    @DisplayName("같은 질문이 다른 날 다시 나오면 처음부터 센다")
    void countsEachDaySeparately() {
        vote("me", Campus.SINGWAN, A);

        assertThat(loungeVoteService.getVote(question, TODAY.plusWeeks(3), "me"))
                .isEqualTo(new LoungeVoteDto("금요일", "월요일", 0, null, null));
    }

    @Test
    @DisplayName("오늘의 질문이 아니거나 선택지가 없는 질문, 등록되지 않은 기기, 잘못된 요청은 받지 않는다")
    void rejectsInvalidVote() {
        LocalDate textDay = TODAY.plusDays(1);
        LoungeQuestion textQuestion = persistQuestion(textDay, null, null);
        assertThat(loungeVoteService.getVote(textQuestion, textDay, "me")).isNull();

        assertRejected("me", question, Campus.SINGWAN, A, textDay.atTime(0, 0), "투표가 끝난");
        assertRejected("me", textQuestion, Campus.SINGWAN, A, textDay.atTime(12, 0), "투표가 끝난");
        assertRejected("unknown", question, Campus.SINGWAN, A, NOW, "기기 정보");
        assertRejected(null, question, Campus.SINGWAN, A, NOW, "기기 정보");
        assertRejected("me", question, Campus.ALL, A, NOW, "캠퍼스");
        assertRejected("me", question, null, A, NOW, "캠퍼스");
        assertRejected("me", question, Campus.SINGWAN, null, NOW, "골라");
        assertThat(loungeVoteRepository.count()).isZero();
    }

    private void assertRejected(String deviceId, LoungeQuestion question, Campus campus, LoungeVoteChoice choice,
                                LocalDateTime now, String message) {
        assertThatThrownBy(() -> loungeVoteService.voteAt(deviceId, question.getId(), campus, choice, now))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining(message);
    }

    private LoungeVoteDto vote(String deviceId, Campus campus, LoungeVoteChoice choice) {
        return loungeVoteService.voteAt(deviceId, question.getId(), campus, choice, NOW);
    }

    private void voters(String prefix, int count, Campus campus, LoungeVoteChoice choice) {
        for (int i = 0; i < count; i++) {
            persistDevice(prefix + i);
            vote(prefix + i, campus, choice);
        }
    }

    private void persistDevice(String id) {
        entityManager.persist(Device.builder().id(id).campus(Campus.SINGWAN).registeredAt(NOW).build());
    }

    private LoungeQuestion persistQuestion(LocalDate date, String optionA, String optionB) {
        return entityManager.persist(LoungeQuestion.builder().question("질문").questionDate(date)
                .optionA(optionA).optionB(optionB).active(true).build());
    }
}
