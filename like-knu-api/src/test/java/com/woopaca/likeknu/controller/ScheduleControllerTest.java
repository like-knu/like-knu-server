package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.controller.dto.schedule.ScheduleResponse;
import com.woopaca.likeknu.service.ScheduleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(controllers = ScheduleController.class)
class ScheduleControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    ScheduleService scheduleService;

    @DisplayName("이미 배포된 앱이 읽는 필드 이름을 그대로 반환한다")
    @Test
    void should_keepFieldNames() throws Exception {
        given(scheduleService.getScheduleResponses())
                .willReturn(List.of(ScheduleResponse.of(LocalDate.of(2026, 12, 1), List.of())));

        mockMvc.perform(get("/api/schedule"))
                .andExpectAll(
                        status().isOk(),
                        jsonPath("$.data.body[0].scheduleCriterion").value("12월"),
                        jsonPath("$.data.body[0].scheduleWrapper").isArray(),
                        jsonPath("$.data.body[0].localDate").doesNotExist()
                );
    }
}
