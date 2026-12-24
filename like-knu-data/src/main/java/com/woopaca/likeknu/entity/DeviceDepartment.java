package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 기기에서 고른 학과. 한 기기는 한 학과만 고를 수 있고, 행이 없으면 고르지 않은 것이다.
 */
@Getter
@Table(name = "device_department")
@Entity
public class DeviceDepartment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id", nullable = false, unique = true)
    private Device device;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    /** 새 학과 공지 알림을 받는지 여부 */
    @Column(name = "notification", nullable = false)
    private boolean notification;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected DeviceDepartment() {
    }

    public DeviceDepartment(Device device, Department department, boolean notification) {
        this.device = device;
        this.department = department;
        this.notification = notification;
        this.createdAt = LocalDateTime.now();
    }

    public void update(Department department, boolean notification) {
        this.department = department;
        this.notification = notification;
    }
}
