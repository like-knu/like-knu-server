package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.entity.LoungeReply;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.Locale;

@Builder
public record LoungeReplyDto(
        Long replyId,
        Long postId,
        String campus,
        String nickname,
        String authorToken,
        String content,
        boolean isPostAuthor,
        boolean isMine,
        LocalDateTime createdAt
) {

    public static LoungeReplyDto of(LoungeReply reply, String postAuthorDeviceId, String viewerDeviceId) {
        return LoungeReplyDto.builder()
                .replyId(reply.getId())
                .postId(reply.getPostId())
                .campus(reply.getCampus().name().toLowerCase(Locale.ROOT))
                .nickname(reply.getNickname())
                .authorToken(reply.getAuthorToken())
                .content(reply.getContent())
                .isPostAuthor(reply.getDeviceId().equals(postAuthorDeviceId))
                .isMine(viewerDeviceId != null && reply.getDeviceId().equals(viewerDeviceId))
                .createdAt(reply.getCreatedAt())
                .build();
    }
}
