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

    /**
     * 공지 제목에 들어 있는 키워드. 한 기기의 키워드가 여러 개 나올 수 있다.
     */
    @Query("""
            SELECT k
            FROM Keyword k
            JOIN FETCH k.device
            WHERE LOCATE(k.keyword, LOWER(:title)) > 0
              AND k.device.isTurnOnNotification = true
              AND (:campus = com.woopaca.likeknu.Campus.ALL OR k.device.campus = :campus)
            ORDER BY k.createdAt, k.id
            """)
    List<Keyword> findAllMatching(@Param("title") String title, @Param("campus") Campus campus);

    /**
     * 학과 공지는 그 학과를 고른 기기에만 알린다.
     */
    @Query("""
            SELECT k
            FROM Keyword k
            JOIN FETCH k.device
            WHERE LOCATE(k.keyword, LOWER(:title)) > 0
              AND k.device.isTurnOnNotification = true
              AND EXISTS (
                  SELECT 1 FROM DeviceDepartment dd
                  WHERE dd.device = k.device AND dd.department.id = :departmentId
              )
            ORDER BY k.createdAt, k.id
            """)
    List<Keyword> findAllDepartmentMatching(@Param("title") String title,
                                            @Param("departmentId") Long departmentId);
}
