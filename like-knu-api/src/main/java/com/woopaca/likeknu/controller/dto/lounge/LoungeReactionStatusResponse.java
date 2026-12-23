package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.LoungeReactionType;
import com.woopaca.likeknu.entity.LoungePost;

import java.util.Collection;
import java.util.List;

public record LoungeReactionStatusResponse(
        Long postId,
        int likeCount,
        int funnyCount,
        int fireCount,
        List<String> myReactions
) {

    public static LoungeReactionStatusResponse of(LoungePost post, Collection<LoungeReactionType> viewerReactions) {
        return new LoungeReactionStatusResponse(
                post.getId(),
                post.getLikeCount(),
                post.getFunnyCount(),
                post.getFireCount(),
                viewerReactions.stream().map(Enum::name).toList()
        );
    }
}
