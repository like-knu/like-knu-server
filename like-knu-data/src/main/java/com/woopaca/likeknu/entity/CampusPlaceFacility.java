package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.CampusFacilityCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Builder;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 건물 안의 시설이나 사무실.
 */
@Getter
@Table(
        name = "campus_place_facility",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_campus_place_facility",
                columnNames = {"place_id", "floor", "name"}
        )
)
@Entity
public class CampusPlaceFacility {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "place_id", nullable = false)
    private CampusPlace place;

    /** 지하는 음수, 층을 모르면 null. */
    @Column(name = "floor")
    private Integer floor;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    /** 지도 필터에 쓰는 종류. 필터에 해당하지 않으면 null. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "category", length = 20)
    private CampusFacilityCategory category;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected CampusPlaceFacility() {
    }

    @Builder
    public CampusPlaceFacility(CampusPlace place, Integer floor, String name, CampusFacilityCategory category,
                               int displayOrder, boolean active) {
        this.place = place;
        this.floor = floor;
        this.name = name;
        this.category = category;
        this.displayOrder = displayOrder;
        this.active = active;
        this.createdAt = LocalDateTime.now();
    }
}
