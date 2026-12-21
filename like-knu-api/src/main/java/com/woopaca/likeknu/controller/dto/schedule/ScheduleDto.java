package com.woopaca.likeknu.controller.dto.schedule;

import com.woopaca.likeknu.entity.AcademicCalendar;

import java.time.LocalDate;

public record ScheduleDto(
        String scheduleId,
        String contents,
        LocalDate startDate,
        LocalDate endDate
) {

    public static ScheduleDto from(AcademicCalendar academicCalendar) {
        return new ScheduleDto(
                academicCalendar.getId(),
                academicCalendar.getContents(),
                academicCalendar.getStartDate(),
                academicCalendar.getEndDate()
        );
    }
}
