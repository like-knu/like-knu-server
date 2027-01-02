package com.woopaca.likeknu.service.lounge;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeVoteChoice;
import com.woopaca.likeknu.controller.dto.lounge.LoungeVoteDto;
import com.woopaca.likeknu.entity.LoungeQuestion;
import com.woopaca.likeknu.entity.LoungeVote;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.LoungeVoteRepository;
import com.woopaca.likeknu.repository.LoungeVoteRepository.VoteCount;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/** 오늘의 질문 중 둘 중 하나를 고르는 질문의 투표. 기기마다 하루에 한 표이고, 그날 안에는 바꿀 수 있다. */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class LoungeVoteService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int MIN_CAMPUS_VOTERS = 5;

    private final DeviceRepository deviceRepository;
    private final LoungeVoteRepository loungeVoteRepository;
    private final LoungeQuestionSelector loungeQuestionSelector;

    @Transactional
    public LoungeVoteDto vote(String deviceId, Long questionId, Campus campus, LoungeVoteChoice choice) {
        return voteAt(deviceId, questionId, campus, choice, LocalDateTime.now(SEOUL));
    }

    @Transactional
    public LoungeVoteDto voteAt(String deviceId, Long questionId, Campus campus, LoungeVoteChoice choice,
                                LocalDateTime now) {
        // 같은 기기의 요청이 겹쳐도 앞 요청의 표를 읽을 수 있도록 가장 먼저 잠근다.
        lockDevice(deviceId);
        if (campus == null || campus == Campus.ALL) {
            throw new BusinessException("캠퍼스를 선택해 주세요.");
        }
        if (choice == null) {
            throw new BusinessException("둘 중 하나를 골라 주세요.");
        }
        LoungeQuestion question = loungeQuestionSelector.selectFor(now.toLocalDate())
                .filter(it -> it.getId().equals(questionId))
                .filter(LoungeQuestion::isVotable)
                .orElseThrow(() -> new BusinessException("투표가 끝난 질문이에요."));

        loungeVoteRepository.findByDeviceIdAndQuestionIdAndVoteDate(deviceId, questionId, now.toLocalDate())
                .ifPresentOrElse(
                        vote -> vote.changeChoice(choice, now),
                        () -> loungeVoteRepository.save(LoungeVote.builder()
                                .questionId(questionId)
                                .deviceId(deviceId)
                                .campus(campus)
                                .choice(choice)
                                .createdAt(now)
                                .build())
                );
        return getVote(question, now.toLocalDate(), deviceId);
    }

    /** 결과를 보고 따라 고르지 않도록, 투표하지 않은 기기에는 참여자 수만 알려준다. 투표 질문이 아니면 null이다. */
    public LoungeVoteDto getVote(LoungeQuestion question, LocalDate date, String viewerDeviceId) {
        if (!question.isVotable()) {
            return null;
        }

        List<VoteCount> counts = loungeVoteRepository.countByCampusAndChoice(question.getId(), date);
        long totalCount = counts.stream().mapToLong(VoteCount::getCount).sum();
        LoungeVoteChoice myChoice = viewerDeviceId == null ? null : loungeVoteRepository
                .findByDeviceIdAndQuestionIdAndVoteDate(viewerDeviceId, question.getId(), date)
                .map(LoungeVote::getChoice)
                .orElse(null);
        LoungeVoteDto.Result result = myChoice == null ? null : toResult(counts);
        return new LoungeVoteDto(question.getOptionA(), question.getOptionB(), totalCount, myChoice, result);
    }

    /** 글에 함께 보여줄, 이 기기가 고른 선택지. 자정 전에 투표하고 자정이 지나 글을 올릴 수 있어 어제 투표까지 본다. */
    public Optional<String> findChosenOption(LoungeQuestion question, String deviceId, LocalDate date) {
        if (!question.isVotable()) {
            return Optional.empty();
        }
        return loungeVoteRepository.findFirstByDeviceIdAndQuestionIdAndVoteDateGreaterThanEqualOrderByVoteDateDesc(
                        deviceId, question.getId(), date.minusDays(1))
                .map(vote -> vote.chosenOptionOf(question));
    }

    private static LoungeVoteDto.Result toResult(List<VoteCount> counts) {
        List<LoungeVoteDto.CampusResult> campuses = Stream.of(Campus.SINGWAN, Campus.CHEONAN, Campus.YESAN)
                .map(campus -> toCampusResult(campus, counts.stream()
                        .filter(count -> count.getCampus() == campus)
                        .toList()))
                .toList();
        return new LoungeVoteDto.Result(
                sum(counts, LoungeVoteChoice.A), sum(counts, LoungeVoteChoice.B), campuses);
    }

    private static LoungeVoteDto.CampusResult toCampusResult(Campus campus, List<VoteCount> counts) {
        long countA = sum(counts, LoungeVoteChoice.A);
        long countB = sum(counts, LoungeVoteChoice.B);
        String campusName = campus.name().toLowerCase(Locale.ROOT);
        if (countA + countB < MIN_CAMPUS_VOTERS) {
            return new LoungeVoteDto.CampusResult(campusName, null, null);
        }
        return new LoungeVoteDto.CampusResult(campusName, countA, countB);
    }

    private static long sum(List<VoteCount> counts, LoungeVoteChoice choice) {
        return counts.stream()
                .filter(count -> count.getChoice() == choice)
                .mapToLong(VoteCount::getCount)
                .sum();
    }

    private void lockDevice(String deviceId) {
        if (!StringUtils.hasText(deviceId) || deviceRepository.findByIdForUpdate(deviceId).isEmpty()) {
            throw new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요.");
        }
    }
}
