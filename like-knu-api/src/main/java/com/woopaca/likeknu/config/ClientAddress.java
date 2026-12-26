package com.woopaca.likeknu.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

public final class ClientAddress {

    private ClientAddress() {
    }

    /** nginx가 맨 뒤에 붙인 주소가 실제로 접속한 곳이다. 앞의 값은 보낸 사람이 꾸며 쓸 수 있다. */
    public static String of(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (!StringUtils.hasText(forwardedFor)) {
            return request.getRemoteAddr();
        }
        return forwardedFor.substring(forwardedFor.lastIndexOf(',') + 1).strip();
    }
}
