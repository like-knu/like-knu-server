package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.entity.Announcement;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface AnnouncementRepository extends JpaRepository<Announcement, String>,
        JpaSpecificationExecutor<Announcement> {

    /**
     * campus 리스트와 tag를 이용해 최상위 4개 공지 entity 가져오기
     *
     * @param campus
     * @return
     */
    List<Announcement> findTop4ByCampusInAndCategory(List<Campus> campus, Category category, Sort sort);

    Page<Announcement> findByCampusInAndCategory(Set<Campus> campuses, Category category, Pageable pageable);

    @EntityGraph(attributePaths = "department")
    Slice<Announcement> findByDepartment_Id(Long departmentId, Pageable pageable);

    List<Announcement> findAllByDepartment_IdAndSimpleUrlIn(Long departmentId, Collection<String> simpleUrls);

    /**
     * 학과 공지는 고른 학과의 것만 찾는다. 고른 학과가 없으면 departmentId는 null이다.
     */
    @Query("""
            SELECT a
            FROM Announcement a
            LEFT JOIN FETCH a.department d
            WHERE a.campus IN :campuses
              AND LOCATE(:keyword, a.announcementTitle) > 0
              AND (d IS NULL OR d.id = :departmentId)
            """)
    Slice<Announcement> search(@Param("campuses") Set<Campus> campuses, @Param("keyword") String keyword,
                               @Param("departmentId") Long departmentId, Pageable pageable);

    List<Announcement> findByCategory(Category category, Limit limit, Sort sort);

    Optional<Announcement> findByAnnouncementUrl(String url);
}
