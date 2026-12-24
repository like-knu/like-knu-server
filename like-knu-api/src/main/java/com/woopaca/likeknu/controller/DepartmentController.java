package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.controller.dto.base.ResponseDto;
import com.woopaca.likeknu.controller.dto.department.DepartmentResponse;
import com.woopaca.likeknu.controller.dto.department.MyDepartmentResponse;
import com.woopaca.likeknu.controller.dto.department.MyDepartmentUpdateRequest;
import com.woopaca.likeknu.service.department.DepartmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService departmentService;

    @GetMapping
    public ResponseDto<List<DepartmentResponse>> getDepartments() {
        return ResponseDto.of(departmentService.getDepartments());
    }

    @GetMapping("/me")
    public ResponseDto<MyDepartmentResponse> getMyDepartment(@RequestParam("deviceId") String deviceId) {
        return ResponseDto.of(departmentService.getMyDepartment(deviceId));
    }

    @PutMapping("/me")
    public ResponseDto<MyDepartmentResponse> updateMyDepartment(@RequestBody MyDepartmentUpdateRequest request) {
        return ResponseDto.of(departmentService.updateMyDepartment(
                request.deviceId(), request.departmentId(), request.notification()));
    }
}
