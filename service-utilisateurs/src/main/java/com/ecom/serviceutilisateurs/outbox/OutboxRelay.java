package com.ecom.serviceutilisateurs.outbox;

import com.ecom.contratevenement.UserRejected;
import com.ecom.contratevenement.UserValidated;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Component
public class OutboxRelay {

    private final OutboxEventRepository repository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public OutboxRelay(OutboxEventRepository repository, RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
        this.repository = repository;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelay = 30000)
    @Transactional
    public void relay() {
        Instant threshold = Instant.now().minus(10, ChronoUnit.SECONDS);
        List<OutboxEvent> pending = repository.findByStatutAndCreeLeBefore(0, threshold);
        for (OutboxEvent row : pending) {
            try {
                String routingKey = row.getTopic().substring(row.getTopic().indexOf('/') + 1);
                if (routingKey.equals("user.validated")) {
                    UserValidated event = objectMapper.readValue(row.getPayload(), UserValidated.class);
                    rabbitTemplate.convertAndSend("bikeflow.saga", "user.validated", event);
                } else if (routingKey.equals("user.rejected")) {
                    UserRejected event = objectMapper.readValue(row.getPayload(), UserRejected.class);
                    rabbitTemplate.convertAndSend("bikeflow.saga", "user.rejected", event);
                } else {
                    continue;
                }
                row.setStatut(1);
                row.setEnvoyeLe(Instant.now());
                repository.save(row);
            } catch (Exception ignored) {
                // leave as 0, retry later
            }
        }
    }
}
