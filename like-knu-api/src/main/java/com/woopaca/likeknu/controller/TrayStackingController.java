package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.controller.dto.base.ResponseDto;
import com.woopaca.likeknu.controller.dto.traystacking.ChangeTrayStackingNicknameRequest;
import com.woopaca.likeknu.controller.dto.traystacking.ReportTrayStackingNicknameRequest;
import com.woopaca.likeknu.controller.dto.traystacking.StartTrayStackingRoundRequest;
import com.woopaca.likeknu.controller.dto.traystacking.SubmitTrayStackingRecordRequest;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingNicknameResponse;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingRankingResponse;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingRoundResponse;
import com.woopaca.likeknu.service.traystacking.TrayStackingNicknameService;
import com.woopaca.likeknu.service.traystacking.TrayStackingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tray-stacking")
@RequiredArgsConstructor
public class TrayStackingController {

    private final TrayStackingService trayStackingService;
    private final TrayStackingNicknameService nicknameService;

    @PostMapping("/rounds")
    public ResponseDto<TrayStackingRoundResponse> startRound(@RequestBody StartTrayStackingRoundRequest request) {
        return ResponseDto.of(trayStackingService.startRound(request.deviceId()));
    }

    /** 기록을 남기고, 반영된 순위를 바로 돌려준다. */
    @PostMapping("/records")
    public ResponseDto<TrayStackingLeaderboardResponse> submitRecord(@RequestBody SubmitTrayStackingRecordRequest request) {
        trayStackingService.submitRecord(request.deviceId(), request.roundId(), request.campus(),
                request.floors(), request.perfects());
        return ResponseDto.of(trayStackingService.getLeaderboard(request.deviceId()));
    }

    @GetMapping("/leaderboard")
    public ResponseDto<TrayStackingLeaderboardResponse> getLeaderboard(
            @RequestParam(name = "deviceId", required = false) String deviceId
    ) {
        return ResponseDto.of(trayStackingService.getLeaderboard(deviceId));
    }

    /** 이번 주 전체 순위를 나눠서 돌려준다. */
    @GetMapping("/ranking")
    public ResponseDto<TrayStackingRankingResponse> getRanking(
            @RequestParam(name = "deviceId", required = false) String deviceId,
            @RequestParam(name = "page", defaultValue = "1") int page
    ) {
        return ResponseDto.of(trayStackingService.getRanking(deviceId, page));
    }

    @GetMapping("/nicknames/random")
    public ResponseDto<TrayStackingNicknameResponse> getRandomNickname() {
        return ResponseDto.of(new TrayStackingNicknameResponse(nicknameService.generateRandom()));
    }

    /** 닉네임을 바꾸고, 바뀐 닉네임이 들어간 순위를 돌려준다. */
    @PutMapping("/nickname")
    public ResponseDto<TrayStackingLeaderboardResponse> changeNickname(
            @RequestBody ChangeTrayStackingNicknameRequest request
    ) {
        nicknameService.change(request.deviceId(), request.nickname());
        return ResponseDto.of(trayStackingService.getLeaderboard(request.deviceId()));
    }

    @PostMapping("/nickname-reports")
    public ResponseDto<Void> reportNickname(@RequestBody ReportTrayStackingNicknameRequest request) {
        nicknameService.report(request.deviceId(), request.nickname());
        return ResponseDto.of("신고가 접수되었어요.");
    }
}
