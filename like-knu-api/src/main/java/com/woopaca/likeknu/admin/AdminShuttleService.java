package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.ShuttleType;
import com.woopaca.likeknu.entity.Shuttle;
import com.woopaca.likeknu.entity.ShuttleBus;
import com.woopaca.likeknu.entity.ShuttlePeriod;
import com.woopaca.likeknu.entity.ShuttleTime;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.ShuttleBusRepository;
import com.woopaca.likeknu.repository.ShuttlePeriodRepository;
import com.woopaca.likeknu.repository.ShuttleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 셔틀버스의 운행 기간, 안내문, 요일, 시각을 고친다. 노선과 정류장은 추가하거나 지우지 않는다. */
@Slf4j
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AdminShuttleService {

    private static final int MAX_NOTE_LENGTH = 100;
    private static final int MAX_NAME_LENGTH = 20;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy년 M월 d일");
    private static final DateTimeFormatter DATE_IN_SAME_YEAR = DateTimeFormatter.ofPattern("M월 d일");
    private static final List<ShuttleType> TYPES = List.of(ShuttleType.CIRCULAR_BUS, ShuttleType.SCHOOL_BUS);

    private final ShuttleRepository shuttleRepository;
    private final ShuttleBusRepository shuttleBusRepository;
    private final ShuttlePeriodRepository periodRepository;

    public List<RouteGroup> findRoutes() {
        Map<String, List<String>> departureTimes = shuttleBusRepository.findAllBy().stream()
                .sorted(Comparator.comparing(ShuttleBus::getDepartureTime))
                .collect(Collectors.groupingBy(bus -> bus.getShuttle().getId(),
                        Collectors.mapping(bus -> TIME.format(bus.getDepartureTime()), Collectors.toList())));
        List<Shuttle> shuttles = shuttleRepository.findAll();
        return TYPES.stream()
                .map(type -> new RouteGroup(nameOf(type), shuttles.stream()
                        .filter(shuttle -> shuttle.getShuttleType() == type)
                        .sorted(Comparator.comparing(Shuttle::getSequence))
                        .map(shuttle -> new RouteItem(shuttle.getId(), nameOf(shuttle),
                                departureTimes.getOrDefault(shuttle.getId(), List.of())))
                        .toList()))
                .toList();
    }

    public RouteView getRoute(String id) {
        Shuttle shuttle = findShuttle(id);
        List<ShuttleBus> buses = findBuses(shuttle);
        AtomicInteger index = new AtomicInteger();
        return new RouteView(id, nameOf(shuttle),
                Stream.of(DayOfWeek.values())
                        .filter(day -> day.compareTo(DayOfWeek.FRIDAY) <= 0 || shuttle.getOperatingDays().contains(day))
                        .map(day -> new DayOption(day, nameOf(day)))
                        .toList(),
                buses.stream()
                        .map(bus -> new BusView(TIME.format(bus.getDepartureTime()), bus.getBusName(),
                                bus.getSortedShuttleTimes().stream()
                                        .map(time -> new StopView(index.getAndIncrement(), time.getArrivalStop(),
                                                TIME.format(time.getArrivalTime())))
                                        .toList()))
                        .toList(),
                new RouteForm(shuttle.getNote(), List.copyOf(shuttle.getOperatingDays()),
                        buses.stream()
                                .flatMap(bus -> bus.getSortedShuttleTimes().stream())
                                .map(time -> TIME.format(time.getArrivalTime()))
                                .toList(),
                        snapshotOf(shuttle, buses)));
    }

    /** 저장하면 바뀌는 내용. 값이 잘못됐거나 바뀐 것이 없으면 예외를 던진다. */
    public List<Change> previewRoute(String id, RouteForm form) {
        Shuttle shuttle = findShuttle(id);
        return prepareRoute(shuttle, findBuses(shuttle), form).changes();
    }

    @Transactional
    public void updateRoute(String id, RouteForm form) {
        Shuttle shuttle = findShuttle(id);
        List<ShuttleBus> buses = findBuses(shuttle);
        RouteUpdate update = prepareRoute(shuttle, buses, form);
        shuttle.updateOperation(update.note(), update.operatingDays());
        update.times().forEach(ShuttleBus::changeTimes);
        log.info("[AdminShuttle] 노선 수정. shuttleId: {}, changes: {}", id, update.changes());
    }

    private RouteUpdate prepareRoute(Shuttle shuttle, List<ShuttleBus> buses, RouteForm form) {
        // 시각은 화면에 나온 순서로 받으므로, 그사이 시간표가 바뀌었으면 엉뚱한 정류장에 저장하지 않게 막는다.
        if (!snapshotOf(shuttle, buses).equals(form.snapshot())) {
            throw new BusinessException("그사이 다른 곳에서 노선 정보가 바뀌었어요. 노선을 다시 열어 고쳐 주세요.");
        }
        String note = strip(form.note());
        if (note != null && note.length() > MAX_NOTE_LENGTH) {
            throw new BusinessException(String.format("안내문을 %d자 이하로 입력해 주세요.", MAX_NOTE_LENGTH));
        }
        if (form.days() == null || form.days().isEmpty()) {
            throw new BusinessException("운행 요일을 하나 이상 골라 주세요.");
        }
        EnumSet<DayOfWeek> days = EnumSet.copyOf(form.days());

        List<Change> changes = new ArrayList<>();
        if (!Objects.equals(strip(shuttle.getNote()), note)) {
            changes.add(new Change("안내문", textOf(strip(shuttle.getNote())), textOf(note)));
        }
        if (!shuttle.getOperatingDays().equals(days)) {
            changes.add(new Change("운행 요일", textOf(shuttle.getOperatingDays()), textOf(days)));
        }
        Map<ShuttleBus, List<LocalTime>> changedTimes = new LinkedHashMap<>();
        List<LocalTime> times = parseTimes(form.times(), buses);
        int index = 0;
        for (ShuttleBus bus : buses) {
            List<ShuttleTime> stops = bus.getSortedShuttleTimes();
            List<LocalTime> busTimes = times.subList(index, index + stops.size());
            index += stops.size();
            List<Change> busChanges = compareTimes(bus, stops, busTimes);
            if (!busChanges.isEmpty()) {
                changes.addAll(busChanges);
                changedTimes.put(bus, List.copyOf(busTimes));
            }
        }
        if (changes.isEmpty()) {
            throw new BusinessException("바뀐 내용이 없어요.");
        }
        return new RouteUpdate(note, days, changedTimes, changes);
    }

    private static List<LocalTime> parseTimes(List<String> values, List<ShuttleBus> buses) {
        int count = buses.stream().mapToInt(bus -> bus.getShuttleTimes().size()).sum();
        List<String> times = values == null ? List.of() : values;
        if (times.size() != count) {
            throw new BusinessException("시각을 모두 입력해 주세요.");
        }
        try {
            return times.stream().map(time -> LocalTime.parse(time, TIME)).toList();
        } catch (DateTimeParseException exception) {
            throw new BusinessException("시각을 모두 입력해 주세요.");
        }
    }

    private static List<Change> compareTimes(ShuttleBus bus, List<ShuttleTime> stops, List<LocalTime> times) {
        String busName = TIME.format(bus.getDepartureTime()) + " 출발"
                + (StringUtils.hasText(bus.getBusName()) ? " · " + bus.getBusName() : "");
        List<Change> changes = new ArrayList<>();
        for (int i = 0; i < stops.size(); i++) {
            ShuttleTime stop = stops.get(i);
            if (i > 0 && times.get(i).isBefore(times.get(i - 1))) {
                throw new BusinessException(String.format("%s 버스의 %s 시각이 앞 정류장보다 빨라요.", busName, stop.getArrivalStop()));
            }
            String before = TIME.format(stop.getArrivalTime());
            String after = TIME.format(times.get(i));
            if (!before.equals(after)) {
                changes.add(new Change(busName + " · " + stop.getArrivalStop(), before, after));
            }
        }
        return changes;
    }

    public List<PeriodView> findPeriods() {
        return periodRepository.findAll().stream()
                .sorted(Comparator.comparing(ShuttlePeriod::getStartDate).reversed()
                        .thenComparing(period -> TYPES.indexOf(period.getShuttleType())))
                .map(period -> toView(period, today()))
                .toList();
    }

    public PeriodView getPeriod(ShuttleType type, LocalDate startDate) {
        return toView(findPeriod(type, startDate), today());
    }

    public List<Change> previewNewPeriods(PeriodForm form) {
        return prepareNewPeriods(form).stream()
                .map(period -> new Change(nameOf(period.getShuttleType()), null, textOf(period)))
                .toList();
    }

    @Transactional
    public void createPeriods(PeriodForm form) {
        List<ShuttlePeriod> periods = prepareNewPeriods(form);
        periodRepository.saveAll(periods);
        log.info("[AdminShuttle] 운행 기간 추가. {}", periods.stream().map(AdminShuttleService::textOf).toList());
    }

    private List<ShuttlePeriod> prepareNewPeriods(PeriodForm form) {
        if (form.types() == null || form.types().isEmpty()) {
            throw new BusinessException("적용할 버스를 하나 이상 골라 주세요.");
        }
        return TYPES.stream()
                .filter(form.types()::contains)
                .map(type -> toPeriod(type, form, null))
                .toList();
    }

    public List<Change> previewPeriod(ShuttleType type, LocalDate startDate, PeriodForm form) {
        ShuttlePeriod before = findPeriod(type, startDate);
        String beforeText = textOf(before);
        if (!beforeText.equals(form.snapshot())) {
            throw new BusinessException("그사이 다른 곳에서 운행 기간이 바뀌었어요. 운행 기간을 다시 열어 고쳐 주세요.");
        }
        String afterText = textOf(toPeriod(type, form, before));
        if (beforeText.equals(afterText)) {
            throw new BusinessException("바뀐 내용이 없어요.");
        }
        return List.of(new Change(nameOf(type), beforeText, afterText));
    }

    @Transactional
    public void updatePeriod(ShuttleType type, LocalDate startDate, PeriodForm form) {
        ShuttlePeriod before = findPeriod(type, startDate);
        String beforeText = textOf(before);
        if (!beforeText.equals(form.snapshot())) {
            throw new BusinessException("그사이 다른 곳에서 운행 기간이 바뀌었어요. 운행 기간을 다시 열어 고쳐 주세요.");
        }
        ShuttlePeriod after = toPeriod(type, form, before);
        // 시작일이 기본 키라서 바뀌면 지우고 새로 넣는다.
        if (!after.getStartDate().equals(startDate)) {
            periodRepository.delete(before);
        }
        periodRepository.save(after);
        log.info("[AdminShuttle] 운행 기간 수정. {}: {} -> {}", type, beforeText, textOf(after));
    }

    @Transactional
    public void deletePeriod(ShuttleType type, LocalDate startDate) {
        ShuttlePeriod period = findPeriod(type, startDate);
        if (!period.getStartDate().isAfter(today())) {
            throw new BusinessException("이미 시작한 운행 기간은 지울 수 없어요.");
        }
        periodRepository.delete(period);
        log.info("[AdminShuttle] 운행 기간 삭제. {}: {}", type, textOf(period));
    }

    /** @param editing 고치고 있는 기간. 새로 추가하면 null */
    private ShuttlePeriod toPeriod(ShuttleType type, PeriodForm form, ShuttlePeriod editing) {
        String name = strip(form.name());
        if (name == null || name.length() > MAX_NAME_LENGTH) {
            throw new BusinessException(String.format("학기 이름을 %d자 이하로 입력해 주세요.", MAX_NAME_LENGTH));
        }
        if (form.startDate() == null || form.endDate() == null || form.endDate().isBefore(form.startDate())) {
            throw new BusinessException("마지막 운행일을 첫 운행일과 같거나 늦게 정해 주세요.");
        }
        periodRepository.findAll().stream()
                .filter(period -> period.getShuttleType() == type)
                .filter(period -> editing == null || !period.getStartDate().equals(editing.getStartDate()))
                .filter(period -> !form.endDate().isBefore(period.getStartDate())
                        && !form.startDate().isAfter(period.getEndDate()))
                .findFirst()
                .ifPresent(period -> {
                    throw new BusinessException(String.format("%s의 다른 운행 기간과 겹쳐요. (%s)", nameOf(type), textOf(period)));
                });
        return new ShuttlePeriod(type, form.startDate(), form.endDate(), name);
    }

    private Shuttle findShuttle(String id) {
        return shuttleRepository.findById(id)
                .orElseThrow(() -> new BusinessException("노선을 찾을 수 없어요."));
    }

    private List<ShuttleBus> findBuses(Shuttle shuttle) {
        return shuttleBusRepository.findByShuttle(shuttle).stream()
                .sorted(Comparator.comparing(ShuttleBus::getDepartureTime).thenComparing(ShuttleBus::getId))
                .toList();
    }

    private ShuttlePeriod findPeriod(ShuttleType type, LocalDate startDate) {
        return periodRepository.findById(new ShuttlePeriod.Id(type, startDate))
                .orElseThrow(() -> new BusinessException("운행 기간을 찾을 수 없어요."));
    }

    private static String snapshotOf(Shuttle shuttle, List<ShuttleBus> buses) {
        String content = shuttle.getNote() + shuttle.getOperatingDays() + buses.stream()
                .map(bus -> bus.getId() + bus.getSortedShuttleTimes())
                .toList();
        return Integer.toHexString(content.hashCode());
    }

    private static PeriodView toView(ShuttlePeriod period, LocalDate today) {
        PeriodStatus status = period.getStartDate().isAfter(today) ? PeriodStatus.SCHEDULED
                : period.contains(today) ? PeriodStatus.OPERATING : PeriodStatus.ENDED;
        return new PeriodView(period.getShuttleType(), nameOf(period.getShuttleType()), period.getName(),
                period.getStartDate(), period.getEndDate(), datesOf(period), status, textOf(period));
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Seoul"));
    }

    private static String nameOf(ShuttleType type) {
        return type == ShuttleType.CIRCULAR_BUS ? "순환버스" : "등교버스";
    }

    private static String nameOf(Shuttle shuttle) {
        return shuttle.getOrigin() + " → " + shuttle.getDestination();
    }

    private static String nameOf(DayOfWeek day) {
        return day.getDisplayName(TextStyle.SHORT, Locale.KOREAN);
    }

    private static String textOf(String value) {
        return value == null ? "없음" : value;
    }

    private static String textOf(Collection<DayOfWeek> days) {
        return days.isEmpty() ? "없음" : days.stream().map(AdminShuttleService::nameOf).collect(Collectors.joining(", "));
    }

    private static String textOf(ShuttlePeriod period) {
        return period.getName() + " · " + datesOf(period);
    }

    private static String datesOf(ShuttlePeriod period) {
        boolean isSameYear = period.getStartDate().getYear() == period.getEndDate().getYear();
        return DATE.format(period.getStartDate()) + " ~ "
                + (isSameYear ? DATE_IN_SAME_YEAR : DATE).format(period.getEndDate());
    }

    private static String strip(String value) {
        // 여러 줄 입력 칸은 줄바꿈을 CRLF로 보낸다.
        return StringUtils.hasText(value) ? value.strip().replace("\r\n", "\n") : null;
    }

    public enum PeriodStatus {
        SCHEDULED("예정"), OPERATING("운행 중"), ENDED("종료");

        private final String description;

        PeriodStatus(String description) {
            this.description = description;
        }

        public String getDescription() {
            return description;
        }
    }

    public record RouteGroup(String name, List<RouteItem> routes) {
    }

    public record RouteItem(String id, String name, List<String> departureTimes) {
    }

    /** @param form 지금 저장된 값 */
    public record RouteView(String id, String name, List<DayOption> days, List<BusView> buses, RouteForm form) {
    }

    public record DayOption(DayOfWeek value, String name) {
    }

    public record BusView(String departureTime, String name, List<StopView> stops) {
    }

    /** @param index {@link RouteForm#times()}에서의 위치 */
    public record StopView(int index, String name, String time) {
    }

    /**
     * @param times    화면에 나온 순서로 이어 붙인 모든 버스의 정류장 시각
     * @param snapshot 화면을 열었을 때의 노선 정보를 나타내는 값
     */
    public record RouteForm(String note, List<DayOfWeek> days, List<String> times, String snapshot) {
    }

    private record RouteUpdate(String note, EnumSet<DayOfWeek> operatingDays, Map<ShuttleBus, List<LocalTime>> times,
                               List<Change> changes) {
    }

    /** @param before 새로 추가하는 값이면 null */
    public record Change(String target, String before, String after) {
    }

    public record PeriodView(ShuttleType type, String typeName, String name, LocalDate startDate, LocalDate endDate,
                             String dates, PeriodStatus status, String snapshot) {

        public PeriodForm toForm() {
            return new PeriodForm(name, List.of(type), startDate, endDate, snapshot);
        }
    }

    /** @param snapshot 화면을 열었을 때의 운행 기간을 나타내는 값. 새로 추가하면 null */
    public record PeriodForm(String name, List<ShuttleType> types,
                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate, String snapshot) {
    }
}
