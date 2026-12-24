package com.woopaca.likeknu.controller.dto.department;

import com.woopaca.likeknu.entity.DeviceDepartment;

/**
 * @param department 고른 학과. 고르지 않았으면 null
 */
public record MyDepartmentResponse(DepartmentResponse department, boolean notification) {

    public static final MyDepartmentResponse NONE = new MyDepartmentResponse(null, false);

    public static MyDepartmentResponse of(DeviceDepartment deviceDepartment) {
        return new MyDepartmentResponse(
                DepartmentResponse.of(deviceDepartment.getDepartment()), deviceDepartment.isNotification());
    }
}
