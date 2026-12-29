package com.woopaca.likeknu.service.citybus;

import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.external.slack.SlackText;
import com.woopaca.likeknu.job.citybus.service.CityBusRouteUpdatedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class CityBusRouteReporter {

    private final SlackClient slackClient;

    @EventListener
    public void onCityBusRouteUpdated(CityBusRouteUpdatedEvent event) {
        StringBuilder message = new StringBuilder();
        append(message, "*시내버스 노선이나 시간표가 바뀌어 반영했어요.*", event.changes());
        append(message, "*시내버스 노선이나 시간표를 확인해 주세요.*", event.problems());
        slackClient.sendMessageAsync(message.toString().strip(), SlackChannels.ERROR);
    }

    private void append(StringBuilder message, String title, List<String> lines) {
        if (!lines.isEmpty()) {
            message.append(title).append('\n')
                    .append(SlackText.escape(String.join("\n", lines))).append("\n\n");
        }
    }
}
