package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.WebsiteCategory;
import com.woopaca.likeknu.WebsiteNotice;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Getter
@Table(name = "website")
@Entity
public class Website {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, unique = true, length = 50)
    private String code;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "description", nullable = false, length = 200)
    private String description;

    @Column(name = "url", length = 300)
    private String url;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "notice")
    private WebsiteNotice notice;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false)
    private WebsiteCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "campus", nullable = false)
    private Campus campus;

    @Column(name = "keywords", length = 300)
    private String keywords;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected Website() {
    }

    @Builder
    public Website(String code, String title, String description, String url, WebsiteNotice notice,
                   WebsiteCategory category, Campus campus, String keywords, int displayOrder, boolean active) {
        this.code = code;
        this.title = title;
        this.description = description;
        this.url = url;
        this.notice = notice;
        this.category = category;
        this.campus = campus == null ? Campus.ALL : campus;
        this.keywords = keywords;
        this.displayOrder = displayOrder;
        this.active = active;
        this.createdAt = LocalDateTime.now();
    }
}
