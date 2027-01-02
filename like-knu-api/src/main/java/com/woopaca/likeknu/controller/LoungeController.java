package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.controller.dto.base.ResponseDto;
import com.woopaca.likeknu.controller.dto.lounge.ReplaceBlockedAuthorsRequest;
import com.woopaca.likeknu.controller.dto.lounge.CreateLoungePostRequest;
import com.woopaca.likeknu.controller.dto.lounge.CreateLoungeReplyRequest;
import com.woopaca.likeknu.controller.dto.lounge.CreateLoungeReportRequest;
import com.woopaca.likeknu.controller.dto.lounge.LoungeFeedResponse;
import com.woopaca.likeknu.controller.dto.lounge.LoungeNotificationRequest;
import com.woopaca.likeknu.controller.dto.lounge.LoungeNotificationResponse;
import com.woopaca.likeknu.controller.dto.lounge.LoungePostDto;
import com.woopaca.likeknu.controller.dto.lounge.LoungeReactionStatusResponse;
import com.woopaca.likeknu.controller.dto.lounge.LoungeReplyDto;
import com.woopaca.likeknu.controller.dto.lounge.LoungeVoteDto;
import com.woopaca.likeknu.controller.dto.lounge.LoungeVoteRequest;
import com.woopaca.likeknu.controller.dto.lounge.ToggleLoungeReactionRequest;
import com.woopaca.likeknu.service.LoungeService;
import com.woopaca.likeknu.service.lounge.LoungeNotificationSettingService;
import com.woopaca.likeknu.service.lounge.LoungeVoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/lounge")
@RequiredArgsConstructor
public class LoungeController {

    private final LoungeService loungeService;
    private final LoungeVoteService loungeVoteService;
    private final LoungeNotificationSettingService loungeNotificationSettingService;

    @GetMapping("/posts")
    public ResponseDto<LoungeFeedResponse> getFeed(
            @RequestParam(name = "campus", defaultValue = "ALL") Campus campus,
            @RequestParam(name = "deviceId", required = false) String deviceIdParam,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(deviceIdParam, deviceIdHeader);
        return ResponseDto.of(loungeService.getFeed(campus, deviceId));
    }

    @PostMapping("/posts")
    public ResponseDto<LoungePostDto> createPost(
            @RequestBody CreateLoungePostRequest request,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(request.deviceId(), deviceIdHeader);
        return ResponseDto.of(loungeService.createPost(
                deviceId, request.campus(), request.questionId(), request.content()));
    }

    @DeleteMapping("/posts/{postId}")
    public ResponseDto<Void> deletePost(
            @PathVariable("postId") Long postId,
            @RequestParam(name = "deviceId", required = false) String deviceIdParam,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(deviceIdParam, deviceIdHeader);
        loungeService.deletePost(postId, deviceId);
        return ResponseDto.of("삭제되었어요.");
    }

    @PostMapping("/posts/{postId}/replies")
    public ResponseDto<LoungeReplyDto> createReply(
            @PathVariable("postId") Long postId,
            @RequestBody CreateLoungeReplyRequest request,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(request.deviceId(), deviceIdHeader);
        return ResponseDto.of(loungeService.createReply(postId, deviceId, request.campus(), request.content()));
    }

    @DeleteMapping("/replies/{replyId}")
    public ResponseDto<Void> deleteReply(
            @PathVariable("replyId") Long replyId,
            @RequestParam(name = "deviceId", required = false) String deviceIdParam,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(deviceIdParam, deviceIdHeader);
        loungeService.deleteReply(replyId, deviceId);
        return ResponseDto.of("삭제되었어요.");
    }

    @PostMapping("/posts/{postId}/reactions")
    public ResponseDto<LoungeReactionStatusResponse> toggleReaction(
            @PathVariable("postId") Long postId,
            @RequestBody ToggleLoungeReactionRequest request,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(request.deviceId(), deviceIdHeader);
        return ResponseDto.of(loungeService.toggleReaction(postId, deviceId, request.reactionType()));
    }

    @PutMapping("/questions/{questionId}/vote")
    public ResponseDto<LoungeVoteDto> vote(
            @PathVariable("questionId") Long questionId,
            @RequestBody LoungeVoteRequest request,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(request.deviceId(), deviceIdHeader);
        return ResponseDto.of(loungeVoteService.vote(deviceId, questionId, request.campus(), request.choice()));
    }

    @PostMapping("/reports")
    public ResponseDto<Void> reportContent(
            @RequestBody CreateLoungeReportRequest request,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(request.deviceId(), deviceIdHeader);
        loungeService.reportContent(deviceId, request.targetType(), request.targetId(), request.reason());
        return ResponseDto.of("신고가 접수되었어요.");
    }

    @GetMapping("/notification")
    public ResponseDto<LoungeNotificationResponse> getNotificationSetting(
            @RequestParam(name = "deviceId", required = false) String deviceIdParam,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(deviceIdParam, deviceIdHeader);
        return ResponseDto.of(loungeNotificationSettingService.getSetting(deviceId));
    }

    @PutMapping("/notification")
    public ResponseDto<LoungeNotificationResponse> changeNotificationSetting(
            @RequestBody LoungeNotificationRequest request,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(request.deviceId(), deviceIdHeader);
        return ResponseDto.of(loungeNotificationSettingService.changeSetting(deviceId, request.turnOn()));
    }

    @PutMapping("/blocks")
    public ResponseDto<Void> replaceBlockedAuthors(
            @RequestBody ReplaceBlockedAuthorsRequest request,
            @RequestHeader(name = "Device-Id", required = false) String deviceIdHeader
    ) {
        String deviceId = resolveDeviceId(request.deviceId(), deviceIdHeader);
        loungeNotificationSettingService.replaceBlockedAuthors(deviceId, request.authorTokens());
        return ResponseDto.of("차단 목록을 저장했어요.");
    }

    private String resolveDeviceId(String explicitDeviceId, String headerDeviceId) {
        if (StringUtils.hasText(explicitDeviceId)) {
            return explicitDeviceId.strip();
        }
        if (StringUtils.hasText(headerDeviceId)) {
            return headerDeviceId.strip();
        }
        return null;
    }
}
