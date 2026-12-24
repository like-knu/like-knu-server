package com.woopaca.likeknu.controller.dto.department;

import com.woopaca.likeknu.entity.Department;

/**
 * @param collecting 앱에서 공지 목록을 볼 수 있는지 여부. false면 홈페이지로 안내한다.
 */
public record DepartmentResponse(Long id, String name, String college, String homepageUrl, boolean collecting) {

    public static DepartmentResponse of(Department department) {
        return new DepartmentResponse(department.getId(), department.getName(), department.getCollege(),
                department.getHomepageUrl(), department.isCollecting());
    }
}
