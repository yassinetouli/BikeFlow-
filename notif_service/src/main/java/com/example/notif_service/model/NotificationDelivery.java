package com.example.notif_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "notification_deliveries")
public class NotificationDelivery {
    @Id
    @Column(name = "event_id", length = 36)
    private String eventId;

    @Column(nullable = false)
    private boolean sent;

    protected NotificationDelivery() {
    }

    public NotificationDelivery(String eventId) {
        this.eventId = eventId;
        this.sent = false;
    }

    public String getEventId() {
        return eventId;
    }

    public boolean isSent() {
        return sent;
    }

    public void markSent() {
        this.sent = true;
    }
}
