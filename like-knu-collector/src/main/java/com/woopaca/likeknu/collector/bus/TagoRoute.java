package com.woopaca.likeknu.collector.bus;

import java.time.LocalTime;

/**
 * @param firstTime 기점 첫차. 정보가 없으면 null
 * @param lastTime  기점 막차. 정보가 없으면 null
 */
public record TagoRoute(String routeId, String busNumber, String startStopName, String endStopName,
                        LocalTime firstTime, LocalTime lastTime) {

    private static final int CITY_PREFIX_LENGTH = 3;

    /** 도시 구분 문자를 뺀 노선 코드. 지자체 사이트에서 쓰는 노선 ID와 같다. ID가 잘못되었으면 빈 문자열이다. */
    public String routeCode() {
        return routeId.length() > CITY_PREFIX_LENGTH ? routeId.substring(CITY_PREFIX_LENGTH) : "";
    }
}
