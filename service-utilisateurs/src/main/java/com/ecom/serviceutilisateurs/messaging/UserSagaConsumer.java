package com.ecom.serviceutilisateurs.messaging;

import com.ecom.contratevenement.EnvelopeEvenement;
import com.ecom.contratevenement.RentalCreated;
import com.ecom.contratevenement.RentalPayload;
import com.ecom.contratevenement.UserRejected;
import com.ecom.contratevenement.UserValidated;
import com.ecom.serviceutilisateurs.dto.UserEligibilityDTO;
import com.ecom.serviceutilisateurs.entity.User;
import com.ecom.serviceutilisateurs.outbox.OutboxEvent;
import com.ecom.serviceutilisateurs.outbox.OutboxEventRepository;
import com.ecom.serviceutilisateurs.outbox.ProcessedEvent;
import com.ecom.serviceutilisateurs.outbox.ProcessedEventRepository;
import com.ecom.serviceutilisateurs.repository.UserRepository;
import com.ecom.serviceutilisateurs.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.UUID;

@Component
public class UserSagaConsumer {
    private final UserRepository userRepository;
    private final UserService userService;
    private final RabbitTemplate rabbitTemplate;
    private final ProcessedEventRepository processedEventRepository;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public UserSagaConsumer(UserRepository userRepository,
                            UserService userService,
                            RabbitTemplate rabbitTemplate,
                            ProcessedEventRepository processedEventRepository,
                            OutboxEventRepository outboxRepository,
                            ObjectMapper objectMapper) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.rabbitTemplate = rabbitTemplate;
        this.processedEventRepository = processedEventRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(queues = "saga.service-utilisateurs.rental.created")
    @Transactional
    public void validate(RentalCreated event) {
        if (processedEventRepository.existsById(event.envelope().eventId())) {
            return;
        }
        RentalPayload source = event.payload();
        User user = userRepository.findByEmail(source.userEmail()).orElse(null);

        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(),
                1,
                Instant.now(),
                event.envelope().correlationId(),
                event.envelope().eventId());
        RentalPayload payload = new RentalPayload(
                source.rentalId(),
                user == null ? null : user.getId(),
                user == null ? source.userEmail() : user.getEmail(),
                source.vehicleId(),
                source.stationDepart(),
                source.stationArrive());

        String routingKey;
        Object message;
        if (user == null) {
            routingKey = "user.rejected";
            message = new UserRejected(envelope, payload, "Utilisateur introuvable");
        } else {
            UserEligibilityDTO eligibility = userService.checkEligibility(user.getId());
            if (!eligibility.isEligible()) {
                routingKey = "user.rejected";
                message = new UserRejected(envelope, payload, eligibility.getMotif());
            } else {
                routingKey = "user.validated";
                message = new UserValidated(envelope, payload, user.getNom());
            }
        }

        try {
            String json = objectMapper.writeValueAsString(message);
            OutboxEvent row = new OutboxEvent(envelope.eventId(), event.envelope().correlationId(),
                    "bikeflow.saga/" + routingKey, json, 0, Instant.now());
            row = outboxRepository.save(row);
            final OutboxEvent savedRow = row;
            final String rk = routingKey;
            final Object msg = message;
            Runnable publish = () -> {
                rabbitTemplate.convertAndSend("bikeflow.saga", rk, msg);
                savedRow.setStatut(1);
                savedRow.setEnvoyeLe(Instant.now());
                outboxRepository.save(savedRow);
            };
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try { publish.run(); } catch (Exception ignored) { }
                    }
                });
            } else {
                try { publish.run(); } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
    }
}
