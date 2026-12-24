package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.DeviceDepartment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DeviceDepartmentRepository extends JpaRepository<DeviceDepartment, Long> {

    @EntityGraph(attributePaths = "department")
    Optional<DeviceDepartment> findByDevice_Id(String deviceId);

    @Query("""
            SELECT dd.device
            FROM DeviceDepartment dd
            WHERE dd.department.id = :departmentId AND dd.notification = true
            """)
    List<Device> findSubscribers(@Param("departmentId") Long departmentId);
}
