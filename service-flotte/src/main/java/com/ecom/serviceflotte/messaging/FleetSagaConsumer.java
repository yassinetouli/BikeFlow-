package com.ecom.serviceflotte.messaging;

import com.ecom.contratevenement.EnvelopeEvenement;
import com.ecom.contratevenement.RentalCancelled;
import com.ecom.contratevenement.RentalPayload;
import com.ecom.contratevenement.UserValidated;
import com.ecom.contratevenement.VehicleRejected;
import com.ecom.contratevenement.VehicleReserved;
import com.ecom.serviceflotte.model.Reservation;
import com.ecom.serviceflotte.model.ReservationStatus;
import com.ecom.serviceflotte.model.Vehicle;
import com.ecom.serviceflotte.model.VehicleStatus;
import com.ecom.serviceflotte.outbox.OutboxEvent;
import com.ecom.serviceflotte.outbox.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ecom.serviceflotte.outbox.ProcessedEvent;
import com.ecom.serviceflotte.outbox.ProcessedEventRepository;
import com.ecom.serviceflotte.repository.ReservationRepository;
import com.ecom.serviceflotte.repository.VehicleRepository;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.UUID;

@Component
public class FleetSagaConsumer {
    private final VehicleRepository vehicleRepository;
    private final ReservationRepository reservationRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ProcessedEventRepository processedEventRepository;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public FleetSagaConsumer(VehicleRepository vehicleRepository,
                             ReservationRepository reservationRepository,
                             RabbitTemplate rabbitTemplate,
                             ProcessedEventRepository processedEventRepository,
                             OutboxEventRepository outboxRepository,
                             ObjectMapper objectMapper) {
        this.vehicleRepository = vehicleRepository;
        this.reservationRepository = reservationRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.processedEventRepository = processedEventRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(queues = "saga.service-flotte.user.validated")
    @Transactional
    public void reserve(UserValidated event) {
        if (processedEventRepository.existsById(event.envelope().eventId())) {
            return;
        }
        RentalPayload payload = event.payload();
        var existing = reservationRepository.findByRentalId(payload.rentalId());
        if (existing.isPresent()) {
            if (existing.get().getStatut() == ReservationStatus.ACQUISE) {
                Vehicle v = vehicleRepository.findById(payload.vehicleId()).orElse(null);
                publishVehicleReserved(event.envelope(), payload, existing.get(),
                        v == null ? null : (v.getType() == null ? null : v.getType().name()),
                        v == null ? null : v.getImmatriculation());
            }
            processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
            return;
        }

        Vehicle vehicle = vehicleRepository.findWithLockById(payload.vehicleId()).orElse(null);
        if (vehicle == null) {
            publishVehicleRejected(event.envelope(), payload, "Vehicule introuvable", null, null);
            processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
            return;
        }
        if (vehicle.getStatut() != VehicleStatus.DISPONIBLE) {
            publishVehicleRejected(event.envelope(), payload,
                    "Vehicule indisponible : " + vehicle.getStatut(),
                    vehicle.getType() == null ? null : vehicle.getType().name(),
                    vehicle.getImmatriculation());
            processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
            return;
        }

        vehicle.setStatut(VehicleStatus.EN_LOCATION);
        vehicleRepository.save(vehicle);
        Reservation reservation = reservationRepository.save(
                new Reservation(payload.rentalId(), payload.vehicleId()));
        publishVehicleReserved(event.envelope(), payload, reservation,
                vehicle.getType() == null ? null : vehicle.getType().name(),
                vehicle.getImmatriculation());
        processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
    }

    @RabbitListener(queues = "saga.service-flotte.rental.cancelled")
    @Transactional
    public void compensate(RentalCancelled event) {
        if (processedEventRepository.existsById(event.envelope().eventId())) {
            return;
        }
        var reservation = reservationRepository.findByRentalId(event.payload().rentalId()).orElse(null);
        if (reservation == null || reservation.getStatut() == ReservationStatus.LIBEREE) {
            processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
            return;
        }

        reservation.liberer();
        reservationRepository.save(reservation);
        vehicleRepository.findWithLockById(reservation.getVehicleId()).ifPresent(vehicle -> {
            vehicle.setStatut(VehicleStatus.DISPONIBLE);
            vehicleRepository.save(vehicle);
        });
        processedEventRepository.save(new ProcessedEvent(event.envelope().eventId(), Instant.now()));
    }

    private void publishVehicleReserved(EnvelopeEvenement eventEnvelope,
                                        RentalPayload payload,
                                        Reservation reservation,
                                        String vehicleType,
                                        String vehicleImmatriculation) {
        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(), 1, Instant.now(),
                eventEnvelope.correlationId(), eventEnvelope.eventId());
        VehicleReserved message = new VehicleReserved(envelope, payload, reservation.getId(), vehicleType, vehicleImmatriculation);
        try {
            String json = objectMapper.writeValueAsString(message);
            OutboxEvent row = new OutboxEvent(envelope.eventId(), eventEnvelope.correlationId(),
                    "bikeflow.saga/vehicle.reserved", json, 0, Instant.now());
            row = outboxRepository.save(row);
            final OutboxEvent savedRow = row;
            publishAfterCommit(() -> {
                rabbitTemplate.convertAndSend("bikeflow.saga", "vehicle.reserved", message);
                savedRow.setStatut(1);
                savedRow.setEnvoyeLe(Instant.now());
                outboxRepository.save(savedRow);
            });
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void publishVehicleRejected(EnvelopeEvenement eventEnvelope,
                                        RentalPayload payload,
                                        String reason,
                                        String vehicleType,
                                        String vehicleImmatriculation) {
        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(), 1, Instant.now(),
                eventEnvelope.correlationId(), eventEnvelope.eventId());
        VehicleRejected message = new VehicleRejected(envelope, payload, reason, vehicleType, vehicleImmatriculation);
        try {
            String json = objectMapper.writeValueAsString(message);
            OutboxEvent row = new OutboxEvent(envelope.eventId(), eventEnvelope.correlationId(),
                    "bikeflow.saga/vehicle.rejected", json, 0, Instant.now());
            row = outboxRepository.save(row);
            final OutboxEvent savedRow = row;
            publishAfterCommit(() -> {
                rabbitTemplate.convertAndSend("bikeflow.saga", "vehicle.rejected", message);
                savedRow.setStatut(1);
                savedRow.setEnvoyeLe(Instant.now());
                outboxRepository.save(savedRow);
            });
        } catch (Exception e) {
            throw new RuntimeException(e);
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
