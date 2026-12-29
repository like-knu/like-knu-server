package com.woopaca.likeknu.collector.bus;

import com.woopaca.likeknu.Campus;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.List;

/**
 * 국토교통부(TAGO) API의 도시 코드. 공주 정류장에 서는 세종 버스는 세종 코드로만 조회된다.
 */
@Getter
@RequiredArgsConstructor
public enum TagoCity {

    CHEONAN(34010, Campus.CHEONAN, "95C53C"),
    GONGJU(34020, Campus.SINGWAN, "95C53C"),
    SEJONG(12, Campus.SINGWAN, "386DE8");

    private final int code;
    private final Campus campus;
    private final String busColor;

    public static List<TagoCity> of(Campus campus) {
        return Arrays.stream(values())
                .filter(city -> city.campus == campus)
                .toList();
    }
}
