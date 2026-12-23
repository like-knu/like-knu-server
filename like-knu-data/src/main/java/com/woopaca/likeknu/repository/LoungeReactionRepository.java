package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.LoungeReaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LoungeReactionRepository extends JpaRepository<LoungeReaction, Long> {

    List<LoungeReaction> findAllByPostIdIn(Collection<Long> postIds);

    Optional<LoungeReaction> findByPostIdAndDeviceId(Long postId, String deviceId);
}
