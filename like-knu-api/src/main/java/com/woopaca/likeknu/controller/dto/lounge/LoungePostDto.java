package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.LoungeReactionType;
import com.woopaca.likeknu.entity.LoungePost;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

@Builder
public record LoungePostDto(
        Long postId,
        String campus,
        String nickname,
        String authorToken,
        String question,
        String questionOption,
        String content,
        int likeCount,
        int funnyCount,
        int fireCount,
        List<String> myReactions,
        boolean isMine,
        LocalDateTime createdAt,
        List<LoungeReplyDto> replies
) {

    public static LoungePostDto of(LoungePost post,
                                   Collection<LoungeReactionType> viewerReactions,
                                   List<LoungeReplyDto> replies,
                                   String viewerDeviceId) {
        List<String> reactionNames = viewerReactions == null
                ? List.of()
                : viewerReactions.stream().map(Enum::name).toList();

        return LoungePostDto.builder()
                .postId(post.getId())
                .campus(post.getCampus().name().toLowerCase(Locale.ROOT))
                .nickname(post.getNickname())
                .authorToken(post.getAuthorToken())
                .question(post.getQuestion())
                .questionOption(post.getQuestionOption())
                .content(post.getContent())
                .likeCount(post.getLikeCount())
                .funnyCount(post.getFunnyCount())
                .fireCount(post.getFireCount())
                .myReactions(reactionNames)
                .isMine(viewerDeviceId != null && post.getDeviceId().equals(viewerDeviceId))
                .createdAt(post.getCreatedAt())
                .replies(replies)
                .build();
    }
}
