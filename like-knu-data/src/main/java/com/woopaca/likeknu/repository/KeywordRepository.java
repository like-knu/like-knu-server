package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.Keyword;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface KeywordRepository extends JpaRepository<Keyword, String> {

    List<Keyword> findAllByDeviceOrderByCreatedAtAsc(Device device);

    int countByDevice(Device device);

    Optional<Keyword> findByDeviceAndKeyword(Device device, String keyword);

    @Query("""
            SELECT DISTINCT k.device
            FROM Keyword k
            WHERE LOCATE(k.keyword, LOWER(:title)) > 0
              AND k.device.isTurnOnNotification = true
              AND (:campus = com.woopaca.likeknu.Campus.ALL OR k.device.campus = :campus)
            """)
    List<Device> findSubscribersMatching(@Param("title") String title, @Param("campus") Campus campus);

    /**
     * 학과 공지는 그 학과를 고른 기기에만 알린다.
     */
    @Query("""
            SELECT DISTINCT k.device
            FROM Keyword k
            WHERE LOCATE(k.keyword, LOWER(:title)) > 0
              AND k.device.isTurnOnNotification = true
              AND EXISTS (
                  SELECT 1 FROM DeviceDepartment dd
                  WHERE dd.device = k.device AND dd.department.id = :departmentId
              )
            """)
    List<Device> findDepartmentSubscribersMatching(@Param("title") String title,
                                                   @Param("departmentId") Long departmentId);
}
