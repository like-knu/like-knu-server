package com.woopaca.likeknu.controller.dto.lounge;

import java.util.List;

public record ReplaceBlockedAuthorsRequest(String deviceId, List<String> authorTokens) {
}
