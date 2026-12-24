package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.Suggestion;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SuggestionRepository extends JpaRepository<Suggestion, Long> {

    long countByHandledFalse();

    Slice<Suggestion> findAllByHandledOrderByIdDesc(boolean handled, Pageable pageable);
}
