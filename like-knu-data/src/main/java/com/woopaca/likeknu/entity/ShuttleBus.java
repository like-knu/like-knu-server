package com.woopaca.likeknu.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Getter
@Table(name = "shuttle_bus")
@Entity
public class ShuttleBus {

    @Id
    private String id;

    private String busName;

    @JoinColumn(name = "shuttle_id")
    @ManyToOne(fetch = FetchType.LAZY)
    private Shuttle shuttle;

    @CollectionTable(name = "shuttle_time", joinColumns = @JoinColumn(name = "bus_id"))
    @ElementCollection(fetch = FetchType.LAZY)
    private List<ShuttleTime> shuttleTimes = new ArrayList<>();

    protected ShuttleBus() {
    }

    @Builder
    public ShuttleBus(String busName, Shuttle shuttle, List<ShuttleTime> shuttleTimes) {
        this.busName = busName;
        this.shuttle = shuttle;
        this.shuttleTimes = shuttleTimes;
    }

    public LocalTime getDepartureTime() {
        return shuttleTimes.stream()
                .map(ShuttleTime::getArrivalTime)
                .min(LocalTime::compareTo)
                .orElse(LocalTime.of(23, 59, 59));
    }

    /** 버스가 들르는 순서로 정렬한 정류장과 시각 */
    public List<ShuttleTime> getSortedShuttleTimes() {
        return shuttleTimes.stream()
                .sorted(Comparator.comparing(ShuttleTime::getArrivalTime).thenComparing(ShuttleTime::getSequence))
                .toList();
    }

    /** @param times {@link #getSortedShuttleTimes()}와 같은 순서의 새 시각 */
    public void changeTimes(List<LocalTime> times) {
        List<ShuttleTime> stops = getSortedShuttleTimes();
        if (stops.size() != times.size()) {
            throw new IllegalArgumentException("정류장과 시각의 개수가 달라요.");
        }
        shuttleTimes.clear();
        for (int i = 0; i < stops.size(); i++) {
            shuttleTimes.add(new ShuttleTime(stops.get(i).getSequence(), stops.get(i).getArrivalStop(), times.get(i)));
        }
    }

    public boolean isAvailableToday() {
        return getDepartureTime().isAfter(LocalTime.now());
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) return true;
        if (object == null || getClass() != object.getClass()) return false;

        ShuttleBus that = (ShuttleBus) object;

        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : 0;
    }
}
