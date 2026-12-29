package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.entity.CityBusTimetableHistory;
import com.woopaca.likeknu.entity.OperatingDay;
import com.woopaca.likeknu.entity.Route;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.CityBusRepository;
import com.woopaca.likeknu.repository.CityBusTimetableHistoryRepository;
import com.woopaca.likeknu.repository.RouteRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 자동으로 갱신되지 않는 시내버스 시간표를 고친다.
 * 예산군은 국토교통부 API에 노선이 없고, 공주시 시간표 사이트는 운영 서버에서 열리지 않는다.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AdminCityBusService {

    private static final int GONGJU_CITY_CODE = 34020;
    private static final int MAX_NUMBER_LENGTH = 20;
    private static final String BUS_COLOR = "95C53C";
    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):?(\\d{2})");
    private static final Pattern FIRST_NUMBER = Pattern.compile("\\d{1,9}");
    /** 0시가 넘은 출발은 막차 쪽으로 본다. */
    private static final Comparator<LocalTime> TIME_ORDER = OperatingDay.order(LocalTime.NOON);
    private static final Comparator<String> NUMBER_ORDER = Comparator
            .comparingInt(AdminCityBusService::firstNumber)
            .thenComparing(Comparator.naturalOrder());

    private final RouteRepository routeRepository;
    private final CityBusRepository cityBusRepository;
    private final CityBusTimetableHistoryRepository historyRepository;
    private final EntityManager entityManager;

    public List<RouteGroup> findRoutes() {
        return Arrays.stream(Campus.values())
                .map(campus -> new RouteGroup(campus.getName(), routeRepository.findByCampus(campus).stream()
                        .filter(AdminCityBusService::isManaged)
                        .sorted(Comparator.comparing(Route::getSequence))
                        .map(this::toView)
                        .toList()))
                .filter(group -> !group.routes().isEmpty())
                .toList();
    }

    public RouteView getRoute(String routeId) {
        return toView(findRoute(routeId));
    }

    public TimetableForm getForm(String routeId) {
        Map<String, SortedSet<LocalTime>> timetable = currentTimetable(findRoute(routeId));
        List<Row> rows = timetable.entrySet().stream()
                .map(entry -> new Row(entry.getKey(), format(entry.getValue()), null))
                .toList();
        return new TimetableForm(rows, write(timetable));
    }

    /** 잘못 입력한 줄에 이유를 붙인다. 번호와 시간이 모두 빈 줄은 뺀다. */
    public TimetableForm validate(String routeId, TimetableForm form) {
        Route route = findRoute(routeId);
        Map<String, SortedSet<LocalTime>> current = currentTimetable(route);
        Set<String> numbers = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        for (Row row : form.rows()) {
            String number = row.number().strip().replaceAll("\\s+", " ");
            if (number.isEmpty() && row.times().isBlank()) {
                continue;
            }
            String error = findNumberError(number, numbers.add(number), canChangeBuses(route));
            if (error == null) {
                // 새벽에 연결됐지만 시간표를 받지 못한 버스는 비어 있을 수 있고, 삭제할 수도 없다.
                boolean canBeEmpty = !canChangeBuses(route) && current.getOrDefault(number, new TreeSet<>()).isEmpty();
                error = findTimesError(row.times(), canBeEmpty);
            }
            rows.add(new Row(number, row.times(), error));
        }
        if (!canChangeBuses(route) && !numbers.equals(current.keySet())) {
            throw new BusinessException("이 노선은 버스를 추가하거나 삭제할 수 없어요.");
        }
        return new TimetableForm(rows, form.snapshot());
    }

    private static String findNumberError(String number, boolean isNewNumber, boolean canChangeBuses) {
        if (number.isEmpty()) {
            return "버스 번호를 입력해 주세요.";
        }
        if (canChangeBuses && number.length() > MAX_NUMBER_LENGTH) {
            return "버스 번호를 %d자 이하로 입력해 주세요.".formatted(MAX_NUMBER_LENGTH);
        }
        if (!isNewNumber) {
            return "같은 번호가 이미 있어요.";
        }
        return null;
    }

    private static String findTimesError(String times, boolean canBeEmpty) {
        try {
            return parseTimes(times).isEmpty() && !canBeEmpty ? "출발 시간을 하나 이상 입력해 주세요." : null;
        } catch (BusinessException exception) {
            return exception.getMessage();
        }
    }

    public Preview preview(String routeId, TimetableForm form) {
        Route route = findRoute(routeId);
        return compare(currentTimetable(route), read(form));
    }

    @Transactional
    public void update(String routeId, TimetableForm form) {
        Route route = lockRoute(routeId);
        Map<String, SortedSet<LocalTime>> current = currentTimetable(route);
        checkUnchanged(current, form.snapshot());
        historyRepository.save(new CityBusTimetableHistory(routeId, write(current), LocalDateTime.now()));
        apply(route, read(form));
    }

    public UndoPreview previewUndo(String routeId) {
        Route route = findRoute(routeId);
        Map<String, SortedSet<LocalTime>> current = currentTimetable(route);
        return new UndoPreview(compare(current, toRestored(route, current, findHistory(routeId))), write(current));
    }

    /** @param snapshot 되돌릴 내용을 확인할 때의 시간표 */
    @Transactional
    public void undo(String routeId, String snapshot) {
        Route route = lockRoute(routeId);
        CityBusTimetableHistory history = findHistory(routeId);
        Map<String, SortedSet<LocalTime>> current = currentTimetable(route);
        checkUnchanged(current, snapshot);
        apply(route, toRestored(route, current, history));
        historyRepository.delete(history);
    }

    /** 되돌린 뒤의 시간표. 자동으로 연결되는 노선은 버스를 그대로 두고, 지금 있는 버스의 시간만 되돌린다. */
    private static Map<String, SortedSet<LocalTime>> toRestored(Route route, Map<String, SortedSet<LocalTime>> current,
                                                                CityBusTimetableHistory history) {
        Map<String, SortedSet<LocalTime>> previous = read(history.getTimetable());
        if (canChangeBuses(route)) {
            return previous;
        }
        Map<String, SortedSet<LocalTime>> restored = new TreeMap<>(NUMBER_ORDER);
        current.forEach((number, times) -> restored.put(number, previous.getOrDefault(number, times)));
        return restored;
    }

    private void apply(Route route, Map<String, SortedSet<LocalTime>> timetable) {
        Map<String, SortedSet<LocalTime>> remaining = new TreeMap<>(timetable);
        List<CityBus> removedBuses = new ArrayList<>();
        for (CityBus bus : managedBuses(route)) {
            SortedSet<LocalTime> times = remaining.remove(bus.getBusNumber());
            if (times != null) {
                bus.updateTimetable(times);
            } else if (canChangeBuses(route)) {
                removedBuses.add(bus);
            } else {
                // 번호가 같은 버스가 더 있으면 화면에서 합쳐 보여준 시간을 첫 버스에만 둔다.
                bus.updateTimetable(List.of());
            }
        }
        if (!canChangeBuses(route)) {
            return;
        }
        List<CityBus> buses = new ArrayList<>(route.getBuses());
        buses.removeAll(removedBuses);
        remaining.forEach((number, times) -> buses.add(cityBusRepository.save(CityBus.builder()
                .busNumber(number)
                .busName(number)
                .busColor(BUS_COLOR)
                .busStop(route.getDepartureStop())
                .isRealtime(false)
                .arrivalTimes(new ArrayList<>(times))
                .build())));
        route.updateBuses(buses);
        removedBuses.stream()
                .filter(bus -> bus.getRoutes().stream().allMatch(route::equals))
                .forEach(cityBusRepository::delete);
    }

    private static Preview compare(Map<String, SortedSet<LocalTime>> before, Map<String, SortedSet<LocalTime>> after) {
        Set<String> numbers = new TreeSet<>(NUMBER_ORDER);
        numbers.addAll(before.keySet());
        numbers.addAll(after.keySet());
        List<Change> changes = numbers.stream()
                .map(number -> {
                    Collection<LocalTime> oldTimes = before.getOrDefault(number, new TreeSet<>());
                    Collection<LocalTime> newTimes = after.getOrDefault(number, new TreeSet<>());
                    return new Change(number, !before.containsKey(number), !after.containsKey(number),
                            oldTimes.size(), newTimes.size(),
                            newTimes.stream().filter(time -> !oldTimes.contains(time)).toList(),
                            oldTimes.stream().filter(time -> !newTimes.contains(time)).toList());
                })
                .filter(change -> change.isNew() || change.isRemoved()
                        || !change.added().isEmpty() || !change.removed().isEmpty())
                .toList();
        return new Preview(changes, countTimes(after) * 2 < countTimes(before));
    }

    private static int countTimes(Map<String, SortedSet<LocalTime>> timetable) {
        return timetable.values().stream().mapToInt(Collection::size).sum();
    }

    private static void checkUnchanged(Map<String, SortedSet<LocalTime>> current, String snapshot) {
        if (!current.equals(read(snapshot))) {
            throw new BusinessException("그사이 시간표가 바뀌어 저장하지 못했어요. 지금 시간표를 확인하고 다시 고쳐 주세요.");
        }
    }

    private RouteView toView(Route route) {
        Map<String, SortedSet<LocalTime>> timetable = currentTimetable(route);
        return new RouteView(route.getId(), "%s → %s".formatted(route.getOrigin(), route.getDestination()),
                route.getDepartureStop(),
                canChangeBuses(route), timetable.size(), countTimes(timetable),
                historyRepository.findFirstByRouteIdOrderByIdDesc(route.getId())
                        .map(CityBusTimetableHistory::getCreatedAt)
                        .orElse(null));
    }

    private Route findRoute(String routeId) {
        return routeRepository.findById(routeId)
                .filter(AdminCityBusService::isManaged)
                .orElseThrow(() -> new BusinessException("시간표를 고칠 수 있는 노선이 아니에요."));
    }

    /** 동시에 저장하면 하나씩 처리하고, 기다리는 동안 바뀐 시간표를 다시 읽는다. */
    private Route lockRoute(String routeId) {
        routeRepository.findByIdForUpdate(routeId);
        // 요청 하나가 같은 영속성 컨텍스트를 쓰므로, 입력을 검사할 때 읽은 값을 비운다.
        entityManager.clear();
        return findRoute(routeId);
    }

    private CityBusTimetableHistory findHistory(String routeId) {
        return historyRepository.findFirstByRouteIdOrderByIdDesc(routeId)
                .orElseThrow(() -> new BusinessException("되돌릴 시간표가 없어요."));
    }

    private Map<String, SortedSet<LocalTime>> currentTimetable(Route route) {
        Map<String, SortedSet<LocalTime>> timetable = new TreeMap<>(NUMBER_ORDER);
        managedBuses(route).forEach(bus -> timetable.computeIfAbsent(bus.getBusNumber(), number -> new TreeSet<>(TIME_ORDER))
                .addAll(bus.getArrivalTimes()));
        return timetable;
    }

    private List<CityBus> managedBuses(Route route) {
        return cityBusRepository.findByRoutesContaining(route).stream()
                .filter(AdminCityBusService::isManaged)
                .toList();
    }

    private static boolean isManaged(Route route) {
        return canChangeBuses(route) || route.getBuses().stream().anyMatch(AdminCityBusService::isManaged);
    }

    /** TAGO에서 찾은 버스는 매일 다시 연결되므로 시간만 고칠 수 있다. */
    private static boolean canChangeBuses(Route route) {
        return route.getDepartureStopCode() == null;
    }

    private static boolean isManaged(CityBus bus) {
        return !Boolean.TRUE.equals(bus.getIsRealtime())
                && (bus.getTagoCityCode() == null || bus.getTagoCityCode() == GONGJU_CITY_CODE);
    }

    private static Map<String, SortedSet<LocalTime>> read(TimetableForm form) {
        return form.rows().stream()
                .collect(Collectors.toMap(Row::number, row -> parseTimes(row.times()),
                        (first, second) -> first, () -> new TreeMap<>(NUMBER_ORDER)));
    }

    private static Map<String, SortedSet<LocalTime>> read(String snapshot) {
        Map<String, SortedSet<LocalTime>> timetable = new TreeMap<>(NUMBER_ORDER);
        snapshot.lines().forEach(line -> {
            String[] parts = line.split("\t", 2);
            timetable.put(parts[0], parts.length == 2 ? parseTimes(parts[1]) : new TreeSet<>(TIME_ORDER));
        });
        return timetable;
    }

    private static String write(Map<String, SortedSet<LocalTime>> timetable) {
        return timetable.entrySet().stream()
                .map(entry -> entry.getKey() + "\t" + format(entry.getValue()))
                .collect(Collectors.joining("\n"));
    }

    private static String format(Collection<LocalTime> times) {
        return times.stream().map(LocalTime::toString).collect(Collectors.joining(" "));
    }

    private static SortedSet<LocalTime> parseTimes(String text) {
        SortedSet<LocalTime> times = new TreeSet<>(TIME_ORDER);
        for (String value : text.split("[\\s,]+")) {
            if (!value.isEmpty()) {
                times.add(parseTime(value));
            }
        }
        return times;
    }

    private static LocalTime parseTime(String value) {
        Matcher matcher = TIME.matcher(value);
        if (matcher.matches()) {
            try {
                return LocalTime.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
            } catch (DateTimeException ignored) {
                // 25:00처럼 없는 시간은 아래에서 알린다.
            }
        }
        throw new BusinessException("‘%s’는 올바른 시간이 아니에요.".formatted(value));
    }

    private static int firstNumber(String busNumber) {
        Matcher matcher = FIRST_NUMBER.matcher(busNumber);
        return matcher.find() ? Integer.parseInt(matcher.group()) : Integer.MAX_VALUE;
    }

    public record RouteGroup(String name, List<RouteView> routes) {
    }

    /** @param updatedAt 마지막으로 고친 시각. 되돌릴 시간표가 없으면 null */
    public record RouteView(String id, String name, String departureStop, boolean canChangeBuses, int busCount, int timeCount,
                            LocalDateTime updatedAt) {
    }

    /** @param snapshot 수정 화면을 열었을 때의 시간표 */
    public record TimetableForm(List<Row> rows, String snapshot) {

        public boolean hasError() {
            return rows.stream().anyMatch(row -> row.error() != null);
        }
    }

    public record Row(String number, String times, String error) {
    }

    /** @param isLargeDecrease 운행 횟수가 절반 넘게 줄어드는지 */
    public record Preview(List<Change> changes, boolean isLargeDecrease) {
    }

    public record UndoPreview(Preview preview, String snapshot) {
    }

    public record Change(String number, boolean isNew, boolean isRemoved, int beforeCount, int afterCount,
                         List<LocalTime> added, List<LocalTime> removed) {
    }
}
