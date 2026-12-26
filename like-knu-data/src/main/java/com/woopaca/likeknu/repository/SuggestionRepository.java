package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.Suggestion;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface SuggestionRepository extends JpaRepository<Suggestion, Long> {

    long countByHandledFalse();

    Slice<Suggestion> findAllByHandledOrderByIdDesc(boolean handled, Pageable pageable);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Suggestion e WHERE e.createdAt < :before")
    int deleteByCreatedAtBefore(@Param("before") LocalDateTime before);
}
