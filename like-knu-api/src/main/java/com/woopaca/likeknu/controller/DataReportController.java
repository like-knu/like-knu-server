package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.controller.dto.base.ResponseDto;
import com.woopaca.likeknu.controller.dto.datareport.DataReportRequest;
import com.woopaca.likeknu.service.datareport.DataReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/data-reports")
@RequiredArgsConstructor
public class DataReportController {

    private final DataReportService dataReportService;

    @PostMapping
    public ResponseDto<Void> report(
            @RequestHeader(name = "Device-Id", required = false) String deviceId,
            @RequestBody DataReportRequest request
    ) {
        dataReportService.report(deviceId, request);
        return ResponseDto.of("제보해 주셔서 고마워요. 확인해 볼게요.");
    }
}
