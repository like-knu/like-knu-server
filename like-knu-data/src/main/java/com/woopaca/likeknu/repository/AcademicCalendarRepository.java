package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.AcademicCalendar;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface AcademicCalendarRepository extends JpaRepository<AcademicCalendar, String> {

    @Query("""
            SELECT ac 
            FROM AcademicCalendar ac 
            WHERE (ac.startDate >= :start AND ac.startDate <= :end) 
               OR (ac.endDate >= :start AND ac.endDate <= :end) 
            ORDER BY ac.startDate 
            LIMIT 4
            """)
    List<AcademicCalendar> findBetweenDateLimit4(@Param("start") LocalDate start, @Param("end") LocalDate end);

    List<AcademicCalendar> findByStartDateBetween(LocalDate start, LocalDate end);

    @Query("""
            SELECT ac
            FROM AcademicCalendar ac
            WHERE ac.startDate <= :end
              AND ac.endDate >= :start
            ORDER BY ac.startDate, ac.endDate DESC, ac.contents
            """)
    List<AcademicCalendar> findOverlapping(@Param("start") LocalDate start, @Param("end") LocalDate end);

    /**
     * 내용에 keyword가 들어 있는 학사일정을 조회한다. %, _는 와일드카드가 아닌 글자로 검색한다.
     */
    List<AcademicCalendar> findByContentsContaining(String keyword);

    List<AcademicCalendar> findAllByStartDate(LocalDate startDate);

    List<AcademicCalendar> findAllByEndDate(LocalDate endDate);

    List<AcademicCalendar> findAllByEndDateGreaterThanEqual(LocalDate date);

    @Query("SELECT MIN(ac.startDate) FROM AcademicCalendar ac")
    Optional<LocalDate> findFirstStartDate();

    @Query("SELECT MAX(ac.endDate) FROM AcademicCalendar ac")
    Optional<LocalDate> findLastEndDate();
}
