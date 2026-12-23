package com.woopaca.likeknu.service;

import com.woopaca.likeknu.controller.dto.website.WebsiteResponse;
import com.woopaca.likeknu.repository.WebsiteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class WebsiteService {

    private final WebsiteRepository websiteRepository;

    public List<WebsiteResponse> getActiveWebsites() {
        return websiteRepository.findAllByActiveTrueOrderByDisplayOrderAscIdAsc()
                .stream()
                .map(WebsiteResponse::of)
                .toList();
    }
}
