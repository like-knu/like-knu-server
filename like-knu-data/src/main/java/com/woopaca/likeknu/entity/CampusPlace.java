package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.CampusPlaceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Builder;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 캠퍼스 맵에 표시하는 교내 장소.
 */
@Getter
@Table(
        name = "campus_place",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_campus_place_campus_name",
                columnNames = {"campus", "name"}
        )
)
@Entity
public class CampusPlace {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "campus", nullable = false, length = 20)
    private Campus campus;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "type", nullable = false, length = 20)
    private CampusPlaceType type;

    @Column(name = "latitude", nullable = false, precision = 9, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", nullable = false, precision = 10, scale = 7)
    private BigDecimal longitude;

    /** 검색에 쓰는 별칭. 쉼표로 구분한다. */
    @Column(name = "keywords", length = 200)
    private String keywords;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected CampusPlace() {
    }

    @Builder
    public CampusPlace(Campus campus, String name, CampusPlaceType type, BigDecimal latitude, BigDecimal longitude,
                       String keywords, boolean active) {
        this.campus = campus;
        this.name = name;
        this.type = type;
        this.latitude = latitude;
        this.longitude = longitude;
        this.keywords = keywords;
        this.active = active;
        this.createdAt = LocalDateTime.now();
    }
}
