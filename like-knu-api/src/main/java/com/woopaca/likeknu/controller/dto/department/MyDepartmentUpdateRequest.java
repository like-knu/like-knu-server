package com.woopaca.likeknu.controller.dto.department;

/**
 * @param departmentId 고른 학과. null이면 선택을 해제한다.
 */
public record MyDepartmentUpdateRequest(String deviceId, Long departmentId, boolean notification) {
}
