package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.entity.LoungePost;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/** @param todayQuestion 보여줄 글이 없을 때 대신 보여주는 '오늘의 질문'. 없으면 null */
public record LoungePreviewResponse(
        String todayQuestion,
        List<PreviewItem> posts,
        int activePostCount,
        boolean fallbackToAll
) {

    @Builder
    public record PreviewItem(
            Long postId,
            String campus,
            String nickname,
            String authorToken,
            String question,
            String content,
            int totalReactions,
            int replyCount,
            LocalDateTime createdAt
    ) {

        public static PreviewItem of(LoungePost post, int replyCount) {
            return PreviewItem.builder()
                    .postId(post.getId())
                    .campus(post.getCampus().name().toLowerCase(Locale.ROOT))
                    .nickname(post.getNickname())
                    .authorToken(post.getAuthorToken())
                    .question(post.getQuestion())
                    .content(post.getContent())
                    .totalReactions(post.getTotalReactions())
                    .replyCount(replyCount)
                    .createdAt(post.getCreatedAt())
                    .build();
        }
    }
}
