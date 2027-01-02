package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeVoteChoice;
import com.woopaca.likeknu.entity.LoungeVote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LoungeVoteRepository extends JpaRepository<LoungeVote, Long> {

    Optional<LoungeVote> findByDeviceIdAndQuestionIdAndVoteDate(String deviceId, Long questionId, LocalDate voteDate);

    Optional<LoungeVote> findFirstByDeviceIdAndQuestionIdAndVoteDateGreaterThanEqualOrderByVoteDateDesc(
            String deviceId, Long questionId, LocalDate since);

    @Query("""
            SELECT v.campus AS campus, v.choice AS choice, COUNT(v) AS count
            FROM LoungeVote v
            WHERE v.questionId = :questionId AND v.voteDate = :voteDate
            GROUP BY v.campus, v.choice
            """)
    List<VoteCount> countByCampusAndChoice(@Param("questionId") Long questionId, @Param("voteDate") LocalDate voteDate);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM LoungeVote v WHERE v.voteDate < :before")
    int deleteByVoteDateBefore(@Param("before") LocalDate before);

    interface VoteCount {

        Campus getCampus();

        LoungeVoteChoice getChoice();

        long getCount();
    }
}
