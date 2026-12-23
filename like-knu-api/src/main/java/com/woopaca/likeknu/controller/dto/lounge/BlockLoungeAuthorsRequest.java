package com.woopaca.likeknu.controller.dto.lounge;

import java.util.List;

public record BlockLoungeAuthorsRequest(String deviceId, List<String> authorTokens) {
}
