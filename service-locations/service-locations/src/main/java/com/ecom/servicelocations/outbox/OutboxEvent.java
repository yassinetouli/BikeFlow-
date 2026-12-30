package com.ecom.servicelocations.outbox;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "outbox_event")
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, unique = true, length = 36)
    private String eventId;

    @Column(name = "cle_partition", nullable = false, length = 255)
    private String clePartition;

    @Column(nullable = false, length = 255)
    private String topic;

    @Column(nullable = false, length = 65535)
    private String payload;

    @Column(nullable = false)
    private int statut;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    @Column(name = "envoye_le")
    private Instant envoyeLe;

    public OutboxEvent() {
    }

    public OutboxEvent(String eventId, String clePartition, String topic, String payload, int statut, Instant creeLe) {
        this.eventId = eventId;
        this.clePartition = clePartition;
        this.topic = topic;
        this.payload = payload;
        this.statut = statut;
        this.creeLe = creeLe;
    }

    public Long getId() { return id; }
    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public String getClePartition() { return clePartition; }
    public void setClePartition(String clePartition) { this.clePartition = clePartition; }
    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
    public int getStatut() { return statut; }
    public void setStatut(int statut) { this.statut = statut; }
    public Instant getCreeLe() { return creeLe; }
    public void setCreeLe(Instant creeLe) { this.creeLe = creeLe; }
    public Instant getEnvoyeLe() { return envoyeLe; }
    public void setEnvoyeLe(Instant envoyeLe) { this.envoyeLe = envoyeLe; }
}
