package com.woopaca.likeknu.collector.calendar.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Builder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

@Builder
public record AcademicCalendarDto(@NotBlank LocalDate startDate, @NotBlank LocalDate endDate, @NotBlank String contents) {

    /**
     * @param month 조회한 달. 해를 넘기는 일정에는 연도가 표시되지 않아, 시작과 종료 중 어느 쪽이 다른 해인지 구분하는 데 쓴다.
     */
    public static AcademicCalendarDto of(String yearValue, int month, String date, String contents) {
        LocalDate startDate;
        LocalDate endDate;
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy.MM.dd");

        if (date.contains("~")) {
            String[] dates = date.split(" ~ ");
            String start = dates[0];
            String end = dates[1];

            startDate = LocalDate.parse(String.join(".", yearValue, start), formatter);
            endDate = LocalDate.parse(String.join(".", yearValue, end), formatter);

            if (startDate.isAfter(endDate)) {
                if (startDate.getMonthValue() > month) {
                    startDate = startDate.minusYears(1);
                } else {
                    endDate = endDate.plusYears(1);
                }
            }
        } else {
            startDate = endDate = LocalDate.parse(String.join(".", yearValue, date), formatter);
        }

        return AcademicCalendarDto.builder()
                .startDate(startDate)
                .endDate(endDate)
                .contents(contents)
                .build();
    }

    public boolean overlaps(YearMonth yearMonth) {
        return !startDate.isAfter(yearMonth.atEndOfMonth()) && !endDate.isBefore(yearMonth.atDay(1));
    }
}
