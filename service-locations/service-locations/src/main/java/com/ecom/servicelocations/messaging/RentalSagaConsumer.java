package com.ecom.servicelocations.messaging;

import com.ecom.contratevenement.RentalCancelled;
import com.ecom.contratevenement.RentalConfirmed;
import com.ecom.contratevenement.RentalPayload;
import com.ecom.contratevenement.UserRejected;
import com.ecom.contratevenement.UserValidated;
import com.ecom.contratevenement.VehicleRejected;
import com.ecom.contratevenement.VehicleReserved;
import com.ecom.servicelocations.model.RentalStatus;
import com.ecom.servicelocations.outbox.ProcessedEvent;
import com.ecom.servicelocations.outbox.ProcessedEventRepository;
import com.ecom.servicelocations.repository.RentalRepository;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.EnumSet;
import java.util.UUID;

@Component
public class RentalSagaConsumer {
    private final RentalRepository repository;
    private final RabbitTemplate rabbitTemplate;
    private final ProcessedEventRepository processedEventRepository;

    public RentalSagaConsumer(RentalRepository repository,
                              RabbitTemplate rabbitTemplate,
                              ProcessedEventRepository processedEventRepository) {
        this.repository = repository;
        this.rabbitTemplate = rabbitTemplate;
        this.processedEventRepository = processedEventRepository;
    }

    @RabbitListener(queues = "saga.service-locations.user.validated")
    @Transactional
    public void onUserValidated(UserValidated event) {
        if (processedEventRepository.existsById(event.envelope().eventId())) {
            return;
        }
        repository.transition(
                event.payload().rentalId(),
                EnumSet.of(RentalStatus.EN_ATTENTE_UTILISATEUR),
                RentalStatus.EN_ATTENTE_VEHICULE);
        processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
    }

    @RabbitListener(queues = "saga.service-locations.user.rejected")
    @Transactional
    public void onUserRejected(UserRejected event) {
        if (processedEventRepository.existsById(event.envelope().eventId())) {
            return;
        }
        cancel(event.envelope(), event.payload(), event.reason());
        processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
    }

    @RabbitListener(queues = "saga.service-locations.vehicle.reserved")
    @Transactional
    public void onVehicleReserved(VehicleReserved event) {
        if (processedEventRepository.existsById(event.envelope().eventId())) {
            return;
        }
        int updated = repository.transition(
                event.payload().rentalId(),
                EnumSet.of(RentalStatus.EN_ATTENTE_VEHICULE, RentalStatus.EN_ATTENTE_UTILISATEUR),
                RentalStatus.CONFIRMEE);
        if (updated > 0) {
            com.ecom.contratevenement.EnvelopeEvenement envelope =
                    new com.ecom.contratevenement.EnvelopeEvenement(
                            UUID.randomUUID().toString(), 1, Instant.now(),
                            event.envelope().correlationId(), event.envelope().eventId());
            RentalConfirmed confirmed = new RentalConfirmed(envelope, event.payload());
            publishAfterCommit(() -> rabbitTemplate.convertAndSend(
                    "bikeflow.saga", "rental.confirmed", confirmed));
        }
        processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
    }

    @RabbitListener(queues = "saga.service-locations.vehicle.rejected")
    @Transactional
    public void onVehicleRejected(VehicleRejected event) {
        if (processedEventRepository.existsById(event.envelope().eventId())) {
            return;
        }
        cancel(event.envelope(), event.payload(), event.reason());
        processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
    }

    @RabbitListener(queues = "saga.service-locations.rental.cancelled")
    @Transactional
    public void onRentalCancelled(RentalCancelled event) {
        if (processedEventRepository.existsById(event.envelope().eventId())) {
            return;
        }
        repository.transition(
                event.payload().rentalId(),
                EnumSet.of(RentalStatus.EN_ATTENTE_UTILISATEUR,
                        RentalStatus.EN_ATTENTE_VEHICULE,
                        RentalStatus.CONFIRMEE,
                        RentalStatus.RESERVEE),
                RentalStatus.ANNULEE);
        processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
    }

    private void cancel(com.ecom.contratevenement.EnvelopeEvenement sourceEnvelope,
                        RentalPayload payload,
                        String reason) {
        int updated = repository.transition(
                payload.rentalId(),
                EnumSet.of(RentalStatus.EN_ATTENTE_UTILISATEUR,
                        RentalStatus.EN_ATTENTE_VEHICULE),
                RentalStatus.ANNULEE);
        if (updated > 0) {
            com.ecom.contratevenement.EnvelopeEvenement envelope =
                    new com.ecom.contratevenement.EnvelopeEvenement(
                            UUID.randomUUID().toString(), 1, Instant.now(),
                            sourceEnvelope.correlationId(),
                            sourceEnvelope.eventId());
            RentalCancelled cancelled = new RentalCancelled(envelope, payload, reason);
            publishAfterCommit(() -> rabbitTemplate.convertAndSend(
                    "bikeflow.saga", "rental.cancelled", cancelled));
        }
    }

    private void publishAfterCommit(Runnable publish) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            publish.run();
                        }
                    });
        } else {
            publish.run();
        }
    }
}
