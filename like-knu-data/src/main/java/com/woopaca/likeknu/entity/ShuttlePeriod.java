package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.ShuttleType;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;

import java.io.Serializable;
import java.time.LocalDate;

/** 셔틀버스를 운행하는 기간. 학기마다 하나씩 있다. */
@Getter
@Table(name = "shuttle_period")
@Entity
public class ShuttlePeriod {

    @EmbeddedId
    private Id id;

    private LocalDate endDate;

    private String name;

    protected ShuttlePeriod() {
    }

    public ShuttlePeriod(ShuttleType shuttleType, LocalDate startDate, LocalDate endDate, String name) {
        this.id = new Id(shuttleType, startDate);
        this.endDate = endDate;
        this.name = name;
    }

    public ShuttleType getShuttleType() {
        return id.shuttleType();
    }

    public LocalDate getStartDate() {
        return id.startDate();
    }

    public boolean contains(LocalDate date) {
        return !date.isBefore(getStartDate()) && !date.isAfter(endDate);
    }

    @Embeddable
    public record Id(@Enumerated(EnumType.STRING) ShuttleType shuttleType, LocalDate startDate)
            implements Serializable {
    }
}
