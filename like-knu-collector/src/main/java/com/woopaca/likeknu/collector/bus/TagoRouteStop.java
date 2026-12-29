package com.woopaca.likeknu.collector.bus;

public record TagoRouteStop(String stopId, String stopName, int order) {

    private static final int CITY_PREFIX_LENGTH = 3;

    /** 도시 구분 문자를 뺀 정류장 코드. ID가 잘못되었으면 어느 정류장과도 맞지 않도록 빈 문자열이다. */
    public String stopCode() {
        return stopId.length() > CITY_PREFIX_LENGTH ? stopId.substring(CITY_PREFIX_LENGTH) : "";
    }
}
