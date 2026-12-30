package com.ecom.serviceutilisateurs.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {
    List<OutboxEvent> findByStatutAndCreeLeBefore(int statut, Instant before);
}
