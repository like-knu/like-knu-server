package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.controller.dto.shuttlebus.ShuttleBusesArrivalTimeResponse;
import com.woopaca.likeknu.controller.dto.shuttlebus.ShuttleListResponse;
import com.woopaca.likeknu.controller.dto.shuttlebus.ShuttleOperationResponse;
import com.woopaca.likeknu.entity.Shuttle;
import com.woopaca.likeknu.entity.ShuttleBus;
import com.woopaca.likeknu.entity.ShuttlePeriod;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.ShuttleBusRepository;
import com.woopaca.likeknu.repository.ShuttlePeriodRepository;
import com.woopaca.likeknu.repository.ShuttleRepository;
import com.woopaca.likeknu.utils.DateTimeUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class ShuttleBusService {

    private static final String VACATION_MESSAGE = "방학 중 운행 없음";
    private static final String ENDED_MESSAGE = "이번 학기 운행 종료";

    private final ShuttleRepository shuttleRepository;
    private final ShuttleBusRepository shuttleBusRepository;
    private final ShuttlePeriodRepository shuttlePeriodRepository;

    public ShuttleBusService(ShuttleRepository shuttleRepository, ShuttleBusRepository shuttleBusRepository,
                             ShuttlePeriodRepository shuttlePeriodRepository) {
        this.shuttleRepository = shuttleRepository;
        this.shuttleBusRepository = shuttleBusRepository;
        this.shuttlePeriodRepository = shuttlePeriodRepository;
    }

    /**
     * 셔틀버스 경로 목록 조회
     *
     * @param campus      캠퍼스
     * @return 캠퍼스별 셔틀버스 경로 목록
     */
    public List<ShuttleListResponse> getRouteList(Campus campus) {
        List<Shuttle> shuttles = shuttleRepository.findByCampusesContains(campus);
        shuttles.sort(Comparator.comparing(Shuttle::getSequence));

        List<ShuttlePeriod> periods = shuttlePeriodRepository.findAll();

        List<ShuttleListResponse> routeList = new ArrayList<>();
        for (Shuttle shuttle : shuttles) {
            LocalDateTime nextDepartureDateTime = shuttle.getNextDepartureDateTime();
            ShuttleOperationResponse operation = ShuttleOperationResponse.of(
                    periods.stream().filter(period -> period.getShuttleType() == shuttle.getShuttleType()).toList(),
                    nextDepartureDateTime.toLocalDate(), LocalDate.now());
            String departureTimeMessage = operation.hasNextDeparture()
                    ? generateDepartureTimeMessage(nextDepartureDateTime)
                    : operation.isOperating() ? ENDED_MESSAGE : VACATION_MESSAGE;

            ShuttleListResponse shuttleListResponse = ShuttleListResponse.of(shuttle, departureTimeMessage, operation);
            routeList.add(shuttleListResponse);
        }

        return routeList;
    }

    private String generateDepartureTimeMessage(LocalDateTime nextDepartureDateTime) {
        StringBuilder message = new StringBuilder();
        String dateMessage = determineDateMessage(nextDepartureDateTime.toLocalDate());
        message.append(dateMessage)
                .append(" ");

        String timeMessage = determineTimeMessage(nextDepartureDateTime.toLocalTime());
        message.append(timeMessage);
        return message.toString();
    }

    private String determineDateMessage(LocalDate nextDepartureDate) {
        LocalDate currentDate = LocalDate.now();
        if (nextDepartureDate.isEqual(currentDate)) {
            return "";
        }

        if (nextDepartureDate.minusDays(1).isEqual(currentDate)) {
            return "내일";
        }

        String displayName = nextDepartureDate.getDayOfWeek()
                .getDisplayName(TextStyle.FULL, Locale.KOREA);
        if (DateTimeUtils.isAnotherWeek(nextDepartureDate, currentDate)) {
            return "다음주 " + displayName;
        }
        return displayName;
    }

    private String determineTimeMessage(LocalTime nextDepartureTime) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("a h시 m분", Locale.KOREA);
        String formattedTime = nextDepartureTime.format(formatter);
        if (formattedTime.contains(" 0분")) {
            return formattedTime.split(" 0분")[0];
        }
        return formattedTime;
    }

    /**
     * 셔틀버스 경유지 및 도착 시간 조회
     *
     * @param shuttleId 셔틀 ID
     * @return 특정 셔틀의 버스 목록과 경유지 및 도착 시간 정보
     */
    public List<ShuttleBusesArrivalTimeResponse> getShuttleBusesArrivalTime(String shuttleId) {
        Shuttle shuttle = shuttleRepository.findById(shuttleId)
                .orElseThrow(() -> new BusinessException(String.format("Shuttle not found [%s]", shuttleId)));
        return shuttleBusRepository.findByShuttle(shuttle)
                .stream()
                .sorted(Comparator.comparing(ShuttleBus::getDepartureTime))
                .map(ShuttleBusesArrivalTimeResponse::of)
                .toList();
    }
}
