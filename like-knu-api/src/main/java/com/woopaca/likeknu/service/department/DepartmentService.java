package com.woopaca.likeknu.service.department;

import com.woopaca.likeknu.controller.dto.department.DepartmentResponse;
import com.woopaca.likeknu.controller.dto.department.MyDepartmentResponse;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.DeviceDepartment;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.DepartmentRepository;
import com.woopaca.likeknu.repository.DeviceDepartmentRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Optional;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class DepartmentService {

    private final DepartmentRepository departmentRepository;
    private final DeviceDepartmentRepository deviceDepartmentRepository;
    private final DeviceRepository deviceRepository;

    public List<DepartmentResponse> getDepartments() {
        return departmentRepository.findAllByOrderByDisplayOrderAscIdAsc()
                .stream()
                .map(DepartmentResponse::of)
                .toList();
    }

    public MyDepartmentResponse getMyDepartment(String deviceId) {
        return deviceDepartmentRepository.findByDevice_Id(deviceId)
                .map(MyDepartmentResponse::of)
                .orElse(MyDepartmentResponse.NONE);
    }

    /**
     * 학과와 알림 여부를 요청한 상태로 맞춘다. departmentId가 null이면 선택을 해제한다.
     */
    @Transactional
    public MyDepartmentResponse updateMyDepartment(String deviceId, Long departmentId, boolean notification) {
        Device device = findDevice(deviceId);
        Optional<DeviceDepartment> existing = deviceDepartmentRepository.findByDevice_Id(deviceId);
        if (departmentId == null) {
            existing.ifPresent(deviceDepartmentRepository::delete);
            return MyDepartmentResponse.NONE;
        }

        Department department = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new BusinessException("학과를 찾을 수 없어요."));
        // 수집하지 않는 학과는 알릴 글이 없다.
        boolean isNotificationOn = notification && department.isCollecting();
        DeviceDepartment deviceDepartment = existing
                .orElseGet(() -> new DeviceDepartment(device, department, isNotificationOn));
        deviceDepartment.update(department, isNotificationOn);
        return MyDepartmentResponse.of(deviceDepartmentRepository.save(deviceDepartment));
    }

    private Device findDevice(String deviceId) {
        if (!StringUtils.hasText(deviceId)) {
            throw new BusinessException("기기 정보를 확인할 수 없어요.");
        }
        return deviceRepository.findById(deviceId)
                .orElseThrow(() -> new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요."));
    }
}
