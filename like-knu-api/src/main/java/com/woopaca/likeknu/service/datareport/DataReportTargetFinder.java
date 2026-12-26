package com.woopaca.likeknu.service.datareport;

import com.woopaca.likeknu.DataReportTargetType;

import java.util.Optional;

/**
 * 제보 대상을 찾는다. 식단, 버스 등 제보받을 정보가 늘면 구현체를 추가한다.
 */
public interface DataReportTargetFinder {

    DataReportTargetType targetType();

    /** @param deviceId 제보한 기기. 자기 것만 제보할 수 있는 대상인지 확인할 때 쓴다. */
    Optional<DataReportTarget> find(String deviceId, String targetId);
}
