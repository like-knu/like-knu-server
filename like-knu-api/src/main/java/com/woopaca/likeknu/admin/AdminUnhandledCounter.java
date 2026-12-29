package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.admin.AdminController.Counts;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 메뉴와 홈에 보여줄, 처리하지 않은 개수를 센다. */
@Component
@RequiredArgsConstructor
public class AdminUnhandledCounter {

    private final AdminReportService reportService;
    private final AdminFeedbackService feedbackService;

    public Counts count() {
        return new Counts(
                reportService.countUnhandledLounge(), reportService.countUnhandledNicknames(),
                feedbackService.countUnhandledDataReports(), feedbackService.countUnhandledChatReports(),
                feedbackService.countUnhandledSuggestions());
    }
}
