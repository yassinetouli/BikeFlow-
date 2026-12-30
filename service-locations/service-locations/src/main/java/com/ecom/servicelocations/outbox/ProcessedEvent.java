package com.ecom.servicelocations.outbox;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "processed_event")
public class ProcessedEvent {

    @Id
    @Column(name = "event_id", length = 36)
    private String eventId;

    @Column(name = "traite_le", nullable = false)
    private Instant traiteLe;

    public ProcessedEvent() {
    }

    public ProcessedEvent(String eventId, Instant traiteLe) {
        this.eventId = eventId;
        this.traiteLe = traiteLe;
    }

    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public Instant getTraiteLe() { return traiteLe; }
    public void setTraiteLe(Instant traiteLe) { this.traiteLe = traiteLe; }
}
