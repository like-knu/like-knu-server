package com.woopaca.likeknu.collector.announcement.department;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@RequiredArgsConstructor
public class DepartmentAnnouncementClient {

    private final RestClient restClient;

    public String fetchBoardPage(String boardUrl) {
        return restClient.get()
                .uri(boardUrl)
                .retrieve()
                .body(String.class);
    }
}
