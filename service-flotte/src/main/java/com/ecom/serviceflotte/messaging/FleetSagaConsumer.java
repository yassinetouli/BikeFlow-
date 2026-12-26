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

    public FleetSagaConsumer(VehicleRepository vehicleRepository,
                             ReservationRepository reservationRepository,
                             RabbitTemplate rabbitTemplate) {
        this.vehicleRepository = vehicleRepository;
        this.reservationRepository = reservationRepository;
        this.rabbitTemplate = rabbitTemplate;
    }

    @RabbitListener(queues = "saga.service-flotte.user.validated")
    @Transactional
    public void reserve(UserValidated event) {
        RentalPayload payload = event.payload();
        var existing = reservationRepository.findByRentalId(payload.rentalId());
        if (existing.isPresent()) {
            if (existing.get().getStatut() == ReservationStatus.ACQUISE) {
                publishVehicleReserved(event.envelope(), payload, existing.get());
            }
            return;
        }

        Vehicle vehicle = vehicleRepository.findWithLockById(payload.vehicleId()).orElse(null);
        if (vehicle == null) {
            publishVehicleRejected(event.envelope(), payload, "Vehicule introuvable");
            return;
        }
        if (vehicle.getStatut() != VehicleStatus.DISPONIBLE) {
            publishVehicleRejected(event.envelope(), payload,
                    "Vehicule indisponible : " + vehicle.getStatut());
            return;
        }

        vehicle.setStatut(VehicleStatus.EN_LOCATION);
        vehicleRepository.save(vehicle);
        Reservation reservation = reservationRepository.save(
                new Reservation(payload.rentalId(), payload.vehicleId()));
        publishVehicleReserved(event.envelope(), payload, reservation);
    }

    @RabbitListener(queues = "saga.service-flotte.rental.cancelled")
    @Transactional
    public void compensate(RentalCancelled event) {
        var reservation = reservationRepository.findByRentalId(event.payload().rentalId()).orElse(null);
        if (reservation == null || reservation.getStatut() == ReservationStatus.LIBEREE) {
            return;
        }

        reservation.liberer();
        reservationRepository.save(reservation);
        vehicleRepository.findWithLockById(reservation.getVehicleId()).ifPresent(vehicle -> {
            vehicle.setStatut(VehicleStatus.DISPONIBLE);
            vehicleRepository.save(vehicle);
        });
    }

    private void publishVehicleReserved(EnvelopeEvenement eventEnvelope,
                                        RentalPayload payload,
                                        Reservation reservation) {
        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(), 1, Instant.now(),
                eventEnvelope.correlationId(), eventEnvelope.eventId());
        publishAfterCommit(() -> rabbitTemplate.convertAndSend(
                "bikeflow.saga", "vehicle.reserved",
                new VehicleReserved(envelope, payload, reservation.getId())));
    }

    private void publishVehicleRejected(EnvelopeEvenement eventEnvelope,
                                        RentalPayload payload,
                                        String reason) {
        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(), 1, Instant.now(),
                eventEnvelope.correlationId(), eventEnvelope.eventId());
        publishAfterCommit(() -> rabbitTemplate.convertAndSend(
                "bikeflow.saga", "vehicle.rejected",
                new VehicleRejected(envelope, payload, reason)));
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
