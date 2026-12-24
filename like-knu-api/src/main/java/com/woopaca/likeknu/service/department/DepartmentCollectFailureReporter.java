package com.woopaca.likeknu.service.department;

import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.external.slack.SlackText;
import com.woopaca.likeknu.job.announcement.department.DepartmentCollectFailedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DepartmentCollectFailureReporter {

    private final SlackClient slackClient;

    @EventListener
    public void onDepartmentCollectFailed(DepartmentCollectFailedEvent event) {
        String message = String.format("""
                *오늘 공지를 한 번도 수집하지 못한 학과가 %d곳 있어요.*
                %s
                게시판 주소가 바뀌었는지 확인해 주세요.""",
                event.departmentNames().size(),
                SlackText.escape(String.join(", ", event.departmentNames())));
        slackClient.sendMessageAsync(message, SlackChannels.ERROR);
    }
}
