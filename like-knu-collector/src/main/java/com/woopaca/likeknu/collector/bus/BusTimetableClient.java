package com.woopaca.likeknu.collector.bus;

/**
 * 지자체가 제공하는 노선별 기점 출발 시간표. 읽지 못하면 {@link BusTimetableException}을 던진다.
 */
public interface BusTimetableClient {

    TagoCity city();

    BusTimetable fetchTimetable(TagoRoute route);
}
