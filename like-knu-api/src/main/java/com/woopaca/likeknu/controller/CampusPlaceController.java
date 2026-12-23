package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.controller.dto.base.ResponseDto;
import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse;
import com.woopaca.likeknu.service.CampusPlaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/campus-places")
@RequiredArgsConstructor
public class CampusPlaceController {

    private final CampusPlaceService campusPlaceService;

    @GetMapping
    public ResponseDto<List<CampusPlaceResponse>> getCampusPlaces() {
        return ResponseDto.of(campusPlaceService.getActivePlaces());
    }
}
