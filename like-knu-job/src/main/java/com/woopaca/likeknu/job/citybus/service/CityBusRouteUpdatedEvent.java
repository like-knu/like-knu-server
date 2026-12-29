package com.woopaca.likeknu.job.citybus.service;

import java.util.List;

/**
 * 시내버스 노선을 갱신한 결과 알려야 할 내용이 있을 때 발행한다.
 *
 * @param changes  반영한 변경
 * @param problems 반영하지 못해 확인이 필요한 내용
 */
public record CityBusRouteUpdatedEvent(List<String> changes, List<String> problems) {
}
