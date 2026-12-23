package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;

@Getter
@Table(name = "device_notification")
@IdClass(DeviceNotificationId.class)
@Entity
public class DeviceNotification {

    @Id
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id", nullable = false)
    private Device device;

    @Id
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "notification_id", nullable = false)
    private Notification notification;

    @Column(name = "`read`", nullable = false)
    private boolean read;

    /** 푸시도 함께 보냈는지 여부. 알림이 몰려 내역에만 남긴 경우 false */
    @Column(name = "pushed", nullable = false)
    private boolean pushed;

    protected DeviceNotification() {
    }

    private DeviceNotification(Device device, Notification notification, boolean pushed) {
        this.device = device;
        this.notification = notification;
        this.read = false;
        this.pushed = pushed;
    }

    public static DeviceNotification of(Device device, Notification notification) {
        return new DeviceNotification(device, notification, true);
    }

    public static DeviceNotification of(Device device, Notification notification, boolean pushed) {
        return new DeviceNotification(device, notification, pushed);
    }

    public void markAsRead() {
        this.read = true;
    }
}
