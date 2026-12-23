package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.LoungeQuestionDayType;
import com.woopaca.likeknu.entity.LoungeQuestion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LoungeQuestionRepository extends JpaRepository<LoungeQuestion, Long> {

    Optional<LoungeQuestion> findByQuestionDateAndActiveTrue(LocalDate questionDate);

    List<LoungeQuestion> findAllByDayTypeAndActiveTrueOrderByIdAsc(LoungeQuestionDayType dayType);

    Optional<LoungeQuestion> findByIdAndActiveTrue(Long id);
}
