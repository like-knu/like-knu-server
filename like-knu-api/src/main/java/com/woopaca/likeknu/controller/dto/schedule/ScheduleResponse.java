package com.woopaca.likeknu.controller.dto.schedule;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Getter
public class ScheduleResponse {

    private String scheduleCriterion;
    private List<ScheduleListDto> scheduleWrapper;

    @JsonIgnore
    private LocalDate localDate;

    @Builder
    public ScheduleResponse(String scheduleCriterion, List<ScheduleListDto> scheduleWrapper, LocalDate localDate) {
        this.scheduleCriterion = scheduleCriterion;
        this.scheduleWrapper = scheduleWrapper;
        this.localDate = localDate;
    }

    public static ScheduleResponse of(LocalDate date, List<ScheduleListDto> scheduleWrapper) {
        return ScheduleResponse.builder()
                .scheduleCriterion(generateCriterion(date))
                .scheduleWrapper(scheduleWrapper)
                .localDate(date)
                .build();
    }

    private static String generateCriterion(LocalDate date) {
        return date.format(DateTimeFormatter.ofPattern("MM월"));
    }

    public void setScheduleCriterionWithYear() {
        scheduleCriterion = this.localDate.format(DateTimeFormatter.ofPattern("yyyy년 MM월"));
    }
}
